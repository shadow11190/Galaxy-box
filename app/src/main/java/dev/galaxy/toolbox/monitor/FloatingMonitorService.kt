package dev.galaxy.toolbox.monitor

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.util.Size
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dev.galaxy.toolbox.R
import dev.galaxy.toolbox.model.MissingValue
import dev.galaxy.toolbox.ui.AppText
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

class FloatingMonitorService : Service() {
    private class Panel(val view: View, val text: TextView, val close: View, val layout: WindowManager.LayoutParams)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val windows by lazy { getSystemService(WindowManager::class.java) }
    private val screen by lazy { ScreenSignals(this) }
    private var panel: Panel? = null
    private var spot: PanelSpot? = null
    /** What the system bars and the camera leave free; the place of the panel counts from the corner of this area. */
    private var free = Size(0, 0)
    private var look = Configuration()
    private var readings: String? = null

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP || !Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        runCatching {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel(CHANNEL, tr("浮動監控"), NotificationManager.IMPORTANCE_LOW))
            val stop = PendingIntent.getService(this, 1, Intent(this, javaClass).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
            val open = PendingIntent.getActivity(this, 1, openApp(this), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val notification = NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_floating_monitor)
                .setContentTitle(tr("浮動監控")).setContentText(tr("浮動監控已開啟。"))
                .setContentIntent(open).setOngoing(true).addAction(0, tr("停止浮動監控"), stop).build()
            ServiceCompat.startForeground(this, ID, notification,
                if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
            // Already running: another language was chosen. The readings follow by themselves.
            panel?.let { it.name(); return START_NOT_STICKY }
            showPanel()
            screen.register()
            active.value = true
        }.onFailure {
            error.value = "無法開啟浮動監控。"
            stopSelf()
            return START_NOT_STICKY
        }
        scope.launch {
            val context = this@FloatingMonitorService
            while (isActive && Settings.canDrawOverlays(context)) {
                if (screen.screenOn) {
                    val text = withContext(Dispatchers.IO) { MonitorReadings.read(context).floatingText(context) }
                    readings = text
                    panel?.text?.text = text
                }
                screen.awaitNext(2_000)
            }
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun tr(value: String) = AppText.forContext(this, value)
    /** What screen readers say, in the language chosen by now. */
    private fun Panel.name() { close.contentDescription = tr("停止浮動監控") }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

    @android.annotation.SuppressLint("ClickableViewAccessibility", "InflateParams")
    private fun showPanel() {
        look = Configuration(resources.configuration)
        free = freeArea()
        val layout = WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.LEFT }
        val view = LayoutInflater.from(this).inflate(R.layout.monitor_panel, null)
        val text = view.findViewById<TextView>(R.id.monitor_text)
        text.text = readings ?: tr(MissingValue.READING)
        val close = view.findViewById<View>(R.id.monitor_close)
        close.setOnClickListener { stopSelf() }
        view.measure(View.MeasureSpec.makeMeasureSpec(free.width, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(free.height, View.MeasureSpec.AT_MOST))
        val size = Size(view.measuredWidth, view.measuredHeight)
        val start = spot ?: PanelSpot().moved(dp(16), dp(72), free, size)
        spot = start
        layout.x = start.x(free, size)
        layout.y = start.y(free, size)
        view.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) {
                // Otherwise the panel would twitch with every digit that comes or goes.
                if (text.width > text.minWidth) text.minWidth = text.width
                view.post(::place)
            }
        }
        var startX = 0f
        var startY = 0f
        var windowX = 0
        var windowY = 0
        view.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    free = freeArea()
                    startX = event.rawX; startY = event.rawY
                    windowX = layout.x; windowY = layout.y
                }
                MotionEvent.ACTION_MOVE -> {
                    spot = (spot ?: PanelSpot()).moved(windowX + (event.rawX - startX).roundToInt(),
                        windowY + (event.rawY - startY).roundToInt(), free, Size(view.width, view.height))
                    place()
                }
            }
            true
        }
        windows.addView(view, layout)
        panel = Panel(view, text, close, layout).also { it.name() }
    }

    private fun removePanel() {
        panel?.let { runCatching { windows.removeView(it.view) } }
        panel = null
    }

    /** Folding, rotating and another resolution all arrive here. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (panel == null) return
        if (look.diff(newConfig) and (ActivityInfo.CONFIG_DENSITY or ActivityInfo.CONFIG_FONT_SCALE) != 0) {
            // Everything inside the panel was measured for the earlier density or font size.
            removePanel()
            runCatching { showPanel() }.onFailure { stopSelf() }
        } else {
            free = freeArea()
            place()
        }
    }

    private fun place() {
        val panel = panel ?: return
        val spot = spot ?: return
        val size = Size(panel.view.width, panel.view.height)
        if (size.width == 0 || size.height == 0) return
        val x = spot.x(free, size)
        val y = spot.y(free, size)
        if (x == panel.layout.x && y == panel.layout.y) return
        panel.layout.x = x
        panel.layout.y = y
        runCatching { windows.updateViewLayout(panel.view, panel.layout) }
    }

    private fun freeArea(): Size {
        if (Build.VERSION.SDK_INT < 30) return resources.displayMetrics.let { Size(it.widthPixels, it.heightPixels) }
        val metrics = windows.maximumWindowMetrics
        val taken = metrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        return Size(metrics.bounds.width() - taken.left - taken.right, metrics.bounds.height() - taken.top - taken.bottom)
    }

    override fun onDestroy() {
        scope.cancel()
        screen.unregister()
        removePanel()
        active.value = false
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        internal const val ID = 4611
        private const val CHANNEL = "floating_monitor"
        private const val STOP = "dev.galaxy.toolbox.STOP_FLOATING_MONITOR"
        private val active = MutableStateFlow(false)
        val running = active.asStateFlow()
        internal val error = MutableStateFlow<String?>(null)

        fun start(context: Context) {
            error.value = null
            // The service may only start when it can show its panel; the permission may have been withdrawn a moment ago.
            if (!Settings.canDrawOverlays(context)) {
                error.value = "無法開啟浮動監控。"
                return
            }
            runCatching { ContextCompat.startForegroundService(context, Intent(context, FloatingMonitorService::class.java)) }
                .onFailure { error.value = "無法開啟浮動監控。" }
        }
        fun stop(context: Context) { context.stopService(Intent(context, FloatingMonitorService::class.java)) }
    }
}
