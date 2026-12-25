package dev.galaxy.toolbox.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import dev.galaxy.toolbox.performance.RefreshSnapshot
import java.util.Locale

/** Not static: the reported rate changes with every touch on some phones, and only the places that show it may follow. */
internal val LocalRefreshSnapshot = compositionLocalOf { RefreshSnapshot() }
internal val LocalDisplayModeSetter = staticCompositionLocalOf<(Int?) -> Unit> { {} }

@Composable internal fun RefreshStatus() {
    val info = LocalRefreshSnapshot.current
    fun hz(value: Float?) = value?.let { String.format(Locale.ROOT, "%.2f Hz", it) } ?: "—"
    GalaxyText("螢幕更新率 · ${hz(info.reportedHz)}", style = GalaxyTypography.bodyMedium)
    GalaxyText("前景請求 · ${hz(info.requestedHz)}\n${info.reason}", color = Muted, style = GalaxyTypography.bodySmall)
    GalaxyText("這是系統回報的螢幕更新率，不是 App 實際繪製 fps。靜止時不持續重繪。", color = Muted, style = GalaxyTypography.bodySmall)
}
