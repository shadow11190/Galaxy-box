package dev.galaxy.toolbox.ui

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalUriHandler
import dev.galaxy.toolbox.diagnostics.ShizukuAvailability
import dev.galaxy.toolbox.diagnostics.ShizukuConnection
import dev.galaxy.toolbox.model.Reading
import dev.galaxy.toolbox.model.TemperatureReadStatus

/**
 * The cycle count of a phone that keeps it from apps, with the way through ADB right below it. Phones that report the count
 * themselves have an ordinary [ReadingCard]. [tried]: the last read through ADB worked and found no count.
 */
@Composable internal fun BatteryCycleCard(reading: Reading, availability: ShizukuAvailability, busy: Boolean, tried: Boolean, error: String?,
    onRead: () -> Unit, onCancel: () -> Unit, onRefresh: () -> Unit, onReading: (Reading) -> Unit) {
    val uri = LocalUriHandler.current
    var problem by remember { mutableStateOf<String?>(null) }
    val openShizuku = rememberShizukuOpener { problem = it }
    val connected = availability.connection == ShizukuConnection.READY || availability.connection == ShizukuConnection.NEED_PERMISSION && !availability.permissionBlocked
    val stopped = availability.connection == ShizukuConnection.NOT_RUNNING
    RefreshOnReturn(onRefresh)
    InfoCard(reading.label) {
        ReadingBody(when {
            !reading.missing -> reading
            tried -> reading.copy(detail = "已用 ADB 讀取，系統沒有提供循環次數。", status = null)
            reading.status == TemperatureReadStatus.NEEDS_ADB -> reading.copy(detail = "三星不把循環次數交給一般 App。用 ADB 讀取後，結果會留在這裡。")
            // Before Android 14 another way than a newer Android is right below, so that is not the reason to give here.
            else -> reading.copy(detail = "系統沒有直接回報，可以用 ADB 再試一次。有些手機連 ADB 也不提供。",
                status = if (reading.status == TemperatureReadStatus.NEEDS_NEWER_ANDROID) TemperatureReadStatus.NEEDS_ADB else reading.status)
        }, onReading)
        if (busy || reading.missing) {
            if (!busy && !stopped && !connected) GalaxyText(availability.title, color = Muted, style = GalaxyTypography.bodySmall)
            ShizukuReadControls("用 ADB 讀取循環次數", availability, busy, setupHint = stopped, onRead = onRead, onCancel = onCancel, onOpen = openShizuku)
            if (!busy && stopped) GalaxyTextButton("無線偵錯啟動說明", {
                runCatching { uri.openUri(SHIZUKU_GUIDE) }.onFailure { problem = "無法開啟啟動說明" }
            })
        } else GalaxyTextButton(if (connected) "重新用 ADB 讀取" else "開啟 Shizuku", if (connected) onRead else openShizuku)
        (error ?: problem)?.let { GalaxyText(it, color = GalaxyPalette.error, style = GalaxyTypography.bodySmall) }
    }
}
