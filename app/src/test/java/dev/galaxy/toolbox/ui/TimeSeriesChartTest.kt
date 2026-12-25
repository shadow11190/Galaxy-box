package dev.galaxy.toolbox.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import dev.galaxy.toolbox.ToolboxState
import dev.galaxy.toolbox.model.TimePoint
import dev.galaxy.toolbox.model.recent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** What a finger, TalkBack and another window size do with a curve. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class TimeSeriesChartTest {
    @get:Rule val compose = createComposeRule()
    private val end = 1_795_183_200_000L
    private var now by mutableStateOf(end)
    /** Five minutes from 36 to 39 °C. */
    private var points by mutableStateOf(List(151) { TimePoint(end - 300_000 + it * 2_000L, 36.0 + it * .02) })
    private var language by mutableStateOf(AppLanguage.ZH_TW)
    private var unit by mutableStateOf(TemperatureDisplayUnit.CELSIUS)
    private val scroll = ScrollState(0)
    private val chart get() = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
    private val position get() = chart.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current
    private val moment get() = chart.fetchSemanticsNode().config[SemanticsProperties.StateDescription]
    /** What TalkBack does for "less" and "more" on a slider without steps. */
    private fun move(by: Float) {
        val target = position + by
        chart.performSemanticsAction(SemanticsActions.SetProgress) { it(target) }
    }

    @Composable private fun Page(content: @Composable () -> Unit) = GalaxyBoxTheme(dark = false) {
        CompositionLocalProvider(LocalAppLanguage provides language, LocalTemperatureDisplayUnit provides unit) {
            Column(Modifier.verticalScroll(scroll)) { content(); Spacer(Modifier.height(2_000.dp)) }
        }
    }
    @Composable private fun Trend() = Page { RecentTrend("CPU · 溫度趨勢", points, now, TemperatureQuantity(unit), "無有效溫度樣本", "縱軸：°C · 橫軸：距今時間。失敗或停止輪詢的時段留空，不補 0。") }
    private fun everyText() = compose.onAllNodes(SemanticsMatcher("any") { true }, useUnmergedTree = true).fetchSemanticsNodes().flatMap { node ->
        node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() +
            listOfNotNull(node.config.getOrNull(SemanticsProperties.StateDescription))
    }

    @Test fun aTapShowsTheReadingOfThatMomentAndASecondOneTheWholeRangeAgain() {
        compose.setContent { Trend() }
        val place = chart.getUnclippedBoundsInRoot()
        compose.onNodeWithText("最低 36.0 °C · 最高 39.0 °C").assertIsDisplayed()
        chart.performTouchInput { click(centerRight) }
        compose.onNodeWithText("${temperatureTime(end)} · 39.0 °C").assertIsDisplayed()
        compose.onNodeWithText("最低 36.0 °C · 最高 39.0 °C").assertDoesNotExist()
        assertEquals("the curve stays under the finger", place, chart.getUnclippedBoundsInRoot())
        chart.performTouchInput { click(centerLeft) }
        compose.onNodeWithText("${temperatureTime(end - 300_000)} · 36.0 °C").assertIsDisplayed()
        chart.performTouchInput { click(centerLeft) }
        compose.onNodeWithText("最低 36.0 °C · 最高 39.0 °C").assertIsDisplayed()
    }

    @Test fun aSidewaysDragFollowsTheFingerAndAVerticalOneScrollsThePage() {
        compose.setContent { Trend() }
        chart.performTouchInput { down(center); moveTo(center - Offset(80f, 0f)); moveTo(centerLeft) }
        compose.onNodeWithText("${temperatureTime(end - 300_000)} · 36.0 °C").assertIsDisplayed()
        chart.performTouchInput { moveTo(center); moveTo(centerRight); up() }
        compose.onNodeWithText("${temperatureTime(end)} · 39.0 °C").assertIsDisplayed()
        assertEquals(0, scroll.value)
        chart.performTouchInput { swipeUp() }
        compose.waitForIdle()
        assertTrue("the page can be scrolled with the finger on the curve", scroll.value > 0)
        assertEquals("${temperatureTime(end)}，39.0 °C", moment)
    }

    @Test fun talkBackReadsTheRangeAndStepsFromReadingToReadingAcrossAGap() {
        val from = end - 200_000
        points = List(101) { TimePoint(from + it * 2_000L, 36.0 + it * .02) }.filter { it.atMs !in end - 158_000..end - 102_000 }
        compose.setContent {
            Page { TimeSeriesChart("CPU · 溫度趨勢", "最近 5 分鐘", points, from, end, listOf("−5 分", "−2.5 分", "現在"), TemperatureQuantity(unit), Mint, { temperatureTime(it) }, live = true) }
        }
        chart.assertContentDescriptionEquals("CPU · 溫度趨勢，最近 5 分鐘，最低 36.0 °C，最高 38.0 °C，目前 38.0 °C")
        assertEquals("未選擇時間點", moment)
        assertEquals(1f, position)
        repeat(10) { step ->
            move(-.05f)
            assertEquals("${temperatureTime(end - (step + 1) * 10_000)}，${"%.1f".format(38 - (step + 1) * .1)} °C", moment)
        }
        move(-.05f)
        assertEquals("nothing was read for almost a minute", "${temperatureTime(end - 160_000)}，36.4 °C", moment)
        move(.05f)
        assertEquals("${temperatureTime(end - 100_000)}，37.0 °C", moment)
        repeat(8) { move(-.05f) }
        assertEquals("${temperatureTime(from)}，36.0 °C", moment)
        assertTrue("TalkBack offers both directions as long as neither end is reached exactly", position > 0f)
    }

    @Test fun aChosenMomentIsNotReadOutAgainWithEverySample() {
        compose.setContent { Trend() }
        chart.performTouchInput { click(center) }
        val (chosen, at) = moment to position
        repeat(5) {
            now += 2_000
            points = points.recent(TimePoint(now, 40.0), now)
            compose.waitForIdle()
            assertEquals(chosen, moment)
            assertEquals(at, position)
        }
        chart.assertContentDescriptionEquals("CPU · 溫度趨勢，最近 5 分鐘，最低 36.1 °C，最高 40.0 °C，目前 40.0 °C")
    }

    @Test fun theRangeAndTheMomentSurviveFolding() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent { Trend() }
        compose.onNodeWithText("5 分").assertIsSelected()
        compose.onNodeWithText("15 分").performClick()
        chart.performTouchInput { click(centerLeft) }
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("15 分").assertIsSelected()
        compose.onNodeWithText("${temperatureTime(end - 300_000)} · 36.0 °C").assertIsDisplayed()
        compose.onNodeWithText("1 分").performClick()
        compose.onNodeWithText("最低 38.4 °C · 最高 39.0 °C").assertIsDisplayed()
        assertEquals("the chosen moment is not in the last minute", "未選擇時間點", moment)
    }

    @Test fun anHourShowsJoinedReadingsWithTheirExtremes() {
        points = emptyList()
        repeat(1_800) { val at = end - 3_598_000 + it * 2_000L; points = points.recent(TimePoint(at, if (it == 3) 52.0 else 40.0), at) }
        compose.setContent { Trend() }
        compose.onNodeWithText("最低 40.0 °C · 最高 40.0 °C").assertIsDisplayed()
        compose.onNodeWithText("60 分").performClick()
        compose.onNodeWithText("最低 40.0 °C · 最高 52.0 °C").assertIsDisplayed()
        chart.performTouchInput { click(centerLeft) }
        // The first four samples have become one reading; the last of them was hot.
        val first = points.first()
        assertEquals(4, first.samples)
        compose.onNodeWithText("${temperatureTime(first.middleMs)} · 平均 ${"%.1f".format(first.value)} °C · 最低 40.0 °C · 最高 52.0 °C").assertIsDisplayed()
    }

    @Test fun withoutAReadingTheChoiceStays() {
        points = listOf(TimePoint(end - 400_000, 36.0))
        compose.setContent { Trend() }
        compose.onNodeWithText("無有效溫度樣本").assertIsDisplayed()
        chart.assertDoesNotExist()
        compose.onNodeWithText("15 分").performClick()
        compose.onNodeWithText("無有效溫度樣本").assertDoesNotExist()
        chart.assertContentDescriptionEquals("CPU · 溫度趨勢，最近 15 分鐘，最低 36.0 °C，最高 36.0 °C")
    }

    @Test fun nothingOfItStaysChinese() {
        AppText.install(RuntimeEnvironment.getApplication())
        language = AppLanguage.EN; unit = TemperatureDisplayUnit.FAHRENHEIT
        compose.setContent { Trend() }
        chart.assertContentDescriptionEquals("CPU · Temperature trend, Last 5 minutes, Lowest 96.8 °F, Highest 102.2 °F, Now 102.2 °F")
        compose.onNodeWithText("Lowest 96.8 °F · Highest 102.2 °F").assertIsDisplayed()
        assertEquals("No moment selected", moment)
        chart.performTouchInput { click(centerRight) }
        compose.onNodeWithText("${temperatureTime(end)} · 102.2 °F").assertIsDisplayed()
        for (range in listOf("1 min", "15 min", "60 min", "5 min")) {
            compose.onNodeWithText(range).performClick()
            val left = everyText().filter { text -> text.any { it in '\u4e00'..'\u9fff' } }
            assertEquals(range, emptyList<String>(), left)
        }
    }

    @Test fun theMemoryCurveShowsWhenNothingWasMeasured() {
        // The app was left for a minute.
        fun share(index: Int) = .61 + index * .001
        val readings = List(71) { TimePoint(end - 200_000 + it * 2_000L + if (it > 40) 60_000 else 0, share(it)) }
        var state by mutableStateOf(ToolboxState(history = emptyList(), temperatureNowMs = end))
        compose.setContent { Page { MemoryTrend("記憶體走勢", state) } }
        compose.onNodeWithText("收集樣本中…").assertIsDisplayed()
        state = state.copy(history = readings)
        chart.assertContentDescriptionEquals("記憶體走勢，最近 5 分鐘，最低 61%，最高 68%，目前 68%")
        compose.onNodeWithText("最低 61% · 最高 68%").assertIsDisplayed()
        state = state.copy(temperatureNowMs = end + 7_000)
        chart.assertContentDescriptionEquals("記憶體走勢，最近 5 分鐘，最低 61%，最高 68%")
    }
}
