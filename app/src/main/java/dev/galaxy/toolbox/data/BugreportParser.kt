package dev.galaxy.toolbox.data

import dev.galaxy.toolbox.model.*
import java.io.InputStream
import java.io.InputStreamReader

/** Reads the battery fields from the text of `dumpsys battery`. Values outside a battery section are never used. */
object BugreportParser {
    private const val MAX_LINE = 16 * 1024
    const val CYCLES = "循環次數"
    const val USAGE = "Samsung 使用量原始值"
    private val patterns = listOf(
        CYCLES to Regex("^\\s*(?:cycle\\s+count|cycle_count|mCycleCount|batteryCycleCount)\\s*[:=]\\s*(.*?)\\s*$", RegexOption.IGNORE_CASE),
        "Samsung ASOC" to Regex("^\\s*mSavedBatteryAsoc\\s*[:=]\\s*(.*?)\\s*$", RegexOption.IGNORE_CASE),
        USAGE to Regex("^\\s*mSavedBatteryUsage\\s*[:=]\\s*(.*?)\\s*$", RegexOption.IGNORE_CASE)
    )

    private val cutOff = Regex("^\\*{3} SERVICE '[^']*' DUMP TIMEOUT \\(.*\\) EXPIRED \\*{3}$")
    /** The line that dumpsys writes itself when the service was too slow. It still ends as if all had gone well. */
    fun wasCutOff(text: String): Boolean = text.lineSequence().any { cutOff.matches(it.trim()) }

    private val level = Regex("^\\s*level\\s*:\\s*\\d+\\s*$")
    /** Every answer of the battery service has the charge in it. Without that line it is only a message of dumpsys, or nothing at all. */
    fun wasAnswered(text: String): Boolean = text.lineSequence().any { level.matches(it) }

    /** [onlyBattery]: the text is the answer of the battery service and nothing else, so headlines inside it do not end the section. */
    fun parseReport(input: InputStream, onlyBattery: Boolean = false): ParsedBatteryReport = Scanner(onlyBattery).apply { scan(input) }.result()

    /**
     * Only the lines that [parseReport], [wasCutOff] and [wasAnswered] can use, each of them once. Samsung adds long logs to the answer of the battery service, too long to
     * be handed over whole. The input is read to its end in any case, because the service would wait for its reader otherwise.
     */
    fun usableLines(input: InputStream, limit: Int): String {
        val kept = linkedSetOf<String>()
        var length = 0
        val line = StringBuilder()
        fun end() {
            val text = line.toString().trim()
            if (text.length <= MAX_LINE && length + text.length + 1 <= limit && (cutOff.matches(text) || level.matches(text) || patterns.any { (_, regex) -> regex.matches(text) }) && kept.add(text)) length += text.length + 1
            line.setLength(0)
        }
        InputStreamReader(input, Charsets.UTF_8).use { reader ->
            val buffer = CharArray(8 * 1024)
            while (true) {
                val count = reader.read(buffer)
                if (count < 0) break
                // One character more than allowed is enough to know that the line is too long.
                for (i in 0 until count) if (buffer[i] == '\n') end() else if (line.length <= MAX_LINE) line.append(buffer[i])
            }
        }
        if (line.isNotEmpty()) end()
        return kept.joinToString("") { it + "\n" }
    }

    private class Scanner(private val onlyBattery: Boolean) {
        private class Field {
            val values = linkedSetOf<Int>()
            val statuses = mutableSetOf<ImportedFieldStatus>()
            val lines = linkedSetOf<String>()
            /** The highest reading of a counter so far, with one number for each battery that is listed. */
            var counter = emptyList<Int>()
        }
        private val candidates = linkedMapOf<String, Field>()
        private var skippedLines = 0
        private var batterySections = 0
        private var outsideFields = 0
        private var omittedLines = 0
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
            // This number only ever grows, so of several readings the highest is the latest. A battery that is not there is listed as -1.
            if (key == USAGE) {
                val counts = tokens.mapNotNull(String::toIntOrNull).filter { it >= 0 }.distinct()
                if (counts.isEmpty()) mark(ImportedFieldStatus.INVALID)
                else {
                    mark(ImportedFieldStatus.FOUND)
                    if (counts.max() > (field.counter.maxOrNull() ?: -1)) { field.counter = counts; keepImportantLine() }
                }
                return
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
            var section: String? = if (onlyBattery) "battery 服務" else null
            if (onlyBattery) batterySections++
            var otherService = false
            var lineNumber = 0L
            val reader = InputStreamReader(stream, Charsets.UTF_8)
            val buffer = CharArray(32 * 1024)
            val line = StringBuilder()
            var skipping = false
            fun process() {
                val text = line.toString().trim().trimStart('\uFEFF').trim()
                val service = if (onlyBattery) null else serviceHeader.find(text)?.groupValues?.get(1)
                if (onlyBattery) Unit
                else if (service != null) {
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
                        else record(key, match.groupValues[1], if (onlyBattery) text else "[系統電池報告:$lineNumber · $section] $text")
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
                            require(section == null || onlyBattery) { "電池區段含超長行，已停止；未輸出不完整數據" }
                            skipping = true; skippedLines++; line.setLength(0)
                        } else line.append(c)
                    }
                }
            }
            if (!skipping && line.isNotEmpty()) { lineNumber++; process() }
        }
        fun result(): ParsedBatteryReport {
            val fields = listOf(CYCLES, "Samsung ASOC", USAGE).map { key ->
                val field = candidates[key]
                val counter = field?.counter.orEmpty()
                val invalid = field?.statuses?.any { it != ImportedFieldStatus.FOUND } == true
                val status = when {
                    field == null -> ImportedFieldStatus.MISSING
                    counter.isNotEmpty() -> ImportedFieldStatus.FOUND
                    field.values.size > 1 || field.values.isNotEmpty() && invalid -> ImportedFieldStatus.CONFLICT
                    ImportedFieldStatus.INVALID in field.statuses -> ImportedFieldStatus.INVALID
                    ImportedFieldStatus.UNSUPPORTED in field.statuses -> ImportedFieldStatus.UNSUPPORTED
                    else -> ImportedFieldStatus.FOUND
                }
                val value = if (status == ImportedFieldStatus.FOUND) (counter.ifEmpty { field?.values.orEmpty() }).singleOrNull() else null
                val note = when (status) {
                    ImportedFieldStatus.MISSING -> "未在可辨識的電池區段找到此欄位。"
                    ImportedFieldStatus.UNSUPPORTED -> "來源明確回報未提供此欄位；保留原始依據。"
                    ImportedFieldStatus.INVALID -> "來源回報的格式、範圍或數值無效；保留原始依據。"
                    ImportedFieldStatus.CONFLICT -> "同欄位包含不同電池／報告值，或有效與無效回報；不選第一筆、不平均。"
                    ImportedFieldStatus.FOUND -> when (key) {
                        "Samsung ASOC" -> "Samsung 回報的 ASOC 原始值（0–100），不是本 App 實測容量健康度。"
                        USAGE -> "三星累計的放電百分點；每 100 點算 1 次循環。"
                        else -> "來源明確列出的循環次數，為報告當時的快照。"
                    }
                }
                Evidence(key, value, field?.lines?.toList().orEmpty(), note, status, counter.ifEmpty { listOfNotNull(value) })
            }
            return ParsedBatteryReport(fields, ReportDiagnostics(batterySections, skippedLines, outsideFields, omittedLines))
        }
    }
}
