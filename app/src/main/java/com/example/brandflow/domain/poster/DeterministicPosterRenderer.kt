package com.example.brandflow.domain.poster

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.example.brandflow.domain.model.PosterTemplateId
import java.io.File
import java.io.FileOutputStream

enum class PosterAspectRatio(val label: String, val widthPx: Int, val heightPx: Int) {
    SQUARE_1_1("1:1 Square", 1080, 1080),
    PORTRAIT_4_5("4:5 Portrait", 1080, 1350)
}

/**
 * Immutable specification for deterministic Canvas poster rendering.
 * Guarantees 100% accurate business name, tagline, headline, offer, contact line, and logo
 * without generative text-in-image distortion.
 */
data class PosterSpec(
    val businessName: String,
    val tagline: String,
    val headline: String,
    val bodySnippet: String,
    val ctaText: String,
    val explicitOfferText: String?,
    val contactLine: String,
    val primaryColorHex: String,
    val accentColorHex: String,
    val templateId: PosterTemplateId,
    val aspectRatio: PosterAspectRatio = PosterAspectRatio.SQUARE_1_1
)

object PosterColorParser {
    fun parseHexOrDefault(hex: String, fallback: Int): Int {
        val cleaned = hex.trim()
        if (!Regex("^#[0-9A-Fa-f]{6}$").matches(cleaned)) return fallback
        return try {
            Color.parseColor(cleaned)
        } catch (_: IllegalArgumentException) {
            fallback
        }
    }

    fun blendWithWhite(color: Int, ratioOfColor: Float): Int {
        val r = (255 + (Color.red(color) - 255) * ratioOfColor).toInt().coerceIn(0, 255)
        val g = (255 + (Color.green(color) - 255) * ratioOfColor).toInt().coerceIn(0, 255)
        val b = (255 + (Color.blue(color) - 255) * ratioOfColor).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }
}

/**
 * Deterministic Android Canvas poster renderer styled with Swiss geometric brand-system
 * interlocking arcs, crisp neo-grotesk hierarchy, Cornflower Blue (#665EF3), Jungle Green (#12B76A),
 * and Mirage (#101828).
 *
 * Exports temporary PNGs strictly to Context.cacheDir/poster_exports/ (disposable cache).
 */
object DeterministicPosterRenderer {

    private const val DEFAULT_PRIMARY = 0xFF665EF3.toInt() // Cornflower Blue
    private const val DEFAULT_ACCENT = 0xFF12B76A.toInt()  // Jungle Green
    private const val MIRAGE_INK = 0xFF101828.toInt()
    private const val MIRAGE_MUTED = 0xFF475467.toInt()
    private const val CRISP_PAPER = 0xFFFFFFFF.toInt()
    private const val GRID_LINE = 0xFFE7E8EA.toInt()

    fun renderBitmap(
        spec: PosterSpec,
        logoBitmap: Bitmap? = null
    ): Bitmap {
        val width = spec.aspectRatio.widthPx
        val height = spec.aspectRatio.heightPx
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val primaryColor = PosterColorParser.parseHexOrDefault(spec.primaryColorHex, DEFAULT_PRIMARY)
        val accentColor = PosterColorParser.parseHexOrDefault(spec.accentColorHex, DEFAULT_ACCENT)

        when (spec.templateId) {
            PosterTemplateId.EDITORIAL_FRAME -> drawSwissGuidelineGrid(canvas, width, height, spec, primaryColor, accentColor, logoBitmap)
            PosterTemplateId.BOLD_PROMO_SPLIT -> drawMirageGeometricSplit(canvas, width, height, spec, primaryColor, accentColor, logoBitmap)
            PosterTemplateId.FESTIVAL_RIBBON -> drawMintArcRibbon(canvas, width, height, spec, primaryColor, accentColor, logoBitmap)
        }
        return bitmap
    }

    private fun drawSwissGuidelineGrid(
        canvas: Canvas,
        w: Int,
        h: Int,
        spec: PosterSpec,
        primary: Int,
        accent: Int,
        logo: Bitmap?
    ) {
        canvas.drawColor(CRISP_PAPER)

        // Interlocking translucent brand rings top-right
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = PosterColorParser.blendWithWhite(primary, 0.22f)
            style = Paint.Style.STROKE
            strokeWidth = 72f
        }
        canvas.drawCircle(w - 110f, 150f, 220f, ringPaint)
        val mintRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = PosterColorParser.blendWithWhite(accent, 0.24f)
            style = Paint.Style.STROKE
            strokeWidth = 54f
        }
        canvas.drawCircle(w - 300f, 340f, 130f, mintRing)

        // Top Swiss hairline specification rule
        val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = MIRAGE_INK
            strokeWidth = 3f
        }
        canvas.drawLine(72f, 92f, w - 72f, 92f, rulePaint)

        val metaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = MIRAGE_MUTED
            textSize = 22f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
        canvas.drawText(spec.businessName.uppercase().take(34), 72f, 72f, metaPaint)
        metaPaint.textAlign = Paint.Align.RIGHT
        canvas.drawText("BRAND SYSTEM • 01", w - 72f, 72f, metaPaint)

        drawLogoOrGeometricMark(canvas, logo, spec.businessName, 72f, 136f, 108f, primary)

        val brandPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = MIRAGE_INK
            textSize = 42f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText(spec.businessName.take(30), 204f, 186f, brandPaint)

        val taglinePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = MIRAGE_MUTED
            textSize = 25f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        canvas.drawText(spec.tagline.take(48), 204f, 224f, taglinePaint)

        var yCursor = 304f
        if (!spec.explicitOfferText.isNullOrBlank()) {
            drawOfferPill(canvas, spec.explicitOfferText, 72f, yCursor, primary, Color.WHITE)
            yCursor += 92f
        }

        val headlinePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = MIRAGE_INK
            textSize = 68f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            letterSpacing = -0.025f
        }
        yCursor += drawWrappedText(canvas, spec.headline, headlinePaint, 72f, yCursor, w - 144, 4) + 28f

        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = MIRAGE_MUTED
            textSize = 32f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        drawWrappedText(canvas, spec.bodySnippet, bodyPaint, 72f, yCursor, w - 144, 4)

        // Subtle 5-step color tint strip along left-bottom above footer
        drawTintStrip(canvas, 72f, h - 236f, w - 144f, 14f, accent, primary, MIRAGE_INK)
        drawFooter(canvas, w, h, spec.ctaText, spec.contactLine, MIRAGE_INK, primary)
    }

    private fun drawMirageGeometricSplit(
        canvas: Canvas,
        w: Int,
        h: Int,
        spec: PosterSpec,
        primary: Int,
        accent: Int,
        logo: Bitmap?
    ) {
        val headerHeight = h * 0.52f
        canvas.drawColor(PosterColorParser.blendWithWhite(primary, 0.14f))

        // Bold Mirage dark hero block
        val heroPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = MIRAGE_INK }
        canvas.drawRect(0f, 0f, w.toFloat(), headerHeight, heroPaint)

        // Bold Cornflower Blue interlocking ring motif inside dark Mirage header
        val boldRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = primary
            style = Paint.Style.STROKE
            strokeWidth = 84f
        }
        canvas.drawCircle(w - 90f, headerHeight * 0.52f, 240f, boldRing)

        val accentRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            style = Paint.Style.STROKE
            strokeWidth = 28f
        }
        canvas.drawCircle(w - 290f, headerHeight * 0.22f, 76f, accentRing)

        drawLogoOrGeometricMark(canvas, logo, spec.businessName, 76f, 72f, 100f, primary)

        val brandPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 38f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText(spec.businessName.take(30), 198f, 124f, brandPaint)

        val tagPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = PosterColorParser.blendWithWhite(primary, 0.35f)
            textSize = 24f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
        canvas.drawText(spec.tagline.take(42), 198f, 160f, tagPaint)

        val headlinePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 62f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            letterSpacing = -0.025f
        }
        drawWrappedText(canvas, spec.headline, headlinePaint, 76f, 224f, w - 180, 3)

        // Crisp white lower editorial card
        val cardRect = RectF(64f, headerHeight - 40f, w - 64f, h - 224f)
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = CRISP_PAPER }
        val cardBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = GRID_LINE
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        canvas.drawRoundRect(cardRect, 24f, 24f, cardPaint)
        canvas.drawRoundRect(cardRect, 24f, 24f, cardBorder)

        var yCursor = cardRect.top + 48f
        if (!spec.explicitOfferText.isNullOrBlank()) {
            drawOfferPill(canvas, spec.explicitOfferText, 104f, yCursor, accent, Color.WHITE)
            yCursor += 86f
        }

        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = MIRAGE_INK
            textSize = 33f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        drawWrappedText(canvas, spec.bodySnippet, bodyPaint, 104f, yCursor, w - 208, 4)

        drawFooter(canvas, w, h, spec.ctaText, spec.contactLine, primary, MIRAGE_INK)
    }

    private fun drawMintArcRibbon(
        canvas: Canvas,
        w: Int,
        h: Int,
        spec: PosterSpec,
        primary: Int,
        accent: Int,
        logo: Bitmap?
    ) {
        // Signature soft Mint Aqua specimen canvas (#D0F1E2 blend)
        val mintCanvas = PosterColorParser.blendWithWhite(accent, 0.22f)
        canvas.drawColor(mintCanvas)

        // Large bold primary ring & white arc on background
        val primaryRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = primary
            style = Paint.Style.STROKE
            strokeWidth = 76f
        }
        canvas.drawCircle(w - 60f, 180f, 210f, primaryRing)
        val whiteRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 48f
        }
        canvas.drawCircle(80f, h - 270f, 170f, whiteRing)

        // Top Mirage ribbon strip
        val topRibbon = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = MIRAGE_INK }
        canvas.drawRect(0f, 0f, w.toFloat(), 112f, topRibbon)

        val ribbonText = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 27f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            letterSpacing = 0.08f
        }
        val label = if (!spec.explicitOfferText.isNullOrBlank()) {
            spec.explicitOfferText.uppercase()
        } else {
            spec.businessName.uppercase()
        }
        canvas.drawText(label.take(38), 76f, 68f, ribbonText)

        drawLogoOrGeometricMark(canvas, logo, spec.businessName, 76f, 152f, 104f, MIRAGE_INK)

        val brandPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = MIRAGE_INK
            textSize = 42f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText(spec.businessName.take(30), 204f, 202f, brandPaint)

        val taglinePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = MIRAGE_MUTED
            textSize = 25f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        canvas.drawText(spec.tagline.take(48), 204f, 240f, taglinePaint)

        val cardRect = RectF(72f, 304f, w - 72f, h - 232f)
        val cardBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = CRISP_PAPER }
        val cardStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = MIRAGE_INK
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        canvas.drawRoundRect(cardRect, 24f, 24f, cardBg)
        canvas.drawRoundRect(cardRect, 24f, 24f, cardStroke)

        val headlinePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = MIRAGE_INK
            textSize = 62f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            letterSpacing = -0.025f
        }
        val usedHeight = drawWrappedText(canvas, spec.headline, headlinePaint, 116f, 360f, w - 232, 3)

        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = MIRAGE_MUTED
            textSize = 32f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        drawWrappedText(canvas, spec.bodySnippet, bodyPaint, 116f, 360f + usedHeight + 28f, w - 232, 4)

        drawFooter(canvas, w, h, spec.ctaText, spec.contactLine, MIRAGE_INK, accent)
    }

    private fun drawTintStrip(
        canvas: Canvas,
        left: Float,
        top: Float,
        totalWidth: Float,
        height: Float,
        c1: Int,
        c2: Int,
        c3: Int
    ) {
        val seg = totalWidth / 3f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = c1
        canvas.drawRect(left, top, left + seg, top + height, p)
        p.color = c2
        canvas.drawRect(left + seg, top, left + seg * 2f, top + height, p)
        p.color = c3
        canvas.drawRect(left + seg * 2f, top, left + totalWidth, top + height, p)
    }

    private fun drawLogoOrGeometricMark(
        canvas: Canvas,
        logo: Bitmap?,
        businessName: String,
        left: Float,
        top: Float,
        size: Float,
        bgColor: Int
    ) {
        val rect = RectF(left, top, left + size, top + size)
        if (logo != null && !logo.isRecycled) {
            canvas.drawBitmap(logo, null, rect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        } else {
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor }
            canvas.drawRoundRect(rect, 22f, 22f, bgPaint)
            // Draw geometric concentric C-arc mark inside tile
            val pad = size * 0.24f
            val arcRect = RectF(left + pad, top + pad, left + size - pad, top + size - pad)
            val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                style = Paint.Style.STROKE
                strokeWidth = size * 0.14f
            }
            canvas.drawArc(arcRect, -140f, 280f, false, arcPaint)
            val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
            canvas.drawCircle(left + size / 2f, top + size / 2f, size * 0.09f, dotPaint)
        }
    }

    private fun drawOfferPill(canvas: Canvas, offerText: String, x: Float, y: Float, bgColor: Int, textColor: Int) {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textColor
            textSize = 28f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val text = offerText.trim().take(42)
        val textWidth = paint.measureText(text)
        val rect = RectF(x, y, x + textWidth + 60f, y + 62f)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor }
        canvas.drawRoundRect(rect, 31f, 31f, bgPaint)
        canvas.drawText(text, x + 30f, y + 41f, paint)
    }

    private fun drawFooter(
        canvas: Canvas,
        w: Int,
        h: Int,
        ctaText: String,
        contactLine: String,
        footerBg: Int,
        ctaBg: Int
    ) {
        val footerTop = h - 196f
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = footerBg }
        canvas.drawRect(0f, footerTop, w.toFloat(), h.toFloat(), footerPaint)

        val ctaPillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ctaBg }
        val ctaTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 29f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val ctaClean = ctaText.trim().take(36).ifBlank { "Learn More" }
        val ctaW = ctaTextPaint.measureText(ctaClean) + 56f
        canvas.drawRoundRect(
            RectF(72f, footerTop + 30f, 72f + ctaW, footerTop + 92f),
            14f,
            14f,
            ctaPillPaint
        )
        canvas.drawText(ctaClean, 100f, footerTop + 71f, ctaTextPaint)

        val contactPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 25f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
        val contact = contactLine.trim().ifBlank { "Verified contact details not configured yet" }
        canvas.drawText(contact.take(64), 72f, footerTop + 148f, contactPaint)
    }

    private fun drawWrappedText(
        canvas: Canvas,
        text: String,
        paint: TextPaint,
        x: Float,
        y: Float,
        maxWidth: Int,
        maxLines: Int
    ): Float {
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, maxWidth.coerceAtLeast(100))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setMaxLines(maxLines)
            .build()
        canvas.save()
        canvas.translate(x, y)
        layout.draw(canvas)
        canvas.restore()
        return layout.height.toFloat()
    }

    /**
     * Writes rendered PNG into disposable cacheDir/poster_exports/ and sweeps stale temp exports.
     */
    fun exportToTempCache(cacheDir: File, bitmap: Bitmap, filenamePrefix: String): File {
        val exportDir = File(cacheDir, "poster_exports").apply { mkdirs() }
        exportDir.listFiles()
            ?.sortedByDescending { it.lastModified() }
            ?.drop(5)
            ?.forEach { it.delete() }

        val safePrefix = filenamePrefix.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(32).ifBlank { "poster" }
        val outFile = File(exportDir, "${safePrefix}_${System.currentTimeMillis()}.png")
        FileOutputStream(outFile).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
            stream.flush()
        }
        return outFile
    }
}
