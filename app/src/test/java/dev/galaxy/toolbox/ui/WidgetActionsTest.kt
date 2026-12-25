package dev.galaxy.toolbox.ui

import android.app.ActivityManager
import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.Lifecycle
import dev.galaxy.toolbox.widgets.WidgetEditor
import dev.galaxy.toolbox.widgets.WidgetKind
import dev.galaxy.toolbox.widgets.WidgetUpdates
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAppWidgetManager
import org.robolectric.shadows.ShadowBuild

private const val CONFIRM = "請在桌面啟動器的視窗中確認新增。"
private const val BY_HAND = "請長按桌面空白處 → 小工具 → Galaxy Box，再選擇樣式。"
private const val ADDED = "已加入。長按小工具可以調整設定。"
private const val EDIT = "設定已加入的小工具"
private const val SLEEP = "開啟永不休眠清單"
private const val DETAILS = "開啟 App 設定"

/** The card of the overview that puts widgets on the home screen, and what it says about them afterwards. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-420dpi")
class WidgetActionsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val app: Application get() = RuntimeEnvironment.getApplication()
    /** Every activity asks a widget manager of its own. */
    private val widgets: ShadowAppWidgetManager get() = Shadows.shadowOf(AppWidgetManager.getInstance(compose.activity))

    @Before fun chinese() = language("zh-TW")
    @After fun clear() = language(null)
    private fun language(tag: String?) {
        app.getSharedPreferences("display", 0).edit().run { if (tag == null) remove("language") else putString("language", tag) }.commit()
        AppText.install(app)
    }
    private fun open(style: AppStyle = AppStyle.MIUIX, content: @Composable () -> Unit = { Column(Modifier.verticalScroll(rememberScrollState())) { WidgetActionsCard() } }) {
        compose.setContent { GalaxyBoxTheme(dark = false, style = style) { CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ZH_TW, content = content) } }
        compose.waitForIdle()
    }
    private fun shows(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    private fun place(id: Int) = widgets.bindAppWidgetId(id, WidgetUpdates.component(app, WidgetKind.ROW))
    /** The test version of Android adds every widget at once. */
    private fun refuse() = (ShadowAppWidgetManager::class.java.getDeclaredField("widgetInfos").apply { isAccessible = true }.get(widgets) as MutableMap<*, *>).clear()
    /** A tap on the first picture. */
    private fun ask(answer: String) {
        compose.onAllNodes(SemanticsMatcher("adds a widget") { it.config.getOrNull(SemanticsActions.OnClick)?.label == "加入桌面" }).onFirst().performScrollTo().performClick()
        compose.waitUntil(20_000) { shows(answer) }
    }
    /** The home screen, or another app, covers this one. [meanwhile] happens there. */
    private fun leave(meanwhile: () -> Unit = {}) {
        compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        compose.waitForIdle()
        meanwhile()
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForIdle()
    }

    @Test fun theRequestEndsWithTheAnswer() {
        widgets.setRequestPinAppWidgetSupported(true)
        open()
        assertFalse("There is nothing to be set up yet", shows(EDIT))
        ask(CONFIRM)
        assertTrue("Screen readers say it by themselves", compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
            .fetchSemanticsNodes().single().config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == CONFIRM })
        leave(::refuse)
        compose.mainClock.advanceTimeBy(3_000)
        compose.waitForIdle()
        assertFalse("Nobody waits for an answer any more", shows(CONFIRM))
        assertFalse(shows(ADDED))
        assertFalse(shows(EDIT))
        ask(CONFIRM)
        leave()
        assertTrue(shows(ADDED))
        assertFalse(shows(CONFIRM))
        assertTrue(shows(EDIT))
        leave()
        assertFalse("This is no news later on", shows(ADDED))
        assertTrue(shows(EDIT))
    }

    @Test fun theHomeScreenMayNeedAMoment() {
        widgets.setRequestPinAppWidgetSupported(true)
        open()
        ask(CONFIRM)
        leave(::refuse)
        assertTrue(shows(CONFIRM))
        place(71)
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
        assertTrue(shows(ADDED))
        assertTrue(shows(EDIT))
    }

    /** Some home screens only let people add widgets by hand. The way there is long enough to be looked at twice. */
    @Test fun theWayByHandStaysUntilItHasBeenGone() {
        widgets.setRequestPinAppWidgetSupported(false)
        open()
        ask(BY_HAND)
        leave()
        compose.mainClock.advanceTimeBy(3_000)
        compose.waitForIdle()
        assertTrue(shows(BY_HAND))
        leave { place(71) }
        assertTrue(shows(ADDED))
        assertFalse(shows(BY_HAND))
        leave(::refuse)
        assertFalse("The last widget is gone again", shows(EDIT))
    }

    /** Phones of Samsung put apps to sleep that nobody opens, and people who look at widgets seldom do. */
    @Test fun aSamsungPhoneIsToldNotToPutTheAppToSleep() {
        ShadowBuild.setManufacturer("samsung")
        open()
        assertFalse("Without widgets this does not matter", shows(SLEEP))
        leave { place(71) }
        compose.onNodeWithText(SLEEP).performScrollTo().assertIsDisplayed().performClick()
        val list = Shadows.shadowOf(compose.activity).nextStartedActivity
        assertEquals("com.samsung.android.sm.ACTION_OPEN_CHECKABLE_LISTACTIVITY", list.action)
        assertEquals("com.samsung.android.lool", list.`package`)
        assertEquals(2, list.getIntExtra("activity_type", -1))
        // A phone that does not know this list opens the page of the app.
        val page = ComponentName("com.android.settings", "Details")
        Shadows.shadowOf(app.packageManager).run {
            addActivityIfNotPresent(page)
            addIntentFilterForActivity(page, IntentFilter(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply { addCategory(Intent.CATEGORY_DEFAULT); addDataScheme("package") })
        }
        Shadows.shadowOf(app).checkActivities(true)
        compose.onNodeWithText(SLEEP).performClick()
        val details = Shadows.shadowOf(compose.activity).nextStartedActivity
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, details.action)
        assertEquals("package:${app.packageName}", details.dataString)
    }

    @Test fun otherPhonesDoNotNeedThis() {
        ShadowBuild.setManufacturer("Google")
        open()
        leave { place(71) }
        assertTrue(shows(EDIT))
        assertFalse(shows(SLEEP))
        assertFalse(shows(DETAILS))
    }

    private fun restrict(on: Boolean) = Shadows.shadowOf(compose.activity.getSystemService(ActivityManager::class.java)).setBackgroundRestricted(on)
    private fun restriction(style: AppStyle, content: (@Composable () -> Unit)? = null) {
        ShadowBuild.setManufacturer("samsung")
        restrict(true)
        if (content == null) open(style) else open(style, content)
        assertFalse("One reason at a time", shows(SLEEP))
        compose.onNodeWithText(DETAILS).performScrollTo().assertIsDisplayed().performClick()
        val details = Shadows.shadowOf(compose.activity).nextStartedActivity
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, details.action)
        assertEquals("package:${app.packageName}", details.dataString)
        leave { restrict(false) }
        assertFalse("$style: seen when somebody returns", shows(DETAILS))
        assertNull(Shadows.shadowOf(compose.activity).nextStartedActivity)
    }
    @Test fun aRestrictionIsNamed() = restriction(AppStyle.MIUIX)
    @Test fun aRestrictionIsNamedInTheClassicStyle() = restriction(AppStyle.LIQUID_GLASS)
    @Test fun theSettingsOfAWidgetNameItToo() = restriction(AppStyle.MIUIX) { WidgetEditor(41, WidgetKind.ROW, onSave = {}, onCancel = {}) }
}
