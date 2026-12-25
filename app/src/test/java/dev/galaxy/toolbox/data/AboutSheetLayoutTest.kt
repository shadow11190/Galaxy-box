package dev.galaxy.toolbox.data

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import dev.galaxy.toolbox.ui.AppStyle
import org.junit.Assert.assertTrue
import org.junit.Test

internal class AboutSheetLayoutTest : AboutSheetHost() {
    @Test fun noLineIsCutOff() {
        val texts = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)
        for (style in AppStyle.entries) for ((width, height) in listOf(360 to 380, 425 to 622, 860 to 608, 891 to 411)) for (scale in listOf(1f, 2f)) {
            val host = open(style, "w${width}dp-h${height}dp-mdpi", scale)
            rule.onNodeWithText("AndroidX · Kotlin").performScrollTo().performClick()
            rule.waitForIdle()
            val left = page.getUnclippedBoundsInRoot().left.value
            val right = page.getUnclippedBoundsInRoot().right.value
            val nodes = rule.onAllNodes(texts and hasAnyAncestor(hasAnyDescendant(hasText("可以做什麼")) and hasScrollAction()), useUnmergedTree = true)
                .fetchSemanticsNodes()
            assertTrue("$style $width $scale: ${nodes.size}", nodes.size > 50)
            nodes.forEach { node ->
                val layout = mutableListOf<TextLayoutResult>().also { node.config[SemanticsActions.GetTextLayoutResult].action!!(it) }.single()
                val case = "$style $width $scale: ${layout.layoutInput.text.take(40)}"
                assertTrue(case, node.positionInRoot.x >= left && node.positionInRoot.x + node.size.width <= right + 1)
                assertTrue(case, (0 until layout.lineCount).all { layout.getLineRight(it) <= node.size.width + 1 })
            }
            close(host)
        }
    }
}
