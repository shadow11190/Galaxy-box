package dev.galaxy.toolbox.monitor

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dev.galaxy.toolbox.MainActivity
import dev.galaxy.toolbox.R
import dev.galaxy.toolbox.model.MissingValue
import dev.galaxy.toolbox.ui.AppText
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class PerformanceNotificationService : Service() {
    // The notification is only touched on the main thread: after the service has ended no late update can bring it back.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val screen by lazy { ScreenSignals(this) }
    private var monitor: Job? = null
    override fun onBind(intent: Intent?) = null

    @android.annotation.SuppressLint("MissingPermission")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP || !allowed(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        // Already running: another language was chosen, so everything is written again.
        monitor?.cancel()
        val manager = getSystemService(NotificationManager::class.java)
        try {
            manager.createNotificationChannel(NotificationChannel(CHANNEL,
                AppText.forContext(this, "效能通知"), NotificationManager.IMPORTANCE_LOW))
            ServiceCompat.startForeground(this, ID, notification(AppText.forContext(this, MissingValue.READING)),
                if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
            screen.register()
        } catch (_: RuntimeException) {
            error.value = "無法開啟效能通知。"
            stopSelf()
            return START_NOT_STICKY
        }
        active.value = true
        monitor = scope.launch {
            val context = this@PerformanceNotificationService
            while (isActive && allowed(context)) {
                if (screen.screenOn) {
                    val text = withContext(Dispatchers.IO) { MonitorReadings.read(context, forNotification = true).notificationText(context) }
                    runCatching { manager.notify(ID, notification(text)) }
                }
                screen.awaitNext(5_000)
            }
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun notification(text: String): Notification {
        val open = PendingIntent.getActivity(this, ID, openApp(this), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val stop = PendingIntent.getService(this, ID, Intent(this, javaClass).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_performance_status)
            .setContentTitle(AppText.forContext(this, "效能通知")).setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text)).setContentIntent(open)
            .setOngoing(true).setOnlyAlertOnce(true)
            // Android 14 and later let people swipe it away. That ends the monitor, otherwise it would be back in seconds.
            .setDeleteIntent(stop)
            .addAction(0, AppText.forContext(this, "停止效能通知"), stop).build()
    }

    override fun onDestroy() {
        scope.cancel()
        screen.unregister()
        active.value = false
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        internal const val ID = 4612
        private const val CHANNEL = "performance_status"
        internal const val STOP = "dev.galaxy.toolbox.STOP_PERFORMANCE_MONITOR"
        private val active = MutableStateFlow(false)
        val running = active.asStateFlow()
        internal val error = MutableStateFlow<String?>(null)

        fun allowed(context: Context): Boolean {
            val manager = context.getSystemService(NotificationManager::class.java)
            return NotificationManagerCompat.from(context).areNotificationsEnabled() &&
                manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
        }
        fun start(context: Context) {
            error.value = null
            if (!allowed(context)) {
                error.value = "請到通知設定允許顯示。"
                return
            }
            runCatching { ContextCompat.startForegroundService(context, Intent(context, PerformanceNotificationService::class.java)) }
                .onFailure { error.value = "無法開啟效能通知。" }
        }
        fun stop(context: Context) { context.stopService(Intent(context, PerformanceNotificationService::class.java)) }
    }
}

/** Brings the app back as it is. Without these flags a second main screen would be stacked on the open one. */
internal fun openApp(context: Context) = Intent(context, MainActivity::class.java)
    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
