package dev.galaxy.toolbox.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as Argb
import android.os.Build
import android.view.View
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import top.yukonga.miuix.kmp.squircle.LocalSquircleEnabled
import java.io.File
import kotlin.math.abs
import kotlin.random.Random

/** Cards of glass over a background picture. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 34], qualifiers = "w320dp-h320dp-hdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CardGlassTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var view: View
    private var style by mutableStateOf(AppStyle.LIQUID_GLASS)
    private var dark by mutableStateOf(true)
    private var on by mutableStateOf(true)
    private var media by mutableStateOf<BackgroundMedia?>(null)
    private var way by mutableStateOf(IntOffset.Zero)
    private var glass: CardGlass? = null
    private var ink = emptyMap<String, Color>()
    /** Colors that the controls of the original style give to their labels. */
    private val labels = mutableMapOf<String, Color>()
    private var outside = Color.Unspecified to Color.Unspecified
    private var atChange: CardPicture? = null
    private var controls by mutableStateOf(false)
    private var opened = 0

    private fun show() {
        rule.setContent {
            view = LocalView.current
            CompositionLocalProvider(LocalSquircleEnabled provides false, LocalNativeMiuixCard provides false) { GalaxyBoxTheme(dark, style) {
                val preset = media?.let { BackgroundPreset("a", "a", "a.png", "png", fill = BackgroundFill.STRETCH, aspect = BackgroundAspect.FREE, overlay = 0f, luminance = it.luminance) }
                val cards = if (on) rememberCardGlass(preset, media) else null
                glass = cards
                remember(dark) { cards?.picture.also { atChange = it } }
                val metric = GalaxyPalette.telemetry
                if (controls) GalaxyOutlinedButton({}) { outside = LocalContentColor.current to MaterialTheme.colorScheme.onSurfaceVariant }
                Box(Modifier.fillMaxSize().cardGlassArea(cards)) {
                    preset?.let { CustomBackgroundLayer(it, media) }
                    CompositionLocalProvider(LocalCardGlass provides cards, LocalLiquidControls provides controls, LocalGlassRenderer provides GlassRenderer.LAYERED) {
                        AppCard(Modifier.offset { way }.padding(20.dp).fillMaxWidth().height(200.dp).testTag("card")) {
                            var taps by remember { mutableIntStateOf(0) }
                            opened = taps
                            GalaxyText("次數", Modifier.clickable { taps++ })
                            ink = mapOf("text" to GalaxyPalette.onSurface, "second" to GalaxyPalette.onSurfaceVariant, "accent" to GalaxyPalette.primary, "error" to GalaxyPalette.error,
                                "battery" to GalaxyPalette.telemetry.battery, "memory" to GalaxyPalette.telemetry.memory, "storage" to GalaxyPalette.telemetry.storage, "cpu" to GalaxyPalette.telemetry.cpu,
                                // Chosen outside the card, as the tiles of the overview do it.
                                "large battery" to GalaxyPalette.readableAccent(metric.battery, large = true), "large memory" to GalaxyPalette.readableAccent(metric.memory, large = true),
                                "large storage" to GalaxyPalette.readableAccent(metric.storage, large = true), "large cpu" to GalaxyPalette.readableAccent(metric.cpu, large = true),
                                "core" to GalaxyPalette.readableAccent(metric.cpu))
                            if (controls) {
                                GalaxySlider(.5f, {}, Modifier.testTag("slider"))
                                GalaxyOutlinedButton({}) { labels["button"] = LocalContentColor.current }
                                GalaxyFilterChip(false, {}, { labels["filter"] = LocalContentColor.current })
                            }
                        }
                    }
                }
            } }
        }
        rule.waitForIdle()
    }

    private fun picture(draw: (x: Float, y: Float) -> Int): BackgroundMedia {
        val bitmap = Bitmap.createBitmap(206, 350, Bitmap.Config.ARGB_8888)
        var light = 0.0
        for (y in 0 until 350) for (x in 0 until 206) draw(x / 206f, y / 350f).let { bitmap.setPixel(x, y, it); light += brightnessOf(Color(it)) }
        return BackgroundMedia(bitmap, null, 206, 350, (light / (206 * 350)).toFloat())
    }
    private fun developed(): CardPicture {
        rule.waitUntil(10_000) { rule.waitForIdle(); glass?.picture != null }
        return glass!!.picture!!
    }
    private fun look(name: String): Bitmap = rule.runOnIdle {
        Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.rootView.draw(Canvas(it)) }
    }.also { shot ->
        val file = File("build/reports/visual-checks/cards-${Build.VERSION.SDK_INT}-$name.png")
        file.parentFile?.mkdirs()
        file.outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun card(): Rect = rule.onNodeWithTag("card").fetchSemanticsNode().boundsInRoot
    /** Darkest and brightest pixel inside the rim of the card. */
    private fun Bitmap.extremes(area: Rect): Pair<Color, Color> {
        val seen = ArrayList<Color>()
        for (y in (area.top + area.height / 4).toInt() until (area.bottom - 60).toInt() step 5) for (x in (area.left + 6).toInt() until (area.right - 6).toInt() step 5) seen += Color(getPixel(x, y))
        return seen.minBy { it.luminance() } to seen.maxBy { it.luminance() }
    }

    /** Whatever way a card goes, by scrolling or with its page, the background behind it stands still. */
    @Test fun backgroundStandsStillBehindMovingCards() {
        media = picture { x, _ -> if (x < .5f) Argb.rgb(170, 40, 40) else Argb.rgb(40, 40, 170) }
        show()
        for (choice in AppStyle.entries) for (isDark in listOf(true, false)) {
            rule.runOnIdle { style = choice; dark = isDark }
            for (step in listOf(IntOffset.Zero, IntOffset(0, 120), IntOffset(80, 40), IntOffset(-100, 20))) {
                rule.runOnIdle { way = step }
                developed()
                val shot = look("still-$choice-$isDark")
                val area = card()
                val y = (area.center.y + area.height / 4).toInt()
                val change = (area.left.coerceAtLeast(0f).toInt() + 60 until area.right.coerceAtMost(shot.width.toFloat()).toInt() - 60)
                    .first { x -> shot.getPixel(x, y).let { Argb.blue(it) >= Argb.red(it) } }
                assertEquals("$choice, dark $isDark, moved by $step", shot.width / 2f, change.toFloat(), 4f)
            }
        }
    }

    /** The bent edge is made of rings. They must not be seen as lines. */
    @Test fun bentEdgeHasNoSteps() {
        media = picture { x, _ -> (90 + 120 * x).toInt().let { Argb.rgb(it, it, it) } }
        show(); developed()
        val shot = look("edge")
        val area = card()
        val y = area.center.y.toInt()
        val row = ((area.left + 4).toInt()..(area.left + 60).toInt()).map { Argb.green(shot.getPixel(it, y)) }
        assertTrue("$row", row.zipWithNext().all { (a, b) -> abs(a - b) <= 4 })
    }

    /** Black and white next to each other are the hardest thing to read on. */
    @Test @Config(sdk = [34]) fun everythingCanBeReadOnEveryBackground() {
        val backgrounds = mapOf("checks" to picture { x, y -> if (((x * 6).toInt() + (y * 10).toInt()) % 2 == 0) Argb.BLACK else Argb.WHITE },
            "white" to picture { _, _ -> Argb.WHITE }, "black" to picture { _, _ -> Argb.BLACK }, "yellow" to picture { _, _ -> Argb.YELLOW }, "blue" to picture { x, _ -> if (x < .4f) Argb.BLUE else Argb.CYAN })
        media = backgrounds.values.first(); controls = true
        show()
        for ((name, background) in backgrounds) for (choice in AppStyle.entries) for (isDark in listOf(true, false)) {
            rule.runOnIdle { style = choice; dark = isDark; media = null; controls = false }
            rule.waitUntil(10_000) { rule.waitForIdle(); glass?.picture == null }
            rule.runOnIdle { media = background }
            developed(); rule.waitForIdle()
            val (darkest, brightest) = look("read-$name-$choice-$isDark").extremes(card())
            // Their labels only, because the controls themselves would count as background.
            rule.runOnIdle { controls = true }; rule.waitForIdle()
            for ((what, color) in if (choice == AppStyle.MIUIX) ink else ink + labels) for (behind in listOf(darkest, brightest)) {
                val lights = listOf(color.luminance(), behind.luminance()).sorted()
                val contrast = (lights[1] + .05f) / (lights[0] + .05f)
                assertTrue("$what on $name, $choice, dark $isDark: $contrast", contrast >= if (what.startsWith("large")) 3f else 4.4f)
            }
        }
    }

    /** Only glass cards change the color of a label. */
    @Test @Config(sdk = [34]) fun buttonsOutsideACardKeepTheirColor() {
        controls = true
        show()
        for (isDark in listOf(true, false)) { rule.runOnIdle { dark = isDark }; rule.runOnIdle { assertEquals(outside.second, outside.first) } }
    }

    /** Text changes its color at once and must not stand on the picture of the other theme meanwhile. */
    @Test fun themeDoesNotKeepThePictureOfTheOther() {
        media = picture { x, _ -> if (x < .5f) Argb.BLACK else Argb.WHITE }
        show()
        for (isDark in listOf(false, true)) {
            assertTrue(developed() !== atChange)
            rule.runOnIdle { dark = isDark }
            rule.runOnIdle { assertNull(atChange) }
        }
    }

    /** The lens of a held slider shows the glass of its card, not the color of plain cards. */
    @Test fun lensShowsTheGlassOfItsCard() {
        media = picture { _, _ -> Argb.rgb(200, 40, 40) }; controls = true
        show(); developed()
        rule.onNodeWithTag("slider").performTouchInput { down(center) }
        rule.waitForIdle()
        val shot = look("lens")
        val row = rule.onNodeWithTag("slider").fetchSemanticsNode().boundsInRoot
        // Above the track, further in than the edge of the lens bends.
        val y = (row.center.y - 12).toInt()
        val seen = shot.getPixel(row.center.x.toInt(), y); val beside = shot.getPixel(row.left.toInt() + 12, y)
        for (shift in 0..16 step 8) assertEquals("${Integer.toHexString(seen)} in the lens, ${Integer.toHexString(beside)} beside it", (beside shr shift and 255).toFloat(), (seen shr shift and 255).toFloat(), 14f)
        rule.onNodeWithTag("slider").performTouchInput { up() }
    }

    @Test fun backgroundShowsThroughButSoftly() {
        media = picture { x, y -> if (((x * 6).toInt() + (y * 10).toInt()) % 2 == 0) Argb.BLACK else Argb.WHITE }
        show()
        for (isDark in listOf(true, false)) {
            rule.runOnIdle { dark = isDark }
            rule.waitForIdle(); developed()
            val (darkest, brightest) = look("through-$isDark").extremes(card())
            val span = brightnessOf(brightest) - brightnessOf(darkest)
            assertTrue("dark $isDark: $span", span in .1f.. .35f)
        }
    }

    @Test fun cardIsPlainWithoutAPictureAndWithoutItsSwitch() {
        show()
        for (isDark in listOf(true, false)) {
            rule.runOnIdle { dark = isDark; on = true }
            rule.waitForIdle()
            assertNull(glass!!.picture)
            val (darkest, brightest) = look("plain-$isDark").extremes(card())
            assertEquals("one color", darkest, brightest)
            rule.runOnIdle { on = false }
            val (first, second) = look("off-$isDark").extremes(card())
            assertEquals("one color", first, second)
            assertEquals(1f, first.alpha, 0f)
        }
    }

    /** What is open or typed in a card must not be lost when somebody tries the switch. */
    @Test fun contentOutlivesTheSwitch() {
        show()
        for (choice in AppStyle.entries) {
            rule.runOnIdle { style = choice; on = true }
            rule.onNodeWithText("次數").assertIsDisplayed().performClick()
            rule.waitForIdle()
            val before = opened
            assertTrue("$choice", before > 0)
            rule.runOnIdle { on = false }
            rule.runOnIdle { assertEquals("$choice, switched off", before, opened); on = true }
            rule.runOnIdle { assertEquals("$choice, switched on again", before, opened) }
        }
    }

    @Test fun noPartGetsPastTheLimit() {
        val random = Random(7)
        for (tone in listOf(CardTone(true, Color(0xFF1C1C1E), .34f, .55f), CardTone(false, Color.White, .80f, .55f))) repeat(200) {
            val pixels = IntArray(64) { Argb.rgb(random.nextInt(256), random.nextInt(256), random.nextInt(256)) }
            val lights = pixels.map { brightnessOf(Color(it)) }
            tone.apply(pixels, pixels.size, tone.share(if (tone.dark) lights.max() else lights.min()))
            val seen = pixels.map { brightnessOf(Color(it)) }
            // Strong colors are cut off at full strength, which moves their brightness a little.
            assertTrue("${tone.dark}: ${seen.min()} to ${seen.max()}", if (tone.dark) seen.max() <= tone.limit + .08f else seen.min() >= tone.limit - .08f)
        }
    }
}
