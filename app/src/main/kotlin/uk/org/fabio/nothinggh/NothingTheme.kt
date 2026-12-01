package uk.org.fabio.nothinggh

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.content.res.Resources
import android.provider.Settings
import android.widget.RemoteViews

/**
 * Matches Nothing OS 5.0's Classic, Dynamic, and Translucent ("Lucent") widget backgrounds
 * automatically with explicit resolved ARGB tints so local wallpaper extraction never overrides
 * the card surface.
 */
object NothingTheme {
    const val SETTING_THEME_STYLE = "nt_theme_style"
    const val SETTING_OVERLAY_PACKAGES = "theme_customization_overlay_packages"
    const val DYNAMIC_COLOR_PACKAGE = "com.nothing.dynamiccolor"
    const val TOKEN_FROSTED_BACKDROP = "container_frosted_backdrop"

    const val STYLE_SOLID = 0
    const val STYLE_TRANSLUCENT = 2

    const val FALLBACK_SOLID_LIGHT = 0xFFF2F2F2.toInt()
    const val FALLBACK_SOLID_DARK = 0xFF1B1B1D.toInt()
    const val FALLBACK_FROST_LIGHT = 0x66FFFFFF
    const val FALLBACK_FROST_DARK = 0x66000000

    const val MIN_UNBLURRED_FROST_ALPHA_DARK = 0x85
    const val MIN_UNBLURRED_FROST_ALPHA_LIGHT = 0x99

    data class Background(val style: Int, val day: Int, val night: Int) {
        val styleName: String
            get() = if (style == STYLE_TRANSLUCENT) "TRANSLUCENT" else "SOLID"
    }

    fun themeStyle(context: Context): Int =
        runCatching {
            Settings.Secure.getInt(context.contentResolver, SETTING_THEME_STYLE, STYLE_SOLID)
        }.getOrDefault(STYLE_SOLID)

    fun widgetBackground(context: Context): Background {
        val style = themeStyle(context)
        val dayCtx = withNightMode(context, dark = false)
        val nightCtx = withNightMode(context, dark = true)
        if (style == STYLE_TRANSLUCENT) {
            val rawDay = dynamicColor(dayCtx, TOKEN_FROSTED_BACKDROP) ?: FALLBACK_FROST_LIGHT
            val rawNight = dynamicColor(nightCtx, TOKEN_FROSTED_BACKDROP) ?: FALLBACK_FROST_DARK
            return Background(
                style = style,
                day = withMinAlpha(rawDay, MIN_UNBLURRED_FROST_ALPHA_LIGHT),
                night = withMinAlpha(rawNight, MIN_UNBLURRED_FROST_ALPHA_DARK),
            )
        }
        return Background(
            style = style,
            day = systemColor(dayCtx, android.R.color.system_neutral1_50, FALLBACK_SOLID_LIGHT),
            night = systemColor(nightCtx, android.R.color.system_neutral1_900, FALLBACK_SOLID_DARK),
        )
    }

    fun applyBackground(views: RemoteViews, background: Background) {
        views.setColorStateList(
            R.id.root,
            "setBackgroundTintList",
            ColorStateList.valueOf(background.day),
            ColorStateList.valueOf(background.night),
        )
    }

    internal fun withMinAlpha(color: Int, minAlpha: Int): Int {
        val alpha = (color ushr 24) and 0xFF
        val effective = maxOf(alpha, minAlpha.coerceIn(0, 0xFF))
        return (effective shl 24) or (color and 0x00FFFFFF)
    }

    fun diagnostics(context: Context): String {
        val bg = widgetBackground(context)
        val dark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val active = hex(if (dark) bg.night else bg.day)
        val frost = dynamicColor(context, TOKEN_FROSTED_BACKDROP)?.let(::hex) ?: "none"
        return "${bg.styleName} (nt_theme_style=${bg.style}, bg=$active, frost=$frost)"
    }

    internal fun dynamicColor(context: Context, token: String): Int? {
        val id = context.resources.getIdentifier(token, "color", DYNAMIC_COLOR_PACKAGE)
        if (id == 0) return null
        return try {
            context.getColor(id)
        } catch (_: Resources.NotFoundException) {
            null
        }
    }

    private fun systemColor(context: Context, resId: Int, fallback: Int): Int =
        runCatching { context.getColor(resId) }.getOrDefault(fallback)

    private fun withNightMode(context: Context, dark: Boolean): Context {
        val config = Configuration(context.resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        }
        return context.createConfigurationContext(config)
    }

    private fun hex(color: Int): String = "#%08X".format(color)
}
