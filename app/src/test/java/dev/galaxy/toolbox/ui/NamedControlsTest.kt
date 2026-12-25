package dev.galaxy.toolbox.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import dev.galaxy.toolbox.model.ChargingPowerReading
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import top.yukonga.miuix.kmp.squircle.LocalSquircleEnabled

/** Cards outside the settings that use the shared switch rows and sliders. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h1600dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NamedControlsTest {
    @get:Rule val rule = createComposeRule()
    private var style by mutableStateOf(AppStyle.LIQUID_GLASS)
    private var language by mutableStateOf(AppLanguage.ZH_TW)
    private val felt = mutableListOf<HapticFeedbackType>()
    private val haptics = object : HapticFeedback {
        override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) { felt += hapticFeedbackType }
    }
    private fun show(content: @Composable () -> Unit) = rule.setContent {
        CompositionLocalProvider(LocalNativeMiuixCard provides false, LocalSquircleEnabled provides false,
            LocalAppLanguage provides language, LocalHapticFeedback provides haptics) {
            GalaxyBoxTheme(dark = false, style = style, content = content)
        }
    }

    @Test fun batteryCorrectionsAreNamedSwitchesThatAreFeltOnce() {
        show { BatteryReadOptionsCard(ChargingPowerReading()) }
        for (choice in AppStyle.entries) {
            rule.runOnIdle { style = choice; felt.clear() }
            rule.onAllNodes(isToggleable()).assertCountEquals(3)
            val row = rule.onNode(isToggleable() and hasText("反轉瞬時電流正負")).assertIsOff()
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
            row.performTouchInput { click(Offset(width * .2f, centerY)) }
            row.assertIsOn()
            row.performTouchInput { click(Offset(width - 26.dpToPx(), centerY)) }
            row.assertIsOff()
            rule.runOnIdle { assertEquals("$choice", listOf(HapticFeedbackType.ToggleOn, HapticFeedbackType.ToggleOff), felt) }
        }
    }
    private fun Int.dpToPx() = this * rule.density.density

    @Test fun slidersOfTheVibrationTestHaveNames() {
        show { HapticMotorCard() }
        val slider = SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)
        for (choice in AppStyle.entries) {
            rule.runOnIdle { style = choice; language = AppLanguage.ZH_TW }
            assertEquals("$choice", listOf("力度", "持續測試時間", "阻尼", "脈衝間隔"),
                rule.onAllNodes(slider).fetchSemanticsNodes().map { it.config[SemanticsProperties.ContentDescription].single() })
        }
    }
}
