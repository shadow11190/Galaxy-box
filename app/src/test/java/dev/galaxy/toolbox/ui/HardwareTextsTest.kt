package dev.galaxy.toolbox.ui

import dev.galaxy.toolbox.ToolboxState
import dev.galaxy.toolbox.diagnostics.ServiceCodeCategory
import dev.galaxy.toolbox.model.MissingValue
import dev.galaxy.toolbox.model.Snapshot
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Sentences that are put together at run time have no entry of their own in the dictionary. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HardwareTextsTest {
    @Before fun install() = AppText.install(RuntimeEnvironment.getApplication())
    private fun english(text: String) = AppText.translate(text, AppLanguage.EN)
    private fun simplified(text: String) = AppText.translate(text, AppLanguage.ZH_CN)
    private val han = Regex("[\\u4e00-\\u9fff]")

    @Test fun reasonsForMissingValuesExistInEveryLanguage() {
        assertEquals("Loading…", english(MissingValue.READING))
        assertEquals("Not permitted by Android", english(MissingValue.NOT_PERMITTED))
        assertEquals("Not offered by this device", english(MissingValue.NOT_OFFERED))
        assertEquals("Could not be read", english(MissingValue.FAILED))
        assertEquals("Not in the catalog yet", english(MissingValue.NOT_LISTED))
        assertEquals("Requires Android 14 or later", english(MissingValue.needsAndroid(14)))
        assertEquals("需要 Android 14 以上", simplified(MissingValue.needsAndroid(14)))
        assertEquals("系统不允许读取", simplified(MissingValue.NOT_PERMITTED))
        assertEquals("此设备未提供", simplified(MissingValue.NOT_OFFERED))
    }

    @Test fun durationsExistInEveryLanguage() {
        assertEquals("3 d 0 h 1 min", english("3 天 0 小時 1 分鐘"))
        assertEquals("1 h 0 min", english("1 小時 0 分鐘"))
        assertEquals("59 min", english("59 分鐘"))
        assertEquals("3 天 0 小时 1 分钟", simplified("3 天 0 小時 1 分鐘"))
    }

    /** A date without a year: month first in Chinese, in the order of the phone's region in English, as in the widgets. */
    @Test @Config(qualifiers = "en-rGB") fun englishDatesFollowTheRegionOfThePhone() {
        val at = LocalDateTime.of(2026, 12, 24, 8, 30).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        fun summary(language: AppLanguage) = DeviceDiagnosticReport.summary(ToolboxState(snapshot = Snapshot(sampledAtMillis = at)), "0.7.7", language, TemperatureDisplayUnit.CELSIUS, at)
        assertTrue(summary(AppLanguage.EN), "Read at 24/12 08:30:00" in summary(AppLanguage.EN))
        assertEquals("24/12 08:30:00", temperatureDate(at, AppLanguage.EN))
        for (chinese in listOf(AppLanguage.ZH_TW, AppLanguage.ZH_CN)) assertTrue(summary(chinese), " 12/24 08:30:00" in summary(chinese))
        Locale.setDefault(Locale.US)
        assertTrue(summary(AppLanguage.EN), "Read at 12/24 08:30:00" in summary(AppLanguage.EN))
    }

    /** The buttons of the Samsung codes put a name, a number and what a tap does into one text. */
    @Test fun buttonsOfTheSamsungCodesExistInEveryLanguage() {
        for (category in ServiceCodeCategory.entries) for (action in listOf("展開", "收起")) {
            val result = english(category.label + " · 7  " + action)
            assertTrue(result, !han.containsMatchIn(result) && Regex(".+ · 7  \\w+").matches(result))
        }
    }

    @Test fun composedSentencesHaveNoChineseLeftInEnglish() {
        for (text in listOf(
            "處理器 · 讀取中…", "GPU · 此裝置未提供", "沒有讀值的核心：系統不允許讀取、暫無讀值",
            "標示上限 3000 MHz\n頻率比例不是 CPU 使用率。核心休眠時，可能暫時沒有讀值。", "最低 300 MHz · 最高 3000 MHz",
            "一般 App 唯讀\n原始值 300\n原始單位 MHz\n讀取時間 12/24 08:30:00\n單位依高通公開的驅動程式換算，不按數字大小猜測。\nhttps://x",
            "這是尋找來源時的結果，不代表各檔案的讀取狀態。",
            "系統不允許讀取 · 單位 Hz\n最後嘗試 12/24 08:30:00\nx", "取樣 12/24 08:30:00", "上次手動讀取 · 12/24 08:30:00",
            "相機中繼資料，不是即時拍攝結果。 此欄位列於需相機權限清單；允許後仍可能受韌體限制。",
            "來源：Google Play 公開裝置目錄 · 2026-09-01\nhttps://x", "來源：SystemClock.elapsedRealtime · 含休眠", "來源：StatFs · App 所在分割區",
            "此裝置未提供 · 系統熱壓力等級（不是 °C）", "需要 Android 10 以上 · 系統熱壓力等級（不是 °C）", "此裝置未提供 · 無單位", "需要 Android 11 以上 · 無單位",
            "電流：此裝置未提供 · 電壓：此裝置未提供", "1500 mA · 電壓：此裝置未提供", "App 請求：此裝置未提供", "裝置格式：此裝置未提供",
            "來源：電池電壓 ÷ 2", "來源：EGL14 離屏 Context", "來源：完整型號規格對照\nhttps://x", "裝置摘要", "文字摘要適合貼到訊息，同樣不含帳號、網路名稱與藍牙裝置名稱。",
            "相機 · ID 3", "實體相機 · ID 3", "系統不允許讀取；以系統列出的唯一麥克風特徵計數，韌體可能未公開全部硬體，不代表拆機清點。",
        )) {
            val result = english(text)
            assertTrue("$text -> $result", !han.containsMatchIn(result))
        }
    }
}
