package dev.galaxy.toolbox.data

import dev.galaxy.toolbox.model.*
import org.junit.Assert.*
import org.junit.Test

/** What is kept of a long series of readings, and which of them one line connects. */
class TimeSeriesTest {
    private val start = 1_795_179_600_000L

    /** Samples every two seconds, the way the app takes them; null is a reading that failed. */
    private fun sampled(count: Int, before: List<TimePoint> = emptyList(), from: Long = start, value: (Int) -> Double?): List<TimePoint> {
        var points = before
        repeat(count) { index -> val now = from + index * 2_000L; points = points.recent(TimePoint(now, value(index)), now) }
        return points
    }

    @Test fun fiveMinutesStayExactAndTheHourBeforeKeepsItsExtremes() {
        // Two hours, with a short peak and a short dip twenty minutes before the end.
        val points = sampled(3_600) { if (it == 3_000) 90.0 else if (it == 3_001) 10.0 else 40.0 }
        val now = start + 3_599 * 2_000L
        val exact = points.filter { it.atMs >= now - TimePoint.EXACT_MS }
        assertEquals(151, exact.size)
        assertTrue(exact.all { it.samples == 1 && it.atMs == it.untilMs })
        assertTrue("an hour in ${points.size} points", points.size in 470..490)
        assertTrue(points.first().untilMs >= now - TimePoint.KEPT_MS && points.first().atMs <= now - TimePoint.KEPT_MS + 10_000)
        val lively = points.single { it.high == 90.0 }
        assertEquals("the dip lies in the same ten seconds", 10.0, lively.low!!, 0.0)
        assertEquals((90.0 + 10.0 + 3 * 40.0) / 5, lively.value!!, .0001)
        assertEquals(5, lively.samples)
        assertEquals("one line", 1, points.runs().size)
        assertEquals("nothing is lost and nothing counted twice", points.size, points.map { it.atMs }.distinct().size)
        assertTrue(points.zipWithNext().all { (a, b) -> a.untilMs < b.atMs })
    }

    @Test fun aPauseAndAFailureStayGapsWhenTheyGetOld() {
        var points = sampled(300) { 40.0 }
        points = sampled(300, points, start + 600_000 + 60_000) { if (it in 102..131) null else 45.0 }
        val before = points.runs()
        assertEquals(3, before.size)
        // Half an hour later everything of that has been joined.
        points = sampled(900, points, start + 1_260_000) { 50.0 }
        val runs = points.runs()
        assertEquals(before.size, runs.size)
        assertTrue("the app was left for a minute", runs[1].first().atMs - runs[0].last().untilMs >= 60_000)
        assertTrue("the sensor failed for a minute", runs[2].first().atMs - runs[1].last().untilMs >= 60_000)
    }

    @Test fun threeMissedSamplesAreAGapAndASlowOneIsNot() {
        fun runs(vararg seconds: Int) = seconds.map { TimePoint(it * 1_000L, 1.0) }.runs().size
        assertEquals(1, runs(0, 2, 4, 9, 15))
        assertEquals(2, runs(0, 2, 4, 11))
        assertEquals("a failure separates even neighbours", 2, listOf(TimePoint(0, 1.0), TimePoint(2_000, null), TimePoint(4_000, 1.0)).runs().size)
        assertTrue(listOf(TimePoint(0, null)).runs().isEmpty())
    }

    @Test fun aClockThatWasSetBackAndADoubleReadingDoNoHarm() {
        val points = sampled(100) { 40.0 }
        val back = start + 50_000
        assertEquals("what would lie in the future is gone", 26, points.recent(null, back).size)
        val again = points.recent(points.last(), points.last().atMs)
        assertEquals(points.size, again.size)
    }

    @Test fun joiningKeepsTheMeanAndTheExtremes() {
        val points = List(1_000) { TimePoint(it * 2_000L, (it % 10).toDouble()) }
        val joined = points.within(180)
        assertTrue("${joined.size}", joined.size in 90..180)
        assertEquals(0L, joined.first().atMs)
        assertEquals(1_998_000L, joined.last().untilMs)
        assertEquals(1_000, joined.sumOf { it.samples })
        assertEquals(4.5, joined.sumOf { it.value!! * it.samples } / 1_000, .0001)
        assertEquals(0.0, joined.minOf { it.low!! }, 0.0)
        assertEquals(9.0, joined.maxOf { it.high!! }, 0.0)
        assertSame("what fits stays as it is", joined, joined.within(180))
    }
}
