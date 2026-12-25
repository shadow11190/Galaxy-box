package dev.galaxy.toolbox.data

import android.content.Context
import dev.galaxy.toolbox.model.ChargingPoint
import dev.galaxy.toolbox.model.ChargingTestResult
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToLong

internal class ChargingTestHistory(context: Context) {
    private val preferences = context.getSharedPreferences("charging_tests", Context.MODE_PRIVATE)

    fun read(): List<ChargingTestResult> {
        val records = runCatching { JSONArray(preferences.getString("history", "[]")) }.getOrElse { JSONArray() }
        return (0 until records.length()).mapNotNull { index ->
            runCatching {
                val item = records.getJSONObject(index)
                ChargingTestResult(
                    startedAt = item.getLong("start"), durationMs = item.getLong("duration"),
                    samples = item.getInt("samples"), peak = item.optDouble("peak").takeIf { it.isFinite() },
                    integratedWattMs = item.getDouble("area"), measuredMs = item.getLong("measured"),
                    startPercent = item.optInt("from", -1).takeIf { it in 0..100 },
                    endPercent = item.optInt("to", -1).takeIf { it in 0..100 },
                    estimatedVoltage = item.optBoolean("estimated"),
                    // The figures of a record are worth keeping even if its curve cannot be read.
                    points = runCatching { points(item.optString("curve")) }.getOrDefault(emptyList()),
                )
            }.getOrNull()
        }
    }

    fun save(history: List<ChargingTestResult>) {
        val records = JSONArray()
        history.forEach { result ->
            records.put(JSONObject().apply {
                put("start", result.startedAt)
                put("duration", result.durationMs)
                put("samples", result.samples)
                put("peak", result.peak)
                put("area", result.integratedWattMs)
                put("measured", result.measuredMs)
                put("from", result.startPercent)
                put("to", result.endPercent)
                put("estimated", result.estimatedVoltage)
                if (result.points.isNotEmpty()) put("curve", curve(result.points))
            })
        }
        preferences.edit().putString("history", records.toString()).apply()
    }

    /**
     * "Time,power" of every point, in milliseconds and hundredths of a watt; the power of a failed reading is empty.
     * Points that stand for several readings also have the time of the last one, the lowest and the highest power.
     */
    private fun curve(points: List<ChargingPoint>) = buildString(points.size * 24) {
        fun add(watts: Double?) { append(','); watts?.let { append((it * 100).roundToLong()) } }
        points.forEach { point ->
            if (isNotEmpty()) append(';')
            append(point.atMs); add(point.value)
            if (point.untilMs != point.atMs) { append(',').append(point.untilMs); add(point.low); add(point.high) }
        }
    }
    private fun points(curve: String): List<ChargingPoint> = if (curve.isEmpty()) emptyList() else curve.split(';').map { text ->
        val parts = text.split(',')
        fun watts(index: Int) = parts[index].takeIf { it.isNotEmpty() }?.let { it.toLong() / 100.0 }
        if (parts.size == 2) ChargingPoint(parts[0].toLong(), watts(1))
        else ChargingPoint(parts[0].toLong(), watts(1), parts[2].toLong(), watts(3), watts(4))
    }
}
