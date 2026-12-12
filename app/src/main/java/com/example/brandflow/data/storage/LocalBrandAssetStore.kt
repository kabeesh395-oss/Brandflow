package com.example.brandflow.data.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.example.brandflow.domain.model.BrandAssetRef
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest

/**
 * Durable app-private persistent storage for business logos (Context.filesDir/brand_assets/).
 *
 * Guarantees:
 * - Stores logos in durable app-private storage (filesDir), NEVER disposable cacheDir.
 * - Never persists Android Photo Picker content:// URIs to Firestore or disk.
 * - Validates and downsamples imported images into a staged file before atomic swap;
 *   failed imports preserve any existing valid logo.
 * - Gracefully handles missing/corrupted files and cleans up orphaned files/folders.
 * - Cross-device synchronization and uninstall/reinstall durability remain unavailable in Phase 1.
 */
class LocalBrandAssetStore(
    private val persistentRootDir: File
) {
    constructor(context: Context) : this(File(context.applicationContext.filesDir, ROOT_DIR_NAME))

    private fun businessDir(businessId: String): File {
        val safeId = sanitizeId(businessId)
        return File(persistentRootDir, safeId)
    }

    /**
     * Imports a logo from a transient Android Photo Picker URI into durable filesDir storage.
     */
    fun importFromPickerUri(
        context: Context,
        businessId: String,
        pickerUri: BrandAssetRef.TransientPickerUri
    ): Result<BrandAssetRef.LocalPersistentAsset> {
        return try {
            val uri = Uri.parse(pickerUri.contentUriString)
            val rawBytes = context.contentResolver.openInputStream(uri)?.use { stream ->
                readBoundedBytes(stream, MAX_RAW_IMPORT_BYTES)
            } ?: return Result.failure(IllegalArgumentException("Could not open selected image stream."))

            importImageBytes(businessId, rawBytes)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Validates, downsamples, hashes, and atomically writes PNG bytes into durable app-private storage.
     * Existing valid logo is preserved untouched if validation or decoding fails.
     */
    fun importImageBytes(
        businessId: String,
        rawBytes: ByteArray
    ): Result<BrandAssetRef.LocalPersistentAsset> {
        if (businessId.isBlank()) {
            return Result.failure(IllegalArgumentException("Business ID is required for logo storage."))
        }
        if (rawBytes.isEmpty()) {
            return Result.failure(IllegalArgumentException("Selected image file is empty."))
        }
        if (rawBytes.size > MAX_RAW_IMPORT_BYTES) {
            return Result.failure(IllegalArgumentException("Image exceeds maximum 8 MB import limit."))
        }
        if (!hasSupportedImageHeader(rawBytes)) {
            return Result.failure(IllegalArgumentException("Selected file is not a supported PNG, JPEG, or WebP image."))
        }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return Result.failure(IllegalArgumentException("Selected file is not a valid image."))
        }

        val sampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, MAX_LOGO_DIMENSION_PX)
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
            ?: return Result.failure(IllegalArgumentException("Failed to decode selected image."))

        val pngBytes = try {
            ByteArrayOutputStream().use { out ->
                decoded.compress(Bitmap.CompressFormat.PNG, 100, out)
                out.toByteArray()
            }
        } finally {
            decoded.recycle()
        }

        if (pngBytes.isEmpty()) {
            return Result.failure(IllegalStateException("Failed to encode normalized PNG logo."))
        }

        val sha256 = sha256Hex(pngBytes)
        val dir = businessDir(businessId).apply { mkdirs() }
        val targetFile = File(dir, "logo_${sha256.take(12)}.png")
        val stagingFile = File(dir, "logo_staging_${System.nanoTime()}.tmp")

        return try {
            FileOutputStream(stagingFile).use { fos ->
                fos.write(pngBytes)
                fos.fd.sync()
            }
            if (targetFile.exists()) targetFile.delete()
            val moved = stagingFile.renameTo(targetFile)
            if (!moved) {
                stagingFile.copyTo(targetFile, overwrite = true)
                stagingFile.delete()
            }

            // Clean up superseded logo files for this business (zero orphan buildup)
            dir.listFiles()?.forEach { candidate ->
                if (candidate.isFile && candidate.name != targetFile.name) {
                    candidate.delete()
                }
            }

            Result.success(
                BrandAssetRef.LocalPersistentAsset(
                    businessId = businessId,
                    file = targetFile,
                    checksumSha256 = sha256,
                    byteSize = targetFile.length()
                )
            )
        } catch (e: Exception) {
            stagingFile.delete()
            Result.failure(e)
        }
    }

    /**
     * Loads the active durable logo reference for a business, or null if missing/deleted/empty.
     */
    fun getLogoAsset(businessId: String): BrandAssetRef.LocalPersistentAsset? {
        if (businessId.isBlank()) return null
        val dir = businessDir(businessId)
        if (!dir.exists() || !dir.isDirectory) return null

        val logoFile = dir.listFiles()
            ?.filter { it.isFile && it.name.startsWith("logo_") && it.name.endsWith(".png") && it.length() > 0L }
            ?.maxByOrNull { it.lastModified() }
            ?: return null

        return try {
            val bytes = logoFile.readBytes()
            if (bytes.isEmpty()) return null
            BrandAssetRef.LocalPersistentAsset(
                businessId = businessId,
                file = logoFile,
                checksumSha256 = sha256Hex(bytes),
                byteSize = logoFile.length()
            )
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Decodes durable logo bitmap safely; returns null if file is missing or corrupted.
     */
    fun loadLogoBitmap(businessId: String): Bitmap? {
        val asset = getLogoAsset(businessId) ?: return null
        if (!asset.existsOnDevice()) return null
        return try {
            BitmapFactory.decodeFile(asset.file.absolutePath)
        } catch (_: Exception) {
            null
        }
    }

    /** Removes all durable local assets for a specific business workspace. */
    fun deleteBusinessAssets(businessId: String): Boolean {
        if (businessId.isBlank()) return false
        val dir = businessDir(businessId)
        return if (dir.exists()) dir.deleteRecursively() else true
    }

    /**
     * Cleans up orphaned local business folders that no longer correspond to any active business ID.
     * Returns count of orphaned directories removed.
     */
    fun reconcileOrphanedAssets(activeBusinessIds: Set<String>): Int {
        if (!persistentRootDir.exists() || !persistentRootDir.isDirectory) return 0
        val sanitizedActive = activeBusinessIds.map { sanitizeId(it) }.toSet()
        var removedCount = 0
        persistentRootDir.listFiles()?.forEach { child ->
            if (child.isDirectory && child.name !in sanitizedActive) {
                if (child.deleteRecursively()) {
                    removedCount++
                }
            }
        }
        return removedCount
    }

    private fun readBoundedBytes(stream: InputStream, maxBytes: Int): ByteArray {
        val buffer = ByteArrayOutputStream()
        val chunk = ByteArray(8192)
        var total = 0
        while (true) {
            val read = stream.read(chunk)
            if (read == -1) break
            total += read
            if (total > maxBytes) {
                throw IllegalArgumentException("Image exceeds maximum 8 MB import limit.")
            }
            buffer.write(chunk, 0, read)
        }
        return buffer.toByteArray()
    }

    private fun computeInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var inSampleSize = 1
        var halfW = width
        var halfH = height
        while (halfW > maxDim || halfH > maxDim) {
            inSampleSize *= 2
            halfW /= 2
            halfH /= 2
        }
        return inSampleSize.coerceAtLeast(1)
    }

    private fun sanitizeId(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(96).ifBlank { "default" }

    private fun hasSupportedImageHeader(bytes: ByteArray): Boolean {
        if (bytes.size < 12) return false
        val isPng = bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()
        val isJpeg = bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() &&
            bytes[2] == 0xFF.toByte()
        val isWebp = bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() &&
            bytes[10] == 'B'.code.toByte() && bytes[11] == 'P'.code.toByte()
        val isGif = bytes[0] == 'G'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() && bytes[3] == '8'.code.toByte()
        return isPng || isJpeg || isWebp || isGif
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }

    companion object {
        private const val ROOT_DIR_NAME = "brand_assets"
        private const val MAX_RAW_IMPORT_BYTES = 8 * 1024 * 1024 // 8 MB
        private const val MAX_LOGO_DIMENSION_PX = 512
    }
}
