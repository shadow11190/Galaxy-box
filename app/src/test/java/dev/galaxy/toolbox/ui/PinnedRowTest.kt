package dev.galaxy.toolbox.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The categories of the hardware page stay within reach while the page scrolls, without covering the title or the two buttons. */
@RunWith(ParameterizedRobolectricTestRunner::class) @Config(sdk = [34]) @GraphicsMode(GraphicsMode.Mode.NATIVE)
class PinnedRowTest internal constructor(private val case: WindowCase) : AppWindows() {
    companion object {
        private val windows = listOf("phone", "wide-outer", "wide-inner", "tablet-turned", "tablet-large")
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun cases() = (TestWindows.phones + TestWindows.foldables + TestWindows.tablets).filter { it.name in windows }
            .flatMap { listOf(WindowCase(it, AppStyle.LIQUID_GLASS, false), WindowCase(it, AppStyle.MIUIX, true)) }.map { arrayOf<Any>(it) }
    }

    private val density = 1.5f
    private fun row(): Rect = rule.onAllNodesWithTag("hardware-category-tabs").fetchSemanticsNodes().let { nodes ->
        assertEquals("one row of categories", 1, nodes.size); nodes.single().boundsInWindow
    }
    private fun buttons(): Rect = rule.onAllNodes(hasContentDescription("設定") or hasContentDescription("關於本應用")).fetchSemanticsNodes()
        .map { it.boundsInWindow }.let { all -> Rect(all.minOf { it.left }, all.minOf { it.top }, all.maxOf { it.right }, all.maxOf { it.bottom }) }
    private fun Screen.scroll(dp: Int) {
        rule.onAllNodesWithTag("app-scroll-content").onFirst().performTouchInput {
            val slop = viewConfiguration.touchSlop + 1f
            down(Offset(centerX, bottom - 160 * density)); moveBy(Offset(0f, -slop)); moveBy(Offset(0f, -dp * density)); advanceEventTime(400); up()
        }
        settle()
    }

    /** Brightness of the band between the row and the edge of the page, 0 to 1. */
    private fun Screen.band(): Float {
        val row = row()
        val picture = picture()
        val pixel = picture.getPixel((row.left + 2).toInt().coerceIn(0, picture.width - 1), (row.top + 1).toInt().coerceIn(0, picture.height - 1))
        picture.recycle()
        return android.graphics.Color.luminance(pixel)
    }

    @Test fun rowMovesIntoPlaceAndStays() = inApp(case) {
        tab("硬體"); look("row-0")
        var last = row().top
        val stops = mutableListOf<Float>()
        listOf(12, 12, 12, 12, 16, 24, 40, 80).forEachIndexed { step, way ->
            scroll(way)
            val place = row()
            look("row-${step + 1}")
            assertTrue("the row never moves down while the page goes up", place.top <= last + 1f)
            assertTrue("the row stays below the status bar", place.top >= case.window.top * density - 6f)
            last = place.top; stops += place.top
        }
        assertEquals("the row has come to rest", stops[stops.size - 2], stops.last(), 1f)
        assertTrue("the row lies under the buttons", !row().overlaps(buttons().deflate(1f)))
        band().let { light -> assertTrue("the band has the colour of the page: $light", if (case.dark) light < .1f else light > .75f) }
        // It still works there, also for a category that is not in sight yet.
        rule.onAllNodesWithTag("hardware-category-tabs").onFirst().performScrollToNode(hasText("溫度"))
        rule.onAllNodes(hasText("溫度") and hasAnyAncestor(hasTestTag("hardware-category-tabs"))).onFirst().performClick(); settle()
        assertTrue(rule.onAllNodes(hasText("溫度") and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)).fetchSemanticsNodes()
            .any { it.config.getOrNull(SemanticsProperties.Selected) == true })
        look("row-other")
        toStart(); look("row-back")
        assertEquals("one row again in the page", 1, rule.onAllNodesWithTag("hardware-category-tabs").fetchSemanticsNodes().size)
    }
}
