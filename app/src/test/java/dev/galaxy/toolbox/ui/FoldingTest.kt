package dev.galaxy.toolbox.ui

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.test.core.app.ActivityScenario
import dev.galaxy.toolbox.R
import dev.galaxy.toolbox.diagnostics.DeviceTest
import dev.galaxy.toolbox.widgets.OverviewWidgetProvider
import dev.galaxy.toolbox.widgets.WidgetConfigurationActivity
import dev.galaxy.toolbox.widgets.WidgetRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Opening and closing a foldable gives the running app another size; when dark mode changes with it or the system had ended the
 * app, the screen starts anew as well. Nothing the person was doing may be lost either way.
 */
@RunWith(ParameterizedRobolectricTestRunner::class) @Config(sdk = [34]) @GraphicsMode(GraphicsMode.Mode.NATIVE)
class FoldingTest internal constructor(private val case: WindowCase, private val anew: Boolean) : AppWindows() {
    companion object {
        private val outer = TestWindows.foldables.first { it.name == "wide-outer" }
        private val inner = TestWindows.foldables.first { it.name == "wide-inner" }
        private val turned = TestWindows.foldables.first { it.name == "wide-inner-turned" }
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-anew-{1}")
        fun cases() = AppStyle.entries.flatMap { style -> listOf(false, true).map { arrayOf<Any>(WindowCase(outer, style, false), it) } }
    }

    private fun shown(text: String) = assertTrue("missing after folding: $text", rule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty())
    private fun displayed(text: String) = rule.onNodeWithText(text).assertIsDisplayed()
    private fun selected(tab: String) = rule.onAllNodes(hasText(tab) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)).fetchSemanticsNodes()
        .any { it.config.getOrNull(SemanticsProperties.Selected) == true }
    /** Below on the outer screen, at the side of the open one. */
    private fun barAtSide(): Boolean {
        val places = listOf("總覽", "檢測").map { name -> rule.onAllNodes(hasText(name) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).onFirst().fetchSemanticsNode().boundsInRoot }
        return places[0].left == places[1].left
    }
    private fun Screen.open() { become(inner, anew) }
    private fun Screen.close() { become(outer, anew) }
    /** What is open in a window of its own stays open, and only once. */
    private fun Screen.windowsStay() { val before = windows(); open(); assertEquals(before, windows()); close(); assertEquals(before, windows()) }

    @Test fun pageCategoryAndPlaceAreKept() = inApp(case) {
        tab("硬體"); category("溫度"); reveal("cpu-0-1"); assertTrue(!barAtSide())
        open(); look("folding-open")
        assertTrue(barAtSide()); assertTrue(selected("硬體")); assertTrue(selected("溫度")); shown("cpu-0-1")
        close(); look("folding-closed")
        assertTrue(!barAtSide()); assertTrue(selected("硬體")); shown("cpu-0-1")
    }
    /** Phones with a sensor for every block of the chip fill many screens; two columns must not count them differently. */
    @Test fun placeInALongListIsKept() = inApp(case) {
        sample = { SampleDevice.state(sensors = 60) }; fill(); settle()
        tab("硬體"); category("溫度"); reveal("cpu-9-41"); look("long")
        open(); displayed("cpu-9-41"); look("long-inner")
        close(); displayed("cpu-9-41"); look("long-outer")
    }
    /** The page changes between one and two columns each time. What is chosen in a card belongs to the card. */
    @Test fun choicesInsideACardAreKept() = inApp(case) {
        tab("硬體"); category("溫度"); reveal("SoC 相關測點最高溫"); click(hasText("SoC 相關測點最高溫")); click(hasText("15 分"))
        listOf(inner, turned, inner, outer).forEach { window ->
            become(window, anew); reveal("溫度摘要"); shown("SoC · 溫度趨勢")
            assertTrue("the chart is back on 5 minutes in ${window.name}", selected("15 分"))
        }
    }
    @Test fun sheetOpenedFromACardStaysOpen() = inApp(case) {
        tab("硬體"); category("溫度"); button("查看 SoC 來源與讀取狀態"); shown("SoC 來源診斷")
        val before = windows()
        listOf(inner, turned, inner, outer).forEach { window ->
            become(window, anew); assertEquals(window.name, before, windows()); shown("SoC 來源診斷")
        }
        look("folding-sheet")
    }
    /** On the open screen the card stands beside the first ones, on the outer screen far below them and out of sight. */
    @Test fun sheetStaysOpenWithoutRoomForItsCard() = inApp(case) {
        assumeFalse("a screen that starts anew has only the cards in sight", anew)
        open(); reveal("溫度摘要"); toStart()
        val card = hasText("查看 SoC 來源與讀取狀態") and hasClickAction()
        assertTrue("composed beside the first cards", rule.onAllNodes(card).fetchSemanticsNodes().isNotEmpty())
        rule.onAllNodes(card).onFirst().performSemanticsAction(SemanticsActions.OnClick); settle()
        val before = windows(); shown("SoC 來源診斷")
        close(); assertEquals(before, windows()); shown("SoC 來源診斷")
    }
    /** The page goes on with the card it began with, also when that one stands in the second column and the first column is further on. */
    @Test fun cardOfTheSecondColumnKeepsItsPlace() = inApp(case) {
        open()
        rule.onAllNodesWithTag("app-scroll-content").onFirst().performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 580 * 1.5f) }; settle()
        fun place() = rule.onAllNodes(hasText("查看 SoC 來源與讀取狀態")).onFirst().fetchSemanticsNode().positionInRoot.y / 1.5f
        val before = place(); look("folding-second")
        close(); look("folding-second-closed"); assertEquals(before, place(), 60f)
    }
    @Test fun settingsStayOpen() = inApp(case) { button("設定"); val title = "外觀"; shown(title); open(); shown(title); close(); shown(title) }
    @Test fun openedReadingStaysOpen() = inApp(case) { tab("硬體"); reveal("SoC 原始型號"); button("SoC 原始型號"); windowsStay() }
    @Test fun openedTemperatureStaysOpen() = inApp(case) { tab("硬體"); category("溫度"); reveal("cpu-0-1"); button("cpu-0-1"); windowsStay() }
    @Test fun aboutStaysOpen() = inApp(case) { button("關於本應用"); val before = windows(); open(); assertEquals(before, windows()) }
    @Test fun queueOfTestsGoesOn() = inApp(case) {
        tab("檢測"); reveal("逐項檢查全部", part = true); click(hasText("逐項檢查全部", substring = true))
        shown(DeviceTest.SYSTEM.title); click(hasText("我確認正常")); open()
        assertTrue(rule.onAllNodes(hasText(DeviceTest.BATTERY.title)).fetchSemanticsNodes().isNotEmpty()); shown("我確認正常")
    }
    @Test fun fullScreenColorCheckGoesOn() = inApp(case) {
        tab("檢測"); reveal(DeviceTest.DISPLAY.title); button(DeviceTest.DISPLAY.title); button("開始全螢幕檢查")
        open(); assertTrue("back on the first page of the test", rule.onAllNodes(hasText("開始全螢幕檢查")).fetchSemanticsNodes().isEmpty())
    }
    /** Unlike the app, this page always starts again when the phone is opened or closed. */
    @Test fun unsavedWidgetChangesAreKept() {
        prepare(case)
        val widgets = shadowOf(AppWidgetManager.getInstance(app))
        val id = widgets.createWidget(OverviewWidgetProvider::class.java, R.layout.widget_loading)
        widgets.addBoundWidget(id, AppWidgetProviderInfo().apply { provider = ComponentName(app, OverviewWidgetProvider::class.java) })
        ActivityScenario.launch<WidgetConfigurationActivity>(WidgetRenderer.configurationIntent(app, id)).use { scenario ->
            Screen(case, scenario).apply {
                settle()
                fun clock() = rule.onAllNodes(hasText("日期與時鐘") and hasClickAction()).onFirst().fetchSemanticsNode().config
                    .let { it.getOrNull(SemanticsProperties.Selected)?.toString() ?: it.getOrNull(SemanticsProperties.ToggleableState)?.toString() }
                button("自選") // Before that the widget chooses by itself and offers no parts.
                val stored = clock()
                button("日期與時鐘"); val changed = clock()
                assertNotEquals(stored, changed)
                become(inner, anew = true); assertEquals(changed, clock())
                become(outer, anew = true); assertEquals(changed, clock())
            }
        }
    }
    @Test fun filmAssistantStaysOpen() = inApp(case) {
        tab("檢測"); reveal("開啟貼膜輔助"); button("開啟貼膜輔助"); open()
        assertTrue(rule.onAllNodesWithTag("film-preview").fetchSemanticsNodes().isNotEmpty())
    }
}