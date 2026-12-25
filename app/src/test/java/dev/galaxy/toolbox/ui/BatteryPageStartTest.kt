package dev.galaxy.toolbox.ui

import android.os.BatteryManager
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import dev.galaxy.toolbox.model.BatteryPresentation
import dev.galaxy.toolbox.model.ChargingPowerReading
import dev.galaxy.toolbox.model.Snapshot
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers

/** The battery page may be on the screen before the first sample is there, for example after Android had ended the app. Its values must not end up above the edge then. */
@RunWith(ParameterizedRobolectricTestRunner::class) @Config(sdk = [34]) @GraphicsMode(GraphicsMode.Mode.NATIVE)
class BatteryPageStartTest internal constructor(private val case: WindowCase) : AppWindows() {
    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun cases() = (TestWindows.phones + TestWindows.foldables).filter { it.name == "phone" || it.name == "wide-inner" }
            .flatMap { listOf(WindowCase(it, AppStyle.LIQUID_GLASS, false), WindowCase(it, AppStyle.MIUIX, false)) }.map { arrayOf<Any>(it) }
    }

    @Test fun theFirstSampleShowsUpInSight() = inApp(case) {
        fill(sample().copy(snapshot = Snapshot())); settle()
        tab("電池")
        rule.onNodeWithText("電池「良好」", substring = true).assertIsDisplayed()
        val values = BatteryPresentation.visible(sample().snapshot.battery)
        rule.onAllNodesWithText(values.first().label).assertCountEquals(0)
        fill(); settle()
        save("battery-start")
        rule.onAllNodesWithText(values[0].label).onFirst().assertIsDisplayed()
        rule.onAllNodesWithText(values[1].label).onFirst().assertIsDisplayed()
    }
}

@RunWith(RobolectricTestRunner::class) @Config(sdk = [34])
class BatteryReadOptionsHintTest {
    @get:Rule val rule = createComposeRule()
    private val brand = Build.MANUFACTURER
    @After fun restore() = ReflectionHelpers.setStaticField(Build::class.java, "MANUFACTURER", brand)

    /** The hint asks for something that has been done as soon as the switch is on. */
    @Test fun theHintGoesWithTheSwitch() {
        ReflectionHelpers.setStaticField(Build::class.java, "MANUFACTURER", "Xiaomi")
        var reading by mutableStateOf(ChargingPowerReading(currentMicroAmps = -2_000_000, voltageMilliVolts = 4000, batteryPercent = 50,
            connected = true, atMs = 1, statusCode = BatteryManager.BATTERY_STATUS_CHARGING))
        rule.setContent { GalaxyBoxTheme(false) { BatteryReadOptionsCard(reading) } }
        fun hints() = rule.onAllNodesWithText("可嘗試開啟反轉", substring = true).fetchSemanticsNodes().size
        val switch = rule.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)).onFirst()
        assertEquals(1, hints())
        switch.performClick()
        assertEquals("with the tap", 0, hints())
        reading = reading.copy(invertCurrent = true, atMs = 2)
        rule.waitForIdle()
        assertEquals("+8.0 W", reading.wattsText)
        assertEquals("with the next sample", 0, hints())
        switch.performClick()
        assertEquals("off again", 1, hints())
    }
}
