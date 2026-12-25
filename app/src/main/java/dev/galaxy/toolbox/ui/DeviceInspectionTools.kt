package dev.galaxy.toolbox.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.usb.UsbManager
import android.location.GnssStatus
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.location.LocationListenerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.galaxy.toolbox.model.CpuCoreSample
import dev.galaxy.toolbox.model.MissingValue
import dev.galaxy.toolbox.data.AppUsageStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.io.Serializable
import java.util.Locale

private val locationPermissions = listOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)
private val cpuTimeSeparator = Regex("\\s+")

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun AppPermissionTool() {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var revision by remember { mutableIntStateOf(0) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) revision++ }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    val rows by produceState<List<AppPermission>?>(null, revision) {
        value = withContext(Dispatchers.IO) { runCatching { appPermissions(context) }.getOrDefault(emptyList()) }
    }
    GalaxyText("列出 Galaxy Box 自身宣告的權限與目前授權狀態。")
    GalaxyTextButton(onClick = {
        runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))) }
    }) { GalaxyText("開啟 App 權限設定") }
    InfoCard("權限狀態") {
        rows?.takeIf { it.isNotEmpty() }?.forEach { permission ->
            Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(vertical = 4.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GalaxyText(permission.title)
                    GalaxyText(permission.state, color = if (permission.state == GRANTED) Mint else Muted)
                }
                permission.purpose?.let { GalaxyText(it, color = Muted, style = GalaxyTypography.bodySmall) }
            }
        } ?: if (rows == null) GalaxyText(MissingValue.READING, color = Muted) else GalaxyText(MissingValue.FAILED, color = GalaxyPalette.error)
    }
}

internal class AppPermission(val title: String, val purpose: String?, val state: String)

private const val GRANTED = "已授權"
private const val SHIZUKU_PERMISSION = "moe.shizuku.manager.permission.API_V23"

/** The permissions of this App under the names Android's own pages use, with what they are needed for here. Those a person decides about come first. */
@SuppressLint("InlinedApi") // Only names; what this Android version does not know is reported as such.
private val permissionPurposes = mapOf(
    Manifest.permission.ACCESS_FINE_LOCATION to ("精確位置" to "掃描附近 Wi-Fi、讀取 GPS 衛星與定位誤差；不儲存座標。"),
    Manifest.permission.ACCESS_COARSE_LOCATION to ("大概位置" to "檢查手機能不能定位；不儲存座標。"),
    Manifest.permission.RECORD_AUDIO to ("麥克風" to "檢查麥克風時即時計算音量，不存檔。"),
    Manifest.permission.CAMERA to ("相機" to "讀取最短對焦距離和感光元件識別字，不會拍照。"),
    Manifest.permission.BLUETOOTH_CONNECT to ("鄰近裝置" to "讀取藍牙狀態與已連線的耳機、手錶，不掃描。"),
    Manifest.permission.POST_NOTIFICATIONS to ("通知" to "顯示效能通知與充電通知。"),
    Manifest.permission.SYSTEM_ALERT_WINDOW to ("顯示在其他 App 上層" to "顯示浮動監控。"),
    Manifest.permission.PACKAGE_USAGE_STATS to ("使用情況存取" to "統計各 App 的使用時間與流量。"),
    SHIZUKU_PERMISSION to ("Shizuku" to "讀取更多電池與 GPU 資料。"),
    Manifest.permission.NFC to ("NFC" to "檢查 NFC 感應。"),
    Manifest.permission.USE_BIOMETRIC to ("生物辨識" to "開啟系統的指紋或臉部檢查，不讀取生物特徵。"),
    Manifest.permission.VIBRATE to ("震動" to "測試震動馬達。"),
    Manifest.permission.ACCESS_NETWORK_STATE to ("網路狀態" to "顯示目前使用的網路。"),
    Manifest.permission.ACCESS_WIFI_STATE to ("Wi-Fi 狀態" to "顯示 Wi-Fi 速率、頻率與掃描結果。"),
    Manifest.permission.CHANGE_WIFI_STATE to ("Wi-Fi 控制" to "要求系統掃描附近 Wi-Fi。"),
    Manifest.permission.BLUETOOTH to ("藍牙" to "在 Android 11 以下讀取藍牙狀態。"),
    Manifest.permission.FOREGROUND_SERVICE to ("前景服務" to "讓浮動監控與通知持續更新。"),
    Manifest.permission.FOREGROUND_SERVICE_SPECIAL_USE to ("前景服務（特殊用途）" to "讓浮動監控與通知持續更新。"),
)

internal fun appPermissions(context: Context): List<AppPermission> {
    @Suppress("DEPRECATION")
    val declared = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty()
    val order = permissionPurposes.keys.toList()
    // AndroidX adds one more to protect the receivers of the App from others; nobody can or has to allow it.
    return declared.filterNot { it.endsWith(".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION") }
        .sortedBy { order.indexOf(it).takeIf { place -> place >= 0 } ?: order.size }
        .map { AppPermission(permissionPurposes[it]?.first ?: it.substringAfterLast('.'), permissionPurposes[it]?.second, permissionState(context, it)) }
}

@SuppressLint("InlinedApi")
private fun permissionState(context: Context, permission: String): String {
    val granted = when (permission) {
        Manifest.permission.PACKAGE_USAGE_STATS -> AppUsageStats.allowed(context)
        Manifest.permission.SYSTEM_ALERT_WINDOW -> Settings.canDrawOverlays(context)
        else -> ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }
    // Before Android 13 notifications can be switched off too, although there is no permission of that name.
    val known = permission == Manifest.permission.POST_NOTIFICATIONS || runCatching { context.packageManager.getPermissionInfo(permission, 0) }.isSuccess
    return when {
        granted -> GRANTED
        known -> "未授權"
        permission == SHIZUKU_PERMISSION -> "未安裝 Shizuku"
        else -> "此系統沒有這項權限"
    }
}

internal fun parseCpuTimeInState(lines: Sequence<String>): List<Pair<Long, Long>> = lines.mapNotNull { line ->
    val fields = line.trim().split(cpuTimeSeparator, limit = 3)
    if (fields.size != 2) return@mapNotNull null
    val frequency = CpuCoreSample.validKHz(fields[0].toLongOrNull()) ?: return@mapNotNull null
    val ticks = fields[1].toLongOrNull()?.takeIf { it >= 0 } ?: return@mapNotNull null
    frequency to ticks
}.distinctBy { it.first }.sortedByDescending { it.first }.toList()

@Composable internal fun CpuTimeTool() {
    var revision by remember { mutableIntStateOf(0) }
    val policies by produceState<Map<String, List<Pair<Long, Long>>>?>(null, revision) {
        value = withContext(Dispatchers.IO) {
            val root = File("/sys/devices/system/cpu/cpufreq")
            root.listFiles().orEmpty().filter { it.name.matches(Regex("policy[0-9]+")) }
                .sortedBy { it.name.removePrefix("policy").toIntOrNull() }.take(32).mapNotNull { policy ->
                    val times = runCatching {
                        File(policy, "stats/time_in_state").useLines { parseCpuTimeInState(it.take(128)) }
                    }.getOrDefault(emptyList())
                    times.takeIf { it.isNotEmpty() }?.let { policy.name to it }
                }.toMap()
        }
    }
    GalaxyText("顯示核心群組在各頻率累積的停留時間與比例。資料來自核心計數器，與即時 CPU 使用率不同。")
    GalaxyTextButton(onClick = { revision++ }) { GalaxyText("重新讀取") }
    if (policies.isNullOrEmpty()) GalaxyText(if (policies == null) "讀取中…" else "裝置未提供可讀的 CPU 頻率停留時間。")
    policies?.forEach { (policy, times) ->
        InfoCard("CPU · $policy") {
            val total = times.sumOf { it.second.toDouble() }
            times.forEach { (khz, ticks) ->
                val frequency = String.format(Locale.ROOT, "%.1f MHz", khz / 1000.0)
                val duration = String.format(Locale.ROOT, "%.2f s", ticks / 100.0)
                val share = if (total > 0) String.format(Locale.ROOT, "%.1f%%", ticks / total * 100) else "—"
                GalaxyText("$frequency · $duration · $share")
            }
        }
    }
}

@Composable internal fun UsbTool() {
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(UsbManager::class.java) }
    var revision by remember { mutableIntStateOf(0) }
    val devices by produceState(emptyList<android.hardware.usb.UsbDevice>(), manager, revision) {
        value = withContext(Dispatchers.IO) { runCatching { manager?.deviceList.orEmpty().values.toList() }.getOrDefault(emptyList()) }
    }
    GalaxyText("接上 USB OTG 配件後重新讀取。這裡顯示 Android 辨識到的 USB 裝置與介面。")
    GalaxyTextButton(onClick = { revision++ }) { GalaxyText("重新讀取") }
    if (devices.isEmpty()) GalaxyText("沒有偵測到 USB 主機模式配件。")
    devices.forEach { device ->
        val ids = String.format(Locale.ROOT, "VID %04X · PID %04X", device.vendorId, device.productId)
        val product = runCatching { device.productName }.getOrNull()?.takeIf { it.isNotBlank() }
        InfoCard(product ?: "USB") {
            GalaxyText(ids)
            GalaxyText("USB Class ${device.deviceClass} · Subclass ${device.deviceSubclass} · Protocol ${device.deviceProtocol}")
            GalaxyText("USB Interfaces · ${device.interfaceCount}", color = Muted)
        }
    }
}

@Composable internal fun WifiScanTool() {
    PermissionGate(locationPermissions, "Android 規定掃描附近 Wi-Fi 必須有精確位置權限，這項掃描不會讀取或儲存你的座標。") { WifiScanPanel() }
}

@SuppressLint("MissingPermission") // The scan panel is entered only after precise location has been granted.
@Suppress("DEPRECATION") // The public on-demand scan API still reports rejection when the OS throttles requests.
@Composable private fun WifiScanPanel() {
    val context = LocalContext.current
    val manager = remember(context) { context.applicationContext.getSystemService(WifiManager::class.java) }
    var pending by rememberSaveable { mutableStateOf(false) }
    var refused by rememberSaveable { mutableStateOf(false) }
    var failed by rememberSaveable { mutableStateOf(false) }
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    val results by produceState(emptyList<android.net.wifi.ScanResult>(), manager, revision) {
        value = withContext(Dispatchers.IO) {
            runCatching { manager?.scanResults.orEmpty().sortedByDescending { it.level }.take(30) }.getOrDefault(emptyList())
        }
    }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action != WifiManager.SCAN_RESULTS_AVAILABLE_ACTION) return
                val updated = intent.getBooleanExtra(WifiManager.EXTRA_RESULTS_UPDATED, false)
                if (pending) { message = if (updated) "已收到系統掃描結果。" else "掃描未更新，顯示上次可用結果。"; failed = !updated }
                pending = false
                revision++
            }
        }
        val registered = runCatching {
            ContextCompat.registerReceiver(context, receiver,
                IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION), ContextCompat.RECEIVER_EXPORTED)
        }.isSuccess
        onDispose { if (registered) context.unregisterReceiver(receiver) }
    }
    LaunchedEffect(pending) {
        if (pending) {
            delay(15_000)
            pending = false
            revision++
            message = "掃描未更新，顯示上次可用結果。"; failed = true
        }
    }
    GalaxyText("檢查附近 Wi-Fi 的名稱、訊號與頻率。Android 可能限制掃描頻率。請開啟 Wi-Fi 與系統定位。")
    GalaxyPrimaryButton(enabled = !pending, onClick = {
        pending = runCatching { manager?.startScan() == true }.getOrDefault(false)
        refused = !pending; failed = refused
        message = if (pending) "等待系統掃描結果…" else "系統未接受掃描，顯示上次可用結果。"
        if (refused) revision++
    }) { GalaxyText("掃描附近 Wi-Fi") }
    message?.let { GalaxyText(it, color = if (failed) GalaxyPalette.error else Color.Unspecified) }
    if (refused) {
        SystemSettingsButton("開啟 Wi-Fi 設定", Settings.ACTION_WIFI_SETTINGS)
        SystemSettingsButton("開啟定位設定", Settings.ACTION_LOCATION_SOURCE_SETTINGS)
    }
    if (results.isEmpty()) GalaxyText("沒有可顯示的掃描結果。", color = Muted)
    val nowUs = SystemClock.elapsedRealtimeNanos() / 1000L
    results.forEach { result ->
        val ssid = if (Build.VERSION.SDK_INT >= 33) result.wifiSsid?.toString()?.trim('"') else result.SSID
        InfoCard(ssid?.takeIf { it.isNotBlank() } ?: "隱藏網路") {
            val ageSeconds = result.timestamp.takeIf { it in 1..nowUs }?.let { (nowUs - it) / 1_000_000 }
            GalaxyText("${result.level} dBm · ${result.frequency} MHz")
            ageSeconds?.let { GalaxyText("$it 秒前", color = Muted, style = GalaxyTypography.bodySmall) }
        }
    }
}

@Composable internal fun GnssTool() {
    PermissionGate(locationPermissions, "讀取衛星訊號需要精確位置權限，座標不顯示、不儲存。") { GnssPanel() }
}

private data class Satellite(val name: String, val signal: Float, val used: Boolean) : Serializable

private fun satellitesOf(report: GnssStatus): List<Satellite> = List(report.satelliteCount) { index ->
    val constellation = when (report.getConstellationType(index)) {
        GnssStatus.CONSTELLATION_GPS -> "GPS"
        GnssStatus.CONSTELLATION_GLONASS -> "GLONASS"
        GnssStatus.CONSTELLATION_GALILEO -> "Galileo"
        GnssStatus.CONSTELLATION_BEIDOU -> "BeiDou"
        GnssStatus.CONSTELLATION_QZSS -> "QZSS"
        GnssStatus.CONSTELLATION_SBAS -> "SBAS"
        GnssStatus.CONSTELLATION_IRNSS -> "NavIC"
        else -> "GNSS"
    }
    Satellite("$constellation · SVID ${report.getSvid(index)}", report.getCn0DbHz(index), report.usedInFix(index))
}.sortedByDescending { it.signal }

@SuppressLint("MissingPermission") // The GNSS panel is entered only with precise location.
@Composable private fun GnssPanel() {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val manager = remember(context) { context.getSystemService(LocationManager::class.java) }
    var running by rememberSaveable { mutableStateOf(false) }
    var satellites by rememberSaveable { mutableStateOf<List<Satellite>?>(null) }
    var switchedOff by rememberSaveable { mutableStateOf(false) }
    LeaveEffect { running = false }
    DisposableEffect(running, manager, owner) {
        val callback = object : GnssStatus.Callback() {
            override fun onSatelliteStatusChanged(report: GnssStatus) { satellites = satellitesOf(report) }
        }
        val listener = object : LocationListenerCompat {
            override fun onLocationChanged(location: Location) = Unit
        }
        fun stop() {
            runCatching { manager?.unregisterGnssStatusCallback(callback) }
            runCatching { manager?.removeUpdates(listener) }
        }
        fun start() {
            if (!running) return
            val started = runCatching {
                checkNotNull(manager)
                check(manager.isProviderEnabled(LocationManager.GPS_PROVIDER))
                check(manager.registerGnssStatusCallback(callback, Handler(Looper.getMainLooper())))
                manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, listener, Looper.getMainLooper())
            }.isSuccess
            if (!started) { stop(); switchedOff = true; running = false }
        }
        // In the background the page is not drawn any more, so the receiver has to be released right here.
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) start()
            if (event == Lifecycle.Event.ON_STOP) stop()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { stop(); owner.lifecycle.removeObserver(observer) }
    }
    GalaxyText("查看目前可見衛星、定位採用狀態與訊號強度。座標不會顯示或儲存。")
    GalaxyPrimaryButton(onClick = {
        if (!running) { satellites = null; switchedOff = false }
        running = !running
    }) { GalaxyText(if (running) "停止 GPS 讀取" else "開始 GPS 讀取") }
    if (switchedOff) {
        GalaxyText("無法啟動 GPS，請確認系統定位已開啟。", color = GalaxyPalette.error)
        SystemSettingsButton("開啟定位設定", Settings.ACTION_LOCATION_SOURCE_SETTINGS)
    }
    if (running && satellites == null) GalaxyText("等待衛星回報，可移至開闊處。")
    satellites?.let { visible ->
        InfoCard("衛星摘要") {
            GalaxyText("可見衛星")
            GalaxyText(visible.size.toString(), color = Mint)
            GalaxyText("定位採用")
            GalaxyText(visible.count { it.used }.toString(), color = Mint)
        }
        visible.take(40).forEach { satellite ->
            InfoCard(satellite.name) {
                GalaxyText(String.format(Locale.ROOT, "%.1f dB-Hz", satellite.signal))
                GalaxyText(if (satellite.used) "已用於定位" else "未用於定位")
            }
        }
    }
}
