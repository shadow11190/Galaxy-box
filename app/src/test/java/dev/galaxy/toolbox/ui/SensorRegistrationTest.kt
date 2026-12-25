package dev.galaxy.toolbox.ui

import android.hardware.Sensor
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.SensorEventBuilder
import org.robolectric.shadows.ShadowSensor
import org.robolectric.shadows.ShadowSensorManager

/**
 * How often the page asks for the sensors it shows.
 *
 * The package named below does not exist; naming it gives this class a simulated phone of its own. In one that other tests have used
 * before, the sensors still belong to their ShadowSensorManager and the counting one is never asked.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi", shadows = [CountingSensorManager::class], instrumentedPackages = ["dev.galaxy.sensorcount"])
class SensorRegistrationTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val phone by lazy { PhonePage(rule) }
    private val sensors get() = shadowOf(RuntimeEnvironment.getApplication().getSystemService(SensorManager::class.java))

    @Test fun everySensorIsAskedForOnlyOnce() {
        val light = ShadowSensor.newInstance(Sensor.TYPE_LIGHT)
        sensors.addSensor(light)
        sensors.addSensor(ShadowSensor.newInstance(Sensor.TYPE_PROXIMITY))
        CountingSensorManager.registrations = 0
        phone.show { SensorCard() }
        assertEquals(2, CountingSensorManager.registrations)
        rule.runOnUiThread { sensors.sendSensorEventToListeners(SensorEventBuilder.newBuilder().setSensor(light).setValues(floatArrayOf(120f)).build()) }
        rule.waitForIdle()
        rule.onNodeWithText("120.00").assertExists()
        phone.leave()
        assertEquals(0, sensors.listeners.size)
        phone.comeBack()
        assertEquals(4, CountingSensorManager.registrations)
        assertEquals(1, sensors.listeners.size)
    }
}

@Implements(SensorManager::class)
class CountingSensorManager : ShadowSensorManager() {
    @Implementation override fun registerListener(listener: SensorEventListener?, sensor: Sensor?, rate: Int): Boolean {
        registrations++
        return super.registerListener(listener, sensor, rate)
    }
    companion object { var registrations = 0 }
}