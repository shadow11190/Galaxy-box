package dev.galaxy.toolbox.ui

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.galaxy.toolbox.data.DeviceTestHistory
import dev.galaxy.toolbox.data.TestVerdict
import dev.galaxy.toolbox.diagnostics.DeviceTest
import dev.galaxy.toolbox.diagnostics.TestCapabilities
import dev.galaxy.toolbox.diagnostics.TestCatalogue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DeviceTestResultsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val phone by lazy { PhonePage(rule) }
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private var time = 1_790_000_000_000L
    private fun results(version: String = "0.7.7") = DeviceTestResults(DeviceTestHistory(context), version) { time }

    @Test fun verdictsAndTheRestOfAnInterruptedRunOutliveTheApp() {
        val run = listOf(DeviceTest.DISPLAY, DeviceTest.TOUCH, DeviceTest.SPEAKER)
        results().apply {
            begin(run)
            record(DeviceTest.DISPLAY, TestVerdict.NORMAL)
            record(DeviceTest.TOUCH, TestVerdict.SKIPPED)
        }
        val later = results()
        assertEquals(listOf(DeviceTest.SPEAKER), later.unfinished)
        assertEquals(TestVerdict.NORMAL, later.latest[DeviceTest.DISPLAY]?.verdict)
        assertEquals("0.7.7", later.latest[DeviceTest.DISPLAY]?.version)
        time += 1000
        later.record(DeviceTest.DISPLAY, TestVerdict.PROBLEM)
        assertEquals("the newest verdict counts, the older one is kept", TestVerdict.PROBLEM, results().latest[DeviceTest.DISPLAY]?.verdict)
        assertEquals(3, results().records.size)
        later.record(DeviceTest.SPEAKER, TestVerdict.NORMAL)
        assertTrue(results().unfinished.isEmpty())
        later.clear()
        assertTrue(results().records.isEmpty())
    }

    @Test fun oneTestAloneLeavesNothingToContinue() {
        results().apply { begin(listOf(DeviceTest.NFC)) }
        assertTrue(results().unfinished.isEmpty())
        // Judging one of them from the grid counts for the run as well.
        results().apply { begin(listOf(DeviceTest.NFC, DeviceTest.KEYS)); begin(listOf(DeviceTest.KEYS)); record(DeviceTest.KEYS, TestVerdict.NORMAL) }
        assertEquals(listOf(DeviceTest.NFC), results().unfinished)
    }

    @Test fun damagedOrUnknownEntriesDoNotHideTheOthers() {
        context.getSharedPreferences("device_tests", 0).edit().putString("history",
            """[{"test":"TELEPATHY","result":"NORMAL","time":1,"model":"a","version":"b"},{"test":"NFC"},{"test":"KEYS","result":"PROBLEM","time":2,"model":"a","version":"b"}]""")
            .putString("unfinished", "TELEPATHY,NFC").commit()
        assertEquals(listOf(DeviceTest.KEYS), DeviceTestHistory(context).read().map { it.test })
        assertEquals(listOf(DeviceTest.NFC), DeviceTestHistory(context).unfinished)
        context.getSharedPreferences("device_tests", 0).edit().putString("history", "{").commit()
        assertTrue(DeviceTestHistory(context).read().isEmpty())
    }

    @Test fun summaryNamesDayPhoneVersionAndEveryVerdict() {
        val zone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        try {
            AppText.install(context)
            results("0.7.6").record(DeviceTest.KEYS, TestVerdict.PROBLEM)
            time += 86_400_000L * 40
            results().apply { record(DeviceTest.NFC, TestVerdict.NORMAL); record(DeviceTest.KEYS, TestVerdict.SKIPPED) }
            val days = deviceTestDays(results().records, Locale.ENGLISH)
            assertEquals(2, days.size)
            assertTrue(days[0].title, days[0].title.contains(android.os.Build.MODEL) && days[0].title.endsWith("Galaxy Box 0.7.7"))
            assertTrue(days[1].title, days[1].title.contains("2026") && days[1].title.endsWith("Galaxy Box 0.7.6"))
            val text = deviceTestSummary(days) { AppText.translate(it, AppLanguage.EN) }
            assertTrue(text, "${AppText.translate(DeviceTest.KEYS.title, AppLanguage.EN)}: Problem observed" in text && ": Confirmed OK" in text)
            assertTrue(text, !Regex("[\u3400-\u9FFF]").containsMatchIn(text))
        } finally { TimeZone.setDefault(zone) }
    }

    @Test fun gridOffersToContinueAndShowsTheLastVerdictWithItsDate() {
        val tests = TestCatalogue.available(TestCapabilities())
        val results = results()
        val opened = mutableListOf<List<DeviceTest>>()
        phone.show { AppScrollContent(PaddingValues()) { deviceTestGrid(tests, results.latest, results.unfinished) { opened += it } } }
        rule.runOnIdle {
            results.begin(tests)
            results.record(tests[0], TestVerdict.NORMAL)
            results.record(tests[1], TestVerdict.SKIPPED)
        }
        rule.onNodeWithText("已記錄 1 項手動判讀結果 · 略過 1 項").assertIsDisplayed()
        rule.onNodeWithText("使用者確認正常", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithText("繼續未完成的 2 項").performClick()
        assertEquals(tests.drop(2), opened.single())
        rule.onNodeWithText("逐項檢查全部 4 項").performClick()
        assertEquals(tests, opened.last())
    }

    @Test fun cardKeepsEarlierDaysBehindOneButtonAndDeletesOnlyAfterAQuestion() {
        val results = results()
        results.record(DeviceTest.KEYS, TestVerdict.PROBLEM)
        time += 86_400_000L * 3
        results.record(DeviceTest.NFC, TestVerdict.NORMAL)
        var asking by mutableStateOf(false)
        phone.show {
            Column { if (results.records.isNotEmpty()) DeviceTestResultCard(results.records) { asking = true } }
            ClearDeviceTestsDialog(asking, { asking = false }) { results.clear(); asking = false }
        }
        val old = "${DeviceTest.KEYS.title} · 使用者觀察到問題"
        rule.onNodeWithText(old, substring = true).assertDoesNotExist()
        rule.onNodeWithText("查看較早的紀錄").performClick()
        rule.onNodeWithText(old, substring = true).assertIsDisplayed()
        rule.onNodeWithText("清除全部紀錄").performClick()
        rule.onNodeWithText("清除全部檢查紀錄？").assertIsDisplayed()
        rule.onNodeWithText("取消").performClick()
        assertEquals(2, results.records.size)
        rule.onNodeWithText("清除全部紀錄").performClick()
        rule.onNodeWithText("清除").performClick()
        rule.waitForIdle()
        assertTrue(results().records.isEmpty())
        assertTrue(rule.onAllNodes(hasText("手動檢查紀錄")).fetchSemanticsNodes().isEmpty())
    }
}
