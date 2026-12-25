package dev.galaxy.toolbox.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

@SuppressLint("InlinedApi") // Only compared by name; before Android 13 notifications are switched in the settings.
private val notificationPermission = listOf(Manifest.permission.POST_NOTIFICATIONS)

/** State and actions of one permission question, see [rememberPermissionRequest]. */
internal class PermissionRequest(
    val permissions: List<String>,
    val granted: Boolean,
    /** Only the approximate position was allowed although the precise one is needed. */
    val approximate: Boolean,
    /** The last question brought nothing and Android may not show it again: only the settings page always works. */
    val blocked: Boolean,
    val ask: () -> Unit,
    val openSettings: () -> Boolean,
)

/**
 * Asks for [permissions] ([any] of them is enough, or [allowed] decides) and notices what was changed in the settings meanwhile.
 * [onChange] is told about every change; [onAnswer] only about the answer to the question the person has just been asked.
 */
@Composable internal fun rememberPermissionRequest(permissions: List<String>, any: Boolean = false, allowed: (() -> Boolean)? = null,
    onChange: (Boolean) -> Unit = {}, onAnswer: (Boolean) -> Unit = {}): PermissionRequest {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val owner = LocalLifecycleOwner.current
    val currentAllowed by rememberUpdatedState(allowed)
    val currentOnChange by rememberUpdatedState(onChange)
    val currentOnAnswer by rememberUpdatedState(onAnswer)
    fun has(permission: String) = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    fun check(): Boolean = currentAllowed?.invoke() ?: if (any) permissions.any(::has) else permissions.all(::has)
    fun onlyApproximate() = !any && Manifest.permission.ACCESS_FINE_LOCATION in permissions &&
        !has(Manifest.permission.ACCESS_FINE_LOCATION) && has(Manifest.permission.ACCESS_COARSE_LOCATION)

    var granted by remember(permissions) { mutableStateOf(check()) }
    var approximate by remember(permissions) { mutableStateOf(onlyApproximate()) }
    var blocked by rememberSaveable(permissions) { mutableStateOf(false) }
    fun refresh() {
        approximate = onlyApproximate()
        val now = check()
        if (now == granted) return
        granted = now
        blocked = false
        currentOnChange(now)
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        refresh()
        // Android shows its question at most twice; closing it without an answer looks the same, so the button to ask stays usable.
        blocked = !granted && permissions.none { !has(it) && activity != null && ActivityCompat.shouldShowRequestPermissionRationale(activity, it) }
        currentOnAnswer(granted)
    }
    DisposableEffect(owner, permissions) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) refresh() }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return PermissionRequest(permissions, granted, approximate, blocked && !granted,
        ask = {
            val settingsOnly = permissions.all(::has) || Build.VERSION.SDK_INT < 33 && permissions == notificationPermission
            if (settingsOnly) blocked = true else launcher.launch(permissions.toTypedArray())
        },
        openSettings = { runCatching { context.startActivity(permissionSettings(context, permissions)) }.isSuccess })
}

private fun permissionSettings(context: Context, permissions: List<String>): Intent =
    if (permissions == notificationPermission)
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))

/** The way that always works: the page where the permission can be changed, with a hint once the question has brought nothing. */
@Composable internal fun PermissionSettings(request: PermissionRequest) {
    val notifications = request.permissions == notificationPermission
    var failed by remember { mutableStateOf(false) }
    if (request.blocked) GalaxyText(if (notifications) "請到通知設定允許顯示。" else "還沒有取得權限。如果沒有出現詢問視窗，請到權限設定頁允許。")
    GalaxyTextButton(text = if (notifications) "開啟通知設定" else "開啟 App 權限設定", onClick = { failed = !request.openSettings() })
    if (failed) GalaxyText("無法開啟設定頁，請從手機的「設定」找到 Galaxy Box。", color = GalaxyPalette.error)
}

/** Opens the page of the system settings where the person can switch on what a test needs. */
@Composable internal fun SystemSettingsButton(text: String, action: String) {
    val context = LocalContext.current
    var failed by remember { mutableStateOf(false) }
    GalaxyOutlinedButton(text, { failed = runCatching { context.startActivity(Intent(action)) }.isFailure })
    if (failed) GalaxyText("無法開啟設定頁，請自行到手機的「設定」開啟。", color = GalaxyPalette.error)
}

/** Shows [content] once the permissions are there. Until then [reason] says what they are used for and the button names what Android will ask. */
@Composable internal fun PermissionGate(permissions: List<String>, reason: String, any: Boolean = false, card: String? = null,
    content: @Composable () -> Unit) {
    val request = rememberPermissionRequest(permissions, any)
    if (request.granted) content()
    else if (card != null) InfoCard(card) { PermissionQuestion(request, reason, any) }
    else PermissionQuestion(request, reason, any)
}

@SuppressLint("InlinedApi") // The names are only compared; callers ask for the newer ones on the Android versions that know them.
@Composable private fun PermissionQuestion(request: PermissionRequest, reason: String, any: Boolean) {
    val button = when {
        request.approximate -> "改成精確位置"
        Manifest.permission.ACCESS_FINE_LOCATION in request.permissions && !any -> "允許精確位置"
        Manifest.permission.ACCESS_COARSE_LOCATION in request.permissions -> "允許位置權限"
        Manifest.permission.RECORD_AUDIO in request.permissions -> "允許麥克風權限"
        Manifest.permission.CAMERA in request.permissions -> "允許相機權限"
        Manifest.permission.BLUETOOTH_CONNECT in request.permissions -> "允許鄰近裝置權限"
        else -> "允許權限"
    }
    if (request.approximate) GalaxyText("目前只有大概位置，這項檢測需要精確位置。")
    GalaxyText(reason, color = Muted)
    GalaxyPrimaryTextButton(button, request.ask)
    PermissionSettings(request)
}
