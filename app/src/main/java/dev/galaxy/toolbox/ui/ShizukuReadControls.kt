package dev.galaxy.toolbox.ui

import android.os.Build
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.galaxy.toolbox.diagnostics.ShizukuAvailability
import dev.galaxy.toolbox.diagnostics.ShizukuConnection

internal const val SHIZUKU_GUIDE = "https://shizuku.rikka.app/guide/setup/#start-via-wireless-debugging"

/** Opens Shizuku, or the page to get it from if it is not installed. */
@Composable internal fun rememberShizukuOpener(onProblem: (String) -> Unit): () -> Unit {
    val context = LocalContext.current
    val uri = LocalUriHandler.current
    val problem by rememberUpdatedState(onProblem)
    return remember(context, uri) { {
        runCatching {
            val intent = context.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
            if (intent != null) context.startActivity(intent) else uri.openUri("https://shizuku.rikka.app/download/")
        }.onFailure { problem("無法開啟 Shizuku") }
    } }
}

/** Somebody comes back from Shizuku or from the settings: its state may be another one now. */
@Composable internal fun RefreshOnReturn(onRefresh: () -> Unit) {
    val owner = LocalLifecycleOwner.current
    val refresh by rememberUpdatedState(onRefresh)
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) refresh() }
        owner.lifecycle.addObserver(observer); onDispose { owner.lifecycle.removeObserver(observer) }
    }
}

/** The next step towards a read through Shizuku: read, allow, or start it. [setupHint] says how to start it without a computer. */
@Composable internal fun ShizukuReadControls(readLabel: String, availability: ShizukuAvailability, busy: Boolean, setupHint: Boolean,
    onRead: () -> Unit, onCancel: () -> Unit, onOpen: () -> Unit) {
    if (busy) {
        GalaxyLinearProgressIndicator(Modifier.fillMaxWidth())
        GalaxyOutlinedButton(onClick = onCancel) { GalaxyText("取消讀取") }
    } else when (availability.connection) {
        ShizukuConnection.READY -> GalaxyPrimaryTextButton(readLabel, onRead)
        ShizukuConnection.NEED_PERMISSION -> if (availability.permissionBlocked) GalaxyPrimaryButton(onClick = onOpen) { GalaxyText("前往 Shizuku 管理授權") }
            else GalaxyPrimaryButton(onClick = onRead) { GalaxyText("授權並讀取") }
        else -> {
            GalaxyPrimaryTextButton("開啟 Shizuku", onOpen)
            if (setupHint && Build.VERSION.SDK_INT >= 30) GalaxyText("在開發人員選項開啟無線偵錯，用 Shizuku 配對並啟動，再回到這裡授權讀取。",
                color = Muted, style = GalaxyTypography.bodySmall)
        }
    }
}
