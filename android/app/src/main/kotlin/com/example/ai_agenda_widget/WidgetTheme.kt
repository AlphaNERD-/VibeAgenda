package com.example.ai_agenda_widget

import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.widget.RemoteViews
import org.json.JSONObject

internal enum class WidgetTheme(
    val panel: Int, val button: Int, val plus: Int,
    val pill: Int, val onGroup: Int, val accent: Int, val ink: Int
) {
    SYSTEM(R.drawable.panel, R.drawable.add_background, R.drawable.plus,
        R.drawable.pill, R.color.on_group, R.color.accent, R.color.ink),
    LIGHT(R.drawable.panel_light, R.drawable.add_background_light, R.drawable.plus_light,
        R.drawable.light_pill, R.color.light_on_group, R.color.light_accent, R.color.light_ink),
    DARK(R.drawable.panel_dark, R.drawable.add_background_dark, R.drawable.plus_dark,
        R.drawable.dark_pill, R.color.dark_on_group, R.color.dark_accent, R.color.dark_ink),
    YOU_SYSTEM(R.drawable.you_panel, R.drawable.you_add_background, R.drawable.you_plus,
        R.drawable.you_pill, R.color.you_on_group, R.color.you_accent, R.color.you_ink),
    YOU_LIGHT(R.drawable.you_panel_light, R.drawable.you_add_background_light, R.drawable.you_plus_light,
        R.drawable.you_light_pill, R.color.you_light_on_group, R.color.you_light_accent, R.color.you_light_ink),
    YOU_DARK(R.drawable.you_panel_dark, R.drawable.you_add_background_dark, R.drawable.you_plus_dark,
        R.drawable.you_dark_pill, R.color.you_dark_on_group, R.color.you_dark_accent, R.color.you_dark_ink);

    fun styleRow(context: Context, views: RemoteViews, row: Row, nativeText: Boolean) {
        // Keep resource IDs intact so the launcher can resolve night mode at inflation.
        fun color(id: Int, method: String, resource: Int) {
            if (Build.VERSION.SDK_INT >= 31) views.setColor(id, method, resource)
            else views.setInt(id, method, context.getColor(resource))
        }
        val method = if (nativeText) "setTextColor" else "setColorFilter"
        color(R.id.range, method, ink)
        color(R.id.title, method, if (row.heading) onGroup else if (row.time.isEmpty()) accent else ink)
        color(R.id.time, method, accent)
    }
}

internal fun Context.widgetTheme(id: Int): WidgetTheme {
    val data = settings().getString(id.toString(), null) ?: return WidgetTheme.SYSTEM
    val config = runCatching { JSONObject(data) }.getOrNull() ?: return WidgetTheme.SYSTEM
    val you = Build.VERSION.SDK_INT >= 31 && config.optBoolean("materialYou")
    return when (config.optString("theme")) {
        "light" -> if (you) WidgetTheme.YOU_LIGHT else WidgetTheme.LIGHT
        "dark" -> if (you) WidgetTheme.YOU_DARK else WidgetTheme.DARK
        else -> if (you) WidgetTheme.YOU_SYSTEM else WidgetTheme.SYSTEM
    }
}

class AgendaApplication : Application() {
    private var night = 0
    private var fontScale = 1f
    private var palette: Map<String, Int>? = null

    override fun onCreate() {
        super.onCreate()
        palette = systemPalette()
        fontScale = resources.configuration.fontScale
        night = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
    }

    override fun onConfigurationChanged(config: Configuration) {
        super.onConfigurationChanged(config)
        val newNight = config.uiMode and Configuration.UI_MODE_NIGHT_MASK
        val colors = systemPalette()
        val colorsChanged = palette != colors
        val nightChanged = night != newNight
        val scaleChanged = fontScale != config.fontScale
        if (!colorsChanged && !nightChanged && !scaleChanged) return
        fontScale = config.fontScale
        palette = colors
        night = newNight
        val provider = ComponentName(this, AgendaWidget::class.java)
        val ids = AppWidgetManager.getInstance(this).getAppWidgetIds(provider)
            .filter {
                scaleChanged || when (widgetTheme(it)) {
                    WidgetTheme.SYSTEM -> nightChanged
                    WidgetTheme.YOU_SYSTEM -> true
                    WidgetTheme.YOU_LIGHT, WidgetTheme.YOU_DARK -> colorsChanged
                    else -> false
                }
            }.toIntArray()
        if (ids.isNotEmpty()) {
            sendBroadcast(Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                .setComponent(provider).putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids))
        }
    }
}

// Android 12+ exposes the user's five tonal palettes independently of night mode.
internal fun Context.systemPalette(): Map<String, Int>? {
    if (Build.VERSION.SDK_INT < 31) return null
    return mapOf(
        "accent1_0" to getColor(android.R.color.system_accent1_0),
        "accent1_100" to getColor(android.R.color.system_accent1_100),
        "accent1_200" to getColor(android.R.color.system_accent1_200),
        "accent1_600" to getColor(android.R.color.system_accent1_600),
        "accent1_700" to getColor(android.R.color.system_accent1_700),
        "accent1_800" to getColor(android.R.color.system_accent1_800),
        "accent1_900" to getColor(android.R.color.system_accent1_900),
        "accent2_0" to getColor(android.R.color.system_accent2_0),
        "accent2_100" to getColor(android.R.color.system_accent2_100),
        "accent2_200" to getColor(android.R.color.system_accent2_200),
        "accent2_600" to getColor(android.R.color.system_accent2_600),
        "accent2_700" to getColor(android.R.color.system_accent2_700),
        "accent2_800" to getColor(android.R.color.system_accent2_800),
        "accent2_900" to getColor(android.R.color.system_accent2_900),
        "accent3_0" to getColor(android.R.color.system_accent3_0),
        "accent3_100" to getColor(android.R.color.system_accent3_100),
        "accent3_200" to getColor(android.R.color.system_accent3_200),
        "accent3_600" to getColor(android.R.color.system_accent3_600),
        "accent3_700" to getColor(android.R.color.system_accent3_700),
        "accent3_800" to getColor(android.R.color.system_accent3_800),
        "accent3_900" to getColor(android.R.color.system_accent3_900),
        "neutral1_0" to getColor(android.R.color.system_neutral1_0),
        "neutral1_10" to getColor(android.R.color.system_neutral1_10),
        "neutral1_50" to getColor(android.R.color.system_neutral1_50),
        "neutral1_100" to getColor(android.R.color.system_neutral1_100),
        "neutral1_200" to getColor(android.R.color.system_neutral1_200),
        "neutral1_800" to getColor(android.R.color.system_neutral1_800),
        "neutral1_900" to getColor(android.R.color.system_neutral1_900),
        "neutral1_1000" to getColor(android.R.color.system_neutral1_1000),
        "neutral2_100" to getColor(android.R.color.system_neutral2_100),
        "neutral2_200" to getColor(android.R.color.system_neutral2_200),
        "neutral2_400" to getColor(android.R.color.system_neutral2_400),
        "neutral2_500" to getColor(android.R.color.system_neutral2_500),
        "neutral2_700" to getColor(android.R.color.system_neutral2_700),
        "neutral2_800" to getColor(android.R.color.system_neutral2_800),
    )
}
