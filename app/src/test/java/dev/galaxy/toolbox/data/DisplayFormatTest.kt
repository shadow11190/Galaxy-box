package dev.galaxy.toolbox.data

import dev.galaxy.toolbox.model.DisplayFormat
import org.junit.Assert.assertEquals
import org.junit.Test

/** Cards, lists and reports all write a quantity with the same function. */
class DisplayFormatTest {
    private val minute = 60_000L
    private val hour = 60 * minute
    private val day = 24 * hour

    @Test fun electricalValuesAreRoundedOnceAndAlike() {
        assertEquals("1235 mA", DisplayFormat.current(1_234_567))
        assertEquals("-1235 mA", DisplayFormat.current(-1_234_567))
        assertEquals("no -0 for a current close to nothing", "0 mA", DisplayFormat.current(-400))
        assertEquals("-2147484 mA", DisplayFormat.current(Int.MIN_VALUE))
        assertEquals("4.312 V", DisplayFormat.voltage(4312))
        assertEquals("8.000 V", DisplayFormat.voltage(8000))
        assertEquals("4853 mAh", DisplayFormat.charge(4_852_500))
        assertEquals("larger than an Int", "3000000 mWh", DisplayFormat.energy(3_000_000_000))
    }

    @Test fun durationsHaveDaysHoursAndMinutes() {
        assertEquals("3 天 0 小時 1 分鐘", DisplayFormat.duration(3 * day + minute))
        assertEquals("1 小時 0 分鐘", DisplayFormat.duration(hour + 59_999))
        assertEquals("59 分鐘", DisplayFormat.duration(hour - 1))
        assertEquals("0 分鐘", DisplayFormat.duration(0))
        assertEquals("0 分鐘", DisplayFormat.duration(-5 * hour))
    }
}
