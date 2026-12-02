package uk.org.fabio.nothinggh

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.widget.RemoteViews
import java.util.concurrent.atomic.AtomicBoolean

class VoyagerWidget : AppWidgetProvider() {
    override fun onEnabled(context: Context) {
        RefreshJob.ensurePeriodic(context)
        RefreshJob.ensureThemeWatcher(context)
    }

    override fun onDisabled(context: Context) {
        RefreshJob.cancelIfNoWidgets(context)
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { render(context, manager, it) }
        RefreshJob.ensurePeriodic(context)
        RefreshJob.ensureThemeWatcher(context)
        RefreshJob.fetchNow(context)
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        render(context, manager, id, options)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action != ACTION_BOB) return
        val pending = goAsync()
        Thread {
            try {
                bob(context.applicationContext)
            } finally {
                pending.finish()
            }
        }.start()
    }

    companion object {
        private const val ACTION_BOB = "uk.org.fabio.nothinggh.VOYAGER_BOB"
        private val bobbing = AtomicBoolean(false)

        /**
         * Bob the boat once. Widgets can't run a finite animation themselves, so this pushes each
         * frame; it blocks for about four seconds and must not be called on the main thread.
         */
        fun bob(context: Context) {
            if (!hasWidgets(context) || !bobbing.compareAndSet(false, true)) return
            try {
                val manager = AppWidgetManager.getInstance(context)
                for (frame in 1..Bob.FRAMES) {
                    widgetIds(context).forEach { render(context, manager, it, frame = frame) }
                    if (frame < Bob.FRAMES) SystemClock.sleep(Bob.FRAME_MS)
                }
            } finally {
                bobbing.set(false)
            }
        }

        fun hasWidgets(context: Context): Boolean = widgetIds(context).isNotEmpty()

        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            widgetIds(context).forEach { render(context, manager, it) }
        }

        private fun widgetIds(context: Context): IntArray =
            AppWidgetManager.getInstance(context)
                .getAppWidgetIds(ComponentName(context, VoyagerWidget::class.java))

        private fun render(
            context: Context,
            manager: AppWidgetManager,
            id: Int,
            options: Bundle = manager.getAppWidgetOptions(id),
            frame: Int = 0,
        ) {
            val store = AppStore(context)
            val voyager = store.voyager()
            val status = store.status()
            val renderer = VoyagerRenderer(context)
            val bg = NothingTheme.widgetBackground(context)
            val sizes = WidgetSizing.sizesFrom(options)
            val views = if (sizes.isNotEmpty()) {
                RemoteViews(sizes.associateWith { build(context, renderer, id, bg, it.width, it.height, voyager, status, frame) })
            } else {
                val w = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 160).toFloat()
                val h = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 249).toFloat()
                build(context, renderer, id, bg, w, h, voyager, status, frame)
            }
            manager.updateAppWidget(id, views)
        }

        private fun build(
            context: Context,
            renderer: VoyagerRenderer,
            id: Int,
            bg: NothingTheme.Background,
            wDp: Float,
            hDp: Float,
            voyager: VoyagerStatus?,
            status: NothingStyle.FetchStatus,
            frame: Int,
        ): RemoteViews {
            val targetActivity = if (voyager != null) VoyagerLogActivity::class.java else SettingsActivity::class.java
            val openPi = PendingIntent.getActivity(
                context, 300 + id, Intent(context, targetActivity).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val layers = renderer.render(wDp, hDp, voyager, status, Bob.offset(frame), Bob.flow(frame))
            return RemoteViews(context.packageName, R.layout.widget_static).apply {
                NothingTheme.applyBackground(this, bg)
                setImageViewBitmap(R.id.layer_mono, layers.mono)
                setImageViewBitmap(R.id.layer_red, layers.red)
                setOnClickPendingIntent(R.id.root, openPi)
                if (voyager != null) {
                    val bobPi = PendingIntent.getBroadcast(
                        context, 302, Intent(context, VoyagerWidget::class.java).setAction(ACTION_BOB),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                    setOnClickPendingIntent(R.id.boat_tap, bobPi)
                }
            }
        }
    }
}
