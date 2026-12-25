package dev.galaxy.toolbox.ui

import org.junit.Assert.*
import org.junit.Test

class ChartAxisTest {
    private val celsius = TemperatureQuantity(TemperatureDisplayUnit.CELSIUS)
    private val fahrenheit = TemperatureQuantity(TemperatureDisplayUnit.FAHRENHEIT)
    private fun ChartQuantity.marks(axis: ChartAxis) = axis.numbersDescending.map { mark(it, axis.step) }

    @Test fun everyScaleHoldsTheValuesWithNoMoreNumbersThanThereIsRoomFor() {
        val ranges = listOf(0.0 to 45.0, 42.0 to 42.0, 36.4 to 36.5, -12.0 to 3.0, 86.0 to 106.7, 0.0 to 0.0, -.3 to 118.0, 7.95 to 8.05, 30.0 to 50.0)
        for (quantity in listOf(celsius, fahrenheit, PowerQuantity)) for ((low, high) in ranges) for (most in 3..8) {
            val axis = quantity.axis(low, high, most)
            val case = "$quantity $low..$high in $most: ${quantity.marks(axis)}"
            assertTrue(case, axis.minimum <= low + 1e-9 && axis.maximum >= high - 1e-9)
            assertTrue(case, axis.numbersDescending.size in 2..most)
            assertEquals("no number stands there twice: $case", axis.numbersDescending.size, quantity.marks(axis).distinct().size)
            val span = if (quantity == PowerQuantity) maxOf(high, 0.0) - minOf(low, 0.0) else high - low
            assertTrue("the curve fills a good part of the scale: $case", span < 2.0 || span / (axis.maximum - axis.minimum) > .25)
        }
    }

    @Test fun aSteadyReadingDoesNotLookLikeAMountainRange() {
        val axis = celsius.axis(42.0, 42.1, 6)
        assertTrue(axis.minimum < 42.0 && axis.maximum > 42.1)
        assertTrue("${axis.maximum - axis.minimum}", axis.maximum - axis.minimum >= 1.0)
    }

    @Test fun fahrenheitHasRoundNumbersOfItsOwn() {
        // 30 to 41.5 °C. Converted Celsius numbers would be 77, 86, 95 and so on, or worse.
        assertEquals(listOf("110°", "105°", "100°", "95°", "90°", "85°"),
            fahrenheit.marks(fahrenheit.axis(fahrenheit.shown(30.0), fahrenheit.shown(41.5), 6)))
        assertEquals(listOf("45°", "40°", "35°", "30°", "25°"), celsius.marks(celsius.axis(30.0, 41.5, 6)))
        assertEquals("words stay in °C and are converted like every other text", "41.5 °C", fahrenheit.text(41.5))
    }

    @Test fun powerAlwaysShowsWhereZeroIs() {
        fun marks(low: Double, high: Double) = PowerQuantity.marks(PowerQuantity.axis(low, high, 6))
        assertEquals(listOf("20 W", "15 W", "10 W", "5 W", "0 W"), marks(7.0, 18.2))
        assertEquals("charging, then drained", listOf("20 W", "15 W", "10 W", "5 W", "0 W", "-5 W"), marks(-2.0, 18.2))
        assertEquals("0 W", marks(-7.0, -1.0).first())
        assertTrue(marks(-.02, .02).let { "0.0 W" in it && "-0.0 W" !in it })
    }

    @Test fun memoryIsShownOnTheWholeScale() {
        assertEquals(listOf("100%", "75%", "50%", "25%", "0%"), MemoryQuantity.marks(MemoryQuantity.axis(61.0, 68.0, 6)))
        assertEquals("large letters", listOf("100%", "50%", "0%"), MemoryQuantity.marks(MemoryQuantity.axis(61.0, 68.0, 4)))
        assertEquals(61.0, MemoryQuantity.shown(.61), .0001)
        assertEquals("61%", MemoryQuantity.text(.61))
    }
}
