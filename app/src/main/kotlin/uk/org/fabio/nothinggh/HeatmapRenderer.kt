package uk.org.fabio.nothinggh

import android.content.Context
import android.graphics.Canvas
import java.util.Locale
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Renders the GitHub contribution heatmap as two ALPHA_8 layers (mono + red).
 * Automatically adapts visible weeks to whatever size the launcher assigns (2x2 → 4x2+).
 */
class HeatmapRenderer(context: Context, private val redPeaks: Boolean = true) {
    private val style = NothingStyle(context)

    fun render(widthDp: Float, heightDp: Float, snapshot: HeatmapSnapshot?, status: NothingStyle.FetchStatus): NothingStyle.Layers {
        val (layers, canvases) = style.newLayers(widthDp, heightDp)
        val (mono, red) = canvases
        val pad = style.px(PAD_DP)
        val x0 = pad
        val x1 = style.px(widthDp) - pad
        val hPx = style.px(heightDp)

        if (snapshot == null || snapshot.days.isEmpty()) {
            drawEmpty(mono, red, x0, x1, pad, status)
            return layers
        }

        val compact = widthDp < 210f
        var y = style.drawHeader(
            mono, red, x0, x1, pad,
            title = if (compact) "GITHUB" else "HEATMAP",
            rightText = "${snapshot.streakDays}D STREAK",
            rightHot = false,
            scale = if (compact) 0.92f else 1f,
        )

        // Hero stats row: total contributions + today delta
        val numSize = style.px(if (compact) 18f else 22f)
        val subSize = style.px(8.5f)
        val numPaint = style.textPaint(style.ndot, numSize, 1f)
        val subPaint = style.textPaint(style.mono, subSize, 0.56f)
        val numBaseline = y - numPaint.ascent()

        val totalStr = snapshot.totalContributions.toString()
        mono.drawText(totalStr, x0, numBaseline, numPaint)

        val todayStr = "+${snapshot.todayCount}"
        val leftColW = if (compact) numPaint.measureText(totalStr) else max(numPaint.measureText(totalStr), subPaint.measureText("CONTRIBUTIONS"))
        val todayX = x0 + leftColW + style.px(14f)
        (if (snapshot.todayCount > 0) red else mono).drawText(todayStr, todayX, numBaseline, numPaint)

        if (!compact) {
            val labelY = numBaseline + style.px(10f)
            mono.drawText("CONTRIBUTIONS", x0, labelY, subPaint)
            mono.drawText("TODAY", todayX, labelY, subPaint)
            y = labelY + style.px(8f)
        } else {
            y = numBaseline + style.px(8f)
        }

        // Footer reserved at bottom
        val footerH = style.px(16f)
        val gridBottom = hPx - pad - footerH
        val availH = max(style.px(32f), gridBottom - y)
        val availW = max(style.px(40f), x1 - x0)

        val rows = 7
        val maxPitchY = availH / rows
        val targetPitch = min(maxPitchY, style.px(if (compact) 11.5f else 12.5f))
        val cols = max(7, min(52, floor(availW / max(style.px(5f), targetPitch)).toInt()))
        val pitchX = availW / cols
        val pitchY = min(availH / rows, pitchX * 1.05f)
        val dotRadius = min(pitchX, pitchY) * 0.34f
        val gridTop = y + (availH - pitchY * rows) * 0.5f

        val totalCells = cols * rows
        val slice = snapshot.days.takeLast(totalCells)
        val startOffset = totalCells - slice.size

        val dimPaint = style.fillPaint(0.14f)
        val lvlPaints = arrayOf(
            dimPaint,
            style.fillPaint(0.32f),
            style.fillPaint(0.56f),
            style.fillPaint(0.84f),
            style.fillPaint(1.0f),
        )
        val redFill = style.fillPaint(1f)
        val redHalo = style.fillPaint(0.28f)

        for (i in 0 until totalCells) {
            val col = i / rows
            val row = i % rows
            val cx = x0 + col * pitchX + pitchX * 0.5f
            val cy = gridTop + row * pitchY + pitchY * 0.5f
            val dayIdx = i - startOffset
            if (dayIdx < 0 || dayIdx >= slice.size) {
                mono.drawCircle(cx, cy, dotRadius, dimPaint)
                continue
            }
            val day = slice[dayIdx]
            val isToday = dayIdx == slice.lastIndex
            when {
                isToday && day.count > 0 -> {
                    red.drawCircle(cx, cy, dotRadius * 1.38f, redHalo)
                    red.drawCircle(cx, cy, dotRadius, redFill)
                }
                day.level >= 4 && redPeaks -> red.drawCircle(cx, cy, dotRadius, redFill)
                else -> mono.drawCircle(cx, cy, dotRadius, lvlPaints[day.level.coerceIn(0, 4)])
            }
        }

        // Footer
        val footPaint = style.textPaint(style.mono, style.px(8.5f), 0.56f)
        val footY = hPx - pad - footPaint.descent()
        val leftFoot = if (compact) "AS OF ${style.clock(snapshot.fetchedAt)}"
        else "${snapshot.login.uppercase(Locale.US)} · ${cols}W"
        mono.drawText(style.clip(leftFoot, (x1 - x0) * 0.65f, footPaint), x0, footY, footPaint)

        var rightX = x1
        if (status.failing) {
            val bang = style.textPaint(style.ndot, style.px(12f), 1f)
            val bw = bang.measureText("!")
            red.drawText("!", rightX - bw, footY, bang)
            rightX -= bw + style.px(5f)
        }
        if (!compact) {
            val rightFoot = "AS OF ${style.clock(snapshot.fetchedAt)}"
            val rw = footPaint.measureText(rightFoot)
            mono.drawText(rightFoot, rightX - rw, footY, footPaint)
        }

        return layers
    }

    private fun drawEmpty(
        mono: Canvas,
        red: Canvas,
        x0: Float,
        x1: Float,
        pad: Float,
        status: NothingStyle.FetchStatus,
    ) {
        val y = style.drawHeader(mono, red, x0, x1, pad, "HEATMAP", if (status.failing) "ERR" else "SETUP", status.failing)
        val body = style.textPaint(style.mono, style.px(10f), 0.6f)
        val msg = if (status.failing) status.error ?: "FETCH FAILED" else "TAP TO ADD GITHUB TOKEN"
        mono.drawText(style.clip(msg.uppercase(Locale.US), x1 - x0, body), x0, y + style.px(18f), body)
    }

    fun composite(layers: NothingStyle.Layers, foreground: Int = 0xFFFFFFFF.toInt(), background: Int = 0xFF1B1B1D.toInt()) =
        style.composite(layers, foreground = foreground, background = background)

    companion object {
        private const val PAD_DP = 14f
    }
}
