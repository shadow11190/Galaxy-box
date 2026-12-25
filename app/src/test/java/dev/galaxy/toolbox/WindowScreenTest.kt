package dev.galaxy.toolbox

import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import dev.galaxy.toolbox.model.HardwareCategory
import dev.galaxy.toolbox.performance.RefreshMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The rows about the screen follow the screen the window is on. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w425dp-h622dp-xhdpi")
class WindowScreenTest {
    @get:Rule val compose = createEmptyComposeRule()
    private lateinit var model: ToolboxViewModel

    @Before fun forget() = forgetEarlierApplication()

    @Test fun theScreenDataFollowsFoldingAndANewSizeOfTheWindow() {
        showScreen(RefreshMode(1, 1080, 2520, 60f), RefreshMode(2, 1080, 2520, 120f))
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        model = ViewModelProvider(controller.get())[ToolboxViewModel::class.java]
        waitOnMainThread("the outer screen", details = ::rows) { row("目前顯示模式") == "1080 × 2520 · 60 Hz" }
        waitOnMainThread("the other hardware", details = ::rows) { model.state.value.hardware.any { it.label == "CPU 邏輯核心" } }
        assertEquals("425 × 622 dp", row("App 可用尺寸"))
        assertEquals("the later rows did not remove those of the screen", "1080 × 2520 · 60 Hz", row("目前顯示模式"))

        // Unfolding: another panel and another window, the activity is built anew.
        RuntimeEnvironment.setQualifiers("w860dp-h608dp-xhdpi")
        showScreen(RefreshMode(1, 2184, 1968, 120f), RefreshMode(4, 2184, 1968, 60f))
        controller.recreate()
        waitOnMainThread("the inner screen", details = ::rows) { row("目前顯示模式") == "2184 × 1968 · 120 Hz" }
        waitOnMainThread("the new size", details = ::rows) { row("App 可用尺寸") == "860 × 608 dp" }
        assertEquals("2184 × 1968 · 60 Hz", row("模式 4"))
        assertEquals("no row of the outer screen is left", 1, rows().count { it.label == "模式 1" })
        assertTrue("nothing else is lost", model.state.value.hardware.any { it.label == "CPU 邏輯核心" })

        // The system switches the resolution without rebuilding the window.
        showScreen(RefreshMode(1, 1638, 1476, 120f), RefreshMode(4, 1638, 1476, 60f))
        waitOnMainThread("the new resolution", details = ::rows) { row("目前顯示模式") == "1638 × 1476 · 120 Hz" }
        controller.pause().stop().destroy()
    }

    private fun rows() = model.state.value.hardware.filter { HardwareCategory.of(it) == HardwareCategory.DISPLAY }
    private fun row(label: String) = rows().firstOrNull { it.label == label }?.value
}
