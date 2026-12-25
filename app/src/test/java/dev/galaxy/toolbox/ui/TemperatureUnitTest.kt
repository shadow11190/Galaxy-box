package dev.galaxy.toolbox.ui

import androidx.core.text.util.LocalePreferences
import dev.galaxy.toolbox.ui.TemperatureDisplayUnit.CELSIUS
import dev.galaxy.toolbox.ui.TemperatureDisplayUnit.FAHRENHEIT
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.Locale

/** Nobody has to look for a setting to see the unit that is usual where they live. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 34, 36])
class TemperatureUnitTest {
    private val app = RuntimeEnvironment.getApplication()
    private val stored get() = app.getSharedPreferences("display", 0)
    private val before = Locale.getDefault()

    @After fun restore() { Locale.setDefault(before); stored.edit().remove("temperature_unit").commit() }
    private fun unitIn(tag: String): TemperatureDisplayUnit {
        Locale.setDefault(Locale.forLanguageTag(tag))
        return AppDisplayPreferences.temperatureUnit(app)
    }

    @Test fun theRegionDecidesUntilSomebodyChooses() {
        for ((tag, unit) in listOf("en-US" to FAHRENHEIT, "zh-Hant-TW" to CELSIUS, "en-GB" to CELSIUS, "es-US" to FAHRENHEIT, "zh-Hans-CN" to CELSIUS))
            assertEquals(tag, unit, unitIn(tag))
        assertEquals("a change of the region is noticed again", FAHRENHEIT, unitIn("en-US"))
    }

    /** Android 14 and later have a temperature unit for all apps. It comes with the language. */
    @Test fun thePreferenceForAllAppsIsStrongerThanTheRegion() {
        assertEquals(CELSIUS, unitIn("en-US-u-mu-${LocalePreferences.TemperatureUnit.CELSIUS}"))
        assertEquals(FAHRENHEIT, unitIn("zh-Hant-TW-u-mu-${LocalePreferences.TemperatureUnit.FAHRENHEIT}"))
    }

    @Test fun aChoiceInTheAppIsKeptEverywhere() {
        stored.edit().putString("temperature_unit", "c").commit()
        assertEquals(CELSIUS, unitIn("en-US"))
        stored.edit().putString("temperature_unit", "f").commit()
        assertEquals(FAHRENHEIT, unitIn("zh-Hant-TW"))
    }
}
