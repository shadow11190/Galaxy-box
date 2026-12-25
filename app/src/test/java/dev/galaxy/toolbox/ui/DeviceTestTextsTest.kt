package dev.galaxy.toolbox.ui

import dev.galaxy.toolbox.data.ConnectionDetails
import dev.galaxy.toolbox.data.TestVerdict
import dev.galaxy.toolbox.diagnostics.DeviceTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Sentences of the device tests and the film assistant that are put together from parts, as they appear on the screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DeviceTestTextsTest {
    private val speaker = ConnectionDetails.audioType(2)
    private val microphone = ConnectionDetails.audioType(15)

    @Before fun texts() = AppText.install(RuntimeEnvironment.getApplication())
    private fun english(text: String) = AppText.translate(text, AppLanguage.EN)
    private fun assertNothingLeft(texts: List<String>) {
        val left = texts.associateWith(::english).filterValues { Regex("[\\u3400-\\u9FFF]").containsMatchIn(it) }
        assertTrue(left.entries.joinToString("\n"), left.isEmpty())
    }

    @Test fun composedSentencesAreEnglishToTheLastWord() {
        assertNothingLeft(listOf("結果由你手動判讀 · 剩餘 12 項", "繼續未完成的 3 項", "逐項檢查全部 12 項", "已記錄 5 項手動判讀結果 · 略過 2 項",
            "已送出 左聲道 音訊；請自行確認，不自動判定通過。", "播放路徑：$speaker · 雙聲道；請自行確認。", "播放 右聲道",
            "聲音不是從手機喇叭播出（藍牙 A2DP）。請取下耳機或中斷藍牙後再試一次。", "目前媒體音量 7／15",
            "螢幕 · 白色", "螢幕 · 灰色", "觸控 2 指 · 本次最多 5 指", "點一下畫面可收起或叫回面板 · 返回鍵可離開 · 手勢導覽請從邊緣滑兩次 · 畫面使用目前系統亮度",
            "返回鍵可離開 · 手勢導覽請從邊緣滑兩次 · 畫面使用目前系統亮度", "雙擊開啟設定 · 返回鍵也可開啟 · 手勢導覽請從邊緣滑兩次",
            "筆輸入 · 壓力 0.500 · 傾角 0.100 rad · 按鈕 1", "目前畫面 850 × 1244 px · 長寬比 1.46：1", "系統 R 角：上 80／下 90 px",
            "系統 R 角：左上 1／右上 2／右下 3／左下 4 px", "上方 R 角 80 px", "水平內縮 12 px", "邊框寬度 4 px", "此畫面亮度 70%",
            "已儲存 822 × 1782 PNG", "系統訊息：Too many attempts", "已讀到 NFC 標籤 · NfcA, MifareClassic", "相對基準 -2.20 hPa · 最近讀值範圍 2.20 hPa",
            "最低 1.00 · 最高 2.00 hPa", "力度 · 60%", "力度 · 裝置不支援調節", "阻尼 · 24%", "脈衝間隔 · 70 ms", "持續測試時間（最長 3 秒） · 500 ms",
            "音量＋：1 次　音量－：0 次", "藍牙 已開啟 · 已配對 3 個裝置", "藍牙已關閉", "系統估計水平誤差 ± 4.2 m", "訊號 -30.0 dBFS",
            "來源 network · 3 秒前", "SIM 1 · 就緒", "SIM 2 · 狀態碼 9"))
        assertEquals("Continue · 3 left", english("繼續未完成的 3 項"))
        assertEquals("Media volume 7 / 15", english("目前媒體音量 7／15"))
        assertEquals("Bluetooth: On · 3 paired devices", english("藍牙 已開啟 · 已配對 3 個裝置"))
    }

    /** As the page about sound puts them together, with several microphones, sources and outputs at once. */
    @Test fun whatThePhoneSaysAboutItsSoundIsEnglishToo() {
        val microphones = "bottom · 群組 0／0 · 聲道1 直接；back · 群組 0／1 · 聲道1 處理後、聲道2 直接；top · 群組 -1／2 · 聲道1 直接"
        assertNothingLeft((0..40).map(ConnectionDetails::audioType) + listOf(microphones, "錄音 1 · $microphone · SM-S948B",
            "App 請求：16000 Hz · 1 聲道 · PCM 16-bit", "App 請求：此裝置未提供", "裝置格式：48000 Hz · 2 聲道 · PCM 16-bit · PCM 原始資料率 1536 kbit/s",
            "取樣率 [8000, 48000] Hz · 位元率範圍 [8000, 510000] bit/s · 輸入聲道上限 8", "前景每秒更新 · 3:25:01 PM", "前景每秒更新 · 等待讀取",
            "系統播放工作階段 · 2", "媒體輸出路由候選 · $speaker · SM-S948B、藍牙 A2DP · Buds", "進行中的錄音 · 未知",
            "系統宣告硬體加速的音訊解碼器 · 讀取中…", "系統宣告硬體加速的音訊解碼器 · 需要 Android 10 以上", "DSD 輸出宣告 · 未列出"))
        assertEquals("bottom · Group 0/0 · Channel 1 direct; back · Group 0/1 · Channel 1 processed, Channel 2 direct; top · Group -1/2 · Channel 1 direct",
            english(microphones))
        assertEquals("Sample rates [8000, 48000] Hz · Bit rates [8000, 510000] bit/s · Input channels up to 8",
            english("取樣率 [8000, 48000] Hz · 位元率範圍 [8000, 510000] bit/s · 輸入聲道上限 8"))
    }

    @Test fun namesOfTestsAndVerdictsAreKnownInBothOtherLanguages() {
        assertNothingLeft(DeviceTest.entries.map { it.title } + TestVerdict.entries.map { it.label })
        assertEquals("用户确认正常", AppText.translate(TestVerdict.NORMAL.label, AppLanguage.ZH_CN))
        assertEquals("双击打开设置 · 返回键也可打开 · 手势导航请从边缘滑两次", AppText.translate("雙擊開啟設定 · 返回鍵也可開啟 · 手勢導覽請從邊緣滑兩次", AppLanguage.ZH_CN))
    }
}
