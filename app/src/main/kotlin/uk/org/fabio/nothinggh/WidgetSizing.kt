package uk.org.fabio.nothinggh

import android.appwidget.AppWidgetManager
import android.os.Build
import android.os.Bundle
import android.util.SizeF

internal object WidgetSizing {
    private const val MAX_SIZES = 6

    fun sizesFrom(options: Bundle): List<SizeF> {
        @Suppress("DEPRECATION")
        val sizes: List<SizeF>? = if (Build.VERSION.SDK_INT >= 33) {
            options.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, SizeF::class.java)
        } else {
            options.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES)
        }
        return sizes.orEmpty().filter { it.width > 0f && it.height > 0f }.distinct().take(MAX_SIZES)
    }
}
