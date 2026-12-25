package dev.galaxy.toolbox.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.squircle.LocalSquircleEnabled
import java.io.File

/** The warning in front of a reset code can be read and answered in every window, and it is not lost when the phone is folded. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w640dp-h360dp-land-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SamsungResetWarningTest {
    @get:Rule val rule = createComposeRule()
    private var view: View? = null
    private val warning get() = rule.onNodeWithText("完整恢復原廠設定：", substring = true)
    private val code get() = rule.onNodeWithText("*2767*3855#", substring = true)

    @Composable private fun Page(style: AppStyle, dark: Boolean = false) {
        val current = LocalView.current
        SideEffect { view = current }
        // The graphics library of this test cannot run the shader that MIUIX draws its corners with.
        CompositionLocalProvider(LocalSquircleEnabled provides false) { GalaxyBoxTheme(dark, style) {
            val cards = @Composable { Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) { SamsungServiceShortcuts() } }
            GalaxyBackdrop()
            if (style == AppStyle.MIUIX) Scaffold(containerColor = Color.Transparent) { cards() } else cards()
        } }
    }
    private fun ask() {
        rule.onNodeWithText("資料重置", substring = true).performScrollTo().performClick()
        rule.onAllNodesWithText("確認後顯示代碼").onFirst().performScrollTo().performClick()
        settle()
    }
    private fun settle() { rule.mainClock.advanceTimeBy(1000); rule.waitForIdle() }
    private fun picture(name: String, from: View?) {
        val bitmap = rule.runOnIdle { from!!.let { v -> Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) } } }
        val file = File("build/reports/visual-checks/$name.png")
        file.parentFile?.mkdirs(); file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun lowWindow(name: String, style: AppStyle) {
        RuntimeEnvironment.setFontScale(2f)
        rule.setContent { Page(style, dark = true) }
        ask()
        picture(name, ShadowDialog.getLatestDialog()?.window?.decorView ?: view)
        for (button in listOf("取消", "顯示代碼")) {
            val place = rule.onNodeWithText(button).assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue("$button at $place", place.top >= 0.dp && place.bottom <= 360.dp)
        }
        fun rest() = warning.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].let { it.maxValue() - it.value() }
        assertTrue("the text is longer than the window", rest() > 1f)
        repeat(6) { warning.performTouchInput { swipeUp() }; settle() }
        assertTrue("the end of the text can be reached: ${rest()}", rest() < 1f)
        rule.onNodeWithText("顯示代碼").performClick()
        settle()
        warning.assertDoesNotExist()
        code.performScrollTo().assertIsDisplayed()
    }

    @Test fun largeTextInALowWindow() = lowWindow("hw-samsung-reset-classic", AppStyle.LIQUID_GLASS)
    @Test fun largeTextInALowWindowMiuix() = lowWindow("hw-samsung-reset-miuix", AppStyle.MIUIX)

    private fun fold(style: AppStyle) {
        val tester = StateRestorationTester(rule)
        tester.setContent { Page(style) }
        ask()
        tester.emulateSavedInstanceStateRestore()
        settle()
        warning.assertIsDisplayed()
        rule.onNodeWithText("顯示代碼").performClick()
        settle()
        tester.emulateSavedInstanceStateRestore()
        settle()
        warning.assertDoesNotExist()
        code.performScrollTo().assertIsDisplayed()
    }
    @Test fun nothingIsLostByFolding() = fold(AppStyle.LIQUID_GLASS)
    @Test fun nothingIsLostByFoldingMiuix() = fold(AppStyle.MIUIX)
}
