package dev.galaxy.toolbox.ui

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import dev.galaxy.toolbox.model.BatteryPresentation
import dev.galaxy.toolbox.model.Reading

/**
 * The values of the battery. The note stands first, because it is always there: a list holds on to its first item, so values that
 * only come with the first sample would otherwise be put in above the edge of the screen. [cyclesThroughAdb] is the card for a cycle count
 * that the phone does not give to apps.
 */
internal fun LazyListScope.batteryInformation(readings: List<Reading>, cyclesThroughAdb: (@Composable (Reading) -> Unit)? = null, onReading: ((Reading) -> Unit)? = null) {
    item(key = "battery-notice", contentType = "notice") {
        GalaxyText("電池「良好」是系統狀態，不是容量健康百分比。循環數、容量與溫度依手機韌體支援程度回報。", color = Muted, style = GalaxyTypography.bodyMedium)
    }
    // The cycle count changes its source once it has been read through ADB and is still the same card.
    items(BatteryPresentation.visible(readings), key = { if (it.label == BatteryPresentation.CYCLES) it.label else "${it.label}|${it.source}" },
        contentType = { "battery-reading" }) {
        if (cyclesThroughAdb != null && BatteryPresentation.needsAdb(it)) cyclesThroughAdb(it) else ReadingCard(it, onReading)
    }
}
