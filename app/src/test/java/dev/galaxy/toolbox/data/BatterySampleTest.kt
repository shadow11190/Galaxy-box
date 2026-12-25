package dev.galaxy.toolbox.data

import android.content.Intent
import android.os.BatteryManager
import dev.galaxy.toolbox.model.Reading
import dev.galaxy.toolbox.model.ReadingReliability
import dev.galaxy.toolbox.model.Snapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

/** The rows of a real sample: written like the charging card and the widgets write the same numbers. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 34, 36])
class BatterySampleTest {
    private val app = RuntimeEnvironment.getApplication()

    @Suppress("DEPRECATION") private fun sample(milliVolts: Int): Snapshot {
        shadowOf(app.getSystemService(BatteryManager::class.java)).apply {
            setIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW, -1_234_567)
            setIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER, 3_012_400)
        }
        app.sendStickyBroadcast(Intent(Intent.ACTION_BATTERY_CHANGED).putExtra(BatteryManager.EXTRA_LEVEL, 62)
            .putExtra(BatteryManager.EXTRA_SCALE, 100).putExtra(BatteryManager.EXTRA_VOLTAGE, milliVolts)
            .putExtra(BatteryManager.EXTRA_TEMPERATURE, 310))
        return HardwareRepository(app).sample()
    }
    private fun Snapshot.row(label: String): Reading = (hardware + battery).single { it.label == label }

    @Test fun rowsUseTheSameUnitsAsTheCards() {
        ShadowSystemClock.advanceBy(Duration.ofDays(3).plusMinutes(1))
        val sample = sample(4312)
        assertEquals("62%", sample.row("電量").value)
        assertEquals("31.0 °C", sample.row("電池溫度").value)
        assertEquals("4.312 V", sample.row("電壓").value)
        assertEquals("-1235 mA", sample.row("瞬時電流").value)
        assertTrue("the exact number stays in the details", "-1234567 µA" in sample.row("瞬時電流").detail)
        assertEquals("3012 mAh", sample.row("剩餘電荷").value)
        assertEquals("3 天 0 小時 1 分鐘", sample.row("已開機").value)
        assertNull("one cell has no voltage per cell", sample.row("雙電芯 · 每芯條件電壓").value)
        assertFalse((sample.hardware + sample.battery).any { it.value.orEmpty().endsWith(" mV") })
    }

    /** Half of a measured voltage is only right when the two cells are really in series, which nobody confirmed. */
    @Test fun theVoltagePerCellIsAnEstimate() {
        val sample = sample(8624)
        assertEquals("8.624 V", sample.row("電壓").value)
        assertEquals(ReadingReliability.SYSTEM, sample.row("電壓").reliability)
        assertEquals("4.312 V", sample.row("雙電芯 · 每芯條件電壓").value)
        assertEquals(ReadingReliability.ESTIMATE, sample.row("雙電芯 · 每芯條件電壓").reliability)
    }
}
