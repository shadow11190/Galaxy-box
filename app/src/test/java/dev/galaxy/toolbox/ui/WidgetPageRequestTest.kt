package dev.galaxy.toolbox.ui

import android.content.Intent
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.galaxy.toolbox.MainActivity
import dev.galaxy.toolbox.model.HardwareCategory
import dev.galaxy.toolbox.widgets.WidgetRenderer
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

/** The app opens the page a widget asks for, once, and nothing that is running in it gets lost. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class WidgetPageRequestTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val app get() = RuntimeEnvironment.getApplication()
    private lateinit var activity: ActivityController<MainActivity>

    @Before fun chinese() {
        app.getSharedPreferences("display", 0).edit().putString("language", "zh-TW").commit()
        AppText.install(app)
    }
    @After fun close() {
        activity.pause().stop().destroy()
        app.getSharedPreferences("display", 0).edit().remove("language").commit()
    }

    private fun open(page: ToolboxRoute?, change: Intent.() -> Unit = {}) {
        activity = Robolectric.buildActivity(MainActivity::class.java, WidgetRenderer.appIntent(app, page).apply(change)).setup()
        compose.waitForIdle()
    }
    private fun assertPage(index: Int) { compose.onNodeWithTag("navigation-page-$index").assertIsSelected() }
    private fun assertCategory(category: HardwareCategory) { compose.onNode(hasText(category.title) and isSelectable()).assertIsSelected() }

    @Test fun aStartedAppShowsThePageAndKeepsItWhenTheScreenIsBuiltAnew() {
        open(ToolboxRoute(1, HardwareCategory.MEMORY))
        assertPage(1); assertCategory(HardwareCategory.MEMORY)
        compose.onNodeWithTag("navigation-page-2").performClick()
        compose.waitForIdle()
        activity.recreate()
        compose.waitForIdle()
        assertPage(2)
    }

    @Test fun anOpenAppChangesToThePageOnce() {
        open(null)
        assertPage(0)
        compose.onNodeWithTag("navigation-page-4").performClick()
        for (page in listOf(ToolboxRoute(1, HardwareCategory.THERMAL), ToolboxRoute(2, HardwareCategory.CPU), ToolboxRoute(1, HardwareCategory.AUDIO), ToolboxRoute(1, HardwareCategory.AUDIO))) {
            activity.newIntent(WidgetRenderer.appIntent(app, page))
            compose.waitForIdle()
            assertPage(page.page)
            if (page.page == 1) assertCategory(page.hardwareCategory)
            // The same value can be tapped again after somebody went elsewhere.
            compose.onNodeWithTag("navigation-page-3").performClick()
            compose.waitForIdle()
            assertPage(3)
        }
        activity.recreate()
        compose.waitForIdle()
        assertPage(3)
        // Tapping the clock only brings the app back.
        activity.newIntent(WidgetRenderer.appIntent(app, null))
        compose.waitForIdle()
        assertPage(3)
    }

    @Test fun aRunningTestStaysInFront() {
        open(null)
        compose.onNodeWithTag("navigation-page-4").performClick()
        fun shown(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        compose.waitUntil(20_000) { shown("系統軟體") }
        compose.onNodeWithText("系統軟體").performClick()
        compose.waitUntil(5_000) { shown("系統回報") }
        activity.newIntent(WidgetRenderer.appIntent(app, ToolboxRoute(2, HardwareCategory.CPU)))
        compose.waitForIdle()
        assertTrue("The check is still open", shown("系統回報"))
        assertPage(2)
    }

    /** Any app may send any text, and Android sends the old one again when the app is opened from the recent ones. */
    @Test fun wrongAndOldRequestsAreIgnored() {
        open(null) { putExtra(MainActivity.EXTRA_PAGE, "9/NOTHING") }
        assertPage(0)
        activity.pause().stop().destroy()
        open(ToolboxRoute(2, HardwareCategory.CPU)) { addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) }
        assertPage(0)
    }
}
