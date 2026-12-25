package dev.galaxy.toolbox.ui

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import dev.galaxy.toolbox.ToolboxState
import dev.galaxy.toolbox.data.Failures
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun DeviceReportExport(state: ToolboxState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(state)
    val language = LocalAppLanguage.current
    val unit = LocalTemperatureDisplayUnit.current
    var busy by remember { mutableStateOf(false) }
    var result by rememberSaveable { mutableStateOf<String?>(null) }
    var failed by rememberSaveable { mutableStateOf(false) }
    @Suppress("DEPRECATION")
    fun appVersion() = context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "—"
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            val selected = latest
            scope.launch {
                busy = true
                result = null
                try {
                    withContext(Dispatchers.IO) {
                        val build = ReportBuildFields(
                            Build.MANUFACTURER, Build.BRAND, Build.MODEL, Build.DEVICE,
                            Build.PRODUCT, Build.BOARD,
                            if (Build.VERSION.SDK_INT >= 31) Build.SOC_MANUFACTURER else null,
                            if (Build.VERSION.SDK_INT >= 31) Build.SOC_MODEL else null,
                            Build.VERSION.RELEASE, Build.VERSION.SDK_INT,
                        )
                        val body = DeviceDiagnosticReport.render(selected, build, appVersion(), System.currentTimeMillis())
                        checkNotNull(context.contentResolver.openOutputStream(uri, "wt"))
                            .bufferedWriter(Charsets.UTF_8).use { it.write(body) }
                    }
                    failed = false
                    result = "已儲存至你選取的位置。"
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    Failures.log(error)
                    failed = true
                    result = "匯出失敗；請選擇另一個儲存位置後重試。"
                } finally {
                    busy = false
                }
            }
        }
    }
    InfoCard("裝置診斷報告") {
        GalaxyText("將目前的裝置型號、Android 版本、處理器、電池、記憶體、儲存空間及溫度摘要存成 JSON，方便回報讀值異常。")
        GalaxyPrimaryButton(
            onClick = {
                val suffix = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT))
                runCatching { launcher.launch("Galaxy-box-device-$suffix.json") }
                    .onFailure { failed = true; result = "這台手機沒有可以儲存檔案的 App。" }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        ) {
            GalaxyText(if (busy) "匯出中…" else "匯出裝置報告")
        }
        GalaxyText(
            "包含讀值來源與時間，僅寫入你選的位置。報告不含序號、網路識別、帳號或手動檢查結果。",
            color = Muted,
            style = GalaxyTypography.bodySmall,
        )
        result?.let { GalaxyText(it, color = if (failed) GalaxyPalette.error else Mint, style = GalaxyTypography.bodySmall) }
        GalaxyOutlinedButton(
            text = "分享文字摘要",
            onClick = { shareText(context, DeviceDiagnosticReport.summary(state, appVersion(), language, unit, System.currentTimeMillis())) },
            enabled = state.hardwareLoadedAtMs != null,
            modifier = Modifier.fillMaxWidth(),
        )
        GalaxyText(
            "文字摘要適合貼到訊息，同樣不含帳號、網路名稱與藍牙裝置名稱。",
            color = Muted,
            style = GalaxyTypography.bodySmall,
        )
    }
}
