package uk.org.fabio.nothinggh

import android.content.Context
import android.util.Base64
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant

/** Fetches GitHub GraphQL (contributions + PRs/Issues/Discussions) and Voyager status.json. */
object GitHubClient {
    private const val GRAPHQL_URL = "https://api.github.com/graphql"
    private const val TIMEOUT_MS = 12_000

    private val COMBINED_QUERY = """
        query {
          viewer {
            login
            contributionsCollection {
              contributionCalendar {
                totalContributions
                weeks {
                  contributionDays {
                    date
                    contributionCount
                    contributionLevel
                  }
                }
              }
            }
          }
          reviews: search(query: "is:pr is:open review-requested:@me archived:false", type: ISSUE, first: 8) {
            nodes {
              ... on PullRequest {
                number title url updatedAt
                repository { nameWithOwner }
              }
            }
          }
          myPrs: search(query: "is:pr is:open author:@me archived:false", type: ISSUE, first: 8) {
            nodes {
              ... on PullRequest {
                number title url updatedAt isDraft
                repository { nameWithOwner }
              }
            }
          }
          issues: search(query: "is:issue is:open involves:@me archived:false", type: ISSUE, first: 8) {
            nodes {
              ... on Issue {
                number title url updatedAt
                repository { nameWithOwner }
              }
            }
          }
          discussions: search(query: "involves:@me", type: DISCUSSION, first: 6) {
            nodes {
              ... on Discussion {
                number title url updatedAt
                repository { nameWithOwner }
              }
            }
          }
        }
    """.trimIndent()

    fun refreshAll(context: Context) {
        val store = AppStore(context)
        val now = System.currentTimeMillis()
        val token = store.githubToken
        var anyError: String? = null

        if (token.isNotBlank()) {
            try {
                val (heatmap, feed) = fetchGitHub(token, now)
                store.saveHeatmap(heatmap)
                store.saveFeed(feed)
            } catch (e: Exception) {
                anyError = "GitHub: ${e.message ?: e.javaClass.simpleName}"
            }
        }

        val voyagerSource = store.voyagerSource
        if (voyagerSource.isNotBlank()) {
            try {
                val raw = fetchVoyager(voyagerSource, token)
                if (VoyagerStatus.parse(raw) != null) {
                    store.saveVoyagerRaw(raw, now)
                } else {
                    anyError = "Voyager: invalid status.json"
                }
            } catch (e: Exception) {
                anyError = "Voyager: ${e.message ?: e.javaClass.simpleName}"
            }
        }

        if (anyError != null) {
            store.saveFailure(anyError, now)
        }
        HeatmapWidget.updateAll(context)
        FeedWidget.updateAll(context)
        VoyagerWidget.updateAll(context)
    }

    internal fun fetchGitHub(token: String, nowMs: Long): Pair<HeatmapSnapshot, FeedSnapshot> {
        val payload = JSONObject().put("query", COMBINED_QUERY).toString()
        val body = httpRequest(GRAPHQL_URL, method = "POST", token = token, body = payload)
        val root = JSONObject(body)
        if (root.has("errors") && root.optJSONObject("data") == null) {
            throw IOException(root.getJSONArray("errors").getJSONObject(0).optString("message", "GraphQL error"))
        }
        val data = root.getJSONObject("data")
        val viewer = data.getJSONObject("viewer")
        val login = viewer.getString("login")
        val cal = viewer.getJSONObject("contributionsCollection").getJSONObject("contributionCalendar")
        val total = cal.getInt("totalContributions")
        val weeks = cal.getJSONArray("weeks")
        val days = mutableListOf<ContributionDay>()
        for (w in 0 until weeks.length()) {
            val wDays = weeks.getJSONObject(w).getJSONArray("contributionDays")
            for (d in 0 until wDays.length()) {
                val o = wDays.getJSONObject(d)
                days += ContributionDay(
                    date = o.getString("date"),
                    count = o.getInt("contributionCount"),
                    level = HeatmapSnapshot.levelFromGraphQl(o.getString("contributionLevel")),
                )
            }
        }
        val heatmap = HeatmapSnapshot(
            login = login,
            totalContributions = total,
            todayCount = days.lastOrNull()?.count ?: 0,
            streakDays = HeatmapSnapshot.computeStreak(days),
            days = days,
            fetchedAt = nowMs,
        )

        val seenUrls = mutableSetOf<String>()
        val items = mutableListOf<FeedItem>()
        var reviewCount = 0

        fun collect(key: String, kind: FeedKind, badge: String, hot: Boolean) {
            val nodes = data.optJSONObject(key)?.optJSONArray("nodes") ?: return
            for (i in 0 until nodes.length()) {
                val n = nodes.optJSONObject(i) ?: continue
                val url = n.optString("url").takeIf { it.isNotBlank() } ?: continue
                if (!seenUrls.add(url)) continue
                val repoFull = n.optJSONObject("repository")?.optString("nameWithOwner").orEmpty()
                val shortRepo = repoFull.substringAfter('/', repoFull)
                val updated = runCatching { Instant.parse(n.getString("updatedAt")).toEpochMilli() }.getOrDefault(nowMs)
                val effectiveBadge = if (key == "myPrs" && n.optBoolean("isDraft", false)) "DRAFT" else badge
                if (hot) reviewCount++
                items += FeedItem(
                    kind = kind,
                    number = n.optInt("number", 0),
                    repo = shortRepo,
                    title = n.optString("title", ""),
                    badge = effectiveBadge,
                    hot = hot,
                    updatedAtMs = updated,
                    url = url,
                )
            }
        }

        collect("reviews", FeedKind.PR, "REVIEW", hot = true)
        collect("myPrs", FeedKind.PR, "OPEN PR", hot = false)
        collect("issues", FeedKind.ISSUE, "ISSUE", hot = false)
        collect("discussions", FeedKind.DISCUSSION, "DISC", hot = false)

        val sorted = items.sortedWith(compareByDescending<FeedItem> { it.hot }.thenByDescending { it.updatedAtMs })
        return heatmap to FeedSnapshot(sorted, reviewCount, nowMs)
    }

    internal fun fetchVoyager(source: String, token: String): String {
        if (source.startsWith("http://") || source.startsWith("https://")) {
            return httpRequest(source, method = "GET", token = token.takeIf { source.contains("github") && it.isNotBlank() })
        }
        // Treat "owner/repo" as a GitHub repository: try voyager-status branch first, then default branch.
        val slug = source.trim().removePrefix("https://github.com/").trim('/')
        val candidates = listOf(
            "https://api.github.com/repos/$slug/contents/.voyager/status.json?ref=voyager-status",
            "https://api.github.com/repos/$slug/contents/.voyager/status.json",
        )
        var lastError: Exception? = null
        for (url in candidates) {
            try {
                val response = httpRequest(url, method = "GET", token = token.takeIf { it.isNotBlank() })
                val obj = JSONObject(response)
                val encoded = obj.getString("content").replace("\n", "")
                return String(Base64.decode(encoded, Base64.DEFAULT), Charsets.UTF_8)
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw lastError ?: IOException("Unable to load .voyager/status.json from $slug")
    }

    private fun httpRequest(url: String, method: String, token: String?, body: String? = null): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "NothingGitHubWidgets/0.1")
            if (!token.isNullOrBlank()) setRequestProperty("Authorization", "Bearer $token")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
        }
        try {
            if (body != null) {
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw IOException("HTTP $code")
            return text
        } finally {
            conn.disconnect()
        }
    }
}
