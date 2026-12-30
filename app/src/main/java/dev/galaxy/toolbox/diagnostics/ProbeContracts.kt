package dev.galaxy.toolbox.diagnostics

import dev.galaxy.toolbox.data.BatteryVendor
import dev.galaxy.toolbox.model.CycleOrigin

enum class ProbeKind { BATTERY, GPU }
enum class ProbeValue { TYPE, CHARGE_UAH, ENERGY_UWH, CYCLES, STATE_OF_HEALTH, SAMSUNG_ASOC, SAMSUNG_CYCLES, XIAOMI_RAW, GPU_HZ, GPU_BUSY }
data class ProbeFile(val path: String, val label: String, val value: ProbeValue)

/** No path or command is supplied by the caller. These are the complete read-only contracts. */
object ProbeContracts {
    val batteryCommand = listOf("/system/bin/dumpsys", "-t", "5", "battery")
    private val standardBatteryFiles = listOf("battery", "bms").flatMap { supply ->
        val base = "/sys/class/power_supply/$supply"
        listOf(ProbeFile("$base/type", "電源類型", ProbeValue.TYPE),
            ProbeFile("$base/charge_full_design", "設計電荷容量", ProbeValue.CHARGE_UAH),
            ProbeFile("$base/charge_full", "驅動回報滿充容量", ProbeValue.CHARGE_UAH),
            ProbeFile("$base/energy_full_design", "設計能量", ProbeValue.ENERGY_UWH),
            ProbeFile("$base/energy_full", "驅動回報滿充能量", ProbeValue.ENERGY_UWH),
            ProbeFile("$base/cycle_count", "循環次數", ProbeValue.CYCLES),
            ProbeFile("$base/state_of_health", "驅動回報健康狀態", ProbeValue.STATE_OF_HEALTH))
    } + ProbeFile(CycleOrigin.OPLUS_DRIVER.place, "循環次數", ProbeValue.CYCLES)
    private val samsungBatteryFiles = listOf(ProbeFile("/sys/class/power_supply/battery/batt_asoc", "Samsung ASOC 原始值", ProbeValue.SAMSUNG_ASOC),
        ProbeFile(CycleOrigin.SAMSUNG_DRIVER.place, "Samsung 驅動循環次數", ProbeValue.SAMSUNG_CYCLES))
    private val xiaomiBatteryFiles = listOf(ProbeFile("/sys/class/power_supply/battery/battery_cycle", "小米系循環欄位原始值", ProbeValue.XIAOMI_RAW))
    val batteryFiles = standardBatteryFiles + samsungBatteryFiles + xiaomiBatteryFiles
    fun batteryFilesFor(vendor: BatteryVendor): List<ProbeFile> = standardBatteryFiles + when (vendor) {
        BatteryVendor.SAMSUNG -> samsungBatteryFiles
        BatteryVendor.XIAOMI -> xiaomiBatteryFiles
        else -> emptyList()
    }
    val gpuFiles = listOf(
        ProbeFile("/sys/class/kgsl/kgsl-3d0/devfreq/cur_freq", "GPU 當前頻率", ProbeValue.GPU_HZ),
        ProbeFile("/sys/class/kgsl/kgsl-3d0/devfreq/min_freq", "GPU 頻率下限", ProbeValue.GPU_HZ),
        ProbeFile("/sys/class/kgsl/kgsl-3d0/devfreq/max_freq", "GPU 頻率上限", ProbeValue.GPU_HZ),
        ProbeFile("/sys/class/kgsl/kgsl-3d0/gpubusy", "GPU 忙碌比例", ProbeValue.GPU_BUSY))
    fun files(kind: ProbeKind, vendor: BatteryVendor = BatteryVendor.OTHER) =
        if (kind == ProbeKind.BATTERY) batteryFilesFor(vendor) else gpuFiles
}
