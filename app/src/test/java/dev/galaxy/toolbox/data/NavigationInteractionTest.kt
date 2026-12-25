package dev.galaxy.toolbox.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import dev.galaxy.toolbox.ui.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NavigationInteractionTest {
    @get:Rule val rule = createComposeRule()
    private var selected by mutableIntStateOf(0)
    private var width by mutableStateOf(360.dp)
    private var rtl by mutableStateOf(false)
    private var dark by mutableStateOf(true)
    private var fontScale by mutableFloatStateOf(1f)
    private var drawingView: View? = null
    private val changes = mutableListOf<Int>()
    private var opticalFailures = 0
    private var backgroundVisible by mutableStateOf(true)
    private val pages = listOf("總覽", "硬體", "電池", "更新", "檢測")
    private fun setup(requestGlass: Boolean = false, tier: GlassTier = GlassTier.STATIC) {
        rule.setContent {
            val original = LocalDensity.current
            val view = LocalView.current
            SideEffect { drawingView = view }
            CompositionLocalProvider(LocalDensity provides Density(original.density, fontScale),
                LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                GalaxyBoxTheme(dark) {
                    val source = rememberLayerBackdrop()
                    val navigation = rememberNavigationMotion(selected, pages.size)
                    Box(Modifier.width(width).fillMaxHeight()) {
                        GalaxyBackdrop(if (requestGlass) Modifier.layerBackdrop(source) else Modifier)
                        CompositionLocalProvider(
                            LocalGlass provides GlassEnvironment(requestGlass, source, { opticalFailures++ }),
                            LocalGlassTier provides tier,
                        ) {
                        Column(Modifier.fillMaxSize()) {
                            Text("導覽互動測試 · 無手機資料", color = androidx.compose.material3.MaterialTheme.colorScheme.onBackground)
                            NavigationPages(navigation, Modifier.weight(1f)) { index ->
                                Text("Page $index", Modifier.fillMaxSize().testTag("content-$index"))
                            }
                            GlassNavigation(pages, selected, { changes += it; selected = it }, source, requestGlass, navigation, backgroundVisible)
                        }
                        }
                    }
                }
            }
        }
    }
    private fun nav() = rule.onNodeWithTag("bottom-navigation")
    private fun page(index: Int) = rule.onNodeWithTag("navigation-page-$index")
    private fun position() = nav().fetchSemanticsNode().config[NavigationPosition]

    @Test fun contentAndIndicatorUseTheSameContinuousPosition() {
        setup()
        rule.mainClock.autoAdvance = false
        page(1).performClick(); rule.mainClock.advanceTimeBy(64)
        val p = position()
        assertTrue(p > 0f && p < 1f)
        val viewport = rule.onNodeWithTag("navigation-pages").fetchSemanticsNode().boundsInRoot
        val incoming = rule.onNodeWithTag("content-1").fetchSemanticsNode().boundsInRoot
        assertEquals(viewport.left + (1f-p)*viewport.width,incoming.left,3f)
        rule.mainClock.advanceTimeBy(2000)
        rule.onNodeWithTag("content-1").assertIsDisplayed()
    }

    @Test fun rapidTapsRetargetFromTheCurrentPositionWithoutWaitingOrResetting() {
        setup()
        rule.mainClock.autoAdvance = false
        page(4).performClick(); rule.mainClock.advanceTimeBy(64)
        val before = position()
        assertTrue(before > 0f && before < 4f)
        page(1).performClick()
        assertEquals(before, position(), .001f)
        rule.mainClock.advanceTimeBy(48)
        val middle = position()
        page(3).performClick()
        assertEquals(middle,position(),.001f)
        rule.mainClock.advanceTimeBy(2000)
        assertEquals(3f,position(),.002f)
        page(3).assertIsSelected()
    }

    @Test fun grabbingAnUnfinishedSpringAndReversingDragNeverJumpsToTheFingerOrOldTab() {
        setup()
        rule.mainClock.autoAdvance = false
        page(4).performClick(); rule.mainClock.advanceTimeBy(64)
        val start = position()
        nav().performTouchInput { down(Offset(width * .3f,center.y)) }
        assertEquals(start,position(),.001f)
        nav().performTouchInput { moveTo(Offset(width * .4f,center.y),delayMillis=100) }
        assertEquals((start+.5f).coerceAtMost(4f),position(),.02f)
        nav().performTouchInput { moveTo(Offset(width * .2f,center.y),delayMillis=100) }
        assertEquals((start-.5f).coerceAtLeast(0f),position(),.02f)
        val cancelled = position()
        nav().performTouchInput { cancel() }
        assertEquals(cancelled,position(),.001f)
        rule.mainClock.advanceTimeBy(2000)
        assertEquals(4f,position(),.002f)
    }

    @Test fun fullyTransparentBarKeepsDragSnapAndTapAnimations() {
        backgroundVisible = false
        setup()
        nav().performTouchInput {
            down(Offset(width*.1f,center.y)); moveTo(Offset(width*.7f,center.y),delayMillis=250); up()
        }
        page(3).assertIsSelected()
        assertEquals(3f,position(),.002f)
        page(1).performClick().assertIsSelected()
        assertEquals(1f,position(),.002f)
    }

    private fun indicator() = rule.onNodeWithTag("navigation-indicator").fetchSemanticsNode().boundsInRoot
    private fun assertIndicatorInsideBar() {
        val panel = rule.onNodeWithTag("navigation-panel").fetchSemanticsNode().boundsInRoot
        val frame = indicator()
        val inset = with(rule.density) { 4.dp.toPx() } - .5f
        assertTrue("$frame must stay 4 dp inside $panel", frame.left >= panel.left + inset && frame.right <= panel.right - inset &&
            frame.top >= panel.top + inset && frame.bottom <= panel.bottom - inset)
    }

    /** Like UIKit, the selection is wider than its tab and overlaps the neighbors a little. */
    @Test fun restingIndicatorCoversOneTabAndKeepsTouchAccessibility() {
        setup()
        rule.onNodeWithTag("navigation-panel").assertHeightIsEqualTo(64.dp)
        rule.onNodeWithTag("navigation-indicator").assertHeightIsEqualTo(56.dp)
        val tab = page(0).fetchSemanticsNode().boundsInRoot
        val selection = indicator()
        assertTrue("$selection must cover $tab", selection.left < tab.left && selection.right > tab.right)
        assertTrue("$selection must not cover half of a neighbor of $tab", selection.width < tab.width * 1.25f)
        assertEquals(tab.center.x, selection.center.x, 1f)
        assertIndicatorInsideBar()
        page(0).assertIsSelected().assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        page(3).performClick().assertIsSelected()
        page(0).assertIsNotSelected()
        rule.runOnIdle { assertEquals(listOf(3), changes) }
    }

    @Test fun dragFollowsFingerButChangesPageOnlyAfterRelease() {
        setup()
        nav().performTouchInput {
            down(Offset(width * .1f, center.y))
            moveTo(Offset(width * .5f, center.y), delayMillis = 300)
        }
        rule.runOnIdle { assertTrue(changes.isEmpty()); assertEquals(0, selected) }
        val bar = nav().fetchSemanticsNode().boundsInRoot
        val frame = rule.onNodeWithTag("navigation-indicator").fetchSemanticsNode().boundsInRoot
        assertEquals(bar.center.x, frame.center.x, 3f)
        nav().performTouchInput { up() }
        page(2).assertIsSelected()
        rule.runOnIdle { assertEquals(listOf(2), changes) }
    }

    @Test fun cancelledDragReturnsToCurrentPageWithoutNavigation() {
        setup()
        nav().performTouchInput {
            down(Offset(width * .1f, center.y))
            moveTo(Offset(width * .9f, center.y), delayMillis = 250)
            cancel()
        }
        page(0).assertIsSelected()
        rule.runOnIdle { assertTrue(changes.isEmpty()) }
        val frame = rule.onNodeWithTag("navigation-indicator").fetchSemanticsNode().boundsInRoot
        val first = page(0).fetchSemanticsNode().boundsInRoot
        assertEquals(first.center.x, frame.center.x, 3f)
    }

    @Test fun verticalGestureDoesNotTurnIntoPageSelection() {
        setup()
        nav().performTouchInput {
            down(Offset(width * .5f, height * .8f))
            moveTo(Offset(width * .5f, -100f), delayMillis = 250)
            up()
        }
        page(0).assertIsSelected()
        rule.runOnIdle { assertTrue(changes.isEmpty()) }
    }

    @Test fun rtlDragAndBothEdgesUseTheCorrectPage() {
        rtl = true
        setup()
        nav().performTouchInput {
            down(Offset(width * .9f, center.y))
            moveTo(Offset(-40f, center.y), delayMillis = 300)
            up()
        }
        page(4).assertIsSelected()
        nav().performTouchInput {
            down(Offset(width * .1f, center.y))
            moveTo(Offset(width + 40f, center.y), delayMillis = 300)
            up()
        }
        page(0).assertIsSelected()
        rule.runOnIdle { assertEquals(listOf(4, 0), changes) }
    }

    @Test fun resizeDuringDragCancelsAndResizedBarStillWorks() {
        setup()
        nav().performTouchInput {
            down(Offset(width * .1f, center.y))
            moveTo(Offset(width * .9f, center.y), delayMillis = 300)
        }
        rule.runOnIdle { width = 320.dp }
        nav().performTouchInput { up() }
        rule.runOnIdle { assertTrue(changes.isEmpty()) }
        page(0).assertIsSelected()
        val frame = rule.onNodeWithTag("navigation-indicator").fetchSemanticsNode().boundsInRoot
        assertEquals(page(0).fetchSemanticsNode().boundsInRoot.center.x, frame.center.x, 3f)
        nav().performTouchInput {
            down(Offset(width * .1f, center.y))
            moveTo(Offset(width * .7f, center.y), delayMillis = 300)
            up()
        }
        page(3).assertIsSelected()
    }

    @Test fun compactBarFitsLightDarkLargeTextAndNarrowWidth() {
        setup()
        for (isDark in listOf(false, true)) for (scale in listOf(1f, 1.6f)) {
            rule.runOnIdle { dark = isDark; fontScale = scale; width = 320.dp }
            pages.indices.forEach { page(it).assertIsDisplayed().assertHasClickAction().assertWidthIsAtLeast(48.dp) }
            val bitmap = rule.runOnIdle {
                val view = drawingView!!
                Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
            }
            val file = File("build/reports/visual-checks/navigation-${if (isDark) "dark" else "light"}-${if (scale > 1f) "large" else "standard"}.png")
            file.parentFile?.mkdirs()
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun pressNeitherResizesTheIndicatorNorSwitches() {
        setup()
        val rest = indicator()
        nav().performTouchInput { down(Offset(width * .1f, center.y)) }
        rule.mainClock.advanceTimeBy(400)
        assertEquals(rest, indicator())
        rule.runOnIdle { assertTrue(changes.isEmpty()) }
        nav().performTouchInput { cancel() }
        assertEquals(rest, indicator())
        page(0).assertIsSelected()
    }

    @Test fun indicatorStretchesTowardsTheTargetAndNeverLeavesTheBar() {
        for (direction in listOf(false, true)) {
            if (!direction) setup(requestGlass = true, tier = GlassTier.REFRACTIVE)
            else rule.runOnIdle { rtl = true }
            rule.waitForIdle()
            val rest = indicator().width
            rule.mainClock.autoAdvance = false
            for (index in listOf(4, 0)) {
                page(index).performClick()
                var widest = rest
                repeat(80) {
                    rule.mainClock.advanceTimeByFrame()
                    assertIndicatorInsideBar()
                    widest = maxOf(widest, indicator().width)
                }
                assertTrue("widest $widest, rest $rest", widest > rest * 1.10f && widest <= rest * 1.15f + 1.5f)
                rule.mainClock.advanceTimeBy(1500)
                assertEquals(rest, indicator().width, 1f)
                assertEquals(page(index).fetchSemanticsNode().boundsInRoot.center.x, indicator().center.x, 1f)
            }
            rule.mainClock.autoAdvance = true
        }
    }

    @Test fun indicatorFitsTheBarWithLargeTextAndWithoutPanelBackground() {
        width = 320.dp
        setup(requestGlass = true, tier = GlassTier.REFRACTIVE)
        for (visible in listOf(true, false)) for (scale in listOf(1f, 1.6f, 2f)) {
            rule.runOnIdle { backgroundVisible = visible; fontScale = scale }
            for (index in listOf(0, 4)) {
                page(index).performClick().assertIsSelected()
                assertIndicatorInsideBar()
                val label = rule.onNodeWithText(pages[index]).fetchSemanticsNode().boundsInRoot
                assertTrue(label.top >= indicator().top && label.bottom <= indicator().bottom)
            }
        }
    }

    @Test @Config(sdk = [26]) fun oldestSupportedAndroidDrawsTheOpaqueFallback() {
        setup(requestGlass = false, tier = GlassTier.STATIC)
        for (isDark in listOf(false, true)) {
            rule.runOnIdle { dark = isDark; selected = 4 }
            val bitmap = rule.runOnIdle { val v = drawingView!!; Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) } }
            assertIndicatorInsideBar()
            // Between the selection and the bar's lower edge only the bar's own surface is visible.
            val panel = rule.onNodeWithTag("navigation-panel").fetchSemanticsNode().boundsInRoot
            val card = ThemeNeutrals.of(isDark).card
            val pixel = bitmap.getPixel(panel.center.x.toInt(), (panel.bottom - with(rule.density) { 2.dp.toPx() }).toInt())
            assertEquals(card.red * 255f, android.graphics.Color.red(pixel).toFloat(), 4f)
        }
    }

    @Test fun navigationFallbackLayoutRendersBothThemesAndLargeLabels() {
        // Software Canvas cannot draw Backdrop RuntimeShader highlights. Optical overflow is
        // verified separately by the real component geometry test; these are fallback images.
        setup(requestGlass = false)
        for (isDark in listOf(false, true)) for (scale in listOf(1f, 1.6f)) {
            rule.runOnIdle { dark = isDark; fontScale = scale; width = 320.dp; selected = 2 }
            rule.mainClock.advanceTimeBy(600)
            pages.forEach { rule.onNodeWithText(it).assertIsDisplayed() }
            val bitmap = rule.runOnIdle { val v = drawingView!!; Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) } }
            val file = File("build/reports/visual-checks/navigation-overflow-${if (isDark) "dark" else "light"}-${if (scale > 1f) "large" else "standard"}.png")
            file.parentFile?.mkdirs(); file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun opticalCaptureLayerKeepsOneAccessibleTabSetWithoutGlobalShaderFailure() {
        // The limited renderer may omit the lens but must keep the sibling capture
        // and a single accessible tab set. It does not validate physical refraction.
        setup(requestGlass = true, tier = GlassTier.REFRACTIVE)
        pages.forEach { rule.onAllNodesWithText(it).assertCountEquals(1) }
        page(2).performClick().assertIsSelected()
        pages.forEach { rule.onAllNodesWithText(it).assertCountEquals(1) }
    }
}

