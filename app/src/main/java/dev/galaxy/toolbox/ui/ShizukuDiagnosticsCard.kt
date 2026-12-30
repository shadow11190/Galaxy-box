package dev.galaxy.toolbox.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import dev.galaxy.toolbox.diagnostics.*
import dev.galaxy.toolbox.model.MissingValue
import dev.galaxy.toolbox.model.Reading

@Composable internal fun ShizukuDiagnosticsCard(kind: ProbeKind, availability: ShizukuAvailability, busy: Boolean,
    snapshot: PrivilegedSnapshot?, error: String?, onRead: () -> Unit, onCancel: () -> Unit, onRefresh: () -> Unit,
    onReading: (Reading) -> Unit) {
    val context = LocalContext.current; val uri = LocalUriHandler.current
    val battery = kind == ProbeKind.BATTERY
    var linkError by remember { mutableStateOf<String?>(null) }
    var expanded by rememberSaveable(kind, snapshot?.atMs) { mutableStateOf(false) }
    val openShizuku = rememberShizukuOpener { linkError = it }
    RefreshOnReturn(onRefresh)
    InfoCard(if (battery) "電池健康度 · 無線 ADB" else "可選備援 · Shizuku GPU 讀取") {
        GalaxyText(availability.title, color = Mint)
        GalaxyText(if (battery) "透過 Shizuku 即時讀取系統回報的循環次數與容量。可用欄位因裝置而異。"
            else "可透過無線偵錯或 Root 啟動 Shizuku，再授權本應用。只讀取資料，不修改系統。",
            color = Muted, style = GalaxyTypography.bodySmall)
        ShizukuReadControls(if (battery) "讀取電池健康資料" else "讀取 GPU 原始資料", availability, busy, battery, onRead, onCancel, openShizuku)
        if (battery && !busy && availability.connection !in listOf(ShizukuConnection.READY, ShizukuConnection.NEED_PERMISSION) && android.os.Build.VERSION.SDK_INT >= 30)
            GalaxyTextButton("開啟開發人員選項", {
                runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }
                    .onFailure { linkError = "請從系統設定開啟開發人員選項。" }
            })
        GalaxyTextButton(onClick = { runCatching { uri.openUri(SHIZUKU_GUIDE) }.onFailure { linkError = "無法開啟啟動說明" } }) { GalaxyText("無線偵錯啟動說明") }
        error?.let { GalaxyText(it, color = GalaxyPalette.error) }
        linkError?.let { GalaxyText(it, color = GalaxyPalette.error) }
        snapshot?.let { result ->
            GalaxyDivider()
            GalaxyText("上次讀取 · ${readingTime(result.atMs, LocalAppLanguage.current)}", color = Muted, style = GalaxyTypography.bodySmall)
            if (result.fields.isEmpty()) GalaxyText(if (result.reportRead) MissingValue.NOT_OFFERED else MissingValue.FAILED, color = Muted)
            else {
                GalaxyText("已取得 ${result.fields.size} 項；各來源分列。", color = Muted, style = GalaxyTypography.bodySmall)
                result.fields.forEach { field ->
                    GalaxyTextButton(onClick = { onReading(field) }, contentPadding = PaddingValues(vertical = 6.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth()) {
                            GalaxyText(field.label, color = Muted, style = GalaxyTypography.labelLarge)
                            GalaxyText(field.value.orEmpty(), color = Mint, style = GalaxyTypography.titleMedium)
                        }
                    }
                }
            }
            if (result.diagnostics.isNotEmpty()) {
                GalaxyTextButton(onClick = { expanded = !expanded }) { GalaxyText(if (expanded) "收合來源診斷" else "查看來源診斷") }
                if (expanded) result.diagnostics.forEach { GalaxyText(it, color = Muted, style = GalaxyTypography.bodySmall) }
            }
        }
    }
}
