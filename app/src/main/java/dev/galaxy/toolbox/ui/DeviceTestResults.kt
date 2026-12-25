package dev.galaxy.toolbox.ui

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.galaxy.toolbox.data.DeviceTestHistory
import dev.galaxy.toolbox.data.DeviceTestRecord
import dev.galaxy.toolbox.data.TestVerdict
import dev.galaxy.toolbox.diagnostics.DeviceTest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

/** Verdicts of the device tests and the rest of an interrupted run. Every change is written down at once. */
@Stable internal class DeviceTestResults(private val history: DeviceTestHistory, private val version: String,
    private val now: () -> Long = System::currentTimeMillis) {
    /** Newest first. */
    var records by mutableStateOf(history.read())
        private set
    var unfinished by mutableStateOf(history.unfinished)
        private set
    /** The newest verdict of every test. */
    val latest: Map<DeviceTest, DeviceTestRecord> get() = records.distinctBy { it.test }.associateBy { it.test }

    /** A run through several tests can be continued later; a single test starts none. */
    fun begin(tests: List<DeviceTest>) { if (tests.size > 1) keepUnfinished(tests) }

    fun record(test: DeviceTest, verdict: TestVerdict) {
        records = (listOf(DeviceTestRecord(test, verdict, now(), Build.MODEL, version)) + records).take(200)
        history.save(records)
        if (test in unfinished) keepUnfinished(unfinished - test)
    }

    fun clear() {
        records = emptyList()
        history.save(records)
        keepUnfinished(emptyList())
    }

    private fun keepUnfinished(tests: List<DeviceTest>) {
        unfinished = tests
        history.unfinished = tests
    }
}

@Composable internal fun rememberDeviceTestResults(): DeviceTestResults {
    val context = LocalContext.current
    return remember {
        @Suppress("DEPRECATION")
        val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "—"
        DeviceTestResults(DeviceTestHistory(context), version)
    }
}

/** Verdicts of one day on one phone with one version of the app, newest first. */
internal class DeviceTestDay(val title: String, val entries: List<Pair<String, DeviceTestRecord>>)

internal fun deviceTestDays(records: List<DeviceTestRecord>, locale: Locale): List<DeviceTestDay> {
    val day = DateFormat.getDateInstance(DateFormat.LONG, locale)
    val time = DateFormat.getTimeInstance(DateFormat.SHORT, locale)
    return records.groupBy { "${day.format(Date(it.time))} · ${it.model} · Galaxy Box ${it.version}" }
        .map { (title, items) -> DeviceTestDay(title, items.map { time.format(Date(it.time)) to it }) }
}

/** Plain text for the clipboard and for the exported file. */
internal fun deviceTestSummary(days: List<DeviceTestDay>, translate: (String) -> String): String = buildString {
    appendLine(translate("Galaxy Box 手動檢測"))
    appendLine(translate("使用者手動觀察，非官方認證"))
    days.forEach { day ->
        appendLine()
        appendLine(day.title)
        day.entries.forEach { (time, record) -> appendLine("$time  ${translate(record.test.title)}: ${translate(record.verdict.label)}") }
    }
}.trimEnd()

@Composable internal fun DeviceTestResultCard(records: List<DeviceTestRecord>, onClear: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val language = LocalAppLanguage.current
    val days = remember(records, language) { deviceTestDays(records, Locale.forLanguageTag(language.key)) }
    var earlier by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    fun translate(text: String) = AppText.translate(text, language)
    fun summary() = deviceTestSummary(days, ::translate)
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) {
            val text = summary()
            scope.launch {
                busy = true
                failed = false
                message = try {
                    withContext(Dispatchers.IO) {
                        checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).bufferedWriter(Charsets.UTF_8).use { it.write(text) }
                    }
                    "已儲存至你選取的位置。"
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { failed = true; "匯出失敗；請選擇另一個儲存位置後重試。" }
                finally { busy = false }
            }
        }
    }
    InfoCard("手動檢查紀錄") {
        (if (earlier) days else days.take(1)).forEachIndexed { index, day ->
            if (index > 0) GalaxyDivider()
            GalaxyText(day.title, color = Muted, style = GalaxyTypography.bodySmall)
            day.entries.forEach { (time, record) ->
                GalaxyText("$time · ${translate(record.test.title)} · ${translate(record.verdict.label)}",
                    color = if (record.verdict == TestVerdict.PROBLEM) GalaxyPalette.error else GalaxyPalette.onSurface)
            }
        }
        if (days.size > 1) GalaxyTextButton(if (earlier) "收合較早的紀錄" else "查看較早的紀錄", { earlier = !earlier })
        GalaxyTextButton("複製手動檢測摘要", { copyText(context, "Galaxy Box 手動檢測", summary()) })
        GalaxyTextButton(if (busy) "匯出中…" else "匯出成文字檔", {
            val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT))
            message = null
            runCatching { export.launch("Galaxy-Box-tests-$stamp.txt") }.onFailure { failed = true; message = "這台手機沒有可以儲存檔案的 App。" }
        }, enabled = !busy)
        GalaxyTextButton("清除全部紀錄", onClear)
        message?.let { GalaxyText(it, color = if (failed) GalaxyPalette.error else Mint, style = GalaxyTypography.bodySmall) }
    }
}

/** Has to stand beside the pages, not in the card: the classic dialog covers the page it belongs to, and the card disappears with the results. */
@Composable internal fun ClearDeviceTestsDialog(show: Boolean, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AppDialog(show, "清除全部檢查紀錄？", onDismiss) {
        GalaxyText("所有日期的判讀結果都會刪除，無法復原。")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GalaxyTextButton("取消", onDismiss)
            GalaxyPrimaryTextButton("清除", onConfirm)
        }
    }
}
