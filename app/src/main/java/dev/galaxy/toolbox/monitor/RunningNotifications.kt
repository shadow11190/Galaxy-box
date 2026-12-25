package dev.galaxy.toolbox.monitor

import android.content.Context
import android.content.Intent
import dev.galaxy.toolbox.charging.ChargingNotification
import dev.galaxy.toolbox.charging.ChargingStatusService

/**
 * A notification keeps the words it was written with. After a change of the language every running monitor is started
 * once more: it then writes its notification and the name of its channel again and goes on.
 */
internal fun renewNotifications(context: Context) {
    for ((running, service) in listOf(
        ChargingNotification.running to ChargingStatusService::class.java,
        PerformanceNotificationService.running to PerformanceNotificationService::class.java,
        FloatingMonitorService.running to FloatingMonitorService::class.java,
    )) if (running.value) runCatching { context.startService(Intent(context, service)) }
}
