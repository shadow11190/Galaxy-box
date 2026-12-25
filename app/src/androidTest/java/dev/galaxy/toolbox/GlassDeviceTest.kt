package dev.galaxy.toolbox

import android.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import dev.galaxy.toolbox.ui.*
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import java.util.concurrent.atomic.AtomicInteger

/** Runs on a real Android renderer; Windows API 34 Robolectric cannot validate child shaders. Every way to make the glass has to show the same. */
@RunWith(Parameterized::class)
internal class GlassDeviceTest(private val renderer: GlassRenderer) {
    companion object {
        @JvmStatic @Parameterized.Parameters(name = "{0}") fun renderers() = GlassRenderer.entries.toList()
    }

    @get:Rule val rule = createComposeRule()
    private var copies: GlassCopies? = null

    @Before fun onlyWhatThisDeviceCanDo() = assumeTrue(renderer == GlassRenderer.LAYERED || GlassCompatibility.shadersSupported)

    @Composable private fun Glass(source: LayerBackdrop, tier: GlassTier = GlassTier.REFRACTIVE, enabled: Boolean = true, onFailure: () -> Unit = {},
        content: @Composable () -> Unit) {
        val own = if (renderer == GlassRenderer.LAYERED) rememberGlassCopies().also { copies = it } else null
        CompositionLocalProvider(LocalGlassTier provides tier, LocalGlassRenderer provides renderer, LocalGlassCopies provides own,
            LocalGlass provides GlassEnvironment(enabled, source, onFailure), content = content)
    }

    /** Glass without shaders shows a new page a moment later. */
    private fun settle() {
        rule.waitForIdle()
        val copies = copies ?: return
        rule.waitUntil(5_000) { copies.shown.get() > 0 }
        var before = -1
        while (before != copies.drawn.get()) { before = copies.drawn.get(); Thread.sleep(400); rule.waitForIdle() }
    }

    @Test fun cardsStaySolidWhetherGlassIsOnOrOff() {
        var enabled by mutableStateOf(true)
        rule.setContent {
            GalaxyBoxTheme(dark = true) {
                val source = rememberLayerBackdrop()
                Box(Modifier.fillMaxSize()) {
                    GalaxyBackdrop(Modifier.layerBackdrop(source))
                    Glass(source, enabled = enabled) {
                        Column(Modifier.fillMaxSize().padding(20.dp)) {
                            InfoCard("背景捕捉驗證") { Text("—"); Text("測試版面，不含硬體示範值") }
                        }
                    }
                }
            }
        }
        rule.onNodeWithText("背景捕捉驗證").assertIsDisplayed()
        val glass = rule.onRoot().captureToImage().asAndroidBitmap()
        rule.runOnIdle { enabled = false }
        val plain = rule.onRoot().captureToImage().asAndroidBitmap()
        assertTrue("Cards never sample the background", glass.sameAs(plain))
    }

    @Test fun glassNavigationSelectionMovesUnderFingerAndCommitsOnRelease() {
        var selected by mutableIntStateOf(0)
        rule.setContent {
            GalaxyBoxTheme(dark = true) {
                val source = rememberLayerBackdrop()
                Box(Modifier.fillMaxSize()) {
                    GalaxyBackdrop(Modifier.layerBackdrop(source))
                    Glass(source) {
                        Column(Modifier.fillMaxSize()) {
                            Spacer(Modifier.weight(1f))
                            GlassNavigation(listOf("總覽", "硬體", "電池", "更新", "檢測"), selected, { selected = it }, source, true)
                        }
                    }
                }
            }
        }
        val bar = rule.onNodeWithTag("bottom-navigation")
        val rest = rule.onNodeWithTag("navigation-indicator").fetchSemanticsNode().boundsInRoot
        val panel = rule.onNodeWithTag("navigation-panel").fetchSemanticsNode().boundsInRoot
        val inset = with(rule.density) { 4.dp.toPx() } - .5f
        assertTrue("The selection stays 4 dp inside the bar", rest.top >= panel.top + inset &&
            rest.bottom <= panel.bottom - inset && rest.left >= panel.left + inset)
        val label = rule.onNodeWithText("總覽").fetchSemanticsNode().boundsInRoot
        assertTrue("The selection must include the label, not only the icon", rest.bottom >= label.bottom)
        rule.onAllNodesWithText("總覽").assertCountEquals(1)
        fun tabWidth() = rule.onNodeWithTag("navigation-page-0").fetchSemanticsNode().boundsInRoot.width
        val tab = tabWidth()
        settle()
        val before = rule.onRoot().captureToImage().asAndroidBitmap()
        bar.performTouchInput {
            down(Offset(width * .1f, center.y))
            moveTo(Offset(width * .5f, center.y), delayMillis = 300)
        }
        rule.runOnIdle { assertEquals(0, selected) }
        val frame = rule.onNodeWithTag("navigation-indicator").fetchSemanticsNode().boundsInRoot
        // The whole bar swells while it is held, and everything on it.
        val swell = tabWidth() / tab
        assertTrue("The held bar is a little larger: $swell", swell in 1.02f..1.06f)
        assertEquals("Only the spring stretches the selection, not the finger", rest.width, frame.width / swell, 1f)
        assertEquals(bar.fetchSemanticsNode().boundsInRoot.center.x, frame.center.x, 3f)
        val during = rule.onRoot().captureToImage().asAndroidBitmap()
        assertFalse("The moving glass selection should produce a different image", before.sameAs(during))
        bar.performTouchInput { up() }
        rule.onNodeWithTag("navigation-page-2").assertIsSelected()
    }

    @Test fun refractingBarShowsThePageAndHoldsBrightnessBack() {
        var tier by mutableStateOf(GlassTier.REFRACTIVE)
        val failures = AtomicInteger()
        rule.setContent {
            GalaxyBoxTheme(dark = true) {
                val source = rememberLayerBackdrop()
                Box(Modifier.fillMaxSize()) {
                    GlassInspection.Stripes(Modifier.layerBackdrop(source))
                    Glass(source, tier, onFailure = { failures.incrementAndGet() }) {
                        Column(Modifier.fillMaxSize()) {
                            Spacer(Modifier.weight(1f))
                            GlassNavigation(listOf("總覽", "硬體", "電池", "更新", "檢測"), 0, {}, source, true)
                        }
                    }
                }
            }
        }
        val glass = barBrightness()
        assertEquals("The lens must not fall back to a plain surface", 0, failures.get())
        assertFalse("Nor may the glass", copies?.solid == true)
        assertTrue("Black and white stripes stay visible: $glass", glass.endInclusive - glass.start > 40f)
        assertTrue("White behind the bar is dimmed for the white labels: $glass", glass.endInclusive < 125f)
        rule.runOnIdle { tier = GlassTier.STATIC }
        val solid = barBrightness()
        assertTrue("The older surface hides the page: $solid", solid.endInclusive - solid.start < 25f)
    }

    /** A fault in the shaders of the lens would silently fall back to a plain surface. */
    @Test fun heldSelectionIsALensThatRisesOverTheBar() {
        val failures = AtomicInteger()
        rule.setContent {
            GalaxyBoxTheme(dark = true) {
                val source = rememberLayerBackdrop()
                Box(Modifier.fillMaxSize()) {
                    GlassInspection.Stripes(Modifier.layerBackdrop(source))
                    Glass(source, onFailure = { failures.incrementAndGet() }) {
                        Column(Modifier.fillMaxSize()) {
                            Spacer(Modifier.weight(1f))
                            GlassNavigation(listOf("總覽", "硬體", "電池", "更新", "檢測"), 0, {}, source, true)
                        }
                    }
                }
            }
        }
        val panel = rule.onNodeWithTag("navigation-panel").fetchSemanticsNode().boundsInRoot
        fun above() = rule.onRoot().captureToImage().asAndroidBitmap().let { image ->
            val y = (panel.top - 2 * rule.density.density).toInt()
            (0 until 40).map { image.getPixel((panel.center.x - 20 + it).toInt(), y) }
        }
        settle()
        val before = above()
        rule.onNodeWithTag("bottom-navigation").performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(1200)
        assertFalse("The lens stands out above the bar", before == above())
        save("lens-$renderer")
        assertEquals("The lens must not fall back", 0, failures.get())
        assertFalse("Nor may the glass", copies?.solid == true)
        rule.onNodeWithTag("bottom-navigation").performTouchInput { cancel() }
        rule.waitForIdle()
    }

    @Test fun glassTurnsLightOverABrightPageInTheDarkTheme() {
        var page by mutableStateOf(ComposeColor.White)
        lateinit var glass: GlassAppearance
        rule.setContent {
            GalaxyBoxTheme(dark = true) {
                val source = rememberLayerBackdrop()
                Box(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize().layerBackdrop(source).background(page))
                    Glass(source) {
                        glass = rememberGlassAppearance(SampleArea.ELEMENT)
                        AdaptiveGlass(glass, { page }) {
                            Box(Modifier.padding(60.dp).size(96.dp, 48.dp)
                                .glassSurface(androidx.compose.foundation.shape.RoundedCornerShape(50), source))
                        }
                    }
                }
            }
        }
        rule.waitUntil(5_000) { !glass.dark }
        rule.runOnIdle { page = ComposeColor.Black }
        rule.waitUntil(5_000) { glass.dark }
    }

    private fun save(name: String) {
        val file = java.io.File(androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "lg26-$name.png")
        file.outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun barKeepsItsBodyWhereACustomImageLeavesTheScreenEmpty() {
        rule.setContent {
            GalaxyBoxTheme(dark = false) {
                val source = rememberLayerBackdrop()
                Box(Modifier.fillMaxSize().background(ComposeColor.Black)) {
                    Box(Modifier.fillMaxSize().layerBackdrop(source))
                    Glass(source) {
                        Column(Modifier.fillMaxSize()) {
                            Spacer(Modifier.weight(1f))
                            GlassNavigation(listOf("總覽", "硬體", "電池", "更新", "檢測"), 0, {}, source, true)
                        }
                    }
                }
            }
        }
        val bar = barBrightness()
        assertTrue("Dark labels need a light bar even over an empty page: $bar", bar.start > 200f)
    }

    /** Darkest and brightest average of short pieces between the icons and the top edge of the bar. */
    private fun barBrightness(): ClosedFloatingPointRange<Float> {
        settle()
        val panel = rule.onNodeWithTag("navigation-panel").fetchSemanticsNode().boundsInRoot
        val image = rule.onRoot().captureToImage().asAndroidBitmap()
        val y = (panel.top + panel.height * .13f).toInt()
        val from = (panel.left + panel.width * .25f).toInt()
        val to = (panel.left + panel.width * .8f).toInt()
        val pieces = (from until to step 6).map { x ->
            (0 until 6).map { val c = image.getPixel(x + it, y); (Color.red(c) + Color.green(c) + Color.blue(c)) / 3f }.average().toFloat()
        }
        return pieces.min()..pieces.max()
    }
}

