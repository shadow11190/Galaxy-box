package dev.galaxy.toolbox.model

/**
 * [status] says why [value] is missing; [neededAndroid] is the Android version (not the API level) that first offers it.
 * [readAtMs] is only there for a value that is older than the sample it is shown with.
 */
data class Reading(val label: String, val value: String?, val source: String, val detail: String = "",
    val category: HardwareCategory? = null, val group: String? = null,
    val status: TemperatureReadStatus? = null, val neededAndroid: Int? = null,
    val reliability: ReadingReliability = ReadingReliability.of(label, source, group),
    val readAtMs: Long? = null) {
    val missing: Boolean get() = value.isNullOrBlank()
    /** The value, or the reason why there is none. */
    val shown: String get() = if (missing) MissingValue.reason(status, neededAndroid) else value.orEmpty()
}
data class Snapshot(
    val hardware: List<Reading> = emptyList(),
    val battery: List<Reading> = emptyList(),
    val memoryUsed: Float? = null,
    val batteryTemperature: Float? = null,
    val sampledAt: String = "等待取樣",
    val memory: ByteUsage? = null,
    val storage: ByteUsage? = null,
    val cores: List<CpuCoreSample> = emptyList(),
    val batteryPercent: Int? = null,
    val sampledAtMillis: Long? = null,
    val temperatureReadings: List<TemperatureReading> = emptyList(),
    val systemThermal: SystemThermalReading = SystemThermalReading(),
    val temperatureFilesPolled: Boolean = false,
    val chargingPower: ChargingPowerReading = ChargingPowerReading(),
    val gpu: GpuSnapshot = GpuSnapshot()
)

@ConsistentCopyVisibility
data class ByteUsage private constructor(val used: Long, val total: Long) {
    val fraction: Float get() = (used.toDouble() / total).toFloat()
    val percent: Int get() = kotlin.math.round(used.toDouble() / total * 100).toInt()
    val available: Long get() = total - used
    companion object {
        fun of(used: Long, total: Long): ByteUsage? =
            if (total > 0 && used in 0..total) ByteUsage(used, total) else null
    }
}

/** [status] says why there is no current frequency. */
data class CpuCoreSample(val index: Int, val currentKHz: Long?, val maximumKHz: Long?, val status: TemperatureReadStatus? = null) {
    val frequencyRatio: Float? get() {
        val current = currentKHz?.takeIf { it > 0 } ?: return null
        val maximum = maximumKHz?.takeIf { it > 0 } ?: return null
        return (current.toDouble() / maximum).toFloat().coerceIn(0f, 1f)
    }
    companion object {
        /** Drivers without a real clock report placeholders such as 0 or 1 kHz; no core runs below 10 MHz. */
        fun validKHz(raw: Long?): Long? = raw?.takeIf { it >= 10_000 }
    }
}
enum class ImportedFieldStatus(val title: String) {
    FOUND("已讀取"), MISSING("未找到欄位"), UNSUPPORTED("來源未提供"), INVALID("無有效數值"), CONFLICT("數值衝突")
}
/** [values] has more than one number only for a counter that the phone lists several times; [value] is empty then. */
data class Evidence(val key: String, val value: Int?, val lines: List<String>, val note: String,
    val status: ImportedFieldStatus = if (value == null) ImportedFieldStatus.MISSING else ImportedFieldStatus.FOUND,
    val values: List<Int> = listOfNotNull(value))
data class ReportDiagnostics(val batterySections: Int = 0,
    val skippedLongLines: Int = 0, val outsideSectionFields: Int = 0, val omittedEvidenceLines: Int = 0)
data class ParsedBatteryReport(val fields: List<Evidence>, val diagnostics: ReportDiagnostics)
