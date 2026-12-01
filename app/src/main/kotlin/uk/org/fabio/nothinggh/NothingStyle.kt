package uk.org.fabio.nothinggh

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import android.text.format.DateFormat
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

/** Shared Nothing OS typography, dual-layer ALPHA_8 canvas helpers, and preview compositing. */
class NothingStyle(context: Context) {
    val density: Float = context.resources.displayMetrics.density
    val is24h: Boolean = DateFormat.is24HourFormat(context)

    val ndot: Typeface = loadFont("/system/fonts/Ndot-57.ttf", Typeface.MONOSPACE)
    val ndotCaps: Typeface = loadFont("/system/fonts/NDot57Caps.ttf", ndot)
    val mono: Typeface = loadFont("/system/fonts/LetteraMonoLL-Regular.ttf", Typeface.MONOSPACE)
    val monoMedium: Typeface = loadFont("/system/fonts/LetteraMonoLL-Medium.ttf", mono)

    data class Layers(val mono: Bitmap, val red: Bitmap)

    data class FetchStatus(val fetchedAt: Long, val error: String?, val errorAt: Long) {
        val failing: Boolean get() = error != null && errorAt >= fetchedAt
    }

    fun px(dp: Float): Float = dp * density

    fun newLayers(widthDp: Float, heightDp: Float): Pair<Layers, Pair<Canvas, Canvas>> {
        val w = max(1, (widthDp * density).roundToInt())
        val h = max(1, (heightDp * density).roundToInt())
        val monoBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8)
        val redBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8)
        return Layers(monoBmp, redBmp) to (Canvas(monoBmp) to Canvas(redBmp))
    }

    fun fillPaint(alpha: Float): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb((alpha.coerceIn(0f, 1f) * 255f).roundToInt(), 0, 0, 0)
    }

    fun strokePaint(alpha: Float, strokePx: Float): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = strokePx
        color = Color.argb((alpha.coerceIn(0f, 1f) * 255f).roundToInt(), 0, 0, 0)
    }

    fun textPaint(typeface: Typeface, sizePx: Float, alpha: Float): TextPaint =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface
            textSize = sizePx
            color = Color.argb((alpha.coerceIn(0f, 1f) * 255f).roundToInt(), 0, 0, 0)
        }

    fun clip(text: String, maxWidthPx: Float, paint: TextPaint): String {
        if (maxWidthPx <= 0f || text.isEmpty()) return ""
        if (paint.measureText(text) <= maxWidthPx) return text
        val ellipsis = "…"
        val ellW = paint.measureText(ellipsis)
        val avail = max(0f, maxWidthPx - ellW)
        if (avail <= 0f) return ""
        val count = paint.breakText(text, true, avail, null)
        return if (count <= 0) "" else text.substring(0, count).trimEnd() + ellipsis
    }

    fun drawDotRow(canvas: Canvas, x0: Float, x1: Float, y: Float, dotPx: Float, pitchPx: Float, paint: Paint) {
        val r = dotPx / 2f
        var x = x0 + r
        while (x + r <= x1 + 0.5f) {
            canvas.drawCircle(x, y, r, paint)
            x += pitchPx
        }
    }

    fun drawHeader(
        monoCanvas: Canvas,
        redCanvas: Canvas,
        x0: Float,
        x1: Float,
        topY: Float,
        title: String,
        rightText: String,
        rightHot: Boolean = false,
        scale: Float = 1f,
    ): Float {
        val headSize = px(13f * scale)
        val metaSize = px(9f * scale)
        val dotSize = px(5.5f * scale)
        val dotGap = px(6f * scale)

        val headPaint = textPaint(ndotCaps, headSize, 1f)
        val metaPaint = textPaint(if (rightHot) monoMedium else mono, metaSize, if (rightHot) 1f else 0.56f)
        val baseline = topY - headPaint.ascent()

        val radius = dotSize / 2f
        redCanvas.drawCircle(x0 + radius, topY + headSize * 0.5f, radius, fillPaint(1f))

        val rightW = metaPaint.measureText(rightText)
        (if (rightHot) redCanvas else monoCanvas).drawText(rightText, x1 - rightW, baseline, metaPaint)

        val titleX = x0 + dotSize + dotGap
        val room = x1 - rightW - px(6f * scale) - titleX
        monoCanvas.drawText(clip(title.uppercase(Locale.US), room, headPaint), titleX, baseline, headPaint)
        return topY + headSize + px(6f * scale)
    }

    fun clock(epochMs: Long): String {
        val pattern = if (is24h) "HH:mm" else "h:mm"
        return DateTimeFormatter.ofPattern(pattern, Locale.US)
            .withZone(ZoneId.systemDefault())
            .format(Instant.ofEpochMilli(epochMs))
    }

    fun composite(
        layers: Layers,
        foreground: Int = 0xFFFFFFFF.toInt(),
        red: Int = 0xFFD71921.toInt(),
        background: Int = 0xFF1B1B1D.toInt(),
    ): Bitmap {
        val out = Bitmap.createBitmap(layers.mono.width, layers.mono.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(background)
        val monoPaint = Paint().apply {
            colorFilter = PorterDuffColorFilter(foreground, PorterDuff.Mode.SRC_IN)
        }
        val redPaint = Paint().apply {
            colorFilter = PorterDuffColorFilter(red, PorterDuff.Mode.SRC_IN)
        }
        canvas.drawBitmap(layers.mono, 0f, 0f, monoPaint)
        canvas.drawBitmap(layers.red, 0f, 0f, redPaint)
        return out
    }

    companion object {
        private fun loadFont(path: String, fallback: Typeface): Typeface {
            val file = File(path)
            return if (file.canRead()) {
                runCatching { Typeface.createFromFile(file) }.getOrDefault(fallback)
            } else {
                fallback
            }
        }
    }
}
