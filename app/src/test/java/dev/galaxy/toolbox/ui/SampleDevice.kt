package dev.galaxy.toolbox.ui

import dev.galaxy.toolbox.ToolboxState
import dev.galaxy.toolbox.model.*
import kotlin.math.sin

/** Made-up readings with the labels the app really uses and the text lengths real phones report, so that pages can be looked at without a phone. */
internal object SampleDevice {
    private fun hardware() = listOf(
        Reading("裝置名稱", "Galaxy Z Fold7", "Test"),
        Reading("裝置型號", "SM-F9660", "Test"),
        Reading("處理器名稱", "Qualcomm Snapdragon 8 Elite for Galaxy", "Test"),
        Reading("處理器製造商", "Qualcomm", "Test"),
        Reading("SoC 原始型號", "SM8750-AC", "Test"),
        Reading("CPU 邏輯核心", "8", "Test"),
        Reading("CPU 製程（規格）", "3 nm", "Test", "公開晶片規格，非本機量測；不表示手機代工廠。"),
        Reading("CPU 64 位元指令集", "arm64-v8a", "Test"),
        Reading("CPU 指令功能", "fp asimd evtstrm aes pmull sha1 sha2 crc32 atomics fphp asimdhp cpuid asimdrdm jscvt fcma lrcpc dcpop sha3 sm3 sm4 asimddp sha512",
            "Test", "核心公開旗標；未開放時未知，不由晶片名稱猜測。", group = "指令與執行環境"),
        Reading("GPU 名稱", "Adreno (TM) 830", "Test"),
        Reading("GPU 廠商", "Qualcomm", "Test"),
        Reading("GPU OpenGL ES Context", "OpenGL ES 3.2 V@0800.40 (GIT@1f8a5d4a7e, I2b1d5a7c1e, 1728394857)", "Test"),
        Reading("GPU Vulkan（系統宣告）", "1.3.284", "Test"),
        Reading("目前顯示模式", "2184 × 1968 · 120 Hz", "Test", category = HardwareCategory.DISPLAY, group = "顯示與密度"),
        Reading("App 可用尺寸", "832 × 749.71 dp", "Test", category = HardwareCategory.DISPLAY, group = "顯示與密度"),
        Reading("HDR 格式", "HDR10, HLG, HDR10+", "Test", category = HardwareCategory.DISPLAY, group = "色彩與 HDR"),
        Reading("模式 1", "2184 × 1968 · 120 Hz", "Test", category = HardwareCategory.DISPLAY, group = "系統公開顯示模式"),
        Reading("模式 2", "2184 × 1968 · 60 Hz", "Test", category = HardwareCategory.DISPLAY, group = "系統公開顯示模式"),
        Reading("廠商", "STMicroelectronics", "Test", category = HardwareCategory.SENSORS, group = "LSM6DSV Accelerometer Non-wakeup · #1"),
        Reading("類型", "android.sensor.accelerometer · 1", "Test", category = HardwareCategory.SENSORS, group = "LSM6DSV Accelerometer Non-wakeup · #1"),
        Reading("回報模式", "連續", "Test", category = HardwareCategory.SENSORS, group = "LSM6DSV Accelerometer Non-wakeup · #1"),
        Reading("喚醒感測器", "否", "Test", category = HardwareCategory.SENSORS, group = "LPS22DF Barometer Sensor · #2"),
        Reading("Android / API", "15 / 35", "Test"),
        Reading("安全性更新日期", "2026-12-01", "Test"),
        Reading("目前網路", "Wi-Fi / VPN", "Test", category = HardwareCategory.NETWORK, group = "目前連線"),
        Reading("網際網路狀態", "系統已驗證連線", "Test", category = HardwareCategory.NETWORK, group = "目前連線"),
        Reading("IP 位址", "192.168.1.24/24\nfe80::5c1d:93ff:fe2a:7b10/64", "Test", category = HardwareCategory.NETWORK, group = "本機介面"),
        Reading("Wi-Fi 連線速率", "2882 Mbit/s", "Test", "無線鏈路回報值，不是網際網路速度測試。", HardwareCategory.NETWORK, "Wi-Fi 連線"),
        Reading("裝置名稱", "SM-F9660", "Test", category = HardwareCategory.AUDIO, group = "輸出 · 內建揚聲器 · ID 3"),
        Reading("裝置名稱", "Galaxy Buds3 Pro", "Test", category = HardwareCategory.AUDIO, group = "輸出 · 藍牙 A2DP · ID 12"),
        Reading("類型", "藍牙 A2DP · 8", "Test", category = HardwareCategory.AUDIO, group = "輸出 · 藍牙 A2DP · ID 12"),
    )

    private fun battery() = listOf(
        Reading("電量", "76%", "Test"), Reading("充放電狀態", "充電中", "Test"), Reading("電源來源", "AC", "Test"),
        Reading("電池溫度", "33.4 °C", "Test"), Reading("電壓", "4236 mV", "Test"), Reading("瞬時電流", "3124.0 mA", "Test"),
        Reading("剩餘電荷", "3342.0 mAh", "Test"), BatteryPresentation.cycleCount(128, 34),
        Reading("電池狀態", "良好（系統狀態）", "Test", "良好不代表容量健康度為 100%"),
    )

    private fun temperature(name: String, group: TemperatureGroup, title: String, celsius: Double, now: Long) = TemperatureReading(
        TemperatureDescriptor(name, name, "/sys/class/thermal/$name/temp", if (group == TemperatureGroup.BATTERY) TemperatureSource.BATTERY_API else TemperatureSource.THERMAL,
            TemperatureUnit.MILLI_C, TemperatureClassification(TemperatureKind.MEASUREMENT, group, title, EvidenceConfidence.MEDIUM,
                "驅動標籤符合 CPU 測點規則且來源有溫度單位定義；不確認實體位置，也不代表每核心都有感測器。", "cpu-driver-label", true)),
        (celsius * 1000).toInt().toString(), celsius, TemperatureReadStatus.OK, now, now, celsius)

    /** [sensors]: so many more temperatures of processor cores, as phones with one sensor per block report them. */
    fun state(now: Long = System.currentTimeMillis(), sensors: Int = 0): ToolboxState {
        val temperatures = listOf(
            temperature("battery", TemperatureGroup.BATTERY, "電池", 33.4, now),
            temperature("cpu-0-0", TemperatureGroup.CPU, "cpu-0-0 · CPU 相關測點", 46.8, now), temperature("cpu-0-1", TemperatureGroup.CPU, "cpu-0-1 · CPU 相關測點", 45.1, now),
            temperature("cpu-1-0", TemperatureGroup.CPU, "cpu-1-0 · CPU 相關測點", 51.3, now), temperature("gpuss-0", TemperatureGroup.GPU, "gpuss-0 · GPU 相關測點", 44.2, now),
            temperature("soc-therm", TemperatureGroup.SOC, "soc-therm · SoC 相關測點", 52.0, now), temperature("skin-msm-therm", TemperatureGroup.OTHER, "機身相關測點 · skin-msm-therm", 38.6, now)) +
            List(sensors) { temperature("cpu-9-$it", TemperatureGroup.CPU, "cpu-9-$it · CPU 相關測點", 40.0 + it % 7, now) }
        val power = ChargingPowerReading(3_124_000, 4236, 76, true, false, now, 2)
        return ToolboxState(
            snapshot = Snapshot(
                hardware = listOf(Reading("RAM 使用 / 總量", "7.9 / 11.2 GiB", "Test", "系統使用量，含快取", HardwareCategory.MEMORY, "RAM 即時用量"),
                    Reading("RAM 可用", "3.3 GiB", "Test", "可用系統 RAM，包含可回收部分。", HardwareCategory.MEMORY, "RAM 即時用量"),
                    Reading("資料分割區可用 / 總量", "312.4 / 477.0 GiB", "Test", "非整台手機的實體快閃容量", HardwareCategory.MEMORY, "儲存空間")),
                battery = battery(), memoryUsed = .7f, batteryTemperature = 33.4f, sampledAt = "2026/12/24 14:20:08",
                memory = ByteUsage.of(8_482_560_000, 12_025_908_428), storage = ByteUsage.of(176_736_000_000, 512_110_190_592),
                cores = List(8) { CpuCoreSample(it, if (it < 6) 1_382_400L + it * 211_000 else 3_187_200L, if (it < 6) 3_532_800L else 4_473_600L) },
                batteryPercent = 76, sampledAtMillis = now, temperatureReadings = temperatures,
                systemThermal = SystemThermalReading(0, TemperatureReadStatus.OK, now, now), temperatureFilesPolled = true, chargingPower = power),
            hardware = hardware(), hardwareLoadedAtMs = now,
            history = List(60) { TimePoint(now - (59 - it) * 2_000L, .68 + .06 * sin(it / 5.0)) },
            chargingTest = ChargingTestState(
                points = List(120) { ChargingPoint(it * 2_000L, 18 + 7 * sin(it / 18.0)) },
                result = ChargingTestResult(now - 240_000, 240_000, 120, 25.0, 4_300_000.0, 238_000, 71, 76),
                message = "檢測已結束。",
                history = List(3) { ChargingTestResult(now - (it + 1) * 86_400_000L, 1_800_000, 900, 24.6 + it, 32_000_000.0, 1_790_000, 20, 64) }),
            temperatures = temperatures,
            temperatureHistory = temperatures.associate { reading ->
                reading.sensor.id to List(140) { TemperaturePoint(now - (139 - it) * 2_000L, reading.celsius!! + 2.2 * sin(it / 11.0)) } },
            temperatureNowMs = now)
    }
}
