package dev.galaxy.toolbox.ui

import android.content.Intent
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.Settings
import android.telephony.TelephonyManager
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.RequestDisallowInterceptTouchEvent
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.galaxy.toolbox.data.ConnectionDetails
import dev.galaxy.toolbox.data.TestVerdict
import dev.galaxy.toolbox.diagnostics.DeviceTest
import dev.galaxy.toolbox.model.BatteryPresentation
import dev.galaxy.toolbox.model.Reading
import dev.galaxy.toolbox.model.Snapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable internal fun DeviceTestSession(test: DeviceTest, snapshot: Snapshot, remaining: Int, onResult: (TestVerdict) -> Unit, onClose: () -> Unit) {
    var fullScreen by rememberSaveable(test) { mutableStateOf(false) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        DialogSystemBars()
        if (fullScreen) ScreenTool(if (test == DeviceTest.DISPLAY) "螢幕" else "觸控") { fullScreen = false }
        else GalaxySurface(Modifier.fillMaxSize(), color = GalaxyPalette.background) {
            key(test) { DeviceTestPage(test, snapshot, remaining, { fullScreen = true }, onResult, onClose) }
        }
    }
}

/** Who is back this soon has not left: closing a foldable can take the app out of sight until it is opened again on the other screen. */
private const val BACK_SOON_MS = 10_000L

/**
 * [onLeave] ends a running test when the person comes back from somewhere else; nothing started long ago may go on by itself.
 * It is not called after folding, turning and resizing, whether Android builds the page anew for that or not.
 *
 * Meanwhile the test is only out of sight: it has to release sensors, microphone and the like by itself when the page stops.
 * This effect stands before the one that starts them, so that it can keep them from starting again.
 */
@Composable internal fun LeaveEffect(onLeave: () -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val currentOnLeave by rememberUpdatedState(onLeave)
    // Saved, because Android may end a hidden app; everything that was running then comes back together with this time.
    var hiddenAt by rememberSaveable { mutableStateOf<Long?>(null) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> hiddenAt = SystemClock.elapsedRealtime()
                // This clock begins anew with the phone, so a time still to come belongs to an earlier start of it.
                Lifecycle.Event.ON_START -> if (hiddenAt?.let { SystemClock.elapsedRealtime() - it in 0..BACK_SOON_MS } == false) currentOnLeave()
                Lifecycle.Event.ON_RESUME -> hiddenAt = null
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
}

/** A dialog is a window of its own and starts with white symbols in the status bar, unreadable on a light page. */
@Composable private fun DialogSystemBars() {
    val view = LocalView.current
    val light = GalaxyPalette.background.luminance() > .5f
    SideEffect {
        (view.parent as? DialogWindowProvider)?.window?.let { window ->
            WindowCompat.getInsetsController(window, view).apply { isAppearanceLightStatusBars = light; isAppearanceLightNavigationBars = light }
        }
    }
}

/**
 * One test. Its title with the exit and the verdict are always in view, only what lies between them scrolls. In a window that
 * is wider than high, such as an unfolded wide foldable or a phone lying on its side, the verdict stands beside the content.
 * Where large letters meet a very low window, only the exit keeps its place: the test itself would have no room left.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun DeviceTestPage(test: DeviceTest, snapshot: Snapshot, remaining: Int, onFullScreen: () -> Unit,
    onResult: (TestVerdict) -> Unit, onClose: () -> Unit) {
    val judged = test.toolGroup == null
    // A connection can only be confirmed while the phone really uses it; the test says when that is so.
    var confirmable by remember { mutableStateOf(test != DeviceTest.WIFI && test != DeviceTest.MOBILE) }
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
        val letters = LocalDensity.current.fontScale
        val beside = judged && maxWidth >= 600.dp && maxWidth > maxHeight
        val short = !beside && maxWidth < (180 + 220 * letters).dp
        val low = maxHeight < (120 + 160 * letters).dp
        val title = @Composable { place: Modifier -> Column(place) {
            GalaxyText(test.title, Modifier.semantics { heading() }, style = GalaxyTypography.titleLarge,
                maxLines = if (low) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis)
            if (judged) GalaxyText("結果由你手動判讀 · 剩餘 $remaining 項", color = Muted, style = GalaxyTypography.bodySmall)
        } }
        val exit = @Composable { HeaderIconButton(HeaderIcon.CLOSE, if (judged) "結束檢查" else "關閉", onClick = onClose) }
        Column(Modifier.widthIn(max = if (beside) 960.dp else 640.dp).fillMaxSize()) {
            if (!low) Row(Modifier.fillMaxWidth().padding(start = 20.dp, top = 8.dp, end = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                title(Modifier.weight(1f)); exit()
            }
            Row(Modifier.weight(1f).fillMaxWidth()) {
                val top = if (low) 8.dp else 0.dp; val end = if (low) 8.dp else 20.dp
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(start = 20.dp, top = top, end = end, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (low) title(Modifier)
                    DeviceTestContent(test, snapshot, { confirmable = it }, onFullScreen)
                    if (judged) GalaxyText("判讀結果是你的觀察紀錄，不是自動硬體認證。", color = Muted, style = GalaxyTypography.bodySmall)
                    if (judged && low && !beside) VerdictButtons(short, confirmable, Modifier.fillMaxWidth(), onResult)
                }
                if (beside) Column(Modifier.width(248.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(top = top, end = end, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) { VerdictButtons(short, confirmable, Modifier.fillMaxWidth(), onResult) }
                if (low) Box(Modifier.padding(top = top, end = end)) { exit() }
            }
            if (judged && !beside && !low) {
                GalaxyDivider()
                FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) { VerdictButtons(short, confirmable, Modifier, onResult) }
            }
        }
    }
}

@Composable private fun VerdictButtons(short: Boolean, confirmable: Boolean, modifier: Modifier, onResult: (TestVerdict) -> Unit) {
    GalaxyPrimaryTextButton(if (short) "正常" else "我確認正常", { onResult(TestVerdict.NORMAL) }, modifier, enabled = confirmable)
    GalaxyOutlinedButton(if (short) "有問題" else "我觀察到問題", { onResult(TestVerdict.PROBLEM) }, modifier)
    GalaxyTextButton(text = if (short) "略過" else "略過此項", onClick = { onResult(TestVerdict.SKIPPED) }, modifier = modifier)
}

@Composable private fun DeviceTestContent(test: DeviceTest, snapshot: Snapshot, onConfirmable: (Boolean) -> Unit, onFullScreen: () -> Unit) {
    when (test) {
        DeviceTest.SYSTEM -> InfoCard("系統回報") {
            GalaxyText("${Build.MANUFACTURER} ${Build.MODEL}"); GalaxyText("Android ${Build.VERSION.RELEASE} · API ${Build.VERSION.SDK_INT}")
            GalaxyText("安全性更新 ${Build.VERSION.SECURITY_PATCH}"); GalaxyText(Build.DISPLAY)
        }
        DeviceTest.BATTERY -> BatteryPresentation.visible(snapshot.battery).forEach { ReadingCard(it) }
        DeviceTest.CHARGING -> {
            GalaxyText("接上或移除充電配件，觀察系統回報是否改變。")
            BatteryPresentation.visible(snapshot.battery.filter { it.label.startsWith("電壓") || it.label in listOf("電源來源", "充放電狀態", "瞬時電流") }).forEach { ReadingCard(it) }
        }
        DeviceTest.WIFI, DeviceTest.MOBILE -> ConnectionTest(test, onConfirmable)
        DeviceTest.SIM -> SimTest()
        DeviceTest.BLUETOOTH -> BluetoothTest()
        DeviceTest.HEADPHONES -> HeadphoneTest()
        DeviceTest.NFC -> NfcTest()
        DeviceTest.LOCATION -> LocationAccuracyTest()
        DeviceTest.SENSORS -> SensorCard()
        DeviceTest.PERMISSIONS -> AppPermissionTool()
        DeviceTest.CPU_TIME -> CpuTimeTool()
        DeviceTest.USB -> UsbTool()
        DeviceTest.WIFI_SCAN -> WifiScanTool()
        DeviceTest.GNSS -> GnssTool()
        DeviceTest.PRESSURE -> PressureObservation()
        DeviceTest.PROXIMITY -> { GalaxyText("遮住與移開手機的距離感測區，觀察距離回報。部分裝置只有遠／近兩種數值。"); SensorCard() }
        DeviceTest.KEYS -> VolumeKeyTest()
        DeviceTest.VIBRATION -> VibrationCard()
        DeviceTest.SPEAKER -> SpeakerTest()
        DeviceTest.MICROPHONE -> MicrophoneTest()
        DeviceTest.BIOMETRIC -> BiometricTest()
        DeviceTest.STYLUS -> StylusTest()
        DeviceTest.DISPLAY, DeviceTest.TOUCH -> {
            GalaxyText(if (test == DeviceTest.DISPLAY) "逐一檢視白、黑、紅、綠、藍、灰；自行觀察亮暗點與色彩。" else "拖曳與多指觸控，觀察軌跡及同時觸控數。")
            GalaxyPrimaryTextButton("開始全螢幕檢查", onFullScreen)
        }
        DeviceTest.CAMERA -> CameraTest()
    }
}

/** The system camera takes the picture with its own permission; this app only opens it. */
@Composable private fun CameraTest() {
    val context = LocalContext.current
    var failed by remember { mutableStateOf(false) }
    GalaxyText("開啟系統相機，自行確認預覽與拍照，再返回記錄結果。")
    GalaxyPrimaryTextButton("開啟系統相機", {
        failed = runCatching { context.startActivity(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)) }.isFailure
    })
    if (failed) GalaxyText("系統未提供可開啟的相機頁面", color = GalaxyPalette.error)
}

private class ConnectionReport(val rows: List<Reading>, val wifi: Boolean, val mobile: Boolean)

/**
 * What has to change before the connection of this [test] can be judged, or null while the phone uses that connection. Android can be connected
 * to a Wi-Fi without internet and use the mobile network all the same, so this speaks of using, not of being connected.
 */
internal fun connectionNotice(test: DeviceTest, wifi: Boolean, mobile: Boolean): String? = when {
    test == DeviceTest.MOBILE && !mobile -> if (wifi) "目前使用 Wi-Fi，請先關閉 Wi-Fi 再檢查行動網路。" else "目前沒有使用行動網路，請開啟行動數據後再檢查。"
    test == DeviceTest.WIFI && !wifi -> "手機目前沒有使用 Wi-Fi 上網，請確認 Wi-Fi 已連線且可上網。"
    else -> null
}

@Composable private fun ConnectionTest(test: DeviceTest, onConfirmable: (Boolean) -> Unit) {
    val context = LocalContext.current; val owner = LocalLifecycleOwner.current
    var report by remember { mutableStateOf<ConnectionReport?>(null) }
    var unreadable by remember { mutableStateOf(false) }
    var settingsFailed by remember { mutableStateOf(false) }
    LaunchedEffect(owner) { owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
        while (true) {
            val read = withContext(Dispatchers.IO) { runCatching {
                val manager = context.getSystemService(ConnectivityManager::class.java)
                val used = manager?.activeNetwork?.let { manager.getNetworkCapabilities(it) }
                ConnectionReport(ConnectionDetails.network(context), used?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true,
                    used?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true)
            } }
            report = read.getOrNull(); unreadable = read.isFailure; delay(2000)
        }
    } }
    val notice = report?.let { connectionNotice(test, it.wifi, it.mobile) }
    // Without a reading the person has to decide alone; before the first one there is nothing to decide yet.
    val confirmable = unreadable || report != null && notice == null
    SideEffect { onConfirmable(confirmable) }
    notice?.let { GalaxyText(it, color = GalaxyPalette.error) }
    val shown = listOf("目前網路", "網際網路狀態", "計量網路") + if (test == DeviceTest.WIFI) listOf("Wi-Fi 連線速率", "Wi-Fi 頻率") else emptyList()
    report?.rows?.filter { it.label in shown }?.forEach { ReadingCard(it) }
    GalaxyText("這是連線狀態檢查，未執行網際網路測速。", color = Muted, style = GalaxyTypography.bodySmall)
    GalaxyPrimaryTextButton("開啟連線設定", {
        settingsFailed = runCatching { context.startActivity(Intent(if (test == DeviceTest.WIFI) Settings.ACTION_WIFI_SETTINGS else Settings.ACTION_WIRELESS_SETTINGS)) }.isFailure
    })
    if (unreadable) GalaxyText("連線資料無法取得", color = GalaxyPalette.error)
    if (settingsFailed) GalaxyText("無法開啟設定", color = GalaxyPalette.error)
}

@Composable private fun SimTest() {
    val context = LocalContext.current; var refresh by remember { mutableIntStateOf(0) }
    val result = remember(refresh) { runCatching {
        val tm = context.getSystemService(TelephonyManager::class.java)
        val count = if (Build.VERSION.SDK_INT >= 30) tm.activeModemCount else @Suppress("DEPRECATION") tm.phoneCount
        (0 until count.coerceIn(0, 8)).map { slot -> "SIM ${slot + 1} · " + when (tm.getSimState(slot)) {
            TelephonyManager.SIM_STATE_ABSENT -> "未插入"; TelephonyManager.SIM_STATE_READY -> "就緒"
            TelephonyManager.SIM_STATE_PIN_REQUIRED -> "需要 PIN"; TelephonyManager.SIM_STATE_PUK_REQUIRED -> "需要 PUK"
            TelephonyManager.SIM_STATE_NETWORK_LOCKED -> "網路鎖定"; TelephonyManager.SIM_STATE_NOT_READY -> "尚未就緒"
            else -> "狀態碼 ${tm.getSimState(slot)}"
        } }
    } }
    result.getOrNull()?.forEach { GalaxyText(it) }
    if (result.isFailure) GalaxyText("系統未開放 SIM 狀態", color = Muted)
    GalaxyText("只讀公開插槽狀態，不讀電話號碼、IMEI 或 SIM 序號。", color = Muted, style = GalaxyTypography.bodySmall)
    GalaxyTextButton(onClick = { refresh++ }) { GalaxyText("重新讀取") }
}

@Composable private fun VolumeKeyTest() {
    val focus = remember { FocusRequester() }
    var up by rememberSaveable { mutableIntStateOf(0) }; var down by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Column(Modifier.fillMaxWidth().focusRequester(focus).onPreviewKeyEvent {
        val event = it.nativeKeyEvent
        if (event.keyCode in listOf(KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN)) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) { if (event.keyCode == KeyEvent.KEYCODE_VOLUME_UP) up++ else down++ }
            true
        } else false
    }.focusable(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        GalaxyText("音量＋：$up 次　音量－：$down 次")
        GalaxyText("按下實體音量鍵。電源、Home 與系統側鍵不在一般 App 可完整攔截的範圍。", color = Muted)
        GalaxyTextButton(onClick = { focus.requestFocus() }) { GalaxyText("開始接收音量按鍵") }
    }
}

@Composable private fun BiometricTest() {
    if (Build.VERSION.SDK_INT < 28) return
    val context = LocalContext.current; val owner = LocalLifecycleOwner.current; val language = LocalAppLanguage.current
    val start = "由系統選擇可用的指紋或臉部方式；本應用不讀取生物特徵。"
    var message by rememberSaveable { mutableStateOf(start) }
    var failed by rememberSaveable { mutableStateOf(false) }
    var cancel by remember { mutableStateOf<CancellationSignal?>(null) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) cancel?.cancel() }
        owner.lifecycle.addObserver(observer); onDispose { cancel?.cancel(); owner.lifecycle.removeObserver(observer) }
    }
    GalaxyText(message, color = if (failed) GalaxyPalette.error else Color.Unspecified)
    GalaxyPrimaryTextButton("開始系統生物辨識", {
        // The result of the try before says nothing about this one.
        message = start; failed = false
        runCatching {
            cancel?.cancel(); val signal = CancellationSignal(); cancel = signal
            // The system draws this window, so its texts have to be translated here.
            val builder = BiometricPrompt.Builder(context).setTitle(AppText.translate("Galaxy Box 生物辨識檢查", language))
                .setSubtitle(AppText.translate("僅驗證本機辨識流程", language))
                // Android reports this button only here, not as an error below.
                .setNegativeButton(AppText.translate("取消", language), context.mainExecutor) { _, _ -> message = "辨識已取消，可再試一次。"; signal.cancel() }
            if (Build.VERSION.SDK_INT >= 30) builder.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
            builder.build().authenticate(signal, context.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) { message = "系統回報辨識成功；未確認具體使用哪一種生物辨識。" }
                override fun onAuthenticationFailed() { message = "本次未匹配，可重試；不等同硬體故障。" }
                override fun onAuthenticationError(code: Int, text: CharSequence?) {
                    message = if (signal.isCanceled || text.isNullOrBlank()) "辨識已取消，可再試一次。" else "系統訊息：$text"
                }
            })
        }.onFailure { failed = true; message = "無法啟動系統辨識，請確認已在系統設定新增指紋或臉部。" }
    })
}

/** Marks as parts of the drawing area, so that they keep their place when the area gets another size. */
private val markSaver = Saver<List<Offset>, FloatArray>(
    save = { marks -> FloatArray(marks.size * 2) { if (it % 2 == 0) marks[it / 2].x else marks[it / 2].y } },
    restore = { values -> List(values.size / 2) { Offset(values[it * 2], values[it * 2 + 1]) } })

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable internal fun StylusTest() {
    var status by rememberSaveable { mutableStateOf("請用觸控筆在下方區域畫線。") }
    var marks by rememberSaveable(stateSaver = markSaver) { mutableStateOf(emptyList()) }
    var area by remember { mutableStateOf(IntSize.Zero) }
    val ink = Mint
    // Without this the page starts to scroll after a few millimetres and takes the line away from the pen.
    val keepFromScrolling = remember { RequestDisallowInterceptTouchEvent() }
    GalaxyText(status)
    Canvas(Modifier.fillMaxWidth().height(280.dp).background(Panel).onSizeChanged { area = it }.pointerInteropFilter(keepFromScrolling) { e ->
        val i = e.actionIndex.coerceIn(0, e.pointerCount - 1)
        val pen = e.getToolType(i) == MotionEvent.TOOL_TYPE_STYLUS || e.getToolType(i) == MotionEvent.TOOL_TYPE_ERASER
        val touching = e.actionMasked != MotionEvent.ACTION_HOVER_MOVE && e.actionMasked != MotionEvent.ACTION_HOVER_ENTER && e.actionMasked != MotionEvent.ACTION_HOVER_EXIT
        if (pen && touching) {
            if (e.actionMasked == MotionEvent.ACTION_DOWN) keepFromScrolling(true)
            status = String.format(Locale.ROOT, "筆輸入 · 壓力 %.3f · 傾角 %.3f rad · 按鈕 %d", e.getPressure(i), e.getAxisValue(MotionEvent.AXIS_TILT, i), e.buttonState)
            if (area.width > 0 && area.height > 0) marks = (marks + Offset(e.getX(i) / area.width, e.getY(i) / area.height)).takeLast(1800)
            true
        } else false
    }) { marks.forEach { drawCircle(ink, 3.dp.toPx(), Offset(it.x * size.width, it.y * size.height)) } }
    GalaxyText("數值由系統即時回報，不代表支援 S Pen 遙控或特定壓感級數。", color = Muted, style = GalaxyTypography.bodySmall)
    GalaxyTextButton(onClick = { marks = emptyList() }) { GalaxyText("清除筆跡") }
}
