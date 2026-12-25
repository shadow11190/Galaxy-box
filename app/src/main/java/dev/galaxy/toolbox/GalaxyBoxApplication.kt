package dev.galaxy.toolbox

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Bundle
import dev.galaxy.toolbox.monitor.renewNotifications
import dev.galaxy.toolbox.ui.AppDisplayPreferences
import dev.galaxy.toolbox.ui.AppText
import dev.galaxy.toolbox.widgets.WidgetPreviews
import dev.galaxy.toolbox.widgets.WidgetUpdates
import rikka.shizuku.ShizukuProvider
import kotlin.concurrent.thread

class GalaxyBoxApplication : Application() {
    private val known = Configuration()
    internal val screens = VisibleScreens()
    override fun attachBaseContext(base: Context) {
        ShizukuProvider.disableAutomaticSuiInitialization()
        super.attachBaseContext(base)
    }
    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(screens)
        AppText.install(this)
        prepareTexts()
        known.setTo(resources.configuration)
        WidgetUpdates.followWallpaper(this)
        WidgetPreviews.update(this)
    }
    /** Widgets on the home screen carry their words, text sizes and colors with them. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        if (known.diff(newConfig) and ActivityInfo.CONFIG_LOCALE != 0) prepareTexts { renewNotifications(this) }
        super.onConfigurationChanged(newConfig)
        if (known.updateFrom(newConfig) and (ActivityInfo.CONFIG_FONT_SCALE or ActivityInfo.CONFIG_DENSITY or ActivityInfo.CONFIG_LOCALE or ActivityInfo.CONFIG_UI_MODE) != 0)
            WidgetUpdates.inBackground { WidgetUpdates.redraw(this) }
    }
    /** Whoever shows a text can do without this. It only saves the first screen from waiting for the files of its language. */
    private fun prepareTexts(then: () -> Unit = {}) {
        thread(name = "GalaxyBoxText") { AppText.prepare(AppDisplayPreferences.language(this)); then() }
    }
}

/** The screens of the app that can be seen now. The settings of a widget are one of them and cover the others. */
internal class VisibleScreens : Application.ActivityLifecycleCallbacks {
    private var started = 0
    val any get() = started > 0
    override fun onActivityStarted(activity: Activity) { started++ }
    override fun onActivityStopped(activity: Activity) { started-- }
    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
