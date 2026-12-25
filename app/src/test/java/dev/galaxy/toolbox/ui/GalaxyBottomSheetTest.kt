package dev.galaxy.toolbox.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Details that come up from the lower edge in the original style. */
@OptIn(ExperimentalMaterial3Api::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class GalaxyBottomSheetTest {
    @get:Rule val rule = createComposeRule()
    private var window by mutableStateOf(DpSize(411.dp, 891.dp))
    private val size = object : WindowInfo {
        override val isWindowFocused = true
        override val containerDpSize get() = window
    }
    private fun show() = StateRestorationTester(rule).also {
        it.setContent {
            GalaxyBoxTheme(dark = false) {
                CompositionLocalProvider(LocalWindowInfo provides size) {
                    GalaxyBottomSheet(onDismissRequest = {}) { Box(Modifier.fillMaxWidth().height(2000.dp).testTag("details")) }
                }
            }
        }
        rule.waitForIdle()
    }
    private fun top() = rule.onNodeWithTag("details").getUnclippedBoundsInRoot().top

    @Test fun opensToHalfOfAPhone() {
        show()
        assertTrue("${top()}", top() > 400.dp)
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xhdpi") fun usesTheWholeHeightOfAPhoneOnItsSide() {
        window = DpSize(891.dp, 411.dp)
        show()
        assertTrue("${top()}", top() < 120.dp)
    }

    /** The stored position does not exist in the lower window. This must not end the app. */
    @Test fun halfOpenSheetOutlivesTurningThePhone() {
        val phone = show()
        rule.runOnIdle { window = DpSize(411.dp, 891.dp) }
        window = DpSize(891.dp, 411.dp)
        phone.emulateSavedInstanceStateRestore()
        rule.waitForIdle()
        assertTrue("${top()}", top() < 120.dp)
        window = DpSize(411.dp, 891.dp)
        phone.emulateSavedInstanceStateRestore()
        rule.waitForIdle()
        assertTrue("${top()}", top() > 400.dp)
    }
}
