package dev.galaxy.toolbox.performance

import android.app.Activity
import android.content.*
import android.hardware.display.DisplayManager
import android.os.*
import android.view.Display
import android.view.View
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The screen this window is on. An activity knows it before its window has been attached. */
@Suppress("DEPRECATION")
internal fun Activity.windowScreen(): Display = window.decorView.display ?: windowManager.defaultDisplay

/**
 * Event-driven foreground preference. No frame loop, redraw request, resolution or settings write.
 * [onScreenChanged] tells that the window is on another screen, has another resolution, direction or size; it is not
 * called when only the rate changes, because phones with an adaptive rate do that all the time.
 */
class HighRefreshController(private val activity: Activity, private val onScreenChanged: () -> Unit = {}) {
    private data class Screen(val displayId: Int, val width: Int?, val height: Int?, val rotation: Int, val modes: List<RefreshMode>)
    private val displayManager = activity.getSystemService(DisplayManager::class.java)
    private val power = activity.getSystemService(PowerManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val mutable = MutableStateFlow(RefreshSnapshot())
    val state = mutable.asStateFlow()
    private val preferences = activity.getSharedPreferences("display_mode", Context.MODE_PRIVATE).also {
        if (it.contains("preferred_mode_id")) it.edit().remove("preferred_mode_id").apply()
    }
    private var screen: Screen? = null
    private var active = false
    private var originalRate = 0f
    private var originalMode = 0
    private var displayRegistered = false
    private var receiverRegistered = false
    private var thermalRegistered = false
    private var thermalListener: PowerManager.OnThermalStatusChangedListener? = null
    private val refreshTask = Runnable { refresh() }
    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = refresh()
        override fun onDisplayRemoved(displayId: Int) = refresh()
        override fun onDisplayChanged(displayId: Int) = refresh()
    }
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) = refresh()
    }
    private val attachment = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(view: View) { view.post(refreshTask) }
        override fun onViewDetachedFromWindow(view: View) { clearPreference(); mutable.value = RefreshSnapshot(reason = "螢幕視窗已離開") }
    }
    // Small changes of the size, for example while a divider is dragged, do not rebuild the activity.
    private val resized = View.OnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
        if (oldRight > oldLeft && (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop)) onScreenChanged()
    }
    fun start() {
        if (active) return
        active = true
        screen = null
        originalRate = activity.window.attributes.preferredRefreshRate
        originalMode = activity.window.attributes.preferredDisplayModeId
        displayRegistered = runCatching { displayManager.registerDisplayListener(displayListener, handler); true }.getOrDefault(false)
        receiverRegistered = runCatching {
            ContextCompat.registerReceiver(activity, receiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED); true
        }.getOrDefault(false)
        if (Build.VERSION.SDK_INT >= 29) {
            val listener = PowerManager.OnThermalStatusChangedListener { refresh() }
            thermalRegistered = runCatching { power.addThermalStatusListener(activity.mainExecutor, listener); true }.getOrDefault(false)
            thermalListener = listener
        }
        activity.window.decorView.addOnAttachStateChangeListener(attachment)
        activity.window.decorView.addOnLayoutChangeListener(resized)
        refresh()
    }
    private fun refresh() {
        if (!active) return
        val display = activity.windowScreen()
        val current = runCatching { display.mode }.getOrNull()
        val modes = display.modes()
        val currentMode = current?.let { RefreshMode(it.modeId, it.physicalWidth, it.physicalHeight, it.refreshRate) }
        val severe = Build.VERSION.SDK_INT >= 29 && runCatching { power.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE }.getOrDefault(false)
        val wanted = choiceKey(modes)?.let { PreferredMode.parse(preferences.getString(it, null)) }
        val chosen = wanted?.find(modes)
        val decision = RefreshPolicy.decide(currentMode, modes, true, power.isPowerSaveMode, severe, chosen?.id)
        val applied = runCatching {
            val params = activity.window.attributes
            val rate = decision.hz ?: originalRate
            // Keep resolution under system control. Legacy devices use an exact same-resolution mode.
            val mode = if (decision.hz != null && (chosen != null || Build.VERSION.SDK_INT < 30)) decision.modeId ?: originalMode else originalMode
            if (params.preferredRefreshRate != rate || params.preferredDisplayModeId != mode) {
                params.preferredRefreshRate = rate; params.preferredDisplayModeId = mode; activity.window.attributes = params
            }
        }.isSuccess
        mutable.value = RefreshSnapshot(if (applied) decision.hz else null,
            runCatching { display.refreshRate.takeIf { it.isFinite() && it > 0f } }.getOrNull(),
            current?.physicalWidth, current?.physicalHeight, when {
                !applied -> "系統未接受刷新率偏好"
                wanted != null && chosen == null && decision.hz != null -> "先前選的模式在這個螢幕不存在，已改用自動"
                else -> decision.reason
            }, chosen?.id, modes, display.name.takeIf { display.displayId != Display.DEFAULT_DISPLAY })
        val now = Screen(display.displayId, current?.physicalWidth, current?.physicalHeight, display.rotation, modes)
        if (now != screen) { screen = now; onScreenChanged() }
    }
    private fun Display.modes(): List<RefreshMode> = runCatching {
        supportedModes.map { RefreshMode(it.modeId, it.physicalWidth, it.physicalHeight, it.refreshRate) }
    }.getOrDefault(emptyList())
    /** Every screen keeps its own choice, so the outer screen of a foldable can use another mode than the inner one. */
    private fun choiceKey(modes: List<RefreshMode>) = modes.largest?.let { "mode ${it.width}x${it.height}" }
    fun setPreferredMode(id: Int?) {
        val modes = activity.windowScreen().modes()
        val key = choiceKey(modes) ?: return
        val chosen = modes.firstOrNull { it.id == id }
        if (id != null && chosen == null) {
            // The list was for another screen. Show the modes of this one and say why nothing was selected.
            refresh()
            mutable.value = mutable.value.copy(reason = "目前螢幕不支援此模式")
            return
        }
        preferences.edit().apply {
            if (chosen == null) remove(key) else putString(key, PreferredMode(chosen.width, chosen.height, chosen.hz).toString())
        }.apply()
        refresh()
    }
    private fun clearPreference() {
        runCatching {
            val params = activity.window.attributes
            if (params.preferredRefreshRate != originalRate || params.preferredDisplayModeId != originalMode) {
                params.preferredRefreshRate = originalRate; params.preferredDisplayModeId = originalMode; activity.window.attributes = params
            }
        }
    }
    fun stop() {
        if (!active) return
        active = false
        activity.window.decorView.removeCallbacks(refreshTask)
        activity.window.decorView.removeOnAttachStateChangeListener(attachment)
        activity.window.decorView.removeOnLayoutChangeListener(resized)
        if (displayRegistered) runCatching { displayManager.unregisterDisplayListener(displayListener) }
        if (receiverRegistered) runCatching { activity.unregisterReceiver(receiver) }
        if (Build.VERSION.SDK_INT >= 29 && thermalRegistered) thermalListener?.let { runCatching { power.removeThermalStatusListener(it) } }
        displayRegistered = false; receiverRegistered = false; thermalRegistered = false; thermalListener = null
        clearPreference()
        mutable.value = mutable.value.copy(requestedHz = null, reason = "背景中 · 已釋放高刷新率請求")
    }
}
