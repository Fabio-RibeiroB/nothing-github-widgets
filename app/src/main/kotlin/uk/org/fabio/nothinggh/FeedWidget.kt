package uk.org.fabio.nothinggh

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.TypedValue
import android.widget.RemoteViews

class FeedWidget : AppWidgetProvider() {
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
        private const val ACTION_REFRESH = "uk.org.fabio.nothinggh.FEED_REFRESH"

        fun hasWidgets(context: Context): Boolean = widgetIds(context).isNotEmpty()

        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            widgetIds(context).forEach { render(context, manager, it) }
        }

        private fun widgetIds(context: Context): IntArray =
            AppWidgetManager.getInstance(context)
                .getAppWidgetIds(ComponentName(context, FeedWidget::class.java))

        private fun render(
            context: Context,
            manager: AppWidgetManager,
            id: Int,
            options: Bundle = manager.getAppWidgetOptions(id),
        ) {
            val store = AppStore(context)
            val rawFeed = store.feed()
            val filter = store.feedFilter
            val filtered = rawFeed?.let { snap ->
                val items = when (filter) {
                    "PR" -> snap.items.filter { it.kind == FeedKind.PR }
                    "ISSUE" -> snap.items.filter { it.kind == FeedKind.ISSUE }
                    "DISCUSSION" -> snap.items.filter { it.kind == FeedKind.DISCUSSION }
                    else -> snap.items
                }
                snap.copy(items = items, reviewCount = items.count { it.hot })
            }
            val status = store.status()
            val renderer = FeedRenderer(context)
            val bg = NothingTheme.widgetBackground(context)
            val sizes = WidgetSizing.sizesFrom(options)
            val views = if (sizes.isNotEmpty()) {
                RemoteViews(sizes.associateWith { build(context, renderer, id, bg, it.width, it.height, filtered, filter, status) })
            } else {
                val w = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 160).toFloat()
                val h = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 260).toFloat()
                build(context, renderer, id, bg, w, h, filtered, filter, status)
            }
            manager.updateAppWidget(id, views)
        }

        private fun build(
            context: Context,
            renderer: FeedRenderer,
            id: Int,
            bg: NothingTheme.Background,
            wDp: Float,
            hDp: Float,
            snapshot: FeedSnapshot?,
            filterLabel: String,
            status: NothingStyle.FetchStatus,
        ): RemoteViews {
            val now = System.currentTimeMillis()
            val refreshPi = PendingIntent.getBroadcast(
                context, 201, Intent(context, FeedWidget::class.java).setAction(ACTION_REFRESH),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val settingsPi = PendingIntent.getActivity(
                context, 200 + id, Intent(context, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            if (snapshot == null || snapshot.items.isEmpty()) {
                val layers = renderer.renderStatic(wDp, hDp, snapshot, filterLabel, status, now)
                return RemoteViews(context.packageName, R.layout.widget_static).apply {
                    NothingTheme.applyBackground(this, bg)
                    setImageViewBitmap(R.id.layer_mono, layers.mono)
                    setImageViewBitmap(R.id.layer_red, layers.red)
                    setOnClickPendingIntent(R.id.root, settingsPi)
                    setOnClickPendingIntent(R.id.footer_tap, refreshPi)
                }
            }

            val plan = renderer.plan(wDp, hDp, snapshot, filterLabel)
            if (plan.fitsAll) {
                val layers = renderer.renderStatic(wDp, hDp, snapshot, filterLabel, status, now)
                val openGh = PendingIntent.getActivity(
                    context, 210 + id,
                    Intent(Intent.ACTION_VIEW, Uri.parse(snapshot.items.first().url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                return RemoteViews(context.packageName, R.layout.widget_static).apply {
                    NothingTheme.applyBackground(this, bg)
                    setImageViewBitmap(R.id.layer_mono, layers.mono)
                    setImageViewBitmap(R.id.layer_red, layers.red)
                    setOnClickPendingIntent(R.id.root, openGh)
                    setOnClickPendingIntent(R.id.footer_tap, refreshPi)
                }
            }

            // Scrollable list: each row opens its exact GitHub URL via fillInIntent.
            val items = RemoteViews.RemoteCollectionItems.Builder().setHasStableIds(true).setViewTypeCount(1)
            plan.rows.forEachIndexed { idx, row ->
                val layers = renderer.renderRow(wDp, row, now)
                val rh = renderer.rowHeightDp(row)
                val fill = when (row) {
                    is FeedRenderer.Row.Entry -> Intent().setData(Uri.parse(row.item.url))
                    is FeedRenderer.Row.Header -> Intent().setData(Uri.parse("https://github.com/notifications"))
                }
                items.addItem(idx.toLong(), RemoteViews(context.packageName, R.layout.widget_row).apply {
                    setImageViewBitmap(R.id.row_mono, layers.mono)
                    setImageViewBitmap(R.id.row_red, layers.red)
                    setViewLayoutHeight(R.id.row_mono, rh, TypedValue.COMPLEX_UNIT_DIP)
                    setViewLayoutHeight(R.id.row_red, rh, TypedValue.COMPLEX_UNIT_DIP)
                    setOnClickFillInIntent(R.id.row_root, fill)
                })
            }
            val footer = renderer.renderFooter(wDp, plan.footerHeightDp, snapshot, status)
            val template = PendingIntent.getActivity(
                context, 220 + id,
                Intent(context, OpenUrlActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            return RemoteViews(context.packageName, R.layout.widget_list).apply {
                NothingTheme.applyBackground(this, bg)
                setRemoteAdapter(R.id.list, items.build())
                setPendingIntentTemplate(R.id.list, template)
                setImageViewBitmap(R.id.footer_mono, footer.mono)
                setImageViewBitmap(R.id.footer_red, footer.red)
                setViewLayoutHeight(R.id.footer_mono, plan.footerHeightDp, TypedValue.COMPLEX_UNIT_DIP)
                setViewLayoutHeight(R.id.footer_red, plan.footerHeightDp, TypedValue.COMPLEX_UNIT_DIP)
                setOnClickPendingIntent(R.id.footer_tap, refreshPi)
            }
        }
    }
}
