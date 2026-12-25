package dev.galaxy.toolbox.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.text.TextLayoutResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A number that breaks over two lines is misread: 1382 MHz as 138. */
@RunWith(ParameterizedRobolectricTestRunner::class) @Config(sdk = [34]) @GraphicsMode(GraphicsMode.Mode.NATIVE)
class NumbersInTilesTest internal constructor(private val case: WindowCase) : AppWindows() {
    companion object {
        private val windows = listOf("wide-third", "book-outer", "wide-outer", "wide-outer-large-text", "phone-large-text")
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun cases() = ((TestWindows.phones + TestWindows.foldables).filter { it.name in windows } + TestWindow("wide-third-larger-text", 287, 608, top = 40, font = 1.3f) +
            TestWindow("phone-enlarged", 334, 720, font = 1.2f))
            .flatMap { listOf(WindowCase(it, AppStyle.LIQUID_GLASS, false), WindowCase(it, AppStyle.MIUIX, true)) }.map { arrayOf<Any>(it) }
    }

    /** All texts of the page that look like [number]: each in one line and with its last sign in sight. */
    private fun whole(number: Regex, least: Int) {
        val texts = rule.onAllNodes(hasAnyAncestor(hasTestTag("app-scroll-content")) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true)
            .fetchSemanticsNodes().mapNotNull { node ->
                val found = mutableListOf<TextLayoutResult>()
                node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(found)
                found.firstOrNull()?.takeIf { number.matches(it.layoutInput.text.text) }?.let { it to node.size.width }
            }
        assertTrue("${texts.size} numbers", texts.size >= least)
        texts.forEach { (text, width) ->
            assertEquals("lines of ${text.layoutInput.text.text}", 1, text.lineCount)
            // The layout read here is made anew for the room there is: a sign without room is on a second line that is left out, and the first line then fits.
            assertTrue("cut: ${text.layoutInput.text.text}", text.getLineRight(0) - text.getLineLeft(0) <= width + 1f && !text.isLineEllipsized(0) && !text.multiParagraph.didExceedMaxLines)
        }
    }

    @Test fun numbersStayInOneLine() = inApp(case) {
        reveal("核心頻率"); whole(Regex("\\d\\.\\d\\d GHz"), 1); look("numbers-metrics")
        reveal("CPU 核心頻率"); whole(Regex("\\d{3,4}"), 8); look("numbers-cores")
        reveal("溫度摘要"); whole(Regex("-?\\d+\\.\\d °[CF]"), 4); look("numbers-temperatures")
        tab("硬體"); category("溫度"); whole(Regex("-?\\d+\\.\\d °[CF]"), 4)
    }
}
