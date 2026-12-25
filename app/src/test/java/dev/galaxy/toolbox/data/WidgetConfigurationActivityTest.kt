package dev.galaxy.toolbox.data

import android.app.Activity
import android.app.Application
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.galaxy.toolbox.ui.AppText
import dev.galaxy.toolbox.widgets.BatteryWidgetProvider
import dev.galaxy.toolbox.widgets.WidgetConfigurationActivity
import dev.galaxy.toolbox.widgets.WidgetRenderer
import dev.galaxy.toolbox.widgets.WidgetSettingsStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

/** The settings screen of a widget as Android opens and closes it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-420dpi")
class WidgetConfigurationActivityTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private var widget = 0

    @Before fun place() {
        app.getSharedPreferences("display", 0).edit().putString("language", "zh-TW").commit()
        AppText.install(app)
        widget = 41
        Shadows.shadowOf(AppWidgetManager.getInstance(app)).addBoundWidget(widget, AppWidgetProviderInfo().apply { provider = ComponentName(app, BatteryWidgetProvider::class.java) })
    }
    @After fun clear() {
        WidgetSettingsStore(app).delete(widget)
        app.getSharedPreferences("display", 0).edit().remove("language").commit()
    }

    private fun open(intent: Intent = WidgetRenderer.configurationIntent(app, widget)): ActivityController<WidgetConfigurationActivity> =
        // Nothing is drawn before the style of the app has been read.
        Robolectric.buildActivity(WidgetConfigurationActivity::class.java, intent).setup().also { compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("關閉").fetchSemanticsNodes().isNotEmpty() } }
    private fun assertClosed(activity: Activity, result: Int) {
        assertTrue(activity.isFinishing)
        assertNull("Nothing else opens: the screen below is shown again", Shadows.shadowOf(activity).nextStartedActivity)
        assertEquals(result, Shadows.shadowOf(activity).resultCode)
        assertEquals(widget, Shadows.shadowOf(activity).resultIntent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0))
    }

    @Test fun savingReturnsToWhereTheSettingsWereOpened() {
        val activity = open().get()
        compose.onNodeWithText("儲存並套用").performClick()
        compose.waitUntil(10_000) { activity.isFinishing }
        assertClosed(activity, Activity.RESULT_OK)
    }
    @Test fun closingReturnsToWhereTheSettingsWereOpened() {
        for (close in listOf<(Activity) -> Unit>({ compose.onNodeWithText("取消").performClick() }, { compose.onNodeWithContentDescription("關閉").performClick() },
            { (it as WidgetConfigurationActivity).onBackPressedDispatcher.onBackPressed() })) {
            val controller = open()
            compose.runOnIdle { }
            close(controller.get())
            compose.waitForIdle()
            assertClosed(controller.get(), Activity.RESULT_CANCELED)
            controller.pause().stop().destroy()
        }
    }
    /** Without a number of a widget the settings first ask which one is meant. */
    @Test fun theListOpensTheChosenWidgetAndCloses() {
        val activity = open(Intent(app, WidgetConfigurationActivity::class.java)).get()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("小型", substring = true).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasText("小型", substring = true)).performClick()
        compose.waitForIdle()
        val next = Shadows.shadowOf(activity).nextStartedActivity
        assertEquals(ComponentName(app, WidgetConfigurationActivity::class.java), next.component)
        assertEquals(widget, next.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0))
        assertEquals("In the task of the app, so closing it leads back to the page there", 0, next.flags and Intent.FLAG_ACTIVITY_NEW_TASK)
        assertTrue(activity.isFinishing)
    }

    /** Settings opened by a widget must not end up in the app's own task, where closing them would show the app. */
    @Test fun settingsAreATaskOfTheirOwn() {
        @Suppress("DEPRECATION")
        val info = app.packageManager.getActivityInfo(ComponentName(app, WidgetConfigurationActivity::class.java), PackageManager.GET_META_DATA)
        assertTrue("${info.taskAffinity}", info.taskAffinity.isNullOrEmpty())
        assertNotEquals(0, info.flags and ActivityInfo.FLAG_EXCLUDE_FROM_RECENTS)
    }
}
