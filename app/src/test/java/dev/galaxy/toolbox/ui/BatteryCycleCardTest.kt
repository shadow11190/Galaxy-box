package dev.galaxy.toolbox.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import dev.galaxy.toolbox.diagnostics.*
import dev.galaxy.toolbox.model.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val TIME = 1_798_600_000_000L
private fun samsungRow(read: Boolean) = BatteryPresentation.cycleCount(0, 36, true, null,
    if (read) BatteryCycles.of(CycleOrigin.SAMSUNG_USAGE, listOf(41548), TIME, "Shizuku · ADB UID 2000") else null) { readingTime(it, AppLanguage.ZH_TW) }

@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class BatteryCycleCardTest {
    @get:Rule val rule = createComposeRule()
    private var row by mutableStateOf(samsungRow(false))
    private var state by mutableStateOf(ShizukuAvailability())
    private var busy by mutableStateOf(false)
    private var tried by mutableStateOf(false)
    private var error by mutableStateOf<String?>(null)
    private var reads = 0
    private var cancels = 0
    private fun show() = rule.setContent {
        GalaxyBoxTheme(false) {
            AppScrollContent(PaddingValues()) {
                batteryInformation(listOf(Reading("電量", "76%", "Test"), row), { BatteryCycleCard(it, state, busy, tried, error, { reads++ }, { cancels++ }, {}, {}) }) {}
            }
        }
    }
    private fun count(text: String) = rule.onAllNodesWithText(text).fetchSemanticsNodes().size

    @Test fun everyStateOfShizukuOffersItsNextStep() {
        show()
        rule.onNodeWithText("需要用 ADB 讀取").assertIsDisplayed()
        rule.onNodeWithText("三星不把循環次數交給一般 App。用 ADB 讀取後，結果會留在這裡。").assertIsDisplayed()
        rule.onNodeWithText("開啟 Shizuku").assertIsDisplayed().assertHasClickAction()
        rule.onNodeWithText("無線偵錯啟動說明").assertHasClickAction()
        state = ShizukuAvailability(ShizukuConnection.NEED_PERMISSION, mode = ShizukuMode.ADB)
        rule.onNodeWithText("授權並讀取").performClick()
        rule.runOnIdle { assertEquals(1, reads) }
        assertEquals(0, count("無線偵錯啟動說明"))
        state = state.copy(permissionBlocked = true)
        rule.onNodeWithText("前往 Shizuku 管理授權").assertIsDisplayed()
        state = ShizukuAvailability(ShizukuConnection.READY, mode = ShizukuMode.ADB)
        rule.onNodeWithText("用 ADB 讀取循環次數").performClick()
        rule.runOnIdle { assertEquals(2, reads); busy = true }
        rule.onNodeWithText("取消讀取").performClick()
        rule.runOnIdle { assertEquals(1, cancels); busy = false; row = samsungRow(true) }
        rule.onNodeWithText("415 次").assertIsDisplayed()
        rule.onNodeWithText("透過 ADB 讀取 · ", substring = true).assertIsDisplayed()
        rule.onNodeWithText("重新用 ADB 讀取").performClick()
        rule.runOnIdle { assertEquals(3, reads) }
        // After a restart of the phone Shizuku is gone, the count is not.
        state = ShizukuAvailability()
        rule.onNodeWithText("415 次").assertIsDisplayed()
        rule.onNodeWithText("開啟 Shizuku").assertIsDisplayed()
        assertEquals(0, count("重新用 ADB 讀取"))
    }

    @Test fun aShizukuThatCannotBeUsedSaysWhy() {
        show()
        val pairing = "在開發人員選項開啟無線偵錯，用 Shizuku 配對並啟動，再回到這裡授權讀取。"
        assertEquals("not running: how to start it", 1, count(pairing))
        for (connection in listOf(ShizukuConnection.TOO_OLD, ShizukuConnection.UNSUPPORTED_UID, ShizukuConnection.FAILED)) {
            state = ShizukuAvailability(connection)
            rule.onNodeWithText(connection.title).assertIsDisplayed()
            rule.onNodeWithText("開啟 Shizuku").assertHasClickAction()
            assertEquals("it is running, so pairing does not help", 0, count(pairing) + count("無線偵錯啟動說明"))
        }
    }

    @Test fun beforeAndroid14TheCardNamesTheWayThatIsThere() {
        row = BatteryPresentation.cycleCount(null, 33)
        show()
        rule.onNodeWithText("需要用 ADB 讀取").assertIsDisplayed()
        assertEquals(0, count("需要 Android 14 以上"))
        tried = true
        rule.onNodeWithText("此裝置未提供").assertIsDisplayed()
    }

    @Test fun aReadWithoutAnAnswerSaysSo() {
        state = ShizukuAvailability(ShizukuConnection.READY, mode = ShizukuMode.ADB)
        tried = true; error = "讀取失敗，請確認 Shizuku 仍在執行後再試一次。"
        show()
        rule.onNodeWithText("已用 ADB 讀取，系統沒有提供循環次數。").assertIsDisplayed()
        rule.onNodeWithText("此裝置未提供").assertIsDisplayed()
        assertEquals("asking for the same again would be odd", 0, count("需要用 ADB 讀取"))
        rule.onNodeWithText(error!!).assertIsDisplayed()
    }

    @Test fun aCountFromThePhoneItselfIsAnOrdinaryCard() {
        row = BatteryPresentation.cycleCount(46, 37)
        show()
        rule.onNodeWithText("46 次").assertIsDisplayed()
        assertEquals(0, rule.onAllNodesWithText("Shizuku", substring = true).fetchSemanticsNodes().size)
        assertEquals(0, count("重新用 ADB 讀取"))
    }

    @Test fun everyTextHasAnEnglishVersion() {
        for (row in listOf(samsungRow(false), samsungRow(true), BatteryPresentation.cycleCount(46, 37), BatteryPresentation.cycleCount(null, 36), BatteryPresentation.cycleCount(null, 33),
            BatteryPresentation.fromAdb(BatteryCycles.of(CycleOrigin.SAMSUNG_USAGE, listOf(59000, 58800), TIME)!!), BatteryPresentation.fromAdb(BatteryCycles.of(CycleOrigin.SAMSUNG_USAGE, listOf(57), TIME)!!)) +
            CycleOrigin.entries.map { BatteryPresentation.fromAdb(BatteryCycles.of(it, listOf(700), TIME)!!) }) {
            val text = listOf(row.label, row.shown, row.detail).map { AppText.translate(it, AppLanguage.EN) }
            assertTrue("$text", text.none { part -> part.any { it in '\u4E00'..'\u9FFF' } })
        }
        assertEquals("590 / 588", AppText.translate("590 / 588 次", AppLanguage.EN))
        assertEquals("Read through ADB · 12/30 13:20\nSamsung's total usage 41548 ÷ 100, rounded down.", AppText.translate("透過 ADB 讀取 · 12/30 13:20\n三星累計用量 41548 ÷ 100，捨去小數。", AppLanguage.EN))
        assertEquals("Read through Root · 12/30 13:20", AppText.translate("透過 Root 讀取 · 12/30 13:20", AppLanguage.EN))
    }
}

/** The battery page of a Samsung phone in windows of all kinds. */
@RunWith(ParameterizedRobolectricTestRunner::class) @Config(sdk = [34]) @GraphicsMode(GraphicsMode.Mode.NATIVE)
class SamsungBatteryPageTest internal constructor(private val case: WindowCase) : AppWindows() {
    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun cases() = TestWindows.cases(TestWindows.phones + TestWindows.foldables).filter { it.window.name in listOf("phone", "phone-large-text", "wide-outer", "wide-inner", "flip-cover") }.map { arrayOf<Any>(it) }
    }

    @Test fun theWayThroughAdbFits() = inApp(case) {
        fun page(read: Boolean) = sample().let { all -> all.copy(shizuku = if (read) ShizukuAvailability(ShizukuConnection.READY, mode = ShizukuMode.ADB) else ShizukuAvailability(),
            snapshot = all.snapshot.copy(battery = all.snapshot.battery.map { if (it.label == BatteryPresentation.CYCLES) samsungRow(read) else it })) }
        fill(page(false)); settle(); tab("電池"); settle()
        rule.onAllNodesWithText("需要用 ADB 讀取").onFirst().performScrollTo().assertIsDisplayed()
        look("samsung-battery")
        fill(page(true)); settle()
        rule.onAllNodesWithText("415 次").onFirst().performScrollTo().assertIsDisplayed()
        look("samsung-battery-read")
    }
}
