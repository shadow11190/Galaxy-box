package dev.galaxy.toolbox.ui

import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import dev.galaxy.toolbox.model.ChargingPoint
import dev.galaxy.toolbox.model.ChargingPowerReading
import dev.galaxy.toolbox.model.ChargingTestResult
import dev.galaxy.toolbox.model.ChargingTestState
import dev.galaxy.toolbox.model.addReading
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/** The curve of a test, and what can be done with the records of earlier ones. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class ChargingTestCardTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = RuntimeEnvironment.getApplication()
    private val started = 1_795_179_600_000L
    private val record = ChargingTestResult(started, 62_000, 32, 18.2, 640_000.0, 60_000, 41, 43, true,
        List(32) { ChargingPoint(it * 2_000L, 18.0 - it * .5) })
    private val old = ChargingTestResult(started - 86_400_000, 62_000, 32, 9.5, 320_000.0, 60_000, 20, 22)
    private var test by mutableStateOf(ChargingTestState(history = listOf(record, old)))
    private var language by mutableStateOf(AppLanguage.ZH_TW)
    private val deleted = mutableListOf<Long>()
    private val chart get() = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
    private fun stamp(result: ChargingTestResult) = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.forLanguageTag(language.key)).format(Date(result.startedAt))
    private fun press(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()

    @Composable private fun Card() = GalaxyBoxTheme(dark = false) {
        CompositionLocalProvider(LocalAppLanguage provides language) {
            Column(Modifier.verticalScroll(rememberScrollState())) { ChargingTestCard(test, {}, {}) { deleted += it } }
        }
    }

    @Test fun theRunningTestShowsItsNewestReadingAndItsWholeCurve() {
        test = ChargingTestState(active = true, result = ChargingTestResult(startedAt = 1))
        compose.setContent { Card() }
        compose.onNodeWithText("等待有效功率樣本。").assertExists()
        // Twenty minutes, long after the first readings have been joined; the newest reading differs from the ones before.
        repeat(601) { index -> test = test.addReading(ChargingPowerReading(if (index == 600) 1_000_000 else 5_000_000 - index * 5_000, 4_000), index * 2_000L) }
        compose.onNodeWithText("+4.0 W").assertExists()
        assertTrue("${test.points.size}", test.points.size <= ChargingTestState.CURVE_POINTS)
        chart.assertContentDescriptionEquals("電池淨功率趨勢，檢測時間 20:00，最低 +4.0 W，最高 +20.0 W，目前 +4.0 W")
        chart.performScrollTo().performTouchInput { click(centerLeft) }
        compose.onNodeWithText("開始後 0:0", substring = true).assertExists()
        compose.onNodeWithText("最低 +4.0 W", substring = true).assertDoesNotExist()
        // The next test begins with a curve of its own.
        test = test.copy(result = ChargingTestResult(startedAt = 2), points = record.points)
        chart.assert(hasStateDescription("未選擇時間點"))
    }

    @Test fun aRecordShowsItsCurveAndOlderOnesOnlyTheirFigures() {
        compose.setContent { Card() }
        press("查看充電紀錄")
        press(stamp(record))
        chart.assertContentDescriptionEquals("電池淨功率趨勢，檢測時間 1:02，最低 +2.5 W，最高 +18.0 W")
        compose.onNodeWithText("+18.2 W").assertExists()
        press(stamp(old))
        chart.assertDoesNotExist()
        compose.onNodeWithText("+9.5 W").assertExists()
        compose.onNodeWithText("分享").assertExists()
    }

    @Test fun aRecordIsSharedAsText() {
        compose.setContent { Card() }
        press("查看充電紀錄")
        press(stamp(record))
        press("分享")
        val chooser = shadowOf(app).nextStartedActivity
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        @Suppress("DEPRECATION") val send = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals(Intent.ACTION_SEND, send.action)
        assertEquals("text/plain", send.type)
        val text = send.getStringExtra(Intent.EXTRA_TEXT)!!
        val lines = text.lines()
        assertEquals("Galaxy Box · 充電檢測", lines.first())
        assertTrue(text, lines[1].endsWith(stamp(record)))
        for (line in listOf("平均功率：+10.7 W", "峰值功率：+18.2 W", "估計淨充入能量：+0.178 Wh", "檢測時間：00:01:02", "電量變化：41% → 43%", "有效樣本：32", "此紀錄包含估算電壓。"))
            assertTrue("$line in\n$text", line in lines)
    }

    @Test fun theSharedTextIsTranslated() {
        AppText.install(app)
        val text = chargingRecordText(record, "Dec 24, 2026, 6:00 PM", AppLanguage.EN)
        assertTrue(text, text.none { it in '\u4e00'..'\u9fff' || it == '：' })
        assertTrue(text, "Test duration: 00:01:02" in text.lines())
        val simplified = chargingRecordText(record, "", AppLanguage.ZH_CN)
        assertTrue(simplified, "估算净充入能量：+0.178 Wh" in simplified.lines())
    }

    @Test fun deletingAsksFirstEvenAfterFolding() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent { Card() }
        press("查看充電紀錄")
        press(stamp(old))
        press("刪除")
        compose.onNodeWithText("要刪除這筆充電紀錄嗎？").assertExists()
        press("取消")
        compose.onNodeWithText("要刪除這筆充電紀錄嗎？").assertDoesNotExist()
        press("刪除")
        assertTrue(deleted.isEmpty())
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("要刪除這筆充電紀錄嗎？").assertExists()
        press("刪除")
        assertEquals(listOf(old.startedAt), deleted)
        test = test.copy(history = listOf(record))
        compose.onNodeWithText(stamp(old)).assertDoesNotExist()
        compose.onNodeWithText("要刪除這筆充電紀錄嗎？").assertDoesNotExist()
        press(stamp(record))
        compose.onNodeWithText("要刪除這筆充電紀錄嗎？").assertDoesNotExist()
    }
}
