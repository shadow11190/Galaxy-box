package dev.galaxy.toolbox.ui

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.nfc.NfcAdapter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.location.LocationListenerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.withStarted
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.galaxy.toolbox.data.ConnectionDetails
import kotlinx.coroutines.delay
import java.io.Serializable
import java.util.Locale

/** Outputs a person wears or plugs in; 26 and 27 are the headset and the speaker of Bluetooth LE, named only since Android 12. */
internal val externalAudioOutputs = setOf(AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_USB_HEADSET,
    AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO, 26, 27)

@SuppressLint("MissingPermission") // Bluetooth content is gated by the runtime permission below.
@Composable internal fun BluetoothTest() {
    val context = LocalContext.current
    @Composable fun read() {
        val owner = LocalLifecycleOwner.current
        val adapter = remember(context) { context.getSystemService(BluetoothManager::class.java)?.adapter }
        val on = rememberBluetoothOn(adapter)
        var refresh by remember { mutableIntStateOf(0) }
        // A device may have been paired in the settings meanwhile.
        DisposableEffect(owner) {
            val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) refresh++ }
            owner.lifecycle.addObserver(observer)
            onDispose { owner.lifecycle.removeObserver(observer) }
        }
        val state = remember(adapter, on, refresh) { runCatching {
            when {
                adapter == null -> "系統未提供藍牙介面"
                adapter.isEnabled -> "藍牙 已開啟 · 已配對 ${adapter.bondedDevices.size} 個裝置"
                // Android names no paired devices while Bluetooth is off, so there is nothing to count.
                else -> "藍牙已關閉"
            }
        }.getOrNull() }
        if (state != null) GalaxyText(state) else GalaxyText("無法讀取藍牙狀態，請稍後再試一次。", color = GalaxyPalette.error)
        GalaxyText("檢查狀態與系統配對流程；不會自動掃描或連接其他裝置。", color = Muted)
        GalaxyTextButton(onClick = { refresh++ }) { GalaxyText("重新讀取藍牙狀態") }
        GalaxyPrimaryButton(onClick = { runCatching { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) } }) { GalaxyText("開啟藍牙設定") }
    }
    if (Build.VERSION.SDK_INT >= 31) PermissionGate(listOf(Manifest.permission.BLUETOOTH_CONNECT), "用來讀取藍牙狀態與已配對數量，不掃描、不連線。") { read() }
    else read()
}

@Composable internal fun HeadphoneTest() {
    val context = LocalContext.current; val owner = LocalLifecycleOwner.current
    val am = remember { context.getSystemService(AudioManager::class.java) }
    var devices by remember { mutableStateOf(emptyList<String>()) }
    DisposableEffect(owner, am) {
        fun read() {
            devices = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).filter { it.type in externalAudioOutputs }
                .map { "${ConnectionDetails.audioType(it.type)} · ${it.productName}" }
        }
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>?) { read() }
            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>?) { read() }
        }
        // An observer added to a started page is told about the start at once, so nothing else has to register.
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) { am.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper())); read() }
            if (event == Lifecycle.Event.ON_STOP) am.unregisterAudioDeviceCallback(callback)
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer); am.unregisterAudioDeviceCallback(callback) }
    }
    GalaxyText("插入或移除耳機，觀察公開音訊裝置是否改變。")
    if (devices.isEmpty()) GalaxyText("目前未偵測到外接耳機", color = Muted) else devices.forEach { GalaxyText(it, color = Mint) }
    GalaxyText("USB／有線／藍牙依系統回報列出；未偵測到不等同插孔故障。", color = Muted, style = GalaxyTypography.bodySmall)
}

@Composable internal fun NfcTest() {
    val activity = LocalActivity.current
    val context = LocalContext.current; val owner = LocalLifecycleOwner.current
    val adapter = remember { NfcAdapter.getDefaultAdapter(context) }
    fun switchedOn() = runCatching { adapter?.isEnabled == true }.getOrDefault(false)
    var enabled by remember { mutableStateOf(switchedOn()) }
    var active by rememberSaveable { mutableStateOf(false) }
    var found by rememberSaveable { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    // NFC can be switched in the quick settings as well, and the page does not even pause for that.
    DisposableEffect(context, adapter) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) { enabled = switchedOn() }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(NfcAdapter.ACTION_ADAPTER_STATE_CHANGED), ContextCompat.RECEIVER_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }
    LeaveEffect { active = false }
    DisposableEffect(active, enabled, activity, owner) {
        fun stop() { if (activity != null) runCatching { adapter?.disableReaderMode(activity) } }
        fun start() {
            enabled = switchedOn()
            if (!active || !enabled || adapter == null || activity == null) return
            failed = runCatching {
                adapter.enableReaderMode(activity, { tag -> activity.runOnUiThread { found = tag.techList.joinToString { it.substringAfterLast('.') } } },
                    NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or NfcAdapter.FLAG_READER_NFC_F or NfcAdapter.FLAG_READER_NFC_V or NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK, null)
            }.isFailure
            if (failed) active = false
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) start()
            if (event == Lifecycle.Event.ON_PAUSE) stop()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { stop(); owner.lifecycle.removeObserver(observer) }
    }
    found?.let { GalaxyText("已讀到 NFC 標籤 · $it", color = Mint) }
    if (enabled) {
        if (failed) GalaxyText("無法開始 NFC 檢查，請稍後再試一次。", color = GalaxyPalette.error)
        else if (found == null) GalaxyText(if (active) "等待 NFC 標籤…" else "按開始後，將一般 NFC 標籤靠近手機感應區。")
        GalaxyPrimaryTextButton(if (active) "停止 NFC 檢查" else "開始 NFC 檢查", { if (!active) found = null; failed = false; active = !active })
    } else {
        GalaxyText("NFC 尚未開啟，請先到設定開啟再回來檢查。")
        SystemSettingsButton("開啟 NFC 設定", Settings.ACTION_NFC_SETTINGS)
    }
    GalaxyText("只偵測標籤與技術類型，不讀取標籤內容、不寫入，也不視為付款功能認證。", color = Muted, style = GalaxyTypography.bodySmall)
}

/** All that is kept of a position: how good it is and where it comes from, never the position itself. */
private data class LocationReport(val accuracy: Float?, val provider: String?, val at: Long) : Serializable

@SuppressLint("MissingPermission") // Start checks granted coarse/fine permissions; no background request.
@Composable internal fun LocationAccuracyTest() {
    PermissionGate(listOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION),
        "用來檢查手機能不能定位、誤差多大；不顯示、不儲存座標。", any = true) {
        val context = LocalContext.current; val owner = LocalLifecycleOwner.current
        val manager = remember { context.getSystemService(LocationManager::class.java) }
        var startedAt by rememberSaveable { mutableStateOf<Long?>(null) }
        var report by rememberSaveable { mutableStateOf<LocationReport?>(null) }
        val introduction = "按開始後取得定位回報；不顯示或保存座標。"
        var message by rememberSaveable { mutableStateOf(introduction) }
        var failed by rememberSaveable { mutableStateOf(false) }
        fun say(text: String, failure: Boolean = false) { message = text; failed = failure }
        var offerSettings by rememberSaveable { mutableStateOf(false) }
        var now by remember { mutableLongStateOf(SystemClock.elapsedRealtimeNanos()) }
        val running = startedAt != null
        LeaveEffect { if (startedAt != null) { startedAt = null; if (report == null) say(introduction) } }
        LaunchedEffect(startedAt) {
            startedAt?.let { start ->
                delay((start + 20_000 - SystemClock.elapsedRealtime()).coerceIn(0, 20_000))
                // Hidden, the page receives nothing. What to say about that is only decided when it is seen again.
                owner.lifecycle.withStarted {
                    if (startedAt == start) {
                        startedAt = null
                        if (report == null) { say("時段內未取得定位，請確認定位設定或移至訊號較佳處。", failure = true); offerSettings = true }
                    }
                }
            }
        }
        LaunchedEffect(report, owner) { owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { while (report != null) { now = SystemClock.elapsedRealtimeNanos(); delay(1000) } } }
        DisposableEffect(running, owner) {
            val listener = object : LocationListenerCompat {
                override fun onLocationChanged(location: Location) {
                    report = LocationReport(if (location.hasAccuracy()) location.accuracy else null, location.provider, location.elapsedRealtimeNanos)
                    now = SystemClock.elapsedRealtimeNanos(); say("已取得系統定位回報")
                }
            }
            fun stop() { runCatching { manager.removeUpdates(listener) } }
            fun start() {
                if (!running) return
                val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                val providers = runCatching { manager.getProviders(true) }.getOrDefault(emptyList()).filter {
                    it == LocationManager.NETWORK_PROVIDER || fine && it == LocationManager.GPS_PROVIDER
                }
                if (providers.isEmpty()) { say("沒有可用的定位來源；可檢查定位開關與精確定位授權。", failure = true); offerSettings = true; startedAt = null }
                else providers.forEach { provider ->
                    runCatching { manager.requestLocationUpdates(provider, 1000, 0f, listener, Looper.getMainLooper()) }
                        .onFailure { say("無法取得定位，請稍後再試一次。", failure = true) }
                }
            }
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_START) start()
                if (event == Lifecycle.Event.ON_STOP) stop()
            }
            owner.lifecycle.addObserver(observer); onDispose { stop(); owner.lifecycle.removeObserver(observer) }
        }
        GalaxyText(message, color = if (failed) GalaxyPalette.error else Color.Unspecified)
        if (offerSettings) SystemSettingsButton("開啟定位設定", Settings.ACTION_LOCATION_SOURCE_SETTINGS)
        report?.let { position ->
            position.accuracy?.takeIf { it.isFinite() && it >= 0 }?.let { GalaxyText(String.format(Locale.ROOT, "系統估計水平誤差 ± %.1f m", it), color = Mint) }
            GalaxyText("來源 ${position.provider} · ${((now - position.at).coerceAtLeast(0) / 1_000_000_000L)} 秒前", color = Muted)
        }
        GalaxyPrimaryButton(onClick = {
            if (running) startedAt = null
            else { report = null; offerSettings = false; say("等待系統定位…"); startedAt = SystemClock.elapsedRealtime() }
        }) { GalaxyText(if (running) "停止定位" else "開始定位（最多 20 秒）") }
        GalaxyText("誤差為系統估計，不是與已知座標比較的實測精度。", color = Muted, style = GalaxyTypography.bodySmall)
    }
}
