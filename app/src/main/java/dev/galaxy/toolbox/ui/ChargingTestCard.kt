package dev.galaxy.toolbox.ui

import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.galaxy.toolbox.model.ChargingPoint
import dev.galaxy.toolbox.model.ChargingTestResult
import dev.galaxy.toolbox.model.ChargingTestState
import dev.galaxy.toolbox.model.TimePoint
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@Composable internal fun ChargingTestCard(test: ChargingTestState, onStart: () -> Unit, onStop: () -> Unit, onDelete: (Long) -> Unit = {}) {
    var showHistory by rememberSaveable { mutableStateOf(false) }
    InfoCard("充電檢測") {
        GalaxyText(NET_POWER, color = Muted, style = GalaxyTypography.bodySmall)
        if (!test.active) GalaxyText("檢測時螢幕會保持開啟；切換到其他 App 會結束檢測。", color = Muted, style = GalaxyTypography.bodySmall)
        if (test.active) {
            GalaxyText("檢測中", color = Mint, style = GalaxyTypography.labelLarge)
            GalaxyText(power(test.points.lastOrNull()?.value), style = GalaxyTypography.headlineLarge)
        }
        test.message?.let { GalaxyText(it, color = Muted) }
        test.result?.let { result ->
            ChargingTestSummary(result)
            // Every test has a curve of its own, and a moment that was chosen in it.
            if (test.points.haveCurve()) key(result.startedAt) { ChargingPowerTrend(test.points, live = test.active) }
            else GalaxyText(if (test.active) "等待有效功率樣本。" else "有效樣本不足，無法繪製曲線。",
                color = Muted, style = GalaxyTypography.bodySmall)
        }
        if (test.active) GalaxyOutlinedButton("停止檢測", onStop)
        else GalaxyPrimaryTextButton("開始檢測", onStart)
        if (test.history.isNotEmpty()) {
            GalaxyTextButton(if (showHistory) "收合充電紀錄" else "查看充電紀錄", { showHistory = !showHistory })
            if (showHistory) {
                val locale = Locale.forLanguageTag(LocalAppLanguage.current.key)
                val date = remember(locale) { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale) }
                var expanded by rememberSaveable { mutableStateOf<Long?>(null) }
                test.history.forEach { record ->
                    key(record.startedAt) {
                        GalaxyDivider()
                        val stamp = remember(record.startedAt, date) { date.format(Date(record.startedAt)) }
                        GalaxyTextButton(stamp, { expanded = if (expanded == record.startedAt) null else record.startedAt })
                        if (expanded == record.startedAt) ChargingRecord(record, stamp) { onDelete(record.startedAt) }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun ChargingRecord(record: ChargingTestResult, stamp: String, onDelete: () -> Unit) {
    val context = LocalContext.current
    val language = LocalAppLanguage.current
    var deleting by rememberSaveable { mutableStateOf(false) }
    ChargingTestSummary(record)
    if (record.points.haveCurve()) ChargingPowerTrend(record.points, live = false)
    if (deleting) GalaxyText("要刪除這筆充電紀錄嗎？")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (deleting) {
            GalaxyTextButton("刪除", onDelete)
            GalaxyTextButton("取消", { deleting = false })
        } else {
            GalaxyTextButton("分享", { shareText(context, chargingRecordText(record, stamp, language)) })
            GalaxyTextButton("刪除", { deleting = true })
        }
    }
}

@Composable private fun ChargingTestSummary(result: ChargingTestResult) {
    GalaxyDivider()
    measured(result).forEach { (label, value) -> TestMetric(label, value) }
    remarks(result).forEach { GalaxyText(it, color = Muted, style = GalaxyTypography.bodySmall) }
}

/** What a test has found, as it stands on the card and in the text that is shared. */
private fun measured(result: ChargingTestResult): List<Pair<String, String>> {
    val age = result.durationMs / 1000
    val start = result.startPercent?.let { "$it%" } ?: "—"
    val end = result.endPercent?.let { "$it%" } ?: "—"
    return listOf(
        "平均功率" to power(result.average),
        "峰值功率" to power(result.peak),
        "估計淨充入能量" to (result.energyWh?.let { String.format(Locale.ROOT, "%+.3f Wh", it) } ?: "—"),
        "檢測時間" to String.format(Locale.ROOT, "%02d:%02d:%02d", age / 3600, age / 60 % 60, age % 60),
        "電量變化" to "$start → $end",
        "有效樣本" to result.samples.toString(),
    )
}
private fun remarks(result: ChargingTestResult): List<String> = listOfNotNull(
    "統計只計入有效且連續的取樣。".takeIf {
        (result.samples >= 2 && result.measuredMs == 0L) || result.measuredMs + TimePoint.CONNECTED_MS < result.durationMs
    },
    "此紀錄包含估算電壓。".takeIf { result.estimatedVoltage },
)

internal fun chargingRecordText(result: ChargingTestResult, stamp: String, language: AppLanguage): String {
    fun words(text: String) = AppText.translate(text, language)
    val colon = if (language == AppLanguage.EN) ": " else "："
    return (listOf("Galaxy Box · ${words("充電檢測")}", "${Build.MANUFACTURER} ${Build.MODEL} · $stamp") +
        measured(result).map { (label, value) -> words(label) + colon + value } +
        (listOf(NET_POWER) + remarks(result)).map(::words)).joinToString("\n")
}

/** Opens the share sheet of the system. The text leaves the app only when the person picks a target there. */
/** The value stands below its label if large letters leave no room beside it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable private fun TestMetric(label: String, value: String) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        GalaxyText(label, Modifier.alignByBaseline().padding(end = 12.dp), color = Muted)
        GalaxyText(value, Modifier.alignByBaseline(), style = GalaxyTypography.bodyMedium.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.SemiBold)
    }
}

private fun List<ChargingPoint>.haveCurve() = count { it.value != null } >= 2

/** Always the whole test from its start. */
@Composable private fun ChargingPowerTrend(points: List<ChargingPoint>, live: Boolean) {
    val end = points.last().untilMs
    GalaxyText("電池淨功率趨勢", style = GalaxyTypography.titleSmall)
    TimeSeriesChart("電池淨功率趨勢", "檢測時間 ${elapsedLabel(end)}", points, 0, end, listOf(0, end / 2, end).map(::elapsedLabel), PowerQuantity,
        GalaxyPalette.readableAccent(GalaxyPalette.telemetry.battery), { "開始後 ${elapsedLabel(it)}" }, live)
}

private const val NET_POWER = "測量電池端淨功率，與充電器輸出功率不同。"
private fun power(value: Double?) = value?.let(PowerQuantity::text) ?: "—"
private fun elapsedLabel(milliseconds: Long): String {
    val seconds = milliseconds / 1000
    return if (seconds < 3600) String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)
        else String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
}
