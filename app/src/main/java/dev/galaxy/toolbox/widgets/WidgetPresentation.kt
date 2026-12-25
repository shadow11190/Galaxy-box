package dev.galaxy.toolbox.widgets


import dev.galaxy.toolbox.model.Snapshot
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** From one cell to a large board. The names are older than the sizes; placed widgets depend on their provider classes. */
enum class WidgetKind(
    /** Columns and rows a widget takes when it is added, as in its provider file. */
    val cells: Pair<Int, Int>
) {
    OVERVIEW(4 to 3), BATTERY(2 to 2), RESOURCES(4 to 2), WIDE(5 to 2), STRIP(5 to 1), SINGLE(1 to 1), ROW(4 to 1);
    companion object {
        /** For lists: small ones first, the one for devices last. */
        val bySize = listOf(SINGLE, BATTERY, ROW, RESOURCES, OVERVIEW, WIDE, STRIP)
    }
}

data class WidgetPresentation(
    val battery: String, val temperature: String, val memory: String, val memoryDetail: String,
    val storage: String, val storageDetail: String, val cpu: String, val charging: String,
    val updated: String, val batteryProgress: Int?, val memoryProgress: Int?, val storageProgress: Int?,
    val model: String = "—", val traffic: String = "—", val brandMark: String? = null,
    val connectedBatteries: List<ConnectedBattery> = emptyList(), val accessoryStatus: AccessoryStatus? = null,
    /** How long the phone has been on: short for the screen, and exact for screen readers. */
    val uptime: String = "—", val uptimeMillis: Long? = null,
    /** When the values were read; null before the first time. */
    val sampledAtMillis: Long? = null,
    /** The phone could not be read just now, so these are still the values of [sampledAtMillis]. */
    val failed: Boolean = false,
) : java.io.Serializable {
    /** The first one is always the phone itself; an empty list means that nobody asked. */
    val knowsDevices: Boolean get() = connectedBatteries.isNotEmpty()
    fun metric(field: WidgetField): WidgetMetric = when (field) {
        WidgetField.BATTERY -> WidgetMetric(field.title, battery, charging, batteryProgress)
        WidgetField.TEMPERATURE -> WidgetMetric(field.title, temperature, "Android 電池 API")
        WidgetField.MEMORY -> WidgetMetric(field.title, memory, memoryDetail, memoryProgress)
        WidgetField.STORAGE -> WidgetMetric(field.title, storage, storageDetail, storageProgress)
        WidgetField.CPU -> WidgetMetric(field.title, if (cpu == "—") cpu else "$cpu GHz", "可讀核心最高值")
        WidgetField.TRAFFIC -> WidgetMetric(field.title, traffic, "TrafficStats · 收＋送")
        WidgetField.UPTIME -> WidgetMetric(field.title, uptime, "")
    }
    companion object {
        fun from(snapshot: Snapshot, zone: ZoneId = ZoneId.systemDefault(), model: String = "—", trafficBytes: Long? = null,
                 brandMark: String? = null, uptimeMillis: Long? = null): WidgetPresentation {
            fun gib(bytes: Long) = String.format(Locale.ROOT, "%.1f", bytes / 1073741824.0)
            val battery = snapshot.batteryPercent?.takeIf { it in 0..100 }
            val temperature = snapshot.batteryTemperature?.takeIf { it.isFinite() }
                ?.let { String.format(Locale.ROOT, "%.1f °C", it) } ?: "—"
            val cpu = snapshot.cores.mapNotNull { it.currentKHz?.takeIf { value -> value > 0 } }.maxOrNull()
                ?.let { String.format(Locale.ROOT, "%.2f", it / 1_000_000.0) } ?: "—"
            val updated = snapshot.sampledAtMillis?.let {
                "快照 " + DateTimeFormatter.ofPattern("MM/dd HH:mm").withZone(zone).format(Instant.ofEpochMilli(it))
            } ?: "尚未取樣 · 點 ↻ 更新"
            return WidgetPresentation(battery?.let { "$it%" } ?: "—", temperature,
                snapshot.memory?.let { "${it.percent}%" } ?: "—",
                snapshot.memory?.let { "${gib(it.used)} / ${gib(it.total)} GiB" } ?: "—",
                snapshot.storage?.let { "${it.percent}%" } ?: "—",
                snapshot.storage?.let { "可用 ${gib(it.available)} GiB" } ?: "—",
                cpu, snapshot.battery.firstOrNull { it.label == "充放電狀態" }?.value ?: "—", updated,
                battery, snapshot.memory?.percent, snapshot.storage?.percent, model,
                trafficBytes?.takeIf { it >= 0 }?.let { "${gib(it)} GiB" } ?: "—", brandMark,
                uptime = uptimeMillis?.let(::formatUptime) ?: "—", uptimeMillis = uptimeMillis?.takeIf { it >= 0 }, sampledAtMillis = snapshot.sampledAtMillis)
        }

        /** The two largest units. Hours and minutes with a colon would look like a time of day. AppDisplayPreferences translates these forms. */
        private fun formatUptime(milliseconds: Long): String {
            if (milliseconds < 0) return "—"
            val minutes = milliseconds / 60_000
            val hours = minutes / 60
            return when {
                hours == 0L -> "$minutes 分鐘"
                hours < 24 -> if (minutes % 60 == 0L) "$hours 小時" else "$hours 小時 ${minutes % 60} 分鐘"
                else -> if (hours % 24 == 0L) "${hours / 24} 天" else "${hours / 24} 天 ${hours % 24} 小時"
            }
        }
    }
}
