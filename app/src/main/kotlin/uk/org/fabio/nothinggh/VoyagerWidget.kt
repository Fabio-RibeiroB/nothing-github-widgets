package uk.org.fabio.nothinggh

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.RemoteViews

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

    companion object {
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
        ) {
            val store = AppStore(context)
            val voyager = store.voyager()
            val status = store.status()
            val renderer = VoyagerRenderer(context)
            val bg = NothingTheme.widgetBackground(context)
            val sizes = WidgetSizing.sizesFrom(options)
            val views = if (sizes.isNotEmpty()) {
                RemoteViews(sizes.associateWith { build(context, renderer, id, bg, it.width, it.height, voyager, status) })
            } else {
                val w = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 160).toFloat()
                val h = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 249).toFloat()
                build(context, renderer, id, bg, w, h, voyager, status)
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
        ): RemoteViews {
            val targetActivity = if (voyager != null) VoyagerLogActivity::class.java else SettingsActivity::class.java
            val openPi = PendingIntent.getActivity(
                context, 300 + id, Intent(context, targetActivity).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val layers = renderer.render(wDp, hDp, voyager, status)
            return RemoteViews(context.packageName, R.layout.widget_static).apply {
                NothingTheme.applyBackground(this, bg)
                setImageViewBitmap(R.id.layer_mono, layers.mono)
                setImageViewBitmap(R.id.layer_red, layers.red)
                setOnClickPendingIntent(R.id.root, openPi)
            }
        }
    }
}
