package dev.galaxy.toolbox.ui

import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.pm.ActivityInfo
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.view.WindowCompat
import androidx.test.core.app.ApplicationProvider
import dev.galaxy.toolbox.MainActivity
import dev.galaxy.toolbox.R
import dev.galaxy.toolbox.charging.ChargingNotification
import dev.galaxy.toolbox.charging.ChargingStatusService
import dev.galaxy.toolbox.widgets.OverviewWidgetProvider
import dev.galaxy.toolbox.widgets.WidgetUpdates
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** The phone is folded, turned, gets dark or speaks another language while the app is open. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rTW-w411dp-h891dp-notnight-hdpi")
class AppFollowsTheSystemTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val stored get() = context.getSharedPreferences("display", 0)
    private val locale = Locale.getDefault()
    private lateinit var app: ActivityController<MainActivity>

    /** Size, density and font size only: the activity stays and its screens have to follow. */
    @Before fun activityStaysWhenItsSizeChanges() {
        Locale.setDefault(Locale.TRADITIONAL_CHINESE)
        shadowOf(context.packageManager).getInternalMutablePackageInfo(context.packageName).activities!!
            .first { it.name == MainActivity::class.java.name }.configChanges = ActivityInfo.CONFIG_ORIENTATION or ActivityInfo.CONFIG_SCREEN_SIZE or
            ActivityInfo.CONFIG_SMALLEST_SCREEN_SIZE or ActivityInfo.CONFIG_SCREEN_LAYOUT or ActivityInfo.CONFIG_DENSITY or ActivityInfo.CONFIG_FONT_SCALE
    }
    @After fun forget() { ChargingNotification.setRunning(false); stored.edit().clear().commit(); Locale.setDefault(locale) }

    private fun open() { app = Robolectric.buildActivity(MainActivity::class.java).setup(); rule.waitForIdle() }
    private fun become(qualifiers: String) {
        val before = app.get()
        RuntimeEnvironment.setQualifiers(qualifiers)
        app.configurationChange()
        // An activity that was created anew is not shown by itself here.
        if (app.get() !== before) app.visible()
        rule.waitForIdle()
    }
    private fun openSettings() { rule.onNode(hasContentDescription("設定") and hasClickAction()).performClick(); rule.waitForIdle() }

    private fun assertBrightness(moment: String, dark: Boolean) {
        val window = app.get().window
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        assertEquals("$moment: window", ThemeNeutrals.of(dark).page.toArgb(), (shadowOf(window).backgroundDrawable as ColorDrawable).color)
        assertEquals("$moment: dark icons above", !dark, bars.isAppearanceLightStatusBars)
        assertEquals("$moment: dark icons below", !dark, bars.isAppearanceLightNavigationBars)
        assertEquals("$moment: clear navigation bar", false, window.isNavigationBarContrastEnforced)
    }

    @Test fun `window and bars keep the theme that was chosen since the start`() {
        open()
        val activity = app.get()
        assertBrightness("start", dark = false)
        openSettings()
        rule.onNodeWithText("深色").performScrollTo().performClick()
        rule.waitForIdle()
        assertBrightness("dark theme", dark = true)
        for (size in listOf("+w860dp-h608dp-land", "+w425dp-h622dp-port", "+w891dp-h411dp-land")) {
            become(size)
            assertSame(activity, app.get())
            assertBrightness(size, dark = true)
            rule.onNodeWithText("深色").performScrollTo().assertIsDisplayed()
        }
        become("+night")
        assertBrightness("dark system", dark = true)
        become("+notnight")
        assertBrightness("light system", dark = true)
    }

    @Test fun `an open dialog stays and fits every new size`() {
        fun whole(text: String, moment: String) = rule.onNodeWithText(text).assertIsDisplayed().fetchSemanticsNode().let {
            assertEquals("$moment: $text is cut off at the side", it.size.width.toFloat(), it.boundsInRoot.width, 1f)
            assertEquals("$moment: $text is cut off", it.size.height.toFloat(), it.boundsInRoot.height, 1f)
        }
        open()
        openSettings()
        rule.onNodeWithText("恢復預設背景").performScrollTo().performClick()
        for (size in listOf("+w860dp-h608dp-land", "+w425dp-h622dp-port", "+w891dp-h411dp-land", "+w360dp-h380dp-port", "+w411dp-h891dp-port")) {
            become(size)
            whole("恢復預設背景？", size); whole("取消", size)
        }
        rule.onNodeWithText("取消").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("恢復預設背景？").assertDoesNotExist()
    }

    @Test fun `like the system follows a change of brightness while the app is open`() {
        open()
        val first = app.get()
        become("+night")
        assertNotSame(first, app.get())
        assertBrightness("dark system", dark = true)
        become("+w860dp-h608dp-land")
        assertBrightness("dark system, unfolded", dark = true)
        become("+notnight")
        assertBrightness("light system", dark = false)
    }

    @Test fun `without a choice of its own the app speaks the language of the system`() {
        open()
        rule.onNodeWithText("硬體").assertIsDisplayed()
        Locale.setDefault(Locale.US)
        become("+en-rUS")
        rule.onNodeWithText("Hardware").assertIsDisplayed()
    }

    @Test fun `a chosen language is there at once, also on the home screen and in notifications`() {
        fun words(view: View): List<String> = listOfNotNull(view.contentDescription, (view as? TextView)?.text).map { it.toString() } +
            ((view as? ViewGroup)?.let { group -> (0 until group.childCount).flatMap { words(group.getChildAt(it)) } } ?: emptyList())
        val widgets = shadowOf(AppWidgetManager.getInstance(context))
        val widget = widgets.createWidget(OverviewWidgetProvider::class.java, R.layout.widget_loading)
        fun chinese(): List<String> {
            CountDownLatch(1).let { drawn -> WidgetUpdates.inBackground { drawn.countDown() }; assertTrue(drawn.await(30, TimeUnit.SECONDS)) }
            return words(widgets.getViewFor(widget)).filter { text -> text.any { it in '\u4E00'..'\u9FFF' } }
        }
        assertTrue("${words(widgets.getViewFor(widget))}", chinese().isNotEmpty())
        open()
        ChargingNotification.setRunning(true)
        openSettings()
        rule.onNodeWithText("English").performScrollTo().performClick()
        // The page behind the open panel is out of reach, so the panel itself tells.
        rule.waitUntil(10_000) { rule.onAllNodesWithText("Theme").fetchSemanticsNodes().isNotEmpty() }
        rule.runOnUiThread { app.get().onBackPressedDispatcher.onBackPressed() }
        rule.waitUntil(10_000) { rule.onAllNodesWithText("Hardware").fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
        assertEquals(emptyList<String>(), chinese())
        assertEquals(ChargingStatusService::class.java.name, shadowOf(context).nextStartedService?.component?.className)
    }
}
