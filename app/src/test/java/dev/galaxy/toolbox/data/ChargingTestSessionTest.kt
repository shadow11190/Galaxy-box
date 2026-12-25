package dev.galaxy.toolbox.data

import dev.galaxy.toolbox.model.ChargingPowerReading
import dev.galaxy.toolbox.model.ChargingTestResult
import dev.galaxy.toolbox.model.ChargingTestState
import dev.galaxy.toolbox.model.addReading
import dev.galaxy.toolbox.model.runs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChargingTestSessionTest {
    @Test fun netEnergyPreservesSignAndSkipsMissingReadingsAndLongGaps() {
        val initial = ChargingTestState(active = true, result = ChargingTestResult(startedAt = 1))
        val charging = ChargingPowerReading(currentMicroAmps = -2_000_000, voltageMilliVolts = 4000,
            invertCurrent = true, voltageEstimated = true)
        val discharging = charging.copy(currentMicroAmps = 1_000_000)
        val result = requireNotNull(initial.addReading(charging, 0)
            .addReading(discharging, 2_000)
            .addReading(null, 4_000)
            .addReading(charging, 6_000)
            .addReading(charging, 14_000).result)
        assertEquals(4, result.samples)
        assertEquals(2_000L, result.measuredMs)
        assertEquals(8.0, requireNotNull(result.peak), 0.001)
        assertEquals(2.0, requireNotNull(result.average), 0.001)
        assertEquals(4_000.0 / 3_600_000, requireNotNull(result.energyWh), 0.000001)
        assertEquals(true, result.estimatedVoltage)
    }

    /** The curve used to keep the last 180 readings: after six minutes its beginning was gone. */
    @Test fun aLongTestKeepsItsWholeCurveAndExactFigures() {
        val watts = { index: Int -> 18.0 - index * .009 + (index % 3) }
        var test = ChargingTestState(active = true, result = ChargingTestResult(startedAt = 1))
        repeat(1_801) { index ->
            // Two minutes in the middle cannot be read.
            val reading = if (index in 900..959) null else ChargingPowerReading((watts(index) / 4 * 1_000_000).toInt(), 4000)
            test = test.addReading(reading, index * 2_000L)
            assertTrue("${test.points.size} points", test.points.size <= ChargingTestState.CURVE_POINTS)
            assertEquals("the large figure is the newest reading, not a mean", reading?.watts, test.points.last().value)
        }
        val points = test.points
        assertEquals(0L, points.first().atMs)
        assertEquals(3_600_000L, points.last().untilMs)
        assertTrue("fine enough to see something", points.size > 90)
        val runs = points.runs()
        assertEquals("the time without readings stays open", 2, runs.size)
        assertTrue(runs[1].first().atMs - runs[0].last().untilMs >= 118_000)
        val result = requireNotNull(test.result)
        assertEquals(1_741, result.samples)
        assertEquals((899 + 840) * 2_000L, result.measuredMs)
        val valid = (0..1_800).filter { it !in 900..959 }
        val area = valid.zipWithNext().filter { (a, b) -> b == a + 1 }.sumOf { (a, b) -> (watts(a) + watts(b)) * 1_000 }
        assertEquals("joining the curve does not touch the average", area / result.measuredMs, requireNotNull(result.average), .0001)
        assertEquals(valid.maxOf(watts), requireNotNull(result.peak), .0001)
        assertEquals(requireNotNull(result.peak), points.maxOf { it.high ?: 0.0 }, .0001)
    }
}
