package dev.galaxy.toolbox.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.galaxy.toolbox.data.TemperatureClassifier
import dev.galaxy.toolbox.model.TemperatureSource
import dev.galaxy.toolbox.model.TemperatureUnit
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.json.JSONObject
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class AppLanguageAssetsTest {
    @Test fun bundledTranslationsLoadForExistingScreens() {
        AppText.install(ApplicationProvider.getApplicationContext<Context>())
        assertEquals("Current device", AppText.translate("目前裝置", AppLanguage.EN))
        assertEquals("Battery temperature", AppText.translate("電池溫度", AppLanguage.EN))
        assertEquals("设置", AppText.translate("設定", AppLanguage.ZH_CN))
        assertEquals("内存", AppText.translate("記憶體", AppLanguage.ZH_CN))
        assertEquals("存储空间", AppText.translate("儲存空間", AppLanguage.ZH_CN))
        assertEquals("目前裝置", AppText.translate("目前裝置", AppLanguage.ZH_TW))
        assertEquals("System is still using SBC", AppText.translate("系統目前仍使用 SBC", AppLanguage.EN))
        assertEquals("Headset battery (system reported) 80%", AppText.translate("耳機電量（系統回報）80%", AppLanguage.EN))
        assertEquals("Y-axis: °C · X-axis: time ago. Failed or paused sampling stays blank, not zero.",
            AppText.translate("縱軸：°C · 橫軸：距今時間。失敗或停止輪詢的時段留空，不補 0。", AppLanguage.EN))
    }
    @Test fun evidenceLineOfABatteryReportIsTranslatedAsAWhole() {
        AppText.install(ApplicationProvider.getApplicationContext<Context>())
        val line = "[系統電池報告:3 · battery 服務] mSavedBatteryAsoc: [96]"
        assertEquals("[Battery report, line 3 · battery service] mSavedBatteryAsoc: [96]", AppText.translate(line, AppLanguage.EN))
        assertEquals("[系统电池报告:3 · battery 服务] mSavedBatteryAsoc: [96]", AppText.translate(line, AppLanguage.ZH_CN))
    }
    /** The sensor sheet joins these lines, and a line without a translation stays Chinese in the English app. */
    @Test fun reasonsForTheGroupOfATemperatureSensorAreTranslated() {
        AppText.install(ApplicationProvider.getApplicationContext<Context>())
        val qualcomm = mapOf("SoC manufacturer" to "Qualcomm")
        fun found(name: String, metadata: Map<String, String>, model: String = "", source: TemperatureSource = TemperatureSource.THERMAL,
            path: String = "/sys/class/thermal/thermal_zone0/temp") =
            TemperatureClassifier().classify(name, path, source, TemperatureUnit.MILLI_C, metadata, model).classification
        val sensors = listOf(
            found("tsens_tz_sensor0", mapOf("compatible" to "qcom,tsens-v2")),
            found("video", qualcomm, "SM-S9480"),
            found("kgsl-3d0", mapOf("compatible" to "qcom,kgsl-3d0"), source = TemperatureSource.KGSL, path = "/sys/class/kgsl/kgsl-3d0/temp"),
            found("gpuss-0", qualcomm),
        )
        assertEquals(listOf("soc-local-tsens-binding", "soc-s26-video-category", "gpu-kgsl-contract", "gpu-qcom-documented-label"), sensors.map { it.ruleId })
        sensors.forEach { sensor ->
            val english = AppText.translate("${sensor.basis}\n${sensor.confidence.title}\n規則：${sensor.ruleId}", AppLanguage.EN)
            org.junit.Assert.assertFalse(english, Regex("[\\u3400-\\u9FFF]").containsMatchIn(english))
        }
        org.junit.Assert.assertTrue("\nReference: https://" in AppText.translate(sensors.last().basis, AppLanguage.EN))
    }
    /** Notes on how other apps were examined belong neither on a screen nor into an exported file. */
    @Test fun noTextNamesTheAppsThatWereExamined() {
        val others = Regex("DevCheck|AIDA64|CPU-Z|Sam ?Helper", RegexOption.IGNORE_CASE)
        val files = listOf("java", "res", "assets/i18n").flatMap { folder ->
            File("src/main/$folder").walk().filter { it.extension in setOf("kt", "xml", "json") }
        }
        org.junit.Assert.assertTrue("${files.size}", files.size > 100)
        assertEquals(emptyList<String>(), files.filter { others.containsMatchIn(it.readText()) }.map { it.name })
    }
    @Test fun switchingToSimplifiedCanRenderTheFullBundledPhraseCorpus() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        AppText.install(context)
        val phrases = context.assets.open("i18n/zh-CN-generated.json").bufferedReader().use { JSONObject(it.readText()) }
        org.junit.Assert.assertTrue(phrases.length() > 1000)
        phrases.keys().forEach { source -> AppText.translate(source, AppLanguage.ZH_CN) }
        assertEquals("电池温度 37.9 °C", AppText.translate("電池溫度 37.9 °C", AppLanguage.ZH_CN))
        assertEquals("内存与存储空间", AppText.translate("記憶體與儲存空間", AppLanguage.ZH_CN))
        assertEquals("小组件已更新", AppText.translate("小工具已更新", AppLanguage.ZH_CN))
    }
    @Test fun bundledEnglishPhrasesHaveNoRemainingChineseText() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        AppText.install(context)
        val phrases = context.assets.open("i18n/en-generated.json").bufferedReader().use { JSONObject(it.readText()) }
        org.junit.Assert.assertTrue(phrases.length() > 500)
        phrases.keys().forEach { source ->
            val translated = AppText.translate(source, AppLanguage.EN)
            org.junit.Assert.assertFalse("Untranslated: $source", Regex("[\\u3400-\\u9FFF]").containsMatchIn(translated))
        }
    }
}
