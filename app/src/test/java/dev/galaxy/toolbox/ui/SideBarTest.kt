package dev.galaxy.toolbox.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The glass bar at the side of an unfolded or turned device behaves like the one at the lower edge of a phone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w860dp-h608dp-land-hdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SideBarTest {
    @get:Rule val rule = createComposeRule()
    private var selected by mutableIntStateOf(0)
    private var height by mutableStateOf(560.dp)
    private var fontScale by mutableFloatStateOf(1f)
    private var rtl by mutableStateOf(false)
    private var names by mutableStateOf(listOf("總覽", "硬體", "電池", "更新", "檢測"))
    private val changes = mutableListOf<Int>()

    private fun setup(tier: GlassTier = GlassTier.STATIC, glass: Boolean = false, visible: Boolean = true) = rule.setContent {
        val original = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(original.density, fontScale),
            LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
            GalaxyBoxTheme(false) {
                val source = rememberLayerBackdrop()
                val motion = rememberNavigationMotion(selected, names.size)
                CompositionLocalProvider(LocalGlass provides GlassEnvironment(glass, source) {}, LocalGlassTier provides tier) {
                    Box(Modifier.fillMaxWidth().height(height)) {
                        GalaxyBackdrop(if (glass) Modifier.layerBackdrop(source) else Modifier)
                        AdaptiveNavigationRail(names, selected, { changes += it; selected = it }, source, visible, motion, { 0 })
                    }
                }
            }
        }
    }

    private fun bar() = rule.onNodeWithTag("side-navigation")
    private fun page(index: Int) = rule.onNodeWithTag("navigation-page-$index")
    private fun bounds(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    private fun px(dp: Dp) = with(rule.density) { dp.toPx() }
    private fun position() = bar().fetchSemanticsNode().config[NavigationPosition]

    private fun assertSelectionInside() {
        val panel = bounds("navigation-panel"); val frame = bounds("navigation-indicator"); val inset = px(4.dp) - 1f
        assertTrue("$frame must stay 4 dp inside $panel", frame.left >= panel.left + inset && frame.right <= panel.right - inset &&
            frame.top >= panel.top + inset && frame.bottom <= panel.bottom - inset)
    }

    @Test fun pagesStandBelowEachOtherInOneCapsule() {
        setup()
        rule.onNodeWithTag("navigation-panel").assertWidthIsEqualTo(72.dp).assertHeightIsEqualTo(298.dp)
        val tabs = names.indices.map { bounds("navigation-page-$it") }
        tabs.zipWithNext { above, below -> assertTrue(below.top >= above.bottom - 1f); assertEquals(above.center.x, below.center.x, 1f) }
        for (index in names.indices) {
            page(index).performClick().assertIsSelected().assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
            val frame = bounds("navigation-indicator")
            assertEquals(bounds("navigation-page-$index").center.y, frame.center.y, 1.5f)
            assertEquals("the selection is round", frame.width, frame.height, px(2.dp))
            assertSelectionInside()
        }
        rule.runOnIdle { assertEquals(names.indices.toList(), changes) }
    }

    @Test fun selectionFollowsAFingerDownTheBarAndChangesThePageAtTheEnd() {
        setup()
        bar().performTouchInput { down(Offset(center.x, height * .1f)); moveTo(Offset(center.x, height * .5f), delayMillis = 300) }
        rule.runOnIdle { assertTrue(changes.isEmpty()) }
        assertEquals(bounds("side-navigation").center.y, bounds("navigation-indicator").center.y, px(3.dp))
        assertEquals(2f, position(), .05f)
        bar().performTouchInput { up() }
        page(2).assertIsSelected()
        rule.runOnIdle { assertEquals(listOf(2), changes) }
    }

    @Test fun cancelledAndSidewaysGesturesKeepThePage() {
        selected = 1
        setup()
        bar().performTouchInput { down(Offset(center.x, height * .3f)); moveTo(Offset(center.x, height * .9f), delayMillis = 250); cancel() }
        rule.runOnIdle { assertTrue(changes.isEmpty()) }
        bar().performTouchInput { down(Offset(center.x, height * .7f)); moveTo(Offset(center.x + 400f, height * .7f), delayMillis = 250); up() }
        rule.runOnIdle { assertTrue("$changes", changes.isEmpty()) }
        page(1).assertIsSelected()
        assertEquals(bounds("navigation-page-1").center.y, bounds("navigation-indicator").center.y, 1.5f)
    }

    @Test fun halfAWindowShowsIconsThatKeepTheirNames() {
        height = 232.dp
        setup()
        val panel = bounds("navigation-panel")
        assertTrue("$panel must fit", panel.top >= 0f && panel.bottom <= px(232.dp))
        names.forEachIndexed { index, name ->
            rule.onAllNodesWithText(name).assertCountEquals(0)
            page(index).assertContentDescriptionEquals(name).assertHeightIsAtLeast(40.dp).performClick().assertIsSelected()
            assertSelectionInside()
        }
        rule.runOnIdle { height = 560.dp }
        names.forEach { rule.onNodeWithText(it).assertIsDisplayed() }
        assertSelectionInside()
    }

    @Test fun largeTextAndLongNamesStayComplete() {
        names = listOf("Overview", "Hardware", "Battery", "Updates", "Tests")
        setup()
        for (scale in listOf(1f, 1.3f, 1.6f, 2f)) {
            rule.runOnIdle { fontScale = scale }
            names.forEach { name ->
                val found = mutableListOf<TextLayoutResult>()
                val node = rule.onNodeWithText(name, useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode()
                node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(found)
                val text = found.first()
                assertFalse("$name at $scale: ${text.size}, ${text.multiParagraph.width} x ${text.multiParagraph.height}, too wide ${text.didOverflowWidth}, too high ${text.didOverflowHeight}, node ${node.size}",
                    text.isLineEllipsized(0) || text.multiParagraph.didExceedMaxLines || text.getLineRight(0) - text.getLineLeft(0) > text.size.width + 1f)
            }
            assertSelectionInside()
        }
    }

    @Test fun rightToLeftKeepsTheOrderFromTopToBottom() {
        rtl = true
        setup()
        assertTrue(bounds("navigation-page-0").top < bounds("navigation-page-4").top)
        assertTrue("the bar stands at the start", bounds("navigation-panel").left > px(700.dp))
        bar().performTouchInput { down(Offset(center.x, height * .1f)); moveTo(Offset(center.x, height * .9f), delayMillis = 300); up() }
        page(4).assertIsSelected()
    }

    @Test fun glassKeepsOneSetOfTabsForScreenReaders() {
        setup(tier = GlassTier.REFRACTIVE, glass = true)
        names.forEach { rule.onAllNodesWithText(it).assertCountEquals(1) }
        page(3).performClick().assertIsSelected()
        names.forEach { rule.onAllNodesWithText(it).assertCountEquals(1) }
    }

    @Test fun barWithoutItsOwnBackgroundStillWorks() {
        setup(visible = false)
        page(4).performClick().assertIsSelected()
        bar().performTouchInput { down(Offset(center.x, height * .9f)); moveTo(Offset(center.x, height * .1f), delayMillis = 300); up() }
        page(0).assertIsSelected()
    }
}
