package uk.org.fabio.nothinggh

import android.content.Context
import android.content.SharedPreferences

/** Local cache & user preferences (GitHub PAT, Voyager source, and display toggles). */
class AppStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var githubToken: String
        get() = prefs.getString(KEY_TOKEN, "")?.trim().orEmpty()
        set(value) = prefs.edit().putString(KEY_TOKEN, value.trim()).apply()

    /** Either "owner/repo" (uses GitHub PAT) or a direct https:// URL to status.json. */
    var voyagerSource: String
        get() = prefs.getString(KEY_VOYAGER_SOURCE, "")?.trim().orEmpty()
        set(value) = prefs.edit().putString(KEY_VOYAGER_SOURCE, value.trim()).apply()

    /** Optional feed filter: ALL, PR, ISSUE, DISCUSSION. */
    var feedFilter: String
        get() = prefs.getString(KEY_FEED_FILTER, "ALL").orEmpty()
        set(value) = prefs.edit().putString(KEY_FEED_FILTER, value).apply()

    var heatmapRedPeaks: Boolean
        get() = prefs.getBoolean(KEY_HM_RED_PEAKS, true)
        set(value) = prefs.edit().putBoolean(KEY_HM_RED_PEAKS, value).apply()

    var voyagerBobbing: Boolean
        get() = prefs.getBoolean(KEY_VOYAGER_BOBBING, true)
        set(value) = prefs.edit().putBoolean(KEY_VOYAGER_BOBBING, value).apply()

    val fetchedAt: Long get() = prefs.getLong(KEY_FETCHED_AT, 0L)
    val lastError: String? get() = prefs.getString(KEY_LAST_ERROR, null)
    val lastErrorAt: Long get() = prefs.getLong(KEY_LAST_ERROR_AT, 0L)

    fun status(): NothingStyle.FetchStatus = NothingStyle.FetchStatus(fetchedAt, lastError, lastErrorAt)

    fun saveHeatmap(snapshot: HeatmapSnapshot) {
        prefs.edit()
            .putString(KEY_HEATMAP_JSON, snapshot.toJson())
            .putLong(KEY_FETCHED_AT, snapshot.fetchedAt)
            .remove(KEY_LAST_ERROR)
            .apply()
    }

    fun heatmap(): HeatmapSnapshot? = prefs.getString(KEY_HEATMAP_JSON, null)?.let(HeatmapSnapshot::parse)

    fun saveFeed(snapshot: FeedSnapshot) {
        prefs.edit()
            .putString(KEY_FEED_JSON, snapshot.toJson())
            .putLong(KEY_FETCHED_AT, snapshot.fetchedAt)
            .remove(KEY_LAST_ERROR)
            .apply()
    }

    fun feed(): FeedSnapshot? = prefs.getString(KEY_FEED_JSON, null)?.let(FeedSnapshot::parse)

    fun saveVoyagerRaw(rawJson: String, nowMs: Long) {
        prefs.edit()
            .putString(KEY_VOYAGER_JSON, rawJson)
            .putLong(KEY_FETCHED_AT, nowMs)
            .apply()
    }

    fun voyager(): VoyagerStatus? = prefs.getString(KEY_VOYAGER_JSON, null)?.let(VoyagerStatus::parse)

    fun saveFailure(message: String, nowMs: Long) {
        prefs.edit()
            .putString(KEY_LAST_ERROR, message)
            .putLong(KEY_LAST_ERROR_AT, nowMs)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "nothing_github_widgets"
        private const val KEY_TOKEN = "github_token"
        private const val KEY_VOYAGER_SOURCE = "voyager_source"
        private const val KEY_FEED_FILTER = "feed_filter"
        private const val KEY_HM_RED_PEAKS = "hm_red_peaks"
        private const val KEY_VOYAGER_BOBBING = "voyager_bobbing"
        private const val KEY_HEATMAP_JSON = "heatmap_json"
        private const val KEY_FEED_JSON = "feed_json"
        private const val KEY_VOYAGER_JSON = "voyager_json"
        private const val KEY_FETCHED_AT = "fetched_at"
        private const val KEY_LAST_ERROR = "last_error"
        private const val KEY_LAST_ERROR_AT = "last_error_at"
    }
}
