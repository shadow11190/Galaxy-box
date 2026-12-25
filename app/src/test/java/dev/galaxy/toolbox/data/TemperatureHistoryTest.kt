package dev.galaxy.toolbox.data

import dev.galaxy.toolbox.model.*
import org.junit.Assert.*
import org.junit.Test

/** An hour of every sensor, in bounded memory and in no time worth mentioning. */
class TemperatureHistoryTest {
    private val start = 1_795_179_600_000L
    private val history = TemperatureHistory()
    private fun sensors(count: Int) = List(count) { index ->
        val path = "/sys/class/thermal/thermal_zone$index/temp"
        val rule = TemperatureClassifier().classify("cpu$index", path, TemperatureSource.THERMAL, TemperatureUnit.MILLI_C)
        TemperatureDescriptor("cpu$index", "cpu$index", path, TemperatureSource.THERMAL, rule.unit, rule.classification)
    }
    private fun List<TemperatureDescriptor>.read(atMs: Long, celsius: (Int) -> Double) = mapIndexed { index, sensor ->
        TemperatureConversion.observation(sensor, TemperatureFileResult((celsius(index) * 1_000).toInt().toString(), TemperatureReadStatus.OK), atMs)
    }

    @Test fun sixtySensorsKeepAnHourWithItsPeaks() {
        val sensors = sensors(60)
        val samples = 2_100
        val before = System.nanoTime()
        repeat(samples) { sample ->
            val now = start + sample * 2_000L
            // Every sensor is hot for a single sample, forty minutes before the end.
            history.update(sensors.read(now) { if (sample == 900 + it) 95.0 else 40.0 + it / 10.0 }, now)
        }
        val milliseconds = (System.nanoTime() - before) / 1_000_000.0 / samples
        assertTrue("$milliseconds ms for a sample", milliseconds < 100)
        val now = start + (samples - 1) * 2_000L
        val series = history.series()
        assertEquals(60, series.size)
        series.values.forEachIndexed { index, points ->
            assertTrue("${points.size}", points.size in 470..490)
            assertTrue(points.first().atMs <= now - TimePoint.KEPT_MS + TimePoint.JOINED_MS && points.first().untilMs >= now - TimePoint.KEPT_MS)
            assertEquals(151, points.count { it.atMs >= now - TimePoint.EXACT_MS })
            assertEquals("the short peak is not lost", 95.0, points.maxOf { it.high!! }, .001)
            assertEquals(40.0 + index / 10.0, points.minOf { it.low!! }, .001)
            assertEquals(1, points.runs().size)
        }
    }

    @Test fun aPhoneWithHundredsOfSensorsKeepsFiveMinutes() {
        val sensors = sensors(TemperatureHistory.MANY_SERIES + 1)
        repeat(300) { sample -> history.update(sensors.read(start + sample * 2_000L) { 40.0 }, start + sample * 2_000L) }
        assertEquals(TemperatureHistory.MANY_SERIES + 1, history.series().size)
        assertTrue(history.series().values.all { it.size == 151 })
    }

    @Test fun whileAnotherPageIsOpenOnlyTheBatteryGoesOnAndTheOthersShowAGap() {
        val cpu = sensors(1)
        val rule = TemperatureClassifier().classify("battery", "Android/temperature", TemperatureSource.BATTERY_API, TemperatureUnit.DECI_C)
        val battery = TemperatureDescriptor("battery", "battery", "Android/temperature", TemperatureSource.BATTERY_API, rule.unit, rule.classification)
        repeat(90) { sample ->
            val now = start + sample * 2_000L
            val read = TemperatureConversion.observation(battery, TemperatureFileResult("320", TemperatureReadStatus.OK), now)
            history.update(listOf(read) + if (sample in 30..59) emptyList() else cpu.read(now) { 40.0 }, now)
        }
        assertEquals(1, history.series().getValue("battery").runs().size)
        assertEquals(listOf(30, 30), history.series().getValue("cpu0").runs().map { it.size })
    }
}
