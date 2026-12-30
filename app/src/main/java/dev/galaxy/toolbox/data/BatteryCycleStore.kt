package dev.galaxy.toolbox.data

import android.content.Context
import androidx.core.content.edit
import dev.galaxy.toolbox.model.BatteryCycles
import dev.galaxy.toolbox.model.CycleOrigin
import dev.galaxy.toolbox.model.TemperatureReadStatus

/**
 * The last cycle count read through ADB. Shizuku usually has to be started again after a restart of the phone, and the count changes
 * slowly, so the last one stays on the page with its time. It is left out of backups: it belongs to this battery.
 */
class BatteryCycleStore(context: Context) {
    private val prefs = context.getSharedPreferences("battery_cycles", Context.MODE_PRIVATE)

    fun read(): BatteryCycles? = runCatching {
        val origin = CycleOrigin.entries.firstOrNull { it.name == prefs.getString("origin", null) } ?: return null
        val raw = prefs.getString("raw", null).orEmpty().split(',').mapNotNull(String::toIntOrNull)
        BatteryCycles.of(origin, raw, prefs.getLong("at", 0), prefs.getString("reader", null).orEmpty())?.takeIf { it.atMs > 0 }
    }.getOrNull()

    fun write(cycles: BatteryCycles) = prefs.edit {
        putString("origin", cycles.origin.name)
        putString("raw", cycles.raw.joinToString(","))
        putLong("at", cycles.atMs)
        putString("reader", cycles.reader)
    }

    /** When a read was last started, whatever came of it. */
    var triedAtMs: Long?
        get() = runCatching { prefs.getLong("tried", 0) }.getOrNull()?.takeIf { it > 0 }
        set(value) = prefs.edit { if (value == null) remove("tried") else putLong("tried", value) }
}

/**
 * Phones without the count in the battery broadcast, above all those before Android 14, may still let apps read the file of the driver.
 * A file that is refused is not tried again until the app is started anew, and a count is good for ten minutes.
 */
class CycleFiles(private val files: TemperatureFiles, private val clock: () -> Long) {
    private var open = CycleOrigin.files
    private var last: BatteryCycles? = null
    private var readAt: Long? = null

    fun read(nowMs: Long): BatteryCycles? {
        val now = clock()
        readAt?.let { if (now - it < 600_000L) return last }
        readAt = now
        last = null
        open = open.filter { origin ->
            if (last != null) return@filter true
            val directory = origin.place.substringBeforeLast('/')
            if (origin.place.startsWith("/sys/class/power_supply/") && !CycleOrigin.isBattery(origin.place, files.read("$directory/type").raw)) return@filter false
            val result = files.read(origin.place)
            if (result.status == TemperatureReadStatus.OK) last = result.raw?.trim()?.toIntOrNull()?.let { BatteryCycles.of(origin, listOf(it), nowMs) }
            result.status == TemperatureReadStatus.OK || result.status == TemperatureReadStatus.NO_DATA
        }
        return last
    }
}
