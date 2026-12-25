package dev.galaxy.toolbox.ui

import androidx.compose.ui.test.*
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** In a low window a camera or the three buttons stand at the side. Nothing in a sheet may lie below them. */
@RunWith(ParameterizedRobolectricTestRunner::class) @Config(sdk = [34]) @GraphicsMode(GraphicsMode.Mode.NATIVE)
class SheetSidesTest internal constructor(private val case: WindowCase) : AppWindows() {
    companion object {
        private val windows = listOf("wide-outer-turned", "phone-turned", "fold8-outer-turned")
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun cases() = (TestWindows.phones + TestWindows.foldables).filter { it.name in windows }
            .flatMap { listOf(WindowCase(it, AppStyle.LIQUID_GLASS, false), WindowCase(it, AppStyle.MIUIX, true)) }.map { arrayOf<Any>(it) }
    }

    @Test fun sheetsAreClearOfTheSides() = inApp(case) {
        button("關於本應用"); look("sides-about"); scrollDown(); look("sides-about-end"); back()
        tab("硬體"); reveal("SoC 原始型號"); button("SoC 原始型號"); look("sides-reading")
        // A sheet that ends before the camera keeps its usual margins.
        if (case.style == AppStyle.LIQUID_GLASS) {
            val sheet = minOf(case.window.width, 640)
            val left = maxOf((case.window.width - sheet) / 2, case.window.left) + 24
            assertEquals(left.toFloat(), rule.onAllNodes(hasText("SoC 原始型號")).onLast().fetchSemanticsNode().boundsInRoot.left / 1.5f, 1f)
        }
        back()
        category("溫度"); button("查看 SoC 來源與讀取狀態"); look("sides-sources"); back()
        button("查看原始資料與來源"); look("sides-temperature"); back()
        assertEquals(emptyList<String>(), findings.filter { "side bar" in it })
    }
}
