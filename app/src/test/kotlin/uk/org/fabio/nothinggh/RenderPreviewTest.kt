package uk.org.fabio.nothinggh

import android.graphics.Bitmap
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class RenderPreviewTest {
    private val now = Instant.parse("2026-12-01T21:30:00Z").toEpochMilli()
    private val ok = NothingStyle.FetchStatus(fetchedAt = now, error = null, errorAt = 0L)
    private val out = File("build/previews").apply { mkdirs() }

    private fun savePng(name: String, bmp: Bitmap) {
        File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun rendersAllThreeWidgetsDarkAndLight() {
        val ctx = RuntimeEnvironment.getApplication()

        // 1. Heatmap
        val days = (0 until 260).map { i ->
            val lvl = if (i == 259) 4 else (i * 7 + i / 3) % 5
            ContributionDay("2026-11-${(i % 28) + 1}", lvl * 2, lvl)
        }
        val heatmap = HeatmapSnapshot("Fabio-RibeiroB", 482, 9, 14, days, now)
        val hmRenderer = HeatmapRenderer(ctx, redPeaks = true)
        val hmWide = hmRenderer.render(330f, 160f, heatmap, ok)
        savePng("heatmap-4x2-dark", hmRenderer.composite(hmWide))
        savePng("heatmap-4x2-light", hmRenderer.composite(hmWide, foreground = 0xFF000000.toInt(), background = 0xFFF2F2F2.toInt()))
        savePng("heatmap-2x2-dark", hmRenderer.composite(hmRenderer.render(159f, 160f, heatmap, ok)))

        // 2. Feed
        val feed = FeedSnapshot(
            items = listOf(
                FeedItem(FeedKind.PR, 142, "ablift", "feat: Bayesian SRM guardrail", "REVIEW", true, now - 14 * 60_000L, "https://github.com/a/b/pull/142"),
                FeedItem(FeedKind.PR, 9, "t3-usage-widget", "fix: Nothing Lucent alpha floor", "REVIEW", true, now - 60 * 60_000L, "https://github.com/a/b/pull/9"),
                FeedItem(FeedKind.ISSUE, 11, "t3-usage-widget", "Add Gemini quota parser fallback", "ISSUE", false, now - 3 * 3600_000L, "https://github.com/a/b/issues/11"),
                FeedItem(FeedKind.DISCUSSION, 4, "nothing-github-widgets", "RFC: North Star checklist schema", "DISC", false, now - 5 * 3600_000L, "https://github.com/a/b/discussions/4"),
            ),
            reviewCount = 2,
            fetchedAt = now,
        )
        val feedRenderer = FeedRenderer(ctx)
        val feedLayers = feedRenderer.renderStatic(177f, 260f, feed, "ALL", ok, now)
        savePng("feed-2x3-dark", feedRenderer.composite(feedLayers))
        savePng("feed-2x3-light", feedRenderer.composite(feedLayers, foreground = 0xFF000000.toInt(), background = 0xFFF2F2F2.toInt()))

        // 3. Voyager (on-course 2x3, slop-drift 2x3, and compact 2x2)
        val voyagerRenderer = VoyagerRenderer(ctx)
        val onCourse = VoyagerStatus("Fabio-RibeiroB/ablift", "Fast trustworthy experimentation", now, 8, VoyagerWind.TAILWIND, 8, 12, 0, emptyList())
        val slopDrift = VoyagerStatus("Fabio-RibeiroB/ablift", "Fast trustworthy experimentation", now, 118, VoyagerWind.HEADWIND, 8, 12, 4, List(2) { VoyagerReceipt(it, "extra dashboard", "", VoyagerBucket.VIOLATION, null, "Crosses R3", 900, 10) })

        val vOn = voyagerRenderer.render(177f, 260f, onCourse, ok)
        savePng("voyager-oncourse-2x3-dark", voyagerRenderer.composite(vOn))
        savePng("voyager-oncourse-2x3-light", voyagerRenderer.composite(vOn, foreground = 0xFF000000.toInt(), background = 0xFFF2F2F2.toInt()))
        savePng("voyager-slopdrift-2x3-dark", voyagerRenderer.composite(voyagerRenderer.render(177f, 260f, slopDrift, ok)))
        savePng("voyager-compact-2x2-dark", voyagerRenderer.composite(voyagerRenderer.render(159f, 160f, onCourse, ok)))

        val ablift = VoyagerStatus("Fabio-RibeiroB/ablift", "Trustworthy A/B testing CLI", now, 3, VoyagerWind.TAILWIND, 3, 6, 0, emptyList())
        savePng("voyager-ablift-2x3-dark", voyagerRenderer.composite(voyagerRenderer.render(177f, 260f, ablift, ok)))
        savePng("voyager-ablift-4x4-dark", voyagerRenderer.composite(voyagerRenderer.render(330f, 340f, ablift, ok)))

        for (frame in 0..Bob.FRAMES) {
            val layers = voyagerRenderer.render(177f, 260f, ablift, ok, Bob.offset(frame), Bob.flow(frame))
            savePng("voyager-ablift-bob-%02d".format(frame), voyagerRenderer.composite(layers))
        }

        assertTrue(File(out, "voyager-oncourse-2x3-dark.png").exists())
        assertTrue(File(out, "heatmap-4x2-dark.png").exists())
        assertTrue(File(out, "feed-2x3-dark.png").exists())
    }
}
