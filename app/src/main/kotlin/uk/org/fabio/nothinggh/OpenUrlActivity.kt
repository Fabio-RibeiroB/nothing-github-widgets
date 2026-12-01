package uk.org.fabio.nothinggh

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/**
 * Explicit trampoline Activity for scrollable AppWidget list rows.
 * Android 14+ (targetSdk 34+) disallows FLAG_MUTABLE PendingIntent templates with implicit Intents,
 * so FeedWidget targets this explicit Activity and each row supplies its GitHub URL via fillInIntent.
 */
class OpenUrlActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = intent?.data
        if (uri != null && (uri.scheme == "https" || uri.scheme == "http")) {
            runCatching {
                startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
        finish()
    }
}
