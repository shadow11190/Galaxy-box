package dev.galaxy.toolbox.model

/** Says why a part of the device has no temperature, so that nobody waits for a value that will never come. */
object TemperatureAvailability {
    /** Null as long as the sources have not been read even once. */
    fun explain(group: TemperatureGroup, readings: List<TemperatureReading>, sourcesRead: Boolean, nowMs: Long): String? {
        if (group == TemperatureGroup.BATTERY)
            return if (readings.any { it.sensor.source == TemperatureSource.BATTERY_API }) "系統沒有回報電池溫度" else null
        val points = readings.filter { it.sensor.classification.group == group }
        return when {
            points.isNotEmpty() -> "找到 ${points.size} 個 ${group.title} 測點，目前都沒有有效讀值：${statuses(points, nowMs)}"
            !sourcesRead -> null
            accessDenied(readings) -> "系統不允許 App 讀取溫度感測器"
            else -> "這支手機沒有公開可辨識的 ${group.title} 溫度"
        }
    }

    /** "權限不足 3、已過期 1"; a readable number without a confirmed meaning is not a temperature either. */
    fun statuses(points: List<TemperatureReading>, nowMs: Long): String = points.groupingBy {
        val status = it.effectiveStatus(nowMs)
        if (status == TemperatureReadStatus.OK) TemperatureKind.UNKNOWN.title else status.title
    }.eachCount().entries.sortedByDescending { it.value }.joinToString("、") { "${it.key} ${it.value}" }

    /** A folder may refuse to be listed and still have readable files, so what was found counts more than the refusal. */
    fun accessDenied(readings: List<TemperatureReading>): Boolean {
        fun found(vararg sources: TemperatureSource) = readings.any { it.sensor.source in sources }
        return readings.any {
            it.sensor.source == TemperatureSource.DIAGNOSTIC && it.status == TemperatureReadStatus.PERMISSION_DENIED &&
                if ("thermal" in it.sensor.path) !found(TemperatureSource.THERMAL) else !found(TemperatureSource.THERMAL, TemperatureSource.HWMON)
        }
    }
}
