package dev.galaxy.toolbox.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.os.Looper
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/** Pictures of the glass of older Android versions over diagonal stripes, lying and standing. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 34], qualifiers = "w411dp-h700dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class LayeredPictures {
    @get:Rule val rule = createComposeRule()
    protected var dark by mutableStateOf(false)
    private var selected by mutableIntStateOf(0)
    private var lenses = 0
    internal lateinit var copies: GlassCopies
    /** Glass or lenses that became plain. */
    protected val failures get() = lenses + if (copies.solid) 1 else 0
    private lateinit var view: View
    private var due = true

    /** [above] stands on the striped page, within reach of all glass. */
    internal fun show(style: AppStyle = AppStyle.LIQUID_GLASS, above: @Composable () -> Unit = {}) {
        rule.setContent {
            view = LocalView.current
            copies = remember { GlassCopies(view, Executor { it.run() }, ::BitmapPaper) }
            DisposableEffect(copies) { copies.run(true); onDispose { copies.run(false) } }
            GalaxyBoxTheme(dark, style) {
                val backdrops = rememberAppBackdrops()
                val pages = listOf("總覽", "硬體", "電池", "更新", "檢測")
                CompositionLocalProvider(LocalGlass provides GlassEnvironment(true, backdrops.controls) { lenses++ }, LocalGlassTier provides GlassTier.REFRACTIVE,
                    LocalGlassRenderer provides GlassRenderer.LAYERED, LocalGlassCopies provides copies, LocalLiquidControls provides true,
                    LocalBarAppearance provides rememberGlassAppearance(SampleArea.BAR)) {
                    Box(Modifier.fillMaxSize()) {
                        GalaxyBackdrop(Modifier.captureAppBackdrop(backdrops.background))
                        AppScaffold(pages, selected, { selected = it }, backdrops.controls, rememberNavigationMotion(selected, pages.size), true,
                            rememberPageScroll(), {}, {}) {
                            GlassInspection.Stripes(Modifier.captureAppBackdrop(backdrops.content))
                            above()
                        }
                    }
                }
            }
        }
        rule.runOnIdle { view.viewTreeObserver.addOnPreDrawListener { due = true; true } }
        pass()
    }

    /** The test window plans its frames, but does not draw them. */
    protected fun pass() = repeat(40) {
        rule.waitForIdle()
        if (due) rule.runOnUiThread { due = false; view.viewTreeObserver.dispatchOnDraw(); draw() }
        shadowOf(Looper.getMainLooper()).idleFor(20, TimeUnit.MILLISECONDS)
    }

    private fun draw() = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.rootView.draw(Canvas(it)) }

    protected fun picture(name: String): Bitmap = rule.runOnIdle { draw() }.also { picture ->
        val file = File("build/reports/visual-checks/layered-${Build.VERSION.SDK_INT}-$name.png")
        file.parentFile?.mkdirs()
        file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    protected fun bounds(tag: String): Rect = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
}

class LayeredGlassTest : LayeredPictures() {
    /** Darkest and brightest place along a line within the glass. */
    private fun range(picture: Bitmap, from: Offset, to: Offset): Pair<Float, Float> {
        val seen = (0..200).map {
            val at = picture.getPixel((from.x + (to.x - from.x) * it / 200f).toInt(), (from.y + (to.y - from.y) * it / 200f).toInt())
            (.2126f * (at shr 16 and 255) + .7152f * (at shr 8 and 255) + .0722f * (at and 255)) / 255f
        }
        return seen.min() to seen.max()
    }

    private fun check(name: String, upright: Boolean) {
        for (isDark in listOf(false, true)) {
            rule.runOnIdle { dark = isDark }
            pass()
            val picture = picture("$name-${if (isDark) "dark" else "light"}")
            val panel = bounds("navigation-panel")
            // Close to the long edge, where no symbols are.
            val (darkest, brightest) = if (upright) range(picture, Offset(panel.right - 8f, panel.top + panel.width), Offset(panel.right - 8f, panel.bottom - panel.width))
                else range(picture, Offset(panel.left + panel.height, panel.top + 8f), Offset(panel.right - panel.height, panel.top + 8f))
            assertTrue("$name shows the stripes, $darkest to $brightest", brightest - darkest > .06f)
            assertTrue("$name softens them, $darkest to $brightest", brightest - darkest < .5f)
        }
        assertEquals(0, failures)
    }

    @Test fun lyingBarAndButtons() { show(); check("lying", upright = false) }

    @Test @Config(qualifiers = "w860dp-h500dp-land-xhdpi") fun standingBar() { show(); check("standing", upright = true) }

    // The test renderer cannot read the shaders that MIUIX uses for its shapes on Android 13 and newer.
    @Test @Config(sdk = [26]) fun lyingBarInTheOtherStyle() { show(AppStyle.MIUIX); check("lying-miuix", upright = false) }

    @Test @Config(sdk = [26], qualifiers = "w860dp-h500dp-land-xhdpi") fun standingBarInTheOtherStyle() { show(AppStyle.MIUIX); check("standing-miuix", upright = true) }

}

/** The selection under a finger. Apart from the others, because every picture of a lens takes its time without a graphics processor. */
class LayeredLensTest : LayeredPictures() {
    /** The most colorful pixel. The page and the glass are gray. */
    private fun signColor(picture: Bitmap, area: Rect): Int {
        var found = 0; var most = -1
        each(area) { x, y ->
            val c = picture.getPixel(x, y)
            val parts = listOf(c shr 16 and 255, c shr 8 and 255, c and 255)
            if (parts.max() - parts.min() > most) { most = parts.max() - parts.min(); found = c }
        }
        return found
    }

    private fun count(picture: Bitmap, area: Rect, color: Int): Int {
        var count = 0
        each(area) { x, y ->
            val c = picture.getPixel(x, y)
            if ((0..16 step 8).all { abs((c shr it and 255) - (color shr it and 255)) < 24 }) count++
        }
        return count
    }

    private fun each(area: Rect, use: (Int, Int) -> Unit) {
        for (y in area.top.toInt() until area.bottom.toInt()) for (x in area.left.toInt() until area.right.toInt()) use(x, y)
    }

    private fun raise(tag: String, name: String, at: (Float, Float) -> Offset) {
        show()
        for (isDark in listOf(false, true)) {
            rule.runOnIdle { dark = isDark }
            pass()
            val before = picture("$name-before-${if (isDark) "dark" else "light"}")
            rule.onNodeWithTag(tag).performTouchInput { down(at(width.toFloat(), height.toFloat())) }
            pass()
            val held = picture("$name-held-${if (isDark) "dark" else "light"}")
            val selection = bounds("navigation-indicator")
            var different = 0
            for (y in selection.top.toInt() until selection.bottom.toInt()) for (x in selection.left.toInt() until selection.right.toInt())
                if (before.getPixel(x, y) != held.getPixel(x, y)) different++
            assertTrue("the lens shows", different > selection.width * selection.height / 4)
            val color = signColor(before, selection)
            val signs = count(before, selection, color); val bent = count(held, selection, color)
            assertTrue("the signs stay thin lines, $signs before and $bent in the lens", signs > 100 && bent in signs / 2..signs * 8 / 5)
            rule.onNodeWithTag(tag).performTouchInput { up() }
            pass()
        }
        assertEquals(0, failures)
    }

    @Test fun lensOverTheLyingBar() = raise("bottom-navigation", "lens-lying") { width, height -> Offset(width * .1f, height / 2) }

    @Test @Config(qualifiers = "w860dp-h500dp-land-xhdpi") fun lensOverTheStandingBar() = raise("side-navigation", "lens-standing") { width, height -> Offset(width / 2, height * .1f) }
}
