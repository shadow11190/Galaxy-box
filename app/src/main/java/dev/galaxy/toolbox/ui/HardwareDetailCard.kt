package dev.galaxy.toolbox.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.galaxy.toolbox.model.*

@Composable internal fun HardwareDetailCard(title: String, readings: List<Reading>, category: HardwareCategory, onReading: (Reading) -> Unit) {
    var expanded by rememberSaveable(title, category) { mutableStateOf(false) }
    val initialCount = when (category) { HardwareCategory.CAMERA -> 8; HardwareCategory.SENSORS -> 2; else -> 7 }
    val visible = if (expanded) readings else readings.take(initialCount)
    InfoCard(title) {
        if (category == HardwareCategory.CAMERA && title.contains("ID")) {
            GalaxyText("Camera2 公開中繼資料", color = Mint, style = GalaxyTypography.labelMedium)
        }
        visible.forEachIndexed { index, reading ->
            if (index > 0) GalaxyDivider(color = Muted.copy(alpha = .12f))
            HardwareDetailRow(reading, onReading)
        }
        if (readings.size > initialCount) GalaxyTextButton(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
            GalaxyText(if (expanded) "收合 $title" else "展開 $title（共 ${readings.size} 項）")
        }
    }
}

/** Tap opens the details of a reading, a long press copies its name and value. */
@Composable internal fun Modifier.readingActions(reading: Reading, onOpen: (Reading) -> Unit): Modifier {
    val context = LocalContext.current
    val language = LocalAppLanguage.current
    val unit = LocalTemperatureDisplayUnit.current
    return combinedClickable(role = Role.Button,
        onClickLabel = AppText.translate("查看${reading.label}詳細資訊", language),
        onLongClickLabel = AppText.translate("複製", language),
        onLongClick = { copyText(context, reading.label, readingText(reading, language, unit)) }) { onOpen(reading) }
}

/** A value and, as a small label beside it, how far it can be trusted. */
@Composable internal fun ReadingValue(reading: Reading, style: TextStyle, color: Color) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        GalaxyText(catalogReadingValue(reading, LocalAppLanguage.current), color = if (reading.missing) Muted else color,
            style = if (reading.missing) GalaxyTypography.titleMedium else style)
        // A tint, because the label stands on cards as well as on the sheets of both styles.
        if (!reading.missing) DisableSelection {
            GalaxyText(reading.reliability.title, Modifier.align(Alignment.CenterVertically)
                .background(Muted.copy(alpha = .12f), GalaxyShapes.small).padding(horizontal = 8.dp, vertical = 3.dp),
                color = Muted, style = GalaxyTypography.labelSmall)
        }
    }
}

@Composable private fun HardwareDetailRow(reading: Reading, onReading: (Reading) -> Unit) {
    val language = LocalAppLanguage.current
    val large = LocalDensity.current.fontScale > 1.3f
    val value = catalogReadingValue(reading, language)
    val prominent = reading.label in listOf("最大 JPEG（一般模式）", "處理器名稱", "GPU 名稱", "目前顯示模式")
    val color = if (reading.missing) Muted else if (prominent) Mint else GalaxyPalette.onSurface
    val style = if (prominent && !reading.missing) GalaxyTypography.titleMedium else GalaxyTypography.bodyMedium
    BoxWithConstraints(Modifier.fillMaxWidth().readingActions(reading, onReading).padding(vertical = 9.dp)) {
        if (large || maxWidth < 290.dp || prominent) {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                GalaxyText(reading.label, color = Muted, style = GalaxyTypography.labelLarge)
                GalaxyText(value, color = color, style = style, fontWeight = FontWeight.Medium, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        } else Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            GalaxyText(reading.label, Modifier.weight(.42f), color = Muted, style = GalaxyTypography.bodyMedium)
            GalaxyText(value, Modifier.weight(.58f), color = color, style = style, textAlign = TextAlign.End, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}
