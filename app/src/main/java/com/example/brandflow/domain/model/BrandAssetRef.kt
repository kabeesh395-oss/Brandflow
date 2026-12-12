package com.example.brandflow.domain.model

import java.io.File

/**
 * Strictly separates ephemeral picker URIs, durable app-private local storage,
 * disposable cache export files, and future remote cloud asset references.
 *
 * Security & durability invariant:
 * - [TransientPickerUri] must NEVER be persisted to Firestore or disk.
 * - [LocalPersistentAsset] lives under Context.filesDir/brand_assets/{businessId}/ (survives OS cache sweeps;
 *   does NOT sync across devices and does NOT survive uninstall/reinstall).
 * - [TempExportCacheFile] lives under Context.cacheDir/poster_exports/ (disposable staging for share intents).
 * - [RemoteCloudAsset] is populated ONLY by a configured RemoteAssetStorageAdapter (Phase 2+).
 */
sealed interface BrandAssetRef {

    /** Ephemeral Android Photo Picker content:// URI valid only during active import. */
    data class TransientPickerUri(val contentUriString: String) : BrandAssetRef {
        init {
            require(contentUriString.isNotBlank()) { "Picker URI cannot be blank" }
        }
    }

    /** Durable on-device logo stored inside app-private filesDir (NOT cacheDir). */
    data class LocalPersistentAsset(
        val businessId: String,
        val file: File,
        val checksumSha256: String,
        val byteSize: Long
    ) : BrandAssetRef {
        fun existsOnDevice(): Boolean = file.exists() && file.isFile && file.length() > 0L
    }

    /** Disposable cache file staged solely for PNG share sheet handoff. */
    data class TempExportCacheFile(
        val file: File
    ) : BrandAssetRef

    /** Future cross-device remote object storage reference (rejects local URI schemes). */
    data class RemoteCloudAsset(
        val assetId: String,
        val provider: String,
        val objectKey: String,
        val checksumSha256: String
    ) : BrandAssetRef {
        init {
            require(!isLocalScheme(assetId) && !isLocalScheme(objectKey)) {
                "Local content:// or file:// URIs cannot be stored as RemoteCloudAsset references."
            }
        }
    }

    companion object {
        fun isLocalScheme(value: String): Boolean {
            val normalized = value.trim().lowercase()
            return normalized.startsWith("content://") || normalized.startsWith("file://")
        }
    }
}
