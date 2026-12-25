package dev.galaxy.toolbox.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

private fun light(color: Int) = (android.graphics.Color.red(color) * 30 + android.graphics.Color.green(color) * 59 + android.graphics.Color.blue(color) * 11) / 100

/** The title of a scrolled page stands on the page color, not on the letters and buttons that pass below it. */
@RunWith(ParameterizedRobolectricTestRunner::class) @Config(sdk = [34]) @GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReadableTitleTest internal constructor(private val case: WindowCase) : AppWindows() {
    companion object {
        private val windows = listOf("phone", "phone-large-text", "wide-inner-enlarged")
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun cases() = (TestWindows.phones + TestWindows.foldables).filter { it.name in windows }
            .flatMap { listOf(WindowCase(it, AppStyle.LIQUID_GLASS, false), WindowCase(it, AppStyle.MIUIX, true)) }.map { arrayOf<Any>(it) }
    }

    @Test fun nothingOfThePageShowsThroughTheTitle() = inApp(case) {
        tab("檢測")
        val density = 1.5f
        val font = case.window.font
        val list = rule.onAllNodesWithTag("app-scroll-content").onFirst()
        val page = list.fetchSemanticsNode().boundsInRoot
        val bar = if (case.style == AppStyle.MIUIX) 52 else 54
        val middle = ((case.window.top + bar / 2f) * density).toInt()
        val letters = (minOf(10 * font, 18f) * density).toInt()
        // Between the edge of the page and the two characters of the title.
        val beside = (page.left + 20 * density).toInt()..(page.center.x - (17 * font + 10) * density).toInt()
        val below = ((case.window.top + bar + 16) * density).toInt()
        var behind = 0
        var seen = 0
        repeat(24) { step ->
            rule.runOnUiThread { list.fetchSemanticsNode().config[SemanticsActions.ScrollBy].action?.invoke(0f, if (step == 0) 200f else 37f) }
            settle()
            val picture = picture()
            val color = light(picture.getPixel(beside.first, 1))
            fun strongest(rows: IntRange) = rows.maxOf { y -> beside.maxOf { x -> abs(light(picture.getPixel(x, y)) - color) } }
            behind = maxOf(behind, strongest(middle - letters..middle + letters))
            seen = maxOf(seen, strongest(below..below + 4))
            picture.recycle()
        }
        assertTrue("the page shows through the title by $behind of 255", behind <= 24)
        assertTrue("the page is still covered below the bar, $seen of 255", seen >= 60)
    }
}

/** A label with several lines keeps its first letters: the corners of its button must not cut them. */
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi") @GraphicsMode(GraphicsMode.Mode.NATIVE)
class TallButtonTest {
    @get:Rule val rule = createComposeRule()

    @Test fun everyLineKeepsItsFirstLetter() {
        lateinit var view: View
        rule.setContent {
            val own = LocalView.current
            SideEffect { view = own }
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.6f)) {
                GalaxyBoxTheme(false, AppStyle.LIQUID_GLASS) {
                    Box(Modifier.fillMaxSize().background(Color.White)) {
                        GalaxyTextButton(onClick = {}) { Column { repeat(5) { Text("H", color = Color.Black) } } }
                    }
                }
            }
        }
        val lines = rule.onAllNodesWithText("H", useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot }
        assertEquals(5, lines.size)
        val picture = rule.runOnIdle { Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) } }
        val ink = lines.map { place ->
            (place.top.toInt() until place.bottom.toInt()).sumOf { y -> (place.left.toInt() until place.right.toInt()).count { x -> light(picture.getPixel(x, y)) < 128 } }
        }
        assertTrue("the letters are drawn: $ink", ink.min() > 0)
        assertTrue("letters of the same word differ: $ink", ink.max() - ink.min() <= ink.max() / 50)
    }
}
