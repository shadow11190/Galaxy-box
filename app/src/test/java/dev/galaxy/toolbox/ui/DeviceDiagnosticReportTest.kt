package dev.galaxy.toolbox.ui

import dev.galaxy.toolbox.ToolboxState
import dev.galaxy.toolbox.model.BatteryCycles
import dev.galaxy.toolbox.model.BatteryPresentation
import dev.galaxy.toolbox.model.ByteUsage
import dev.galaxy.toolbox.model.CycleOrigin
import dev.galaxy.toolbox.model.HardwareCategory
import dev.galaxy.toolbox.model.Reading
import dev.galaxy.toolbox.model.Snapshot
import dev.galaxy.toolbox.model.TemperatureReadStatus
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DeviceDiagnosticReportTest {
    private val build = ReportBuildFields(
        "Samsung", "samsung", "SM-S9480", "device", "product", "board",
        "Qualcomm", "SM8850", "16", 36,
    )

    @Test
    fun exportsSourcesAndTimesButOmitsPrivateNamesAndNetworkData() {
        val state = ToolboxState(
            hardware = listOf(
                Reading("裝置名稱", "Galaxy S26 Ultra", "完整型號對照"),
                Reading("處理器名稱", null, "Build.SOC_MODEL"),
                Reading("網路 SSID", "private-ssid", "WifiManager"),
                Reading("系統裝置名稱", "private-device-nickname", "Settings.Global device_name"),
            ),
            hardwareLoadedAtMs = 900L,
            snapshot = Snapshot(
                battery = listOf(Reading("電池溫度", "34.5 °C", "ACTION_BATTERY_CHANGED")),
                sampledAtMillis = 1000L,
            ),
        )
        val body = DeviceDiagnosticReport.render(state, build, "0.7.2", 1500L)
        val json = JSONObject(body)
        assertEquals("galaxy-box-device-diagnostic-v1", json.getString("schema"))
        assertEquals(900L, json.getLong("hardwareLoadedAtMs"))
        assertEquals("current", json.getJSONObject("monitor").getString("status"))
        val hardware = json.getJSONArray("hardware")
        assertEquals(2, hardware.length())
        assertEquals("完整型號對照", hardware.getJSONObject(0).getString("source"))
        assertEquals("unknown", hardware.getJSONObject(1).getString("status"))
        assertTrue(hardware.getJSONObject(1).isNull("value"))
        assertEquals(1000L, json.getJSONObject("monitor").getJSONArray("battery").getJSONObject(0).getLong("readAtMs"))
        assertFalse(body.contains("private-ssid"))
        assertFalse(body.contains("private-device-nickname"))
    }

    @Test
    fun saysWhyAValueIsMissing() {
        val state = ToolboxState(hardware = listOf(
            Reading("處理器名稱", null, "Build.SOC_MODEL", status = TemperatureReadStatus.PERMISSION_DENIED),
            Reading("裝置名稱", "Galaxy S26 Ultra", "完整型號對照", status = TemperatureReadStatus.OK),
        ), hardwareLoadedAtMs = 900L)
        val hardware = JSONObject(DeviceDiagnosticReport.render(state, build, "0.7.7", 1500L)).getJSONArray("hardware")
        assertEquals("PERMISSION_DENIED", hardware.getJSONObject(0).getString("status"))
        assertEquals("available", hardware.getJSONObject(1).getString("status"))
    }

    /** Names of headphones often contain the name of a person, and this file is made to be passed on. */
    @Test
    fun leavesOutTheNamesOfConnectedAudioDevices() {
        val state = ToolboxState(hardware = listOf(
            Reading("裝置名稱", "Galaxy S26 Ultra", "完整型號對照"),
            Reading("裝置名稱", "private-buds", "AudioDeviceInfo.productName", category = HardwareCategory.AUDIO),
        ), hardwareLoadedAtMs = 900L)
        val body = DeviceDiagnosticReport.render(state, build, "0.7.7", 1500L)
        assertFalse(body.contains("private-buds"))
        assertEquals(1, JSONObject(body).getJSONArray("hardware").length())
    }

    /** The text for messages follows the same rules as the file. */
    @Test
    fun textSummaryIsReadableAndHoldsNothingPrivate() {
        AppText.install(org.robolectric.RuntimeEnvironment.getApplication())
        val state = ToolboxState(
            hardware = listOf(
                Reading("裝置名稱", "Galaxy S26 Ultra", "完整型號對照"),
                Reading("處理器名稱", null, "Build.SOC_MODEL"),
                Reading("網路 SSID", "private-ssid", "WifiManager"),
                Reading("系統裝置名稱", "private-device-nickname", "Settings.Global device_name"),
                Reading("裝置名稱", "private-buds", "AudioDeviceInfo.productName", category = HardwareCategory.AUDIO),
            ),
            hardwareLoadedAtMs = 900L,
            snapshot = Snapshot(
                battery = listOf(Reading("電池溫度", "34.5 °C", "ACTION_BATTERY_CHANGED"), Reading("循環次數", null, "x")),
                memory = ByteUsage.of(6L * 1073741824, 8L * 1073741824), sampledAtMillis = 1000L,
            ),
        )
        val chinese = DeviceDiagnosticReport.summary(state, "0.7.7", AppLanguage.ZH_TW, TemperatureDisplayUnit.CELSIUS, 1500L).lines()
        assertEquals("裝置摘要 · Galaxy Box 0.7.7", chinese[0])
        assertEquals("裝置名稱：Galaxy S26 Ultra", chinese[1])
        assertTrue(chinese[2], chinese[2].startsWith("讀取時間 "))
        assertEquals("電池溫度：34.5 °C", chinese[3])
        assertEquals("記憶體用量：75% · 6.0 GiB / 8.0 GiB", chinese[4])
        assertEquals(5, chinese.size)
        val english = DeviceDiagnosticReport.summary(state, "0.7.7", AppLanguage.EN, TemperatureDisplayUnit.FAHRENHEIT, 1500L)
        assertTrue(english, "Battery temperature: 94.1 °F" in english && "Memory used: 75%" in english)
        assertFalse(english, Regex("[\\u4e00-\\u9fff]").containsMatchIn(english))
        for (text in listOf(chinese.joinToString("\n"), english)) assertFalse(text, "private" in text)
    }

    @Test
    fun aKeptCycleCountGoesWithItsOwnTime() {
        AppText.install(org.robolectric.RuntimeEnvironment.getApplication())
        val cycles = BatteryPresentation.cycleCount(0, 36, true, null, BatteryCycles.of(CycleOrigin.SAMSUNG_USAGE, listOf(41548), 400L, "Shizuku · ADB UID 2000"))
        val state = ToolboxState(snapshot = Snapshot(battery = listOf(Reading("電量", "50%", "x"), cycles), sampledAtMillis = 1000L))
        val rows = JSONObject(DeviceDiagnosticReport.render(state, build, "0.7.7", 1500L)).getJSONObject("monitor").getJSONArray("battery")
        assertEquals(1000L, rows.getJSONObject(0).getLong("readAtMs"))
        assertEquals(400L, rows.getJSONObject(1).getLong("readAtMs"))
        val lines = DeviceDiagnosticReport.summary(state, "0.7.7", AppLanguage.ZH_TW, TemperatureDisplayUnit.CELSIUS, 1500L).lines()
        assertTrue("$lines", lines.any { it.startsWith("循環次數：415 次 · 讀取時間 ") } && "電量：50%" in lines)
        val english = DeviceDiagnosticReport.summary(state, "0.7.7", AppLanguage.EN, TemperatureDisplayUnit.CELSIUS, 1500L)
        assertTrue(english, " · Read at " in english)
        assertFalse(english, Regex("[\\u4e00-\\u9fff]").containsMatchIn(english))
    }

    @Test
    fun marksOldSamplesStaleInsteadOfCallingThemCurrent() {
        val state = ToolboxState(snapshot = Snapshot(sampledAtMillis = 1000L))
        val json = JSONObject(DeviceDiagnosticReport.render(state, build, "0.7.2", 12_000L))
        assertEquals("stale", json.getJSONObject("monitor").getString("status"))
        assertTrue(json.getJSONObject("temperatureSummary").isNull("cpu"))
        assertTrue(json.getJSONObject("temperatureSummary").isNull("gpu"))
    }
}
