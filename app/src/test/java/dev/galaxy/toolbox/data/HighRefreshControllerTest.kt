package dev.galaxy.toolbox.data

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import dev.galaxy.toolbox.performance.HighRefreshController
import dev.galaxy.toolbox.performance.RefreshMode
import dev.galaxy.toolbox.showScreen
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HighRefreshControllerTest {
    private val outer = arrayOf(RefreshMode(1, 1080, 2520, 60f), RefreshMode(2, 1080, 2520, 120f))
    private val inner = arrayOf(RefreshMode(1, 2184, 1968, 60f), RefreshMode(2, 2184, 1968, 120f), RefreshMode(3, 1092, 984, 120f))
    private val saved get() = RuntimeEnvironment.getApplication().getSharedPreferences("display_mode", Context.MODE_PRIVATE)

    @Test fun foregroundRequestAndStopRestoreTheOriginalWindowPreference() {
        val scenario = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = scenario.get()
        activity.window.attributes = activity.window.attributes.apply { preferredRefreshRate = 77f }
        val controller = HighRefreshController(activity)
        controller.start()
        assertNotNull(controller.state.value.requestedHz)
        assertEquals(controller.state.value.requestedHz!!,activity.window.attributes.preferredRefreshRate,.001f)
        controller.stop(); controller.stop()
        assertNull(controller.state.value.requestedHz)
        assertEquals(77f,activity.window.attributes.preferredRefreshRate,.001f)
        activity.sendBroadcast(Intent(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED))
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(77f,activity.window.attributes.preferredRefreshRate,.001f)
        scenario.pause().stop().destroy()
    }
    @Test @Config(sdk = [26]) fun legacyDevicesUseOnlyTheCurrentResolutionAndCanReleaseTheMode() {
        val scenario = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = scenario.get()
        val original = activity.window.attributes.preferredDisplayModeId
        val controller = HighRefreshController(activity)
        controller.start()
        assertNotNull(controller.state.value.requestedHz)
        controller.stop()
        assertEquals(original,activity.window.attributes.preferredDisplayModeId)
        scenario.pause().stop().destroy()
    }

    @Test fun everyScreenOfAFoldableKeepsItsOwnChoice() = onScreen(*outer) { controller, activity ->
        assertEquals("the modes are those of the window's screen", outer.toList(), controller.state.value.modes)
        controller.setPreferredMode(1)
        assertEquals(1, controller.state.value.preferredModeId)
        assertEquals(60f, activity.window.attributes.preferredRefreshRate, .001f)
        showScreen(*inner)
        assertEquals(inner.toList(), controller.state.value.modes)
        assertNull("nothing has been chosen for the inner screen", controller.state.value.preferredModeId)
        assertEquals(120f, controller.state.value.requestedHz)
        assertEquals("已請求同解析度最高候選；實際由系統與你的設定決定", controller.state.value.reason)
        controller.setPreferredMode(3)
        assertEquals(3, activity.window.attributes.preferredDisplayModeId)
        showScreen(*outer)
        assertEquals(1, controller.state.value.preferredModeId)
        assertEquals(1, activity.window.attributes.preferredDisplayModeId)
        controller.setPreferredMode(null)
        assertNull(controller.state.value.preferredModeId)
        showScreen(*inner)
        assertEquals("automatic on one screen does not change the other one", 3, controller.state.value.preferredModeId)
    }

    @Test fun aChoiceIsFoundAgainWhenTheSystemHandsOutOtherNumbers() {
        onScreen(*outer) { controller, _ -> controller.setPreferredMode(1) }
        onScreen(RefreshMode(7, 1080, 2520, 120f), RefreshMode(1, 1080, 2520, 90f), RefreshMode(8, 1080, 2520, 60.000004f)) { controller, activity ->
            assertEquals(8, controller.state.value.preferredModeId)
            assertEquals(8, activity.window.attributes.preferredDisplayModeId)
        }
    }

    @Test fun aModeThatNoLongerExistsFallsBackToAutomaticAndSaysSo() {
        onScreen(*outer) { controller, _ -> controller.setPreferredMode(1) }
        onScreen(RefreshMode(1, 1080, 2520, 90f), RefreshMode(2, 1080, 2520, 120f)) { controller, activity ->
            assertNull(controller.state.value.preferredModeId)
            assertEquals(120f, controller.state.value.requestedHz)
            assertEquals("the number alone means nothing", 0, activity.window.attributes.preferredDisplayModeId)
            assertEquals("先前選的模式在這個螢幕不存在，已改用自動", controller.state.value.reason)
            controller.setPreferredMode(null)
            assertEquals("已請求同解析度最高候選；實際由系統與你的設定決定", controller.state.value.reason)
        }
    }

    @Test fun aModeOfTheOtherScreenIsRefusedWithAReason() = onScreen(*outer) { controller, activity ->
        controller.setPreferredMode(1)
        controller.setPreferredMode(3)
        assertEquals("目前螢幕不支援此模式", controller.state.value.reason)
        assertEquals("the earlier choice stays", 1, controller.state.value.preferredModeId)
        assertEquals(1, activity.window.attributes.preferredDisplayModeId)
    }

    @Test fun theOldNumberIsForgotten() {
        saved.edit().putInt("preferred_mode_id", 2).commit()
        onScreen(*outer) { controller, _ ->
            assertFalse(saved.contains("preferred_mode_id"))
            assertNull(controller.state.value.preferredModeId)
        }
    }

    @Test fun foldingIsToldButNotEveryChangeOfTheRate() {
        var told = 0
        onScreen(*outer, onScreenChanged = { told++ }) { controller, _ ->
            assertEquals("the first look counts", 1, told)
            repeat(3) { showScreen(*outer, current = 2); showScreen(*outer, current = 1) }
            assertEquals(1, told)
            showScreen(*inner)
            assertEquals(2, told)
            controller.stop()
            controller.start()
            assertEquals("something may have changed while the window was away", 3, told)
        }
    }

    private fun onScreen(vararg modes: RefreshMode, onScreenChanged: () -> Unit = {}, check: (HighRefreshController, Activity) -> Unit) {
        showScreen(*modes)
        val scenario = Robolectric.buildActivity(Activity::class.java).setup()
        val controller = HighRefreshController(scenario.get(), onScreenChanged)
        controller.start()
        check(controller, scenario.get())
        controller.stop()
        scenario.pause().stop().destroy()
    }
}
