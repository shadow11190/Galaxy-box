package dev.galaxy.toolbox.data

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.galaxy.toolbox.ui.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LiquidControlsTest {
    @get:Rule val rule = createComposeRule()
    private var rtl by mutableStateOf(false)
    private var liquid by mutableStateOf(true)
    private fun show(content: @Composable () -> Unit) = rule.setContent {
        GalaxyBoxTheme(dark = true) {
            CompositionLocalProvider(LocalLiquidControls provides liquid,
                LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr, content = content)
        }
    }
    private fun control() = rule.onNodeWithTag("control")
    /** Down on one side of the control and in steps to the other. */
    private fun TouchInjectionScope.drag(from: Float, to: Float) {
        down(Offset(width * from, centerY))
        repeat(6) { moveTo(Offset(width * (from + (to - from) * (it + 1) / 6f), centerY), delayMillis = 32) }
    }

    @Test fun switchReportsEachChangeOnceForTapsAndDrags() {
        val reports = mutableListOf<Boolean>()
        var on by mutableStateOf(false)
        show { LiquidSwitch(on, { reports += it; on = it }, Modifier.testTag("control"), enabled = true) }
        for (glass in listOf(true, false)) for (mirrored in listOf(false, true)) {
            rule.runOnIdle { liquid = glass; rtl = mirrored; reports.clear() }
            val off = if (mirrored) .8f else .2f
            control().assertIsOff().performClick().assertIsOn()
            control().performTouchInput { drag(1f - off, off) }
            rule.runOnIdle { assertEquals("A drag reports nothing before the release", listOf(true), reports) }
            control().performTouchInput { up() }
            control().assertIsOff()
            // Over to the other side, but let go near the start again.
            control().performTouchInput { drag(off, 1f - off); moveTo(Offset(width * off, centerY), delayMillis = 64); up() }
            control().assertIsOff()
            rule.runOnIdle { assertEquals("glass $glass, mirrored $mirrored", listOf(true, false), reports) }
        }
    }

    @Test fun cancelledDragAndDisabledSwitchReportNothing() {
        val reports = mutableListOf<Boolean>()
        var enabled by mutableStateOf(true)
        show { LiquidSwitch(false, { reports += it }, Modifier.testTag("control"), enabled) }
        control().performTouchInput { drag(.2f, .9f); cancel() }
        rule.runOnIdle { assertTrue(reports.isEmpty()); enabled = false }
        control().assertIsNotEnabled().performTouchInput { drag(.2f, .9f); up() }
        control().performTouchInput { click() }
        rule.runOnIdle { assertTrue(reports.isEmpty()) }
    }

    @Test fun switchKeepsATouchTargetOf48Dp() {
        show { LiquidSwitch(true, {}, Modifier.testTag("control"), enabled = true) }
        control().assertHeightIsEqualTo(48.dp).assertWidthIsAtLeast(48.dp)
    }

    @Test fun sliderKeepsTapsDragsStepsAndTheEndCallback() {
        var value by mutableFloatStateOf(0f)
        var finished = 0
        show { Box(Modifier.width(300.dp)) {
            LiquidSlider(value, { value = it }, Modifier.testTag("control"), true, 0f..10f, 9) { finished++ }
        } }
        fun info() = control().fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo]
        control().performTouchInput { click(center) }
        rule.runOnIdle { assertEquals(5f, value, .01f); assertEquals(1, finished) }
        control().performTouchInput { drag(.5f, 1f) }
        rule.runOnIdle { assertEquals(10f, value, .01f); assertEquals(1, finished) }
        control().performTouchInput { up() }
        rule.runOnIdle { assertEquals(2, finished); assertEquals(10f, info().current, .01f); assertEquals(9, info().steps) }
        control().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress) { it(3f) }
        rule.runOnIdle { assertEquals(3f, value, .01f) }
    }

    @Test fun segmentsChangeOnATapAndAfterADragOfTheSelection() {
        val reports = mutableListOf<String>()
        var selected by mutableStateOf("一")
        val options = listOf("一", "二", "三")
        show { Box(Modifier.width(300.dp)) {
            AppSegmentedControl(options, selected, { it }, { reports += it; selected = it }, Modifier.testTag("control"))
        } }
        for (mirrored in listOf(false, true)) {
            rule.runOnIdle { rtl = mirrored; selected = "一"; reports.clear() }
            fun place(index: Int) = ((index + .5f) / 3f).let { if (mirrored) 1f - it else it }
            rule.onNodeWithText("二").performClick().assertIsSelected()
            control().performTouchInput { drag(place(1), place(2)) }
            rule.runOnIdle { assertEquals(listOf("二"), reports) }
            control().performTouchInput { up() }
            rule.onNodeWithText("三").assertIsSelected()
            control().performTouchInput { drag(place(2), place(0)); cancel() }
            rule.onNodeWithText("三").assertIsSelected()
            // A finger that starts elsewhere selects the segment it leaves.
            control().performTouchInput { drag(place(0), place(1)); up() }
            rule.onNodeWithText("二").assertIsSelected()
            rule.runOnIdle { assertEquals("mirrored $mirrored", listOf("二", "三", "二"), reports) }
        }
    }

    @Test fun selectionRestsOnItsSegment() {
        var selected by mutableStateOf("一")
        show { Box(Modifier.width(300.dp)) {
            AppSegmentedControl(listOf("一", "二", "三"), selected, { it }, { selected = it }, Modifier.testTag("control"))
        } }
        for (option in listOf("三", "一", "二")) {
            rule.onNodeWithText(option).performClick()
            rule.waitForIdle()
            val label = rule.onNodeWithText(option, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val pill = rule.onNodeWithTag("segment-selection", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            assertTrue("$pill must hold $label", pill.left <= label.left && pill.right >= label.right)
        }
    }
}