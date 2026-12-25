package dev.galaxy.toolbox

import android.os.Bundle
import android.content.Intent
import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.core.view.WindowCompat
import androidx.activity.viewModels
import dev.galaxy.toolbox.ui.AppThemeMode
import dev.galaxy.toolbox.ui.ToolboxApp
import dev.galaxy.toolbox.ui.LocalRefreshSnapshot
import dev.galaxy.toolbox.ui.LocalDisplayModeSetter
import dev.galaxy.toolbox.performance.HighRefreshController
import dev.galaxy.toolbox.performance.windowScreen
import android.util.DisplayMetrics
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.FrameRateCategory
import androidx.compose.ui.preferredFrameRate
import androidx.lifecycle.compose.collectAsStateWithLifecycle

class MainActivity : ComponentActivity() {
    companion object {
        /** What a tap on a value of a widget wants to see: page and hardware category, written as ToolboxRoute.savedKey(). */
        const val EXTRA_PAGE = "dev.galaxy.toolbox.PAGE"
    }
    private var requestedPage by mutableStateOf<String?>(null)
    private val model: ToolboxViewModel by viewModels()
    private lateinit var highRefresh: HighRefreshController
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) takeRequest(intent)
        model.sharesScreen = isInMultiWindowMode
        highRefresh = HighRefreshController(this, ::readDisplayDetails)
        // Until the first frame: the brightness of the chosen theme for the window and for the icons on its edges.
        val dark = AppThemeMode.isDark(this)
        val bars = if (dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
            else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        AppThemeMode.paintWindow(window, dark)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        if (android.os.Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        setContent {
            val rate = highRefresh.state.collectAsStateWithLifecycle()
            // Only this answer matters for the whole interface, not every rate the screen reports.
            val fast by remember { derivedStateOf { (rate.value.requestedHz ?: 0f) > 60f } }
            val frameRate = remember(fast) { Modifier.preferredFrameRate(if (fast) FrameRateCategory.High else FrameRateCategory.Default) }
            val setMode = remember { { id: Int? -> highRefresh.setPreferredMode(id) } }
            CompositionLocalProvider(LocalRefreshSnapshot provides rate.value, LocalDisplayModeSetter provides setMode) {
                ToolboxApp(model, frameRate, requestedPage) { requestedPage = null }
            }
        }
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        takeRequest(intent)
    }
    /** A request counts once: Android hands the same intent over again when it rebuilds the screen or opens the app from the recent ones. */
    private fun takeRequest(intent: Intent?) {
        if (intent == null || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        requestedPage = intent.getStringExtra(EXTRA_PAGE) ?: return
        intent.removeExtra(EXTRA_PAGE)
    }
    override fun onMultiWindowModeChanged(isInMultiWindowMode: Boolean, newConfig: Configuration) {
        super.onMultiWindowModeChanged(isInMultiWindowMode, newConfig)
        model.sharesScreen = isInMultiWindowMode
    }
    private fun readDisplayDetails() = model.refreshDisplayDetails(windowScreen(), DisplayMetrics().apply { setTo(resources.displayMetrics) }, resources.configuration.fontScale)
    /** Another display or font size chosen in the settings of the phone; the page about the screen shows both. */
    override fun onConfigurationChanged(newConfig: Configuration) { super.onConfigurationChanged(newConfig); readDisplayDetails() }
    override fun onStart() { super.onStart(); model.startMonitoring(); dev.galaxy.toolbox.charging.ChargingNotification.start(this) }
    override fun onResume() { super.onResume(); highRefresh.start() }
    override fun onPause() { highRefresh.stop(); super.onPause() }
    // Folding, unfolding, rotating and resizing rebuild the activity; that is not leaving the app.
    override fun onStop() { if (!isChangingConfigurations) model.onAppHidden(); super.onStop() }
}
