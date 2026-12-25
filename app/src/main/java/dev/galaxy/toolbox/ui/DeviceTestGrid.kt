package dev.galaxy.toolbox.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.galaxy.toolbox.data.DeviceTestRecord
import dev.galaxy.toolbox.data.TestVerdict
import dev.galaxy.toolbox.diagnostics.DeviceTest
import dev.galaxy.toolbox.diagnostics.TestToolGroup
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/** [results] holds the newest verdict of every test, [unfinished] what an interrupted run has left over. */
internal fun LazyListScope.deviceTestGrid(tests: List<DeviceTest>, results: Map<DeviceTest, DeviceTestRecord>, unfinished: List<DeviceTest>,
    onOpen: (List<DeviceTest>) -> Unit) {
    val checks = tests.filter { it.toolGroup == null }
    val left = checks.filter { it in unfinished }
    val skipped = results.values.count { it.verdict == TestVerdict.SKIPPED }
    val judged = results.size - skipped
    item(key = "tests-introduction", contentType = "introduction") {
        InfoCard("裝置檢查") {
            GalaxyText("只顯示裝置宣告或可辨識的功能。每項結果由你確認；不是三星官方認證。", color = Muted, style = GalaxyTypography.bodySmall)
            val whole = Modifier.widthIn(max = 480.dp).fillMaxWidth()
            if (left.isNotEmpty() && left.size < checks.size) {
                GalaxyPrimaryTextButton("繼續未完成的 ${left.size} 項", { onOpen(left) }, whole)
                GalaxyOutlinedButton("逐項檢查全部 ${checks.size} 項", { onOpen(checks) }, whole)
            } else GalaxyPrimaryTextButton("逐項檢查全部 ${checks.size} 項", { onOpen(checks) }, whole, enabled = checks.isNotEmpty())
            if (results.isNotEmpty()) GalaxyText(listOfNotNull("已記錄 $judged 項手動判讀結果", if (skipped > 0) "略過 $skipped 項" else null).joinToString(" · "),
                color = Mint, style = GalaxyTypography.bodySmall)
        }
    }
    // Rows adapt to available width/font scale; every tile remains at least 48 dp tall.
    item(key = "tests-grid", contentType = "test-grid") {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val gap = LocalAppDesignTokens.current.sectionGap
            val fontScale = LocalDensity.current.fontScale
            val columns = PageColumns.tiles(maxWidth, gap, fontScale, least = if (maxWidth < 330.dp || fontScale > 1.3f) 2 else 3)
            Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                checks.chunked(columns).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        row.forEach { test ->
                            AppCard(onClick = { onOpen(listOf(test)) }, modifier = Modifier.weight(1f)) {
                                Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(9.dp)) {
                                    GalaxyText(test.mark, Modifier.background(Mint.copy(alpha = .1f), GalaxyShapes.small).padding(10.dp), color = Mint,
                                        style = GalaxyTypography.labelLarge, fontWeight = FontWeight.Bold)
                                    GalaxyText(test.title, textAlign = TextAlign.Center, style = GalaxyTypography.bodyMedium, minLines = 2)
                                    results[test]?.let { LatestVerdict(it) }
                                }
                            }
                        }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
    TestToolGroup.entries.forEach { group ->
        val tools = tests.filter { it.toolGroup == group }
        if (tools.isNotEmpty()) item(key = "tools-${group.name}", contentType = "diagnostic-tools") {
            InfoCard(group.title) {
                tools.forEachIndexed { index, tool ->
                    if (index > 0) GalaxyDivider()
                    GalaxyTextButton(onClick = { onOpen(listOf(tool)) }, modifier = Modifier.fillMaxWidth()) {
                        GalaxyText(tool.title, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}

/** With its date, because a verdict stays here for months and the phone may have changed since. */
@Composable private fun LatestVerdict(record: DeviceTestRecord) {
    val locale = Locale.forLanguageTag(LocalAppLanguage.current.key)
    val date = remember(record.time, locale) { DateFormat.getDateInstance(DateFormat.SHORT, locale).format(Date(record.time)) }
    GalaxyText(record.verdict.label, color = if (record.verdict == TestVerdict.PROBLEM) GalaxyPalette.error else Muted,
        style = GalaxyTypography.labelSmall, textAlign = TextAlign.Center)
    GalaxyText(date, color = Muted, style = GalaxyTypography.labelSmall, textAlign = TextAlign.Center)
}
