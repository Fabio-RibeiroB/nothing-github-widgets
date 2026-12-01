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

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH) RefreshJob.fetchNow(context)
    }

    companion object {
        private const val ACTION_REFRESH = "uk.org.fabio.nothinggh.VOYAGER_REFRESH"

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
            val bobbing = store.voyagerBobbing && voyager != null
            val renderer = VoyagerRenderer(context)
            val bg = NothingTheme.widgetBackground(context)
            val sizes = WidgetSizing.sizesFrom(options)
            val views = if (sizes.isNotEmpty()) {
                RemoteViews(sizes.associateWith { build(context, renderer, id, bg, it.width, it.height, voyager, status, bobbing) })
            } else {
                val w = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 160).toFloat()
                val h = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 249).toFloat()
                build(context, renderer, id, bg, w, h, voyager, status, bobbing)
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
            bobbing: Boolean,
        ): RemoteViews {
            val targetActivity = if (voyager != null) VoyagerLogActivity::class.java else SettingsActivity::class.java
            val openPi = PendingIntent.getActivity(
                context, 300 + id, Intent(context, targetActivity).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val refreshPi = PendingIntent.getBroadcast(
                context, 301, Intent(context, VoyagerWidget::class.java).setAction(ACTION_REFRESH),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            if (bobbing && voyager != null) {
                val f0 = renderer.render(wDp, hDp, voyager, status, frame = 0)
                val f1 = renderer.render(wDp, hDp, voyager, status, frame = 1)
                val f2 = renderer.render(wDp, hDp, voyager, status, frame = 2)
                val f3 = renderer.render(wDp, hDp, voyager, status, frame = 3)
                return RemoteViews(context.packageName, R.layout.widget_voyager_flipper).apply {
                    NothingTheme.applyBackground(this, bg)
                    setImageViewBitmap(R.id.frame0_mono, f0.mono)
                    setImageViewBitmap(R.id.frame0_red, f0.red)
                    setImageViewBitmap(R.id.frame1_mono, f1.mono)
                    setImageViewBitmap(R.id.frame1_red, f1.red)
                    setImageViewBitmap(R.id.frame2_mono, f2.mono)
                    setImageViewBitmap(R.id.frame2_red, f2.red)
                    setImageViewBitmap(R.id.frame3_mono, f3.mono)
                    setImageViewBitmap(R.id.frame3_red, f3.red)
                    setOnClickPendingIntent(R.id.root, openPi)
                    setOnClickPendingIntent(R.id.footer_tap, refreshPi)
                }
            }

            val layers = renderer.render(wDp, hDp, voyager, status, frame = 0)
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
