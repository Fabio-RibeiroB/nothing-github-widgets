package uk.org.fabio.nothinggh

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

data class ContributionDay(
    val date: String,
    val count: Int,
    val level: Int, // 0..4
)

data class HeatmapSnapshot(
    val login: String,
    val totalContributions: Int,
    val todayCount: Int,
    val streakDays: Int,
    val days: List<ContributionDay>, // oldest -> newest
    val fetchedAt: Long,
) {
    fun toJson(): String = JSONObject().apply {
        put("login", login)
        put("totalContributions", totalContributions)
        put("todayCount", todayCount)
        put("streakDays", streakDays)
        put("fetchedAt", fetchedAt)
        put("days", JSONArray().apply {
            days.forEach { d ->
                put(JSONObject().apply {
                    put("date", d.date)
                    put("count", d.count)
                    put("level", d.level)
                })
            }
        })
    }.toString()

    companion object {
        fun parse(raw: String): HeatmapSnapshot? = runCatching {
            val obj = JSONObject(raw)
            val arr = obj.getJSONArray("days")
            val days = buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val d = arr.getJSONObject(i)
                    add(ContributionDay(d.getString("date"), d.getInt("count"), d.getInt("level")))
                }
            }
            HeatmapSnapshot(
                login = obj.optString("login", ""),
                totalContributions = obj.optInt("totalContributions", 0),
                todayCount = obj.optInt("todayCount", 0),
                streakDays = obj.optInt("streakDays", 0),
                days = days,
                fetchedAt = obj.optLong("fetchedAt", 0L),
            )
        }.getOrNull()

        fun computeStreak(days: List<ContributionDay>): Int {
            if (days.isEmpty()) return 0
            var streak = 0
            var idx = days.lastIndex
            // If today has 0 commits so far, still count the active streak ending yesterday.
            if (days[idx].count == 0 && idx > 0) idx--
            while (idx >= 0 && days[idx].count > 0) {
                streak++
                idx--
            }
            return streak
        }

        fun levelFromGraphQl(name: String): Int = when (name) {
            "FIRST_QUARTILE" -> 1
            "SECOND_QUARTILE" -> 2
            "THIRD_QUARTILE" -> 3
            "FOURTH_QUARTILE" -> 4
            else -> 0
        }
    }
}

enum class FeedKind(val code: String) {
    PR("PR"),
    ISSUE("IS"),
    DISCUSSION("DS"),
}

data class FeedItem(
    val kind: FeedKind,
    val number: Int,
    val repo: String,
    val title: String,
    val badge: String,
    val hot: Boolean,
    val updatedAtMs: Long,
    val url: String,
)

data class FeedSnapshot(
    val items: List<FeedItem>,
    val reviewCount: Int,
    val fetchedAt: Long,
) {
    fun toJson(): String = JSONObject().apply {
        put("reviewCount", reviewCount)
        put("fetchedAt", fetchedAt)
        put("items", JSONArray().apply {
            items.forEach { it ->
                put(JSONObject().apply {
                    put("kind", it.kind.name)
                    put("number", it.number)
                    put("repo", it.repo)
                    put("title", it.title)
                    put("badge", it.badge)
                    put("hot", it.hot)
                    put("updatedAtMs", it.updatedAtMs)
                    put("url", it.url)
                })
            }
        })
    }.toString()

    companion object {
        fun parse(raw: String): FeedSnapshot? = runCatching {
            val obj = JSONObject(raw)
            val arr = obj.getJSONArray("items")
            val items = buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        FeedItem(
                            kind = FeedKind.valueOf(o.getString("kind")),
                            number = o.getInt("number"),
                            repo = o.getString("repo"),
                            title = o.getString("title"),
                            badge = o.optString("badge", "OPEN"),
                            hot = o.optBoolean("hot", false),
                            updatedAtMs = o.optLong("updatedAtMs", 0L),
                            url = o.optString("url", "https://github.com"),
                        ),
                    )
                }
            }
            FeedSnapshot(
                items = items,
                reviewCount = obj.optInt("reviewCount", items.count { it.hot }),
                fetchedAt = obj.optLong("fetchedAt", 0L),
            )
        }.getOrNull()
    }
}

enum class VoyagerWind { TAILWIND, CALM, HEADWIND }

enum class VoyagerBucket(val targetAngle: Int, val label: String, val isDrift: Boolean) {
    ON_PLAN(0, "ON PLAN", false),
    MAINTENANCE(12, "CLEANUP", false),
    DEVIATION(75, "DEVIATION", true),
    VIOLATION(165, "NON-GOAL", true),
    ;

    companion object {
        fun fromJson(raw: String): VoyagerBucket = when (raw.lowercase()) {
            "on_plan" -> ON_PLAN
            "maintenance" -> MAINTENANCE
            "deviation" -> DEVIATION
            "violation" -> VIOLATION
            else -> MAINTENANCE
        }
    }
}

data class VoyagerReceipt(
    val number: Int,
    val title: String,
    val url: String,
    val bucket: VoyagerBucket,
    val waypoint: String?,
    val reason: String,
    val additions: Int,
    val deletions: Int,
)

data class VoyagerStatus(
    val repo: String,
    val northStar: String,
    val updatedAtMs: Long,
    val headingDeg: Int,
    val wind: VoyagerWind,
    val planAhead: Int,
    val planDone: Int,
    val driftPrs: Int,
    val receipts: List<VoyagerReceipt>,
) {
    val statusLabel: String
        get() = when {
            headingDeg < 25 -> "ON COURSE"
            headingDeg < 65 -> "MINOR DRIFT"
            headingDeg < 140 -> "SLOP DRIFT!"
            else -> "OFF COURSE!"
        }

    val isAlert: Boolean get() = headingDeg >= 65

    companion object {
        fun parse(raw: String): VoyagerStatus? = runCatching {
            val obj = JSONObject(raw)
            val plan = obj.optJSONObject("plan") ?: JSONObject()
            val arr = obj.optJSONArray("receipts") ?: JSONArray()
            val receipts = buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val r = arr.getJSONObject(i)
                    add(
                        VoyagerReceipt(
                            number = r.optInt("number", 0),
                            title = r.optString("title", ""),
                            url = r.optString("url", ""),
                            bucket = VoyagerBucket.fromJson(r.optString("bucket", "maintenance")),
                            waypoint = r.optString("waypoint").takeIf { it.isNotBlank() && it != "null" },
                            reason = r.optString("reason", ""),
                            additions = r.optInt("additions", 0),
                            deletions = r.optInt("deletions", 0),
                        ),
                    )
                }
            }
            val computed = score(receipts)
            val heading = if (obj.has("headingDeg")) obj.getInt("headingDeg").coerceIn(0, 180) else computed.first
            val wind = when (obj.optString("wind").lowercase()) {
                "tailwind" -> VoyagerWind.TAILWIND
                "headwind" -> VoyagerWind.HEADWIND
                "calm" -> VoyagerWind.CALM
                else -> computed.second
            }
            val updatedAt = obj.optString("updatedAt").takeIf { it.isNotBlank() }?.let {
                runCatching { Instant.parse(it).toEpochMilli() }.getOrDefault(0L)
            } ?: 0L
            val planDone = plan.optInt("done", 0).coerceAtLeast(0)
            val planAhead = if (plan.has("ahead")) {
                plan.optInt("ahead", 0).coerceAtLeast(0)
            } else {
                (plan.optInt("total", planDone) - planDone).coerceAtLeast(0)
            }

            VoyagerStatus(
                repo = obj.optString("repo", "REPO"),
                northStar = obj.optString("northStar", "North Star"),
                updatedAtMs = updatedAt,
                headingDeg = heading,
                wind = wind,
                planAhead = planAhead,
                planDone = planDone,
                driftPrs = plan.optInt("driftPrs", receipts.count { it.bucket.isDrift }),
                receipts = receipts,
            )
        }.getOrNull()

        /** Deterministic heading & wind calculation matching skills/voyager/SKILL.md. */
        fun score(receipts: List<VoyagerReceipt>): Pair<Int, VoyagerWind> {
            if (receipts.isEmpty()) return 0 to VoyagerWind.CALM
            var num = 0.0
            var den = 0.0
            var onPlanW = 0.0
            var badW = 0.0
            var violations = 0

            receipts.forEachIndexed { idx, r ->
                val lines = (r.additions + r.deletions).coerceAtLeast(1)
                val w = 0.85.pow(idx) * (ln(2.0 + lines) / ln(2.0))
                num += r.bucket.targetAngle * w
                den += w
                when (r.bucket) {
                    VoyagerBucket.ON_PLAN -> onPlanW += w
                    VoyagerBucket.DEVIATION -> badW += w
                    VoyagerBucket.VIOLATION -> {
                        badW += w
                        violations++
                    }
                    VoyagerBucket.MAINTENANCE -> Unit
                }
            }
            val heading = if (den > 0.0) (num / den).roundToInt().coerceIn(0, 180) else 0
            val wind = when {
                violations > 0 || (den > 0.0 && badW / den >= 0.40) -> VoyagerWind.HEADWIND
                den > 0.0 && onPlanW / den >= 0.45 -> VoyagerWind.TAILWIND
                else -> VoyagerWind.CALM
            }
            return heading to wind
        }
    }
}
