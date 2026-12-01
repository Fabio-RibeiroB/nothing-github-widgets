package uk.org.fabio.nothinggh

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.RemoteViews

class HeatmapWidget : AppWidgetProvider() {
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
        if (intent.action == ACTION_REFRESH) RefreshJob.fetchNow(context)
    }

    companion object {
        private const val ACTION_REFRESH = "uk.org.fabio.nothinggh.HEATMAP_REFRESH"

        fun hasWidgets(context: Context): Boolean = widgetIds(context).isNotEmpty()

        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            widgetIds(context).forEach { render(context, manager, it) }
        }

        private fun widgetIds(context: Context): IntArray =
            AppWidgetManager.getInstance(context)
                .getAppWidgetIds(ComponentName(context, HeatmapWidget::class.java))

        private fun render(
            context: Context,
            manager: AppWidgetManager,
            id: Int,
            options: Bundle = manager.getAppWidgetOptions(id),
        ) {
            val store = AppStore(context)
            val snapshot = store.heatmap()
            val status = store.status()
            val renderer = HeatmapRenderer(context, redPeaks = store.heatmapRedPeaks)
            val bg = NothingTheme.widgetBackground(context)
            val sizes = WidgetSizing.sizesFrom(options)
            val views = if (sizes.isNotEmpty()) {
                RemoteViews(sizes.associateWith { build(context, renderer, id, bg, it.width, it.height, snapshot, status) })
            } else {
                val w = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 320).toFloat()
                val h = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 160).toFloat()
                build(context, renderer, id, bg, w, h, snapshot, status)
            }
            manager.updateAppWidget(id, views)
        }

        private fun build(
            context: Context,
            renderer: HeatmapRenderer,
            id: Int,
            bg: NothingTheme.Background,
            wDp: Float,
            hDp: Float,
            snapshot: HeatmapSnapshot?,
            status: NothingStyle.FetchStatus,
        ): RemoteViews {
            val layers = renderer.render(wDp, hDp, snapshot, status)
            val clickIntent = if (snapshot != null && snapshot.login.isNotBlank()) {
                Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/${snapshot.login}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            } else {
                Intent(context, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val openPi = PendingIntent.getActivity(
                context, 100 + id, clickIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val refreshPi = PendingIntent.getBroadcast(
                context, 101, Intent(context, HeatmapWidget::class.java).setAction(ACTION_REFRESH),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            return RemoteViews(context.packageName, R.layout.widget_static).apply {
                NothingTheme.applyBackground(this, bg)
                setImageViewBitmap(R.id.layer_mono, layers.mono)
                setImageViewBitmap(R.id.layer_red, layers.red)
                setOnClickPendingIntent(R.id.root, openPi)
                setOnClickPendingIntent(R.id.footer_tap, refreshPi)
            }
        }
    }
}
