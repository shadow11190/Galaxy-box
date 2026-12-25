package dev.galaxy.toolbox.ui

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What lies behind an open panel of the same window is out of reach, for screen readers and for the keyboard of a tablet. */
@OptIn(ExperimentalTestApi::class)
@RunWith(ParameterizedRobolectricTestRunner::class) @Config(sdk = [34]) @GraphicsMode(GraphicsMode.Mode.NATIVE)
class CoveredPageTest internal constructor(private val case: WindowCase) : AppWindows() {
    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun cases() = (TestWindows.phones + TestWindows.foldables).filter { it.name == "phone" || it.name == "wide-inner" }
            .flatMap { listOf(WindowCase(it, AppStyle.LIQUID_GLASS, false), WindowCase(it, AppStyle.MIUIX, true)) }.map { arrayOf<Any>(it) }
    }

    private fun pageTabs() = rule.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and hasText("檢測")).fetchSemanticsNodes().size
    private fun found(text: String) = rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    @After fun touchAgain() = InstrumentationRegistry.getInstrumentation().setInTouchMode(true)

    @Test fun screenReadersStayInWhatIsOpen() = inApp(case) {
        assertEquals(1, pageTabs())
        button("設定"); assertEquals("behind the settings", 0, pageTabs()); assertTrue(found("介面風格"))
        button("恢復預設背景"); assertTrue(found("已儲存的背景組合會保留。")); assertTrue("behind the question", !found("介面風格"))
        button("取消"); assertTrue(found("介面風格")); assertEquals(0, pageTabs())
        back(); assertEquals(1, pageTabs())
    }

    @Test fun theKeyboardStaysInTheSettings() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        inApp(case) {
            button("設定"); settle()
            // The page behind has no nodes now, so a focus that got lost there shows as none at all.
            fun focused() = rule.onAllNodes(isFocused()).fetchSemanticsNodes().size
            assertEquals("the first control is selected", 1, focused())
            repeat(60) { step ->
                rule.onAllNodes(isRoot()).onFirst().performKeyInput { pressKey(Key.Tab) }
                rule.waitForIdle()
                assertEquals("after $step more steps", 1, focused())
            }
        }
    }
}