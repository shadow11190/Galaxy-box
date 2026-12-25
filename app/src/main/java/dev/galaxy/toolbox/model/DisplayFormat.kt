package dev.galaxy.toolbox.model

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/** Each quantity is written in one way, so two places never show the same measurement differently. */
object DisplayFormat {
    fun current(microAmps: Int): String = "${thousands(microAmps.toLong())} mA"
    fun charge(microAmpHours: Long): String = "${thousands(microAmpHours)} mAh"
    fun energy(microWattHours: Long): String = "${thousands(microWattHours)} mWh"
    fun voltage(milliVolts: Int): String = String.format(Locale.ROOT, "%.3f V", milliVolts / 1000.0)

    fun duration(milliseconds: Long): String {
        val minutes = milliseconds.coerceAtLeast(0) / 60_000
        val days = minutes / 1440
        val hours = minutes / 60 % 24
        return listOfNotNull("$days 天".takeIf { days > 0 }, "$hours 小時".takeIf { minutes >= 60 }, "${minutes % 60} 分鐘").joinToString(" ")
    }

    fun dateTime(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault(), monthDay: String = "MM/dd"): String =
        Instant.ofEpochMilli(epochMillis).atZone(zone).format(DateTimeFormatter.ofPattern("$monthDay HH:mm:ss"))

    /** Rounded half up like "%.0f", but a tiny negative value never becomes "-0". */
    private fun thousands(value: Long): Long = (abs(value) + 500) / 1000 * if (value < 0) -1 else 1
}
