package dev.galaxy.toolbox.data

import android.app.Application
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import dev.galaxy.toolbox.ui.AppLanguage
import dev.galaxy.toolbox.ui.AppStyle
import dev.galaxy.toolbox.ui.AppText
import dev.galaxy.toolbox.ui.GalaxyBoxTheme
import dev.galaxy.toolbox.ui.LocalAppLanguage
import dev.galaxy.toolbox.widgets.BatteryWidgetProvider
import dev.galaxy.toolbox.widgets.OverviewWidgetProvider
import dev.galaxy.toolbox.widgets.StripWidgetProvider
import dev.galaxy.toolbox.widgets.WidgetBackground
import dev.galaxy.toolbox.widgets.WidgetChooser
import dev.galaxy.toolbox.widgets.WidgetConfigurationActivity
import dev.galaxy.toolbox.widgets.WidgetEditor
import dev.galaxy.toolbox.widgets.WidgetField
import dev.galaxy.toolbox.widgets.WidgetKind
import dev.galaxy.toolbox.widgets.WidgetRenderer
import dev.galaxy.toolbox.widgets.WidgetSettings
import dev.galaxy.toolbox.widgets.WidgetSettingsStore
import dev.galaxy.toolbox.widgets.WidgetTone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

private val app: Application get() = RuntimeEnvironment.getApplication()
private fun language(tag: String?) {
    app.getSharedPreferences("display", 0).edit().run { if (tag == null) remove("language") else putString("language", tag) }.commit()
    AppText.install(app)
}
private const val QUESTION = "要儲存變更嗎？"
private val scrolls = SemanticsMatcher("scrolls") { SemanticsProperties.VerticalScrollAxisRange in it.config }

/** The preview shows every change at once, so nobody expects that a swipe back throws them away. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-420dpi")
class WidgetEditorLeaveTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val id = 41
    private var saved = 0
    private var closed = 0
    private val style = mutableStateOf(AppStyle.MIUIX)

    @Before fun chinese() = language("zh-TW")
    @After fun clear() { language(null); WidgetSettingsStore(app).delete(id) }

    private fun open() = compose.setContent {
        key(style.value) {
            GalaxyBoxTheme(dark = false, style = style.value) {
                CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ZH_TW) { WidgetEditor(id, WidgetKind.WIDE, onSave = { saved++ }, onCancel = { closed++ }) }
            }
        }
    }
    @Suppress("DEPRECATION")
    private fun back() {
        compose.runOnUiThread { ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }?.onBackPressed() ?: compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }
    private fun close() { compose.onNodeWithContentDescription("關閉").performClick(); compose.waitForIdle() }
    private fun asked() = compose.onAllNodesWithText(QUESTION).fetchSemanticsNodes().isNotEmpty()
    private fun tone(name: String) { compose.onAllNodesWithText(name).onFirst().performScrollTo().performClick(); compose.waitForIdle() }

    @Test fun changesAreNotThrownAwayByAccident() {
        open()
        for (each in AppStyle.entries) {
            compose.runOnIdle { style.value = each }
            compose.waitForIdle()
            closed = 0
            tone("深色")
            for (leave in listOf<() -> Unit>(::back, ::close)) {
                leave()
                assertTrue("$each", asked())
                compose.onNodeWithText("繼續編輯").performClick()
                compose.waitForIdle()
                assertFalse("$each", asked())
            }
            compose.onAllNodesWithText("深色").onFirst().assertIsSelected()
            back()
            assertTrue("$each", asked())
            back()
            assertFalse("$each: going back once more only closes the question", asked())
            assertEquals("$each", 0, closed)
            back()
            compose.onNodeWithText("不儲存").performClick()
            compose.waitForIdle()
            assertEquals("$each", 1, closed)
            assertEquals(WidgetSettings.defaults(WidgetKind.WIDE), WidgetSettingsStore(app).load(id, WidgetKind.WIDE))
        }
        assertEquals(0, saved)
    }

    @Test fun theQuestionCanSave() {
        open()
        tone("深色")
        back()
        compose.onAllNodesWithText("儲存並套用").onLast().performClick()
        compose.waitUntil(10_000) { saved == 1 }
        assertEquals(WidgetTone.DARK, WidgetSettingsStore(app).load(id, WidgetKind.WIDE).tone)
        assertEquals(0, closed)
    }

    @Test fun withoutChangesNothingAsks() {
        open()
        // Another size of the preview is remembered with the settings, but it changes nothing on the home screen.
        compose.onNodeWithText("5 × 4").performScrollTo().performClick()
        // What was changed and taken back is no change either.
        tone("深色")
        tone("自動")
        close()
        assertFalse(asked())
        assertEquals(1, closed)
        // Somebody who presses cancel has already decided.
        tone("深色")
        compose.onNodeWithText("取消").performClick()
        compose.waitForIdle()
        assertFalse(asked())
        assertEquals(2, closed)
        tone("自動")
        back()
        assertFalse(asked())
        assertTrue("With nothing to lose Android closes the screen", compose.activity.isFinishing)
    }
}

/** Folding, unfolding and turning the phone build the settings anew. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w425dp-h623dp-420dpi")
class WidgetEditorFoldTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val id = 41

    @Before fun place() {
        language("zh-TW")
        Shadows.shadowOf(AppWidgetManager.getInstance(app)).addBoundWidget(id, AppWidgetProviderInfo().apply { provider = ComponentName(app, OverviewWidgetProvider::class.java) })
    }
    @After fun clear() { language(null); WidgetSettingsStore(app).delete(id) }

    /** Nothing is drawn before the style of the app has been read. */
    private fun waitForScreen() = compose.waitUntil(10_000) { compose.onAllNodesWithText("外觀").fetchSemanticsNodes().isNotEmpty() }
    private fun scrolled() = compose.onAllNodes(scrolls).onFirst().fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()

    @Test fun nothingUnsavedIsLost() {
        val controller = Robolectric.buildActivity(WidgetConfigurationActivity::class.java, WidgetRenderer.configurationIntent(app, id)).setup()
        fun window(size: String) {
            RuntimeEnvironment.setQualifiers("$size-420dpi")
            controller.recreate()
            waitForScreen()
            assertEquals(size.substringAfter("w").substringBefore("dp").toInt(), controller.get().resources.configuration.screenWidthDp)
        }
        waitForScreen()
        compose.onAllNodesWithText("深色").onFirst().performScrollTo().performClick()
        compose.onNodeWithText("強調色").performScrollTo().performClick()
        compose.onNodeWithContentDescription("自訂顏色").performScrollTo().performClick()
        compose.onNodeWithText("#2F7BF6").performScrollTo().performTextReplacement("#12")
        compose.waitForIdle()
        assertTrue(scrolled() > 0f)
        for (size in listOf("w860dp-h608dp", "w608dp-h860dp", "w425dp-h623dp", "w411dp-h420dp")) {
            window(size)
            compose.onNodeWithText("強調色").assertIsSelected()
            compose.onNodeWithText("#12").assertExists("$size: half a color code")
            assertTrue("$size: the place in the list", scrolled() > 0f)
            compose.onAllNodesWithText("深色").onFirst().assertIsSelected()
        }
        controller.get().onBackPressedDispatcher.onBackPressed()
        compose.waitForIdle()
        compose.onNodeWithText(QUESTION).assertExists()
        window("w860dp-h608dp")
        compose.onNodeWithText(QUESTION).assertExists("The question waits for its answer")
        controller.pause().stop().destroy()
    }
}

/** Whatever the window looks like: a picture to judge by, enough room for the settings, and the button that saves them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WidgetEditorRoomTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Before fun chinese() = language("zh-TW")
    @After fun clear() { language(null); RuntimeEnvironment.setFontScale(1f) }

    @Test fun everyWindowHasRoomForTheSettings() {
        val problems = ArrayList<String>()
        for ((width, height) in listOf(411 to 891, 891 to 411, 360 to 640, 425 to 623, 860 to 608, 608 to 860, 690 to 830, 430 to 608, 411 to 420, 360 to 380, 1280 to 800)) for (font in listOf(1f, 2f)) {
            // One pixel is one dp.
            RuntimeEnvironment.setQualifiers("w${width}dp-h${height}dp-mdpi")
            RuntimeEnvironment.setFontScale(font)
            val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
            controller.get().setContent {
                GalaxyBoxTheme(dark = false, style = AppStyle.MIUIX) {
                    CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ZH_TW) { WidgetEditor(41, WidgetKind.OVERVIEW, onSave = {}, onCancel = {}) }
                }
            }
            compose.waitForIdle()
            val list = compose.onAllNodes(scrolls).onFirst().fetchSemanticsNode().boundsInWindow
            val save = compose.onNodeWithText("儲存並套用").fetchSemanticsNode().boundsInWindow
            val where = "$width x $height, font $font: list $list, button $save"
            if (list.height < 150) problems += "$where, few settings in sight"
            val size = compose.onNode(hasText("4 × 3") and isSelectable()).fetchSemanticsNode()
            if (size.positionInWindow.x < list.left || size.positionInWindow.x + size.size.width > list.right) problems += "$where, the chosen size is cut off"
            if (list.left < 240 && list.top < 90) problems += "$where, no room for the preview"
            // The fold of a foldable phone runs through the middle of its large screen.
            if (width >= 800 && list.left < width / 2) problems += "$where, on the fold"
            if (save.top < list.bottom || save.bottom > height || save.height < 40 || save.width < 100) problems += "$where, button out of reach"
            controller.pause().stop().destroy()
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }
}

/** Two widgets of the same kind must be told apart, by ear as well. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-420dpi")
class WidgetChooserTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Before fun place() {
        val widgets = Shadows.shadowOf(AppWidgetManager.getInstance(app))
        for ((id, type) in listOf(51 to BatteryWidgetProvider::class.java, 52 to BatteryWidgetProvider::class.java, 53 to OverviewWidgetProvider::class.java, 54 to StripWidgetProvider::class.java))
            widgets.addBoundWidget(id, AppWidgetProviderInfo().apply { provider = ComponentName(app, type) })
        WidgetSettingsStore(app).save(52, WidgetSettings(background = WidgetBackground.TRANSPARENT, showClock = false, showModel = false, fields = setOf(WidgetField.MEMORY, WidgetField.BATTERY)))
        WidgetSettingsStore(app).save(53, WidgetSettings(background = WidgetBackground.SOLID, fields = setOf(WidgetField.TRAFFIC), showDevices = true))
    }
    @After fun clear() { language(null); (51..54).forEach(WidgetSettingsStore(app)::delete) }

    private fun texts(language: AppLanguage): List<String> {
        language(language.key)
        compose.setContent { GalaxyBoxTheme(dark = false) { CompositionLocalProvider(LocalAppLanguage provides language) { WidgetChooser(onSelect = {}, onClose = {}) } } }
        compose.waitForIdle()
        return compose.onAllNodes(SemanticsMatcher("text") { SemanticsProperties.Text in it.config }, useUnmergedTree = true).fetchSemanticsNodes()
            .flatMap { node -> node.config[SemanticsProperties.Text].map { it.text } }
    }

    @Test fun everyWidgetSaysWhatItShows() {
        val shown = texts(AppLanguage.ZH_TW)
        assertTrue("$shown", shown.containsAll(listOf("第 1 個 · 自動 · 液態玻璃", "第 2 個 · 電量、記憶體 · 無背景", "流量、日期與時鐘、機型、已連線裝置 · 純色背景", "液態玻璃")))
        assertFalse("Numbers only the app needs: $shown", shown.any { " dp" in it || "#" in it })
    }
    @Test fun inEnglishToo() {
        val shown = texts(AppLanguage.EN)
        assertTrue("$shown", shown.containsAll(listOf("No. 1 · Auto · Liquid glass", "No. 2 · Charge level, Memory · No background")))
    }
}
