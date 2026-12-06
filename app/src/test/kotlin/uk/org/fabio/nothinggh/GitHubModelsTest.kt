package uk.org.fabio.nothinggh

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GitHubModelsTest {
    @Test fun computesStreakIncludingActiveYesterdayStreak() {
        val days = listOf(
            ContributionDay("2026-11-28", 0, 0),
            ContributionDay("2026-11-29", 4, 2),
            ContributionDay("2026-11-30", 7, 3),
            ContributionDay("2026-12-01", 0, 0),
        )
        assertEquals(2, HeatmapSnapshot.computeStreak(days))
    }

    @Test fun voyagerScoreSteersStraightOnPlanWithTailwind() {
        val receipts = listOf(
            VoyagerReceipt(142, "Bayesian SRM", "", VoyagerBucket.ON_PLAN, "W8", "Waypoint 8", 180, 40),
            VoyagerReceipt(140, "Cleanup imports", "", VoyagerBucket.MAINTENANCE, null, "Cleanup", 20, 80),
            VoyagerReceipt(138, "Export markdown", "", VoyagerBucket.ON_PLAN, "W7", "Waypoint 7", 210, 15),
        )
        val (heading, wind) = VoyagerStatus.score(receipts)
        assertTrue("Expected low heading, got $heading", heading < 15)
        assertEquals(VoyagerWind.TAILWIND, wind)
    }

    @Test fun voyagerScoreYawsSharplyOnViolationsWithHeadwind() {
        val receipts = listOf(
            VoyagerReceipt(151, "Plugin framework", "", VoyagerBucket.VIOLATION, null, "Crosses Reef R1", 1200, 12),
            VoyagerReceipt(149, "Generic EventBus", "", VoyagerBucket.DEVIATION, null, "Unmapped", 680, 0),
        )
        val (heading, wind) = VoyagerStatus.score(receipts)
        assertTrue("Expected severe drift heading >= 110, got $heading", heading >= 110)
        assertEquals(VoyagerWind.HEADWIND, wind)
    }

    @Test fun parsesVoyagerStatusJsonWithAhead() {
        val raw = """
            {
              "version": 1,
              "repo": "Fabio-RibeiroB/ablift",
              "northStar": "Fast trustworthy experimentation analysis in Python",
              "updatedAt": "2026-12-01T21:30:00Z",
              "headingDeg": 12,
              "wind": "tailwind",
              "plan": { "ahead": 3, "done": 8, "driftPrs": 0 },
              "receipts": [
                { "number": 142, "title": "Add SRM check", "url": "https://github.com/a/b/pull/142", "bucket": "on_plan", "waypoint": "W8", "reason": "Closes W8", "additions": 180, "deletions": 40 }
              ]
            }
        """.trimIndent()
        val parsed = VoyagerStatus.parse(raw)
        assertNotNull(parsed)
        assertEquals(12, parsed!!.headingDeg)
        assertEquals(VoyagerWind.TAILWIND, parsed.wind)
        assertEquals(3, parsed.planAhead)
        assertEquals(8, parsed.planDone)
        assertEquals("ON COURSE", parsed.statusLabel)
        assertEquals(1, parsed.receipts.size)
    }

    @Test fun parsesLegacyVoyagerStatusJsonFallbackToTotalMinusDone() {
        val raw = """
            {
              "version": 1,
              "repo": "Fabio-RibeiroB/ablift",
              "northStar": "Fast trustworthy experimentation analysis in Python",
              "updatedAt": "2026-12-01T21:30:00Z",
              "headingDeg": 12,
              "wind": "tailwind",
              "plan": { "done": 8, "total": 12, "driftPrs": 0 },
              "receipts": []
            }
        """.trimIndent()
        val parsed = VoyagerStatus.parse(raw)
        assertNotNull(parsed)
        assertEquals(4, parsed!!.planAhead)
        assertEquals(8, parsed.planDone)
    }
}
