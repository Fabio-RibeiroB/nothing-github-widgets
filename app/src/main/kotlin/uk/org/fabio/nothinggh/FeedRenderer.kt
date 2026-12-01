package uk.org.fabio.nothinggh

import android.content.Context
import android.graphics.Canvas
import android.graphics.RectF
import java.util.Locale
import kotlin.math.max

/**
 * Renders the GitHub Issues / PRs / Discussions feed as a scrollable Nothing OS list (or single
 * static view when everything fits), using the same clean whole-row viewport cuts as t3-usage-widget.
 */
class FeedRenderer(context: Context) {
    private val style = NothingStyle(context)

    sealed interface Row {
        data class Header(val title: String, val rightText: String, val hot: Boolean) : Row
        data class Entry(val item: FeedItem, val firstAfterHeader: Boolean) : Row
    }

    data class Plan(
        val rows: List<Row>,
        val fitsAll: Boolean,
        val visibleCount: Int,
        val footerHeightDp: Float,
    )

    fun plan(widthDp: Float, heightDp: Float, snapshot: FeedSnapshot, filterLabel: String): Plan {
        val rightText = if (snapshot.reviewCount > 0) "${snapshot.reviewCount} REVIEW" else filterLabel
        val rows = buildList {
            add(Row.Header("GITHUB FEED", rightText, snapshot.reviewCount > 0))
            snapshot.items.forEachIndexed { idx, item -> add(Row.Entry(item, idx == 0)) }
        }
        val footerDp = 24f
        val availDp = max(40f, heightDp - TOP_PAD_DP - footerDp)
        var used = 0f
        var visible = 0
        for (row in rows) {
            val rh = rowHeightDp(row)
            if (used + rh <= availDp + 0.5f) {
                used += rh
                visible++
            } else {
                break
            }
        }
        val fitsAll = visible >= rows.size
        return Plan(rows, fitsAll, max(1, visible), footerDp)
    }

    fun rowHeightDp(row: Row): Float = when (row) {
        is Row.Header -> 26f
        is Row.Entry -> 42f
    }

    fun renderRow(widthDp: Float, row: Row, nowMs: Long): NothingStyle.Layers {
        val hDp = rowHeightDp(row)
        val (layers, canvases) = style.newLayers(widthDp, hDp)
        val (mono, red) = canvases
        val x0 = style.px(PAD_DP)
        val x1 = style.px(widthDp) - style.px(PAD_DP)
        when (row) {
            is Row.Header -> style.drawHeader(mono, red, x0, x1, 0f, row.title, row.rightText, row.hot)
            is Row.Entry -> drawEntry(mono, red, x0, x1, 0f, row.item, row.firstAfterHeader, nowMs)
        }
        return layers
    }

    fun renderFooter(widthDp: Float, footerDp: Float, snapshot: FeedSnapshot, status: NothingStyle.FetchStatus): NothingStyle.Layers {
        val (layers, canvases) = style.newLayers(widthDp, footerDp)
        val (mono, red) = canvases
        drawFooter(mono, red, style.px(PAD_DP), style.px(widthDp) - style.px(PAD_DP), style.px(footerDp), snapshot, status)
        return layers
    }

    fun renderStatic(
        widthDp: Float,
        heightDp: Float,
        snapshot: FeedSnapshot?,
        filterLabel: String,
        status: NothingStyle.FetchStatus,
        nowMs: Long,
    ): NothingStyle.Layers {
        val (layers, canvases) = style.newLayers(widthDp, heightDp)
        val (mono, red) = canvases
        val x0 = style.px(PAD_DP)
        val x1 = style.px(widthDp) - style.px(PAD_DP)
        val hPx = style.px(heightDp)

        if (snapshot == null || snapshot.items.isEmpty()) {
            val y = style.drawHeader(mono, red, x0, x1, style.px(TOP_PAD_DP), "GITHUB FEED", if (status.failing) "ERR" else filterLabel, status.failing)
            val body = style.textPaint(style.mono, style.px(10f), 0.6f)
            val msg = when {
                status.failing -> status.error ?: "FETCH FAILED"
                snapshot == null -> "TAP TO ADD GITHUB TOKEN"
                else -> "INBOX ZERO · NO OPEN ITEMS"
            }
            mono.drawText(style.clip(msg.uppercase(Locale.US), x1 - x0, body), x0, y + style.px(16f), body)
            return layers
        }

        val plan = plan(widthDp, heightDp, snapshot, filterLabel)
        var y = style.px(TOP_PAD_DP)
        for (row in plan.rows.take(plan.visibleCount)) {
            when (row) {
                is Row.Header -> style.drawHeader(mono, red, x0, x1, y, row.title, row.rightText, row.hot)
                is Row.Entry -> drawEntry(mono, red, x0, x1, y, row.item, row.firstAfterHeader, nowMs)
            }
            y += style.px(rowHeightDp(row))
        }
        drawFooter(mono, red, x0, x1, hPx, snapshot, status)
        return layers
    }

    private fun drawEntry(
        mono: Canvas,
        red: Canvas,
        x0: Float,
        x1: Float,
        topY: Float,
        item: FeedItem,
        first: Boolean,
        nowMs: Long,
    ) {
        if (!first) {
            style.drawDotRow(mono, x0, x1, topY + style.px(1f), style.px(1.5f), style.px(5f), style.fillPaint(0.18f))
        }
        val contentY = topY + style.px(7f)

        // Glyph pill ("PR", "IS", "DS")
        val boxSize = style.px(19f)
        val boxRect = RectF(x0, contentY + style.px(3f), x0 + boxSize, contentY + style.px(3f) + boxSize)
        val glyphCanvas = if (item.hot) red else mono
        glyphCanvas.drawRoundRect(boxRect, style.px(5f), style.px(5f), style.strokePaint(if (item.hot) 1f else 0.30f, style.px(1.1f)))
        val glyphPaint = style.textPaint(style.monoMedium, style.px(8.5f), if (item.hot) 1f else 0.9f)
        val gw = glyphPaint.measureText(item.kind.code)
        val gBase = boxRect.centerY() - (glyphPaint.ascent() + glyphPaint.descent()) / 2f
        glyphCanvas.drawText(item.kind.code, boxRect.centerX() - gw / 2f, gBase, glyphPaint)

        // Age on right
        val agePaint = style.textPaint(style.mono, style.px(8.5f), 0.52f)
        val ageStr = relativeAge(item.updatedAtMs, nowMs)
        val ageW = agePaint.measureText(ageStr)
        val titlePaint = style.textPaint(style.monoMedium, style.px(10.5f), 0.96f)
        val titleBase = contentY - titlePaint.ascent()
        mono.drawText(ageStr, x1 - ageW, titleBase, agePaint)

        // Title
        val textX = x0 + boxSize + style.px(8f)
        val titleRoom = x1 - ageW - style.px(6f) - textX
        mono.drawText(style.clip(item.title, titleRoom, titlePaint), textX, titleBase, titlePaint)

        // Subline: repo #num · BADGE
        val subPaint = style.textPaint(style.mono, style.px(8.5f), 0.56f)
        val badgePaint = style.textPaint(if (item.hot) style.monoMedium else style.mono, style.px(8.5f), if (item.hot) 1f else 0.56f)
        val subBase = titleBase + style.px(13f)
        val availSub = x1 - textX
        val sep = " · "
        val sepW = subPaint.measureText(sep)
        val badgeW = badgePaint.measureText(item.badge)
        val repoRoom = availSub - sepW - badgeW
        if (repoRoom > style.px(42f)) {
            val repoText = style.clip("${item.repo} #${item.number}", repoRoom, subPaint)
            val repoW = subPaint.measureText(repoText)
            mono.drawText(repoText + sep, textX, subBase, subPaint)
            (if (item.hot) red else mono).drawText(item.badge, textX + repoW + sepW, subBase, badgePaint)
        } else {
            mono.drawText(style.clip("${item.repo} #${item.number}", availSub, subPaint), textX, subBase, subPaint)
        }
    }

    private fun drawFooter(
        mono: Canvas,
        red: Canvas,
        x0: Float,
        x1: Float,
        bottomY: Float,
        snapshot: FeedSnapshot,
        status: NothingStyle.FetchStatus,
    ) {
        val footPaint = style.textPaint(style.mono, style.px(8.5f), 0.56f)
        val y = bottomY - style.px(10f) - footPaint.descent()
        mono.drawText("AS OF ${style.clock(snapshot.fetchedAt)}", x0, y, footPaint)

        var rightX = x1
        if (status.failing) {
            val bang = style.textPaint(style.ndot, style.px(12f), 1f)
            val bw = bang.measureText("!")
            red.drawText("!", rightX - bw, y, bang)
            rightX -= bw + style.px(5f)
        }
        val countStr = "${snapshot.items.size} OPEN"
        val cw = footPaint.measureText(countStr)
        mono.drawText(countStr, rightX - cw, y, footPaint)
    }

    fun relativeAge(updatedAtMs: Long, nowMs: Long): String {
        val diffMin = max(0L, (nowMs - updatedAtMs) / 60_000L)
        return when {
            diffMin < 60L -> "${diffMin}M"
            diffMin < 24 * 60L -> "${diffMin / 60L}H"
            else -> "${diffMin / (24 * 60L)}D"
        }
    }

    fun composite(layers: NothingStyle.Layers, foreground: Int = 0xFFFFFFFF.toInt(), background: Int = 0xFF1B1B1D.toInt()) =
        style.composite(layers, foreground = foreground, background = background)

    companion object {
        private const val PAD_DP = 14f
        private const val TOP_PAD_DP = 14f
    }
}
