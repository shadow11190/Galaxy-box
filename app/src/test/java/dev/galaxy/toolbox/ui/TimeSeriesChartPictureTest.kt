package dev.galaxy.toolbox.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.galaxy.toolbox.ToolboxState
import dev.galaxy.toolbox.model.ChargingPoint
import dev.galaxy.toolbox.model.ChargingTestResult
import dev.galaxy.toolbox.model.ChargingTestState
import dev.galaxy.toolbox.model.TimePoint
import dev.galaxy.toolbox.model.recent
import dev.galaxy.toolbox.model.within
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import top.yukonga.miuix.kmp.squircle.LocalSquircleEnabled
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.sin

/** The three curves of the app at every width, in both styles and with large letters: nothing is cut off, and pictures to look at. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w900dp-h3600dp-hdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TimeSeriesChartPictureTest {
    private data class Case(val name: String, val width: Int, val font: Float, val style: AppStyle, val dark: Boolean,
        val language: AppLanguage = AppLanguage.ZH_TW, val range: Int = 5, val record: Boolean = false)

    @get:Rule val compose = createComposeRule()
    private val end = 1_795_183_200_000L
    private val temperatures = series { if (it in 1_640..1_669) null else 41.0 + 4.5 * sin(it / 160.0) + .7 * sin(it / 9.0) + if (it == 1_300) 9 else 0 }
    private val memory = series { if (it in 1_700..1_729) null else .66 + .04 * sin(it / 70.0) }
    private val charging = List(1_200) { ChargingPoint(it * 2_000L, if (it in 700..760) null else if (it > 1_120) -2.4 + .4 * sin(it / 3.0) else 21.0 - it * .013 + 1.4 * sin(it / 15.0)) }
        .within(ChargingTestState.CURVE_POINTS)
    private val record = ChargingTestResult(end - 5_000_000, 2_398_000, 1_139, 22.4, 26_000_000.0, 2_274_000, 21, 46, true, charging)

    private fun series(value: (Int) -> Double?): List<TimePoint> {
        var points = emptyList<TimePoint>()
        repeat(1_800) { val at = end - 3_598_000 + it * 2_000L; points = points.recent(TimePoint(at, value(it)), at) }
        return points
    }

    @Test fun phones() = look(
        Case("phone-classic-light", 360, 1f, AppStyle.LIQUID_GLASS, false),
        Case("phone-classic-dark-large", 360, 2f, AppStyle.LIQUID_GLASS, true, range = 15),
        Case("phone-miuix-dark", 411, 1f, AppStyle.MIUIX, true, range = 60),
        Case("phone-miuix-light-large", 300, 2f, AppStyle.MIUIX, false),
    )

    @Test fun unfolded() = look(
        Case("unfolded-classic-light-en", 860, 1f, AppStyle.LIQUID_GLASS, false, AppLanguage.EN, 60),
        Case("unfolded-miuix-dark-large", 860, 2f, AppStyle.MIUIX, true, range = 15),
        Case("narrow-classic-light-en-large", 300, 2f, AppStyle.LIQUID_GLASS, false, AppLanguage.EN, 1),
    )

    @Test fun records() = look(
        Case("record-classic-light", 360, 1f, AppStyle.LIQUID_GLASS, false, record = true),
        Case("record-miuix-dark-large", 300, 2f, AppStyle.MIUIX, true, record = true),
    )

    private fun look(vararg cases: Case) {
        AppText.install(RuntimeEnvironment.getApplication())
        var case by mutableStateOf(cases.first())
        lateinit var view: View
        compose.setContent {
            val here = LocalView.current
            SideEffect { view = here }
            key(case) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, case.font), LocalAppLanguage provides case.language) {
                    GalaxyBoxTheme(dark = case.dark, style = case.style) {
                        // The simulated phone does not know the shader MIUIX draws its corners with.
                        CompositionLocalProvider(LocalSquircleEnabled provides false) { Cards(case) }
                    }
                }
            }
        }
        for (next in cases) {
            compose.runOnIdle { case = next }
            if (next.record) openRecord(asked = next.font > 1) else chooseMoments(next)
            compose.waitForIdle()
            assertEquals(next.name, emptyList<String>(), cut())
            save(next, view)
        }
    }

    private fun chooseMoments(case: Case) {
        // The first of the two charts with a choice; the memory stays at its five minutes.
        compose.onAllNodesWithText(AppText.translate("${case.range} 分", case.language)).onFirst().performClick()
        val charts = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
        charts.assertCountEquals(3)
        charts[0].performTouchInput { click(center) }
        charts[2].performTouchInput { click(centerLeft + Offset(width * .4f, 0f)) }
    }

    private fun openRecord(asked: Boolean) {
        compose.onNodeWithText("查看充電紀錄").performClick()
        val stamp = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.forLanguageTag(AppLanguage.ZH_TW.key)).format(Date(record.startedAt))
        compose.onNodeWithText(stamp).performClick()
        if (asked) compose.onNodeWithText("刪除").performClick()
    }

    @Composable private fun Cards(case: Case) {
        Column(Modifier.width(case.width.dp).background(GalaxyPalette.background).testTag("cards").padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (case.record) ChargingTestCard(ChargingTestState(history = listOf(record)), {}, {}) else {
                InfoCard("溫度摘要") {
                    RecentTrend("CPU · 溫度趨勢", temperatures, end, TemperatureQuantity(LocalTemperatureDisplayUnit.current), "無有效溫度樣本",
                        "縱軸：°C · 橫軸：距今時間。失敗或停止輪詢的時段留空，不補 0。")
                }
                InfoCard("記憶體走勢") { MemoryTrend("記憶體走勢", ToolboxState(history = memory, temperatureNowMs = end)) }
                ChargingTestCard(ChargingTestState(result = record, points = charging, message = "檢測已結束。", history = listOf(record)), {}, {})
            }
        }
    }

    /** Texts that do not fit where they stand. What is drawn on the canvas has to be looked at. */
    private fun cut(): List<String> {
        val texts = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes()
        assertTrue("${texts.size} texts", texts.size > 15)
        return texts.mapNotNull { node ->
            val results = ArrayList<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
            results.firstOrNull()?.takeIf { text -> text.multiParagraph.didExceedMaxLines || text.multiParagraph.height > text.size.height + 1 || text.breaksWord() ||
                (0 until text.lineCount).any { text.isLineEllipsized(it) || text.getLineRight(it) - text.getLineLeft(it) > text.size.width + 1 } }?.let { "'${it.layoutInput.text}' in ${it.size}" }
        }
    }

    /** A line that ends in the middle of an English word, like "Charg-e level". */
    private fun TextLayoutResult.breaksWord() = (1 until lineCount).any {
        val at = getLineStart(it)
        fun letter(index: Int) = layoutInput.text[index].let { sign -> sign in 'a'..'z' || sign in 'A'..'Z' }
        letter(at - 1) && letter(at)
    }

    private fun save(case: Case, view: View) {
        val size = compose.onNodeWithTag("cards").fetchSemanticsNode().size
        val whole = compose.runOnIdle { Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) } }
        assertTrue("${size.height} fits into ${whole.height}", size.height <= whole.height)
        val file = File("build/reports/visual-checks/charts-${case.name}.png")
        file.parentFile?.mkdirs()
        file.outputStream().use { Bitmap.createBitmap(whole, 0, 0, size.width, size.height).compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
