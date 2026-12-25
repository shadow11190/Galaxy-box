package dev.galaxy.toolbox.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import dev.galaxy.toolbox.model.HardwareCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** The categories of the hardware page as a strip of glass, with a switch of its own. */
class TabStripGlassTest : LayeredPictures() {
    private var areas by mutableStateOf(GlassArea.initial)
    private var category by mutableStateOf(HardwareCategory.CPU)

    private fun strip(style: AppStyle = AppStyle.LIQUID_GLASS) = show(style) {
        CompositionLocalProvider(LocalGlassAreas provides areas) {
            val appearance = rememberGlassAppearance(SampleArea.ELEMENT)
            Box(Modifier.padding(start = 20.dp, end = 20.dp, top = 260.dp)) { key(place) { HardwareCategoryTabs(category, { category = it }, tabs, appearance) } }
        }
    }
    private val tabs = LazyListState()
    /** The strip exists anew at each of its places. */
    private var place by mutableIntStateOf(0)

    /** Darkest and brightest place close to the upper edge of the strip, where no names are. */
    private fun range(picture: Bitmap): Pair<Float, Float> {
        val strip = bounds("hardware-category-glass")
        val seen = (0..200).map {
            val at = picture.getPixel((strip.left + strip.height + (strip.width - 2 * strip.height) * it / 200f).toInt(), (strip.top + 5).toInt())
            (.2126f * (at shr 16 and 255) + .7152f * (at shr 8 and 255) + .0722f * (at and 255)) / 255f
        }
        return seen.min() to seen.max()
    }

    private fun shows(style: AppStyle, name: String) {
        strip(style)
        for (isDark in listOf(false, true)) {
            rule.runOnIdle { dark = isDark }
            pass()
            val (darkest, brightest) = range(picture("$name-${if (isDark) "dark" else "light"}"))
            assertTrue("the page shows through, $darkest to $brightest", brightest - darkest > .06f)
            assertTrue("and is soft, $darkest to $brightest", brightest - darkest < .5f)
        }
        assertEquals(0, failures)
    }
    @Test fun pageShowsThroughTheStrip() = shows(AppStyle.LIQUID_GLASS, "tabs")
    // The test renderer cannot read the shaders that MIUIX uses for its shapes on Android 13 and newer.
    @Test @Config(sdk = [26]) fun pageShowsThroughTheStripInTheOtherStyle() = shows(AppStyle.MIUIX, "tabs-miuix")

    @Test fun withoutItsSwitchTheStripIsFlatAndTheBarStaysGlass() {
        strip()
        rule.runOnIdle { areas = areas - GlassArea.TABS }
        pass()
        val (darkest, brightest) = bounds("hardware-category-tabs").let { row -> picture("tabs-off").let { shot ->
            val seen = (0..200).map { shot.getPixel((row.right - row.width * .6f * it / 200f - row.height / 2f).toInt(), (row.top + 2).toInt()) and 255 }
            seen.min() to seen.max()
        } }
        assertTrue("nothing shows through, $darkest to $brightest", brightest - darkest <= 2)
        rule.onNodeWithTag("hardware-category-glass").assertDoesNotExist()
        rule.onNodeWithTag("navigation-panel", useUnmergedTree = true).assertExists()
        rule.runOnIdle { areas = areas + GlassArea.TABS }
        pass()
        rule.onNodeWithTag("hardware-category-glass").assertExists()
    }

    /** Until the first copy arrives, the strip at its new place shows what it showed before, not an empty capsule. */
    @Test fun stripDoesNotBlinkWhenItChangesItsPlace() {
        strip()
        rule.runOnIdle { copies.run(false); place++ }
        rule.waitForIdle()
        val (darkest, brightest) = range(picture("tabs-moved"))
        assertTrue("the page still shows through, $darkest to $brightest", brightest - darkest > .06f)
    }

    /** The lens is only there on the way. Afterwards the selection lies flat behind the name again. */
    @Test @Config(sdk = [26]) fun tapSendsALensToTheOtherTab() {
        strip()
        val row = bounds("hardware-category-tabs")
        val before = picture("tabs-before")
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("溫度").performClick()
        rule.mainClock.advanceTimeBy(140)
        rule.onNodeWithTag("hardware-category-lens").assertDoesNotExist()
        rule.mainClock.autoAdvance = true
        pass()
        rule.onNodeWithText("溫度").assertIsSelected()
        val tab: Rect = rule.onNodeWithText("溫度").fetchSemanticsNode().boundsInRoot
        assertEquals("the selection has arrived", tab.center.x, bounds("hardware-category-lens").center.x, 2f)
        val after = picture("tabs-after")
        fun different(area: Rect): Int {
            var count = 0
            for (y in area.top.toInt() until area.bottom.toInt()) for (x in area.left.toInt() until area.right.toInt()) if (before.getPixel(x, y) != after.getPixel(x, y)) count++
            return count
        }
        assertTrue("the new tab is marked", different(tab) > tab.width * tab.height / 2)
        assertTrue("the strip has not moved", bounds("hardware-category-tabs") == row)
        assertEquals(0, failures)
    }
}
