package dev.galaxy.toolbox.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GlassAreasTest {
    @get:Rule val rule = createComposeRule()

    /** The names are in the settings of every phone that has this version. */
    @Test fun storedNamesStayAsTheyAre() = assertEquals(mapOf("navigation" to true, "header" to true, "tabs" to true, "cards" to false, "settings" to true, "dialogs" to true),
        GlassArea.entries.associate { it.key to it.initially })

    @Test fun everySwitchOnlyChangesItsOwnArea() {
        var tier by mutableStateOf(GlassTier.REFRACTIVE)
        var areas by mutableStateOf(GlassArea.entries.toSet())
        val seen = mutableMapOf<GlassArea, GlassTier>()
        rule.setContent {
            CompositionLocalProvider(LocalGlassTier provides tier, LocalGlassAreas provides areas) {
                GlassArea.entries.forEach { area -> GlassAreaContent(area) { seen[area] = LocalGlassTier.current } }
            }
        }
        for (off in GlassArea.entries) {
            rule.runOnIdle { areas = GlassArea.entries.toSet() - off }
            rule.runOnIdle { assertEquals(GlassArea.entries.associateWith { if (it == off) GlassTier.OFF else GlassTier.REFRACTIVE }, seen) }
        }
        // The switch for everything and "reduce transparency" stand above the areas.
        for (whole in listOf(GlassTier.OFF, GlassTier.REDUCED)) {
            rule.runOnIdle { tier = whole; areas = GlassArea.entries.toSet() }
            rule.runOnIdle { assertEquals(GlassArea.entries.associateWith { whole }, seen) }
        }
    }
}
