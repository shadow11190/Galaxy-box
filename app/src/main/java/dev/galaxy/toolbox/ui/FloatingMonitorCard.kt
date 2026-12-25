package dev.galaxy.toolbox.ui

import android.Manifest
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.galaxy.toolbox.monitor.FloatingMonitorService
import dev.galaxy.toolbox.monitor.PerformanceNotificationService

@Composable internal fun FloatingMonitorCard() {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val running by FloatingMonitorService.running.collectAsStateWithLifecycle()
    val error by FloatingMonitorService.error.collectAsStateWithLifecycle()
    var allowed by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var settingsError by remember { mutableStateOf(false) }
    // The notification is only a second way to stop the monitor, its panel has a button too. So a refusal does not hold it up.
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { FloatingMonitorService.start(context) }
    DisposableEffect(lifecycle, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) allowed = Settings.canDrawOverlays(context)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    InfoCard("浮動監控") {
        GalaxyText("在其他 App 上方顯示電池淨功率、電池溫度和 CPU 頻率。可拖曳位置。", color = Muted)
        when {
            running -> GalaxyOutlinedButton("停止浮動監控", { FloatingMonitorService.stop(context) })
            allowed -> GalaxyPrimaryTextButton("開啟浮動監控", {
                if (mayNotify(context)) FloatingMonitorService.start(context) else permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            })
            neverAllowsOverlays(context) -> GalaxyText("這支手機是 Android Go 版，系統不允許浮動視窗；可以改用效能通知。")
            else -> GalaxyPrimaryTextButton("允許顯示在其他 App 上層", {
                settingsError = runCatching {
                    context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.fromParts("package", context.packageName, null)))
                }.isFailure
            })
        }
        if (settingsError) GalaxyText("無法開啟浮動視窗權限設定。", color = GalaxyPalette.error)
        error?.let { GalaxyText(it, color = GalaxyPalette.error) }
    }
}

@Composable internal fun PerformanceNotificationCard() {
    val context = LocalContext.current
    val running by PerformanceNotificationService.running.collectAsStateWithLifecycle()
    val error by PerformanceNotificationService.error.collectAsStateWithLifecycle()
    val permission = rememberPermissionRequest(listOf(Manifest.permission.POST_NOTIFICATIONS), allowed = { PerformanceNotificationService.allowed(context) },
        onAnswer = { if (it) PerformanceNotificationService.start(context) })
    InfoCard("效能通知") {
        GalaxyText("在通知欄顯示 CPU 頻率、記憶體用量與電池溫度。", color = Muted)
        if (running) GalaxyOutlinedButton("停止效能通知", { PerformanceNotificationService.stop(context) })
        else GalaxyPrimaryTextButton("開啟效能通知", { if (permission.granted) PerformanceNotificationService.start(context) else permission.ask() })
        if (!permission.granted) PermissionSettings(permission)
        error?.let { GalaxyText(it, color = GalaxyPalette.error) }
    }
}

private fun mayNotify(context: Context) = Build.VERSION.SDK_INT < 33 ||
    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

/** Android 10 and later refuse the permission on Go phones, whatever the owner does. One granted before the update stays valid. */
private fun neverAllowsOverlays(context: Context) = Build.VERSION.SDK_INT >= 29 &&
    context.getSystemService(ActivityManager::class.java).isLowRamDevice
