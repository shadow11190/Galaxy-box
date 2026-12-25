package dev.galaxy.toolbox.widgets

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import dev.galaxy.toolbox.ui.AppDisplayPreferences
import dev.galaxy.toolbox.ui.AppText

/**
 * From Android 15 on the system's widget list shows real widgets with the values of this phone, in the language of the app. Older versions, and a
 * system that takes no more of them for now, show the picture that comes with the app.
 */
internal object WidgetPreviews {
    private const val STORE = "widget_previews"
    /** What was last handed over or refused since the app was started; the system only takes a few an hour, so nothing is tried twice in a row. */
    @Volatile private var tried: String? = null

    fun update(context: Context) {
        if (Build.VERSION.SDK_INT < 35) return
        val app = context.applicationContext ?: context
        if (version(app) == tried) return
        WidgetUpdates.inBackground { publish(app) }
    }
    /** Another language, another unit of temperature or a new version of the app needs new ones. */
    private fun version(context: Context) = "${AppDisplayPreferences.language(context).key} ${AppDisplayPreferences.temperatureUnit(context).key} ${runCatching { context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime }.getOrNull()}"

    @RequiresApi(35)
    internal fun publish(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        val store = context.getSharedPreferences(STORE, Context.MODE_PRIVATE)
        val version = version(context)
        if (version == tried) return
        tried = version
        val providers = manager.getInstalledProvidersForPackage(context.packageName, null)
        val outdated = WidgetKind.entries.filter { kind ->
            val shown = providers.firstOrNull { it.provider == WidgetUpdates.component(context, kind) }?.generatedPreviewCategories ?: 0
            shown and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN == 0 || store.getString(kind.name, null) != version
        }
        if (outdated.isEmpty()) return
        // Dashes would only show what the app cannot do; the picture stays until the phone can be read.
        val snapshot = WidgetDataReader.sample(context) ?: return
        for (kind in outdated) runCatching {
            if (manager.setWidgetPreview(WidgetUpdates.component(context, kind), AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN, views(context, kind, WidgetDataReader.presentation(context, snapshot, kind))))
                store.edit().putString(kind.name, version).apply()
        }
    }

    /** On a plain background: the list is not the wallpaper. Names of real devices do not belong there, so the widget of devices shows examples. */
    @RequiresApi(31)
    internal fun views(context: Context, kind: WidgetKind, values: WidgetPresentation) = WidgetSizes.preview(kind, WidgetComposer(context, kind, 0,
        if (kind != WidgetKind.STRIP) values else values.copy(connectedBatteries = listOf(ConnectedBattery("手機", values.batteryProgress, ConnectedBattery.Kind.PHONE),
            ConnectedBattery(AppText.forContext(context, "耳機"), 80, ConnectedBattery.Kind.HEADPHONES), ConnectedBattery(AppText.forContext(context, "手錶"), 60, ConnectedBattery.Kind.WATCH))),
        WidgetSettings.defaults(kind).copy(background = WidgetBackground.SOLID, opacity = 100, tone = WidgetTone.SYSTEM), preview = true)::views)
}