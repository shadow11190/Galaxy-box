package dev.galaxy.toolbox.data

import dev.galaxy.toolbox.model.*
import java.io.InputStream
import java.io.InputStreamReader

/** Reads the battery fields from the text of `dumpsys battery`. Values outside a battery section are never used. */
object BugreportParser {
    private const val MAX_LINE = 16 * 1024

    fun parseReport(input: InputStream): ParsedBatteryReport = Scanner().apply { scan(input) }.result()

    private class Scanner {
        private class Field {
            val values = linkedSetOf<Int>()
            val statuses = mutableSetOf<ImportedFieldStatus>()
            val lines = linkedSetOf<String>()
        }
        private val candidates = linkedMapOf<String, Field>()
        private var skippedLines = 0
        private var batterySections = 0
        private var outsideFields = 0
        private var omittedLines = 0
        private val patterns = listOf(
            "循環次數" to Regex("^\\s*(?:cycle\\s+count|cycle_count|mCycleCount|batteryCycleCount)\\s*[:=]\\s*(.*?)\\s*$", RegexOption.IGNORE_CASE),
            "Samsung ASOC" to Regex("^\\s*mSavedBatteryAsoc\\s*[:=]\\s*(.*?)\\s*$", RegexOption.IGNORE_CASE),
            "Samsung 使用量原始值" to Regex("^\\s*mSavedBatteryUsage\\s*[:=]\\s*(.*?)\\s*$", RegexOption.IGNORE_CASE)
        )
        private val serviceHeader = Regex("^(?:-+\\s*)?DUMP\\s+OF\\s+SERVICE\\s+(?:(?:CRITICAL|HIGH|NORMAL|DEFAULT)\\s+)?([^:\\s]+)\\s*:", RegexOption.IGNORE_CASE)
        private val currentBatteryHeader = Regex("^Current\\s+Battery\\s+Service\\s+state\\s*:\\s*$", RegexOption.IGNORE_CASE)
        private val backupHeader = Regex("^(?:\\[[^\\]\\r\\n]{1,80}])?\\s*BatteryInfoBackUp\\s*:?\\s*$", RegexOption.IGNORE_CASE)
        private val otherHeader = Regex("^[-=]{3,}\\s*[A-Za-z\\[].*[-=]{3,}$")
        private val integer = Regex("[+-]?\\d+")
        private fun record(key: String, raw: String, line: String) {
            val field = candidates.getOrPut(key) { Field() }
            if (field.lines.size < 16) field.lines += line else omittedLines++
            fun keepImportantLine() {
                if (line !in field.lines) {
                    field.lines.lastOrNull()?.let(field.lines::remove)
                    field.lines += line
                }
            }
            fun mark(status: ImportedFieldStatus) {
                if (field.statuses.add(status)) keepImportantLine()
            }
            if (raw.lowercase(java.util.Locale.ROOT) in setOf("null", "unsupported", "not supported", "n/a")) {
                mark(ImportedFieldStatus.UNSUPPORTED); return
            }
            val tokens = if (raw.startsWith('[') && raw.endsWith(']')) raw.substring(1, raw.length - 1).split(',').map(String::trim)
                else listOf(raw.trim())
            if (tokens.isEmpty() || tokens.size > 16 || tokens.any { !integer.matches(it) }) {
                mark(ImportedFieldStatus.INVALID); return
            }
            tokens.forEach { token ->
                val value = token.toIntOrNull()
                if (value == null || value < 0 || key == "Samsung ASOC" && value !in 0..100) {
                    mark(ImportedFieldStatus.INVALID)
                } else {
                    mark(ImportedFieldStatus.FOUND)
                    // Two different values establish a conflict; retaining more is unnecessary.
                    if (field.values.size < 2 && field.values.add(value)) keepImportantLine()
                }
            }
        }
        fun scan(stream: InputStream) {
            var section: String? = null
            var otherService = false
            var lineNumber = 0L
            val reader = InputStreamReader(stream, Charsets.UTF_8)
            val buffer = CharArray(32 * 1024)
            val line = StringBuilder()
            var skipping = false
            fun process() {
                val text = line.toString().trim().trimStart('\uFEFF').trim()
                val service = serviceHeader.find(text)?.groupValues?.get(1)
                if (service != null) {
                    otherService = !service.equals("battery", true)
                    section = if (otherService) null else "battery 服務"
                    if (section != null) batterySections++
                } else if (otherHeader.matches(text)) {
                    section = null; otherService = false
                } else if (!otherService && (currentBatteryHeader.matches(text) || backupHeader.matches(text))) {
                    if (section == null) batterySections++
                    section = if (currentBatteryHeader.matches(text)) "Current Battery Service state" else "BatteryInfoBackUp"
                }
                patterns.forEach { (key, regex) ->
                    val match = regex.matchEntire(text)
                    if (match != null) {
                        if (section == null) outsideFields++
                        else record(key, match.groupValues[1], "[系統電池報告:$lineNumber · $section] $text")
                    }
                }
                line.setLength(0)
            }
            while (true) {
                val count = reader.read(buffer)
                if (count < 0) break
                for (i in 0 until count) {
                    val c = buffer[i]
                    if (c == '\n') {
                        lineNumber++
                        if (!skipping) process()
                        line.setLength(0); skipping = false
                    } else if (c != '\r' && !skipping) {
                        if (line.length >= MAX_LINE) {
                            require(section == null) { "電池區段含超長行，已停止；未輸出不完整數據" }
                            skipping = true; skippedLines++; line.setLength(0)
                        } else line.append(c)
                    }
                }
            }
            if (!skipping && line.isNotEmpty()) { lineNumber++; process() }
        }
        fun result(): ParsedBatteryReport {
            val fields = listOf("循環次數", "Samsung ASOC", "Samsung 使用量原始值").map { key ->
                val field = candidates[key]
                val invalid = field?.statuses?.any { it != ImportedFieldStatus.FOUND } == true
                val status = when {
                    field == null -> ImportedFieldStatus.MISSING
                    field.values.size > 1 || field.values.isNotEmpty() && invalid -> ImportedFieldStatus.CONFLICT
                    ImportedFieldStatus.INVALID in field.statuses -> ImportedFieldStatus.INVALID
                    ImportedFieldStatus.UNSUPPORTED in field.statuses -> ImportedFieldStatus.UNSUPPORTED
                    else -> ImportedFieldStatus.FOUND
                }
                val value = if (status == ImportedFieldStatus.FOUND) field?.values?.singleOrNull() else null
                val note = when (status) {
                    ImportedFieldStatus.MISSING -> "未在可辨識的電池區段找到此欄位。"
                    ImportedFieldStatus.UNSUPPORTED -> "來源明確回報未提供此欄位；保留原始依據。"
                    ImportedFieldStatus.INVALID -> "來源回報的格式、範圍或數值無效；保留原始依據。"
                    ImportedFieldStatus.CONFLICT -> "同欄位包含不同電池／報告值，或有效與無效回報；不選第一筆、不平均。"
                    ImportedFieldStatus.FOUND -> when (key) {
                        "Samsung ASOC" -> "Samsung 回報的 ASOC 原始值（0–100），不是本 App 實測容量健康度。"
                        "Samsung 使用量原始值" -> "廠商原始欄位；不除以 100 換算成循環次數。"
                        else -> "來源明確列出的循環次數，為報告當時的快照。"
                    }
                }
                Evidence(key, value, field?.lines?.toList().orEmpty(), note, status)
            }
            return ParsedBatteryReport(fields, ReportDiagnostics(batterySections, skippedLines, outsideFields, omittedLines))
        }
    }
}
