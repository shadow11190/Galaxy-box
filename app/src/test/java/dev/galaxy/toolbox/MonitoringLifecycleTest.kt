package dev.galaxy.toolbox

import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import dev.galaxy.toolbox.data.ChargingTestHistory
import dev.galaxy.toolbox.widgets.WidgetConfigurationActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import java.time.Duration

/** Folding, rotating, a dialog of the system and the power button are not "leaving the app"; using another app is. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MonitoringLifecycleTest {
    /** Lets the interface follow the state, whatever other tests did with the clock of the main thread before. */
    @get:Rule val compose = createEmptyComposeRule()
    private val app get() = RuntimeEnvironment.getApplication()
    private lateinit var model: ToolboxViewModel

    @Before fun charge() {
        forgetEarlierApplication()
        app.connectCharger()
        app.phone(screenOn = true)
    }

    @Test fun aDialogAndAnotherWindowSizeKeepTheTestRunningAndTheScreenOn() {
        val controller = openActivity()
        startTest()
        compose.waitForIdle()
        assertTrue("the screen is kept on", controller.get().window.decorView.keepsScreenOn())
        controller.pause()
        sampleAgain(2)
        assertTrue("a permission dialog only pauses the activity", test().active)
        controller.resume()
        val before = test().result!!.samples
        controller.recreate()
        assertSame("the same measurement goes on", model, ViewModelProvider(controller.get())[ToolboxViewModel::class.java])
        sampleAgain(2)
        assertTrue(test().active)
        assertTrue(test().result!!.samples > before)
        compose.waitForIdle()
        assertTrue("the screen is kept on after folding", controller.get().window.decorView.keepsScreenOn())
        model.stopChargingTest()
        compose.waitForIdle()
        assertFalse("the screen may go off again", controller.get().window.decorView.keepsScreenOn())
        controller.pause().stop().destroy()
    }

    @Test fun theTestGoesOnWithTheScreenOffAndIsAlreadyInTheRecords() {
        val controller = openActivity()
        startTest()
        app.phone(screenOn = false)
        controller.pause().stop()
        assertEquals("kept in case the system ends the app", 1, records().size)
        val before = test().result!!.samples
        sampleAgain(6)
        assertTrue(test().active)
        assertTrue(test().result!!.samples >= before + 6)
        app.phone(screenOn = true)
        controller.restart().start().resume()
        sampleAgain(5)
        assertTrue("coming back after unlocking is not leaving", test().active)
        model.stopChargingTest()
        assertEquals("the interim record is replaced, not doubled", 1, records().size)
        assertEquals(test().result!!.samples, records().single().samples)
        controller.pause().stop().destroy()
    }

    @Test fun usingAnotherAppEndsTheTestAndTheMonitor() {
        val controller = openActivity()
        startTest()
        controller.pause().stop()
        assertTrue("switching screens while folding may stop the window for a moment", test().active)
        val stopped = SystemClock.elapsedRealtime()
        waitOnMainThread("the test ends", 500) { !test().active }
        assertTrue(SystemClock.elapsedRealtime() - stopped >= ToolboxViewModel.LEFT_AFTER_MS)
        assertEquals("已離開 App，檢測已結束。", test().message)
        assertEquals(1, records().size)
        assertNothingIsSampled()
        controller.restart().start().resume()
        sampleAgain(1)
        controller.pause().stop().destroy()
    }

    @Test fun theSettingsOfAWidgetBelongToTheApp() {
        val controller = openActivity()
        startTest()
        controller.pause()
        val settings = Robolectric.buildActivity(WidgetConfigurationActivity::class.java).setup()
        controller.stop()
        val covered = SystemClock.elapsedRealtime()
        sampleAgain(8)
        assertTrue(SystemClock.elapsedRealtime() - covered > 2 * ToolboxViewModel.LEFT_AFTER_MS)
        assertTrue("nobody has left the app: ${test().message}", test().active)
        // Folding builds that screen anew.
        settings.recreate()
        sampleAgain(4)
        assertTrue(test().active)
        settings.pause().stop().destroy()
        val left = SystemClock.elapsedRealtime()
        waitOnMainThread("the test ends after leaving from there", 500) { !test().active }
        assertTrue(SystemClock.elapsedRealtime() - left >= ToolboxViewModel.LEFT_AFTER_MS)
        assertEquals("已離開 App，檢測已結束。", test().message)
        assertNothingIsSampled()
        controller.destroy()
    }

    @Test fun withoutATestTheMonitorStopsAtOnceWhenNoWindowIsVisible() {
        val controller = openActivity()
        app.phone(screenOn = false)
        controller.pause().stop()
        assertNothingIsSampled()
        controller.destroy()
    }

    @Test fun endingTheActivityKeepsWhatTheTestHasMeasured() {
        val controller = openActivity()
        startTest()
        sampleAgain(1)
        controller.pause().stop().destroy()
        assertEquals(1, records().size)
        assertTrue(records().single().samples >= 2)
    }

    private fun openActivity(): ActivityController<MainActivity> {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        model = ViewModelProvider(controller.get())[ToolboxViewModel::class.java]
        waitOnMainThread("the first battery reading", details = { model.state.value.monitorError }) { model.state.value.snapshot.chargingPower.connected == true }
        return controller
    }
    private fun startTest() {
        model.startChargingTest()
        assertTrue(test().message.orEmpty(), test().active)
        assertEquals(1, test().result!!.samples)
    }
    private fun test() = model.state.value.chargingTest
    private fun records() = ChargingTestHistory(app).read()
    private fun View.keepsScreenOn(): Boolean = keepScreenOn ||
        this is ViewGroup && (0 until childCount).any { getChildAt(it).keepsScreenOn() }
    private fun sampleAgain(times: Int) = repeat(times) {
        val last = model.state.value.temperatureNowMs
        waitOnMainThread("another sample", 500) { model.state.value.temperatureNowMs != last }
    }
    private fun assertNothingIsSampled() {
        val last = model.state.value.temperatureNowMs
        repeat(20) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500)); Thread.sleep(5) }
        assertEquals("nothing is sampled for nobody", last, model.state.value.temperatureNowMs)
    }
}
