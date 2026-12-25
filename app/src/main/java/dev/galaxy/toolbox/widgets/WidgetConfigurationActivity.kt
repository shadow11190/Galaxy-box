package dev.galaxy.toolbox.widgets

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Opened by the launcher, by a widget and by the app; closing it always leads back there. The theme keeps the real wallpaper visible behind the
 * preview.
 */
class WidgetConfigurationActivity : ComponentActivity() {
    private var devicesAllowed by mutableStateOf(true)
    /** Somebody tapped the place of the devices on a widget and has not been asked yet. */
    private var asking by mutableStateOf(false)
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        // onResume takes care of a yes, because it may also come from the settings of the phone.
        if (!allowed) devicesChanged(refused = true)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val answer = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        // A launcher that is just adding this widget needs its number to take it away again.
        setResult(RESULT_CANCELED, answer)
        val kind = WidgetUpdates.kindFor(this, id)
        devicesAllowed = ConnectedBatteryReader.isAllowed(this)
        // Not again when the phone is folded or turned while Android asks.
        if (savedInstanceState == null) asking = intent.action == ACTION_ALLOW_DEVICES
        setContent {
            if (kind != null) LaunchedEffect(asking) {
                if (!asking) return@LaunchedEffect
                asking = false
                if (!devicesAllowed) permission.launch(Manifest.permission.BLUETOOTH_CONNECT)
                // The widget did not know it yet.
                else devicesChanged(refused = false)
            }
            WidgetEditorTheme {
                if (kind != null) WidgetEditor(id, kind, devicesAllowed, onSave = { setResult(RESULT_OK, answer); finish() }, onCancel = ::finish)
                else WidgetChooser(onSelect = { chosen -> startActivity(WidgetRenderer.configurationIntent(this, chosen)); finish() }, onClose = ::finish)
            }
        }
    }

    /** The same widget was tapped again while its settings are still open. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == ACTION_ALLOW_DEVICES) asking = true
    }

    /** Android's question and the settings of the phone lie above this screen, so every answer passes here. */
    override fun onResume() {
        super.onResume()
        val allowed = ConnectedBatteryReader.isAllowed(this)
        if (allowed && !devicesAllowed) devicesChanged(refused = false)
        devicesAllowed = allowed
    }

    /** The widgets on the home screen show the answer at once, not only after saving. */
    private fun devicesChanged(refused: Boolean) {
        WidgetSettingsStore(this).devicesRefused = refused
        val app = applicationContext
        WidgetUpdates.inBackground { WidgetUpdates.refreshAll(app) }
    }

    companion object {
        /** A tap on the place of the devices asks for the permission right away instead of only showing the settings. */
        const val ACTION_ALLOW_DEVICES = "dev.galaxy.toolbox.widget.ALLOW_DEVICES"
    }
}

internal fun WidgetKind.title() = when (this) {
    WidgetKind.SINGLE -> "迷你"; WidgetKind.BATTERY -> "小型"; WidgetKind.ROW -> "橫條"; WidgetKind.RESOURCES -> "中型"
    WidgetKind.OVERVIEW -> "大型"; WidgetKind.WIDE -> "寬版"; WidgetKind.STRIP -> "藍牙電量"
}
