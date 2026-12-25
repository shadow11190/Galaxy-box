package dev.galaxy.toolbox

import android.app.Application
import android.app.KeyguardManager
import android.content.Intent
import android.os.BatteryManager
import android.os.Looper
import android.os.PowerManager
import android.view.Display
import androidx.lifecycle.ViewModelProvider
import dev.galaxy.toolbox.performance.RefreshMode
import org.junit.Assert.assertTrue
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.internal.DisplayConfig
import org.robolectric.shadows.ShadowDisplayManager
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter
import java.time.Duration
import java.util.function.Consumer

/** The factory of the view models is a singleton and would hand the application of an earlier test to the next one. */
internal fun forgetEarlierApplication() {
    ViewModelProvider.AndroidViewModelFactory::class.java.getDeclaredField("_instance").apply { isAccessible = true }.set(null, null)
}

internal fun Application.connectCharger(milliAmps: Int = 2_000, milliVolts: Int = 4_000) {
    @Suppress("DEPRECATION")
    sendStickyBroadcast(Intent(Intent.ACTION_BATTERY_CHANGED).putExtra(BatteryManager.EXTRA_LEVEL, 50)
        .putExtra(BatteryManager.EXTRA_SCALE, 100).putExtra(BatteryManager.EXTRA_PLUGGED, BatteryManager.BATTERY_PLUGGED_AC)
        .putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_CHARGING).putExtra(BatteryManager.EXTRA_VOLTAGE, milliVolts))
    shadowOf(getSystemService(BatteryManager::class.java)).setIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW, milliAmps * 1_000)
}

internal fun Application.phone(screenOn: Boolean, locked: Boolean = !screenOn) {
    shadowOf(getSystemService(PowerManager::class.java)).turnScreenOn(screenOn)
    shadowOf(getSystemService(KeyguardManager::class.java)).setKeyguardLocked(locked)
}

/**
 * What an app sees when a phone is folded: the screen keeps its number, but has other modes with numbers of their own.
 * The first mode is the current one unless [current] says otherwise.
 */
internal fun showScreen(vararg modes: RefreshMode, current: Int = modes.first().id, displayId: Int = Display.DEFAULT_DISPLAY) {
    val change = ShadowDisplayManager::class.java.getDeclaredMethod("changeDisplay", Int::class.java, Consumer::class.java)
    change.isAccessible = true
    change.invoke(null, displayId, Consumer<DisplayConfig> { screen ->
        screen.supportedModes = modes.map {
            ReflectionHelpers.callConstructor(Display.Mode::class.java, ClassParameter.from(Int::class.java, it.id),
                ClassParameter.from(Int::class.java, it.width), ClassParameter.from(Int::class.java, it.height),
                ClassParameter.from(Float::class.java, it.hz))
        }.toTypedArray()
        screen.modeId = current
        screen.defaultModeId = current
    })
    shadowOf(Looper.getMainLooper()).idle()
}

/** Loops of the app use the clock of the test, what they read runs on a real worker thread. Both have to go on. */
internal fun waitOnMainThread(what: String, stepMs: Long = 50, details: () -> Any? = { "" }, condition: () -> Boolean) {
    val end = System.nanoTime() + 40_000_000_000L
    while (!condition()) {
        assertTrue("timed out waiting: $what ${details()}", System.nanoTime() < end)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(stepMs))
        Thread.sleep(10)
    }
}
