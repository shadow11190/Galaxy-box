package dev.galaxy.toolbox.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class TemperatureDisplayTest {
    @Test fun simplifiedSettingsUseMainlandTermsOnAllSupportedAndroidVersions() {
        assertEquals("设置", AppText.translate("設定", AppLanguage.ZH_CN))
        assertEquals("电池温度", AppText.translate("電池溫度", AppLanguage.ZH_CN))
    }

    @Test fun convertsOnlyMeasuredCelsiusValues() {
        assertEquals("最低 32.0 °F · 最高 212.0 °F",
            TemperatureText.display("最低 0.0 °C · 最高 100.0 °C", TemperatureDisplayUnit.FAHRENHEIT))
        assertEquals("未知 · °C", TemperatureText.display("未知 · °C", TemperatureDisplayUnit.FAHRENHEIT))
        assertEquals("36.5 °C", TemperatureText.display("36.5 °C", TemperatureDisplayUnit.CELSIUS))
    }

    @Test fun chartUsesConvertedNumbersWithoutChangingSourceValues() {
        assertEquals(98.6, TemperatureText.displayNumber(37.0, TemperatureDisplayUnit.FAHRENHEIT), 0.0001)
        assertEquals(37.0, TemperatureText.displayNumber(37.0, TemperatureDisplayUnit.CELSIUS), 0.0001)
    }

    @Test fun englishTemplatesPreserveLiveMeasurements() {
        assertEquals("37.9 °C", AppText.translate("37.9 °C", AppLanguage.EN))
        assertEquals("Battery temperature 37.9 °C", AppText.translate("電池溫度 37.9 °C", AppLanguage.EN))
        assertEquals("8.1 / 10.8 GiB used", AppText.translate("8.1 / 10.8 GiB 已用", AppLanguage.EN))
        assertEquals("8 / 8 cores readable", AppText.translate("8 / 8 個核心可讀", AppLanguage.EN))
        assertEquals("v0.7.2 · Technical preview", AppText.translate("v0.7.2 · 技術預覽版", AppLanguage.EN))
        assertEquals("Battery readings found: 3", AppText.translate("已取得 3 項電池資料", AppLanguage.EN))
        assertEquals("Last 15 minutes", AppText.translate("最近 15 分鐘", AppLanguage.EN))
        assertEquals("14:03:25 · Average 39.5 °C · Lowest 38.1 °C · Highest 41.0 °C",
            AppText.translate("14:03:25 · 平均 39.5 °C · 最低 38.1 °C · 最高 41.0 °C", AppLanguage.EN))
        assertEquals("12:05 after the start · +8.4 W", AppText.translate("開始後 12:05 · +8.4 W", AppLanguage.EN))
        assertEquals("Test duration 1:02:03", AppText.translate("檢測時間 1:02:03", AppLanguage.EN))
        assertEquals(listOf("−5 min", "−2.5 min", "−30 s", "15 min"), listOf("−5 分", "−2.5 分", "−30 秒", "15 分").map { AppText.translate(it, AppLanguage.EN) })
        assertEquals("Lowest 32.0 °F · Highest 212.0 °F", TemperatureText.display(
            AppText.translate("最低 0.0 °C · 最高 100.0 °C", AppLanguage.EN), TemperatureDisplayUnit.FAHRENHEIT))
    }
}
