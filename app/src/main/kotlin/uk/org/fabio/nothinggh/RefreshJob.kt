package uk.org.fabio.nothinggh

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings

/**
 * Background jobs: 15-minute periodic refresh, one-off refresh on tap/settings save,
 * and Nothing OS theme setting watcher via TriggerContentUri.
 */
class RefreshJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        if (params.jobId == THEME_ID) {
            Thread {
                HeatmapWidget.updateAll(applicationContext)
                FeedWidget.updateAll(applicationContext)
                VoyagerWidget.updateAll(applicationContext)
                jobFinished(params, false)
                if (hasAnyWidgets(applicationContext)) {
                    Handler(Looper.getMainLooper()).post { watchThemeStyle(applicationContext, force = true) }
                }
            }.start()
            return true
        }
        Thread {
            val before = AppStore(applicationContext).fetchedAt
            GitHubClient.refreshAll(applicationContext)
            // A little bob when new data lands, unless nobody can see it.
            val fresh = AppStore(applicationContext).fetchedAt > before
            if (fresh && getSystemService(PowerManager::class.java).isInteractive) VoyagerWidget.bob(applicationContext)
            jobFinished(params, false)
        }.start()
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true

    companion object {
        private const val PERIODIC_ID = 1
        private const val NOW_ID = 2
        private const val THEME_ID = 4
        private const val PERIOD_MS = 15 * 60_000L

        private fun scheduler(context: Context): JobScheduler =
            context.getSystemService(JobScheduler::class.java)

        private fun builder(context: Context, id: Int): JobInfo.Builder =
            JobInfo.Builder(id, ComponentName(context, RefreshJob::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)

        fun hasAnyWidgets(context: Context): Boolean =
            HeatmapWidget.hasWidgets(context) || FeedWidget.hasWidgets(context) || VoyagerWidget.hasWidgets(context)

        fun ensurePeriodic(context: Context) = safely(context) { scheduler ->
            if (scheduler.getPendingJob(PERIODIC_ID) != null) return@safely
            scheduler.schedule(
                builder(context, PERIODIC_ID)
                    .setPeriodic(PERIOD_MS)
                    .setPersisted(true)
                    .build(),
            )
        }

        fun ensureThemeWatcher(context: Context) = watchThemeStyle(context, force = false)

        private fun watchThemeStyle(context: Context, force: Boolean) = safely(context) { scheduler ->
            if (!force && scheduler.getPendingJob(THEME_ID) != null) return@safely
            val uris = listOfNotNull(
                Settings.Secure.getUriFor(NothingTheme.SETTING_THEME_STYLE),
                Settings.Secure.getUriFor(NothingTheme.SETTING_OVERLAY_PACKAGES),
            )
            if (uris.isEmpty()) return@safely
            val job = JobInfo.Builder(THEME_ID, ComponentName(context, RefreshJob::class.java))
                .setTriggerContentUpdateDelay(300L)
                .setTriggerContentMaxDelay(1_000L)
            uris.forEach { job.addTriggerContentUri(JobInfo.TriggerContentUri(it, 0)) }
            scheduler.schedule(job.build())
        }

        fun fetchNow(context: Context) = safely(context) { scheduler ->
            val expedited = builder(context, NOW_ID).setExpedited(true).build()
            if (scheduler.schedule(expedited) != JobScheduler.RESULT_SUCCESS) {
                scheduler.schedule(builder(context, NOW_ID).build())
            }
        }

        fun cancelIfNoWidgets(context: Context) {
            if (!hasAnyWidgets(context)) safely(context) { it.cancelAll() }
        }

        private inline fun safely(context: Context, block: (JobScheduler) -> Unit) {
            try {
                block(scheduler(context))
            } catch (e: RuntimeException) {
                AppStore(context).saveFailure("Scheduling: ${e.message}", System.currentTimeMillis())
            }
        }
    }
}
