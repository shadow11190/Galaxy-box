package dev.galaxy.toolbox.diagnostics

import dev.galaxy.toolbox.data.BugreportParser
import dev.galaxy.toolbox.data.BatteryVendor
import dev.galaxy.toolbox.data.GpuMetrics
import dev.galaxy.toolbox.data.TemperatureFileResult
import dev.galaxy.toolbox.model.*
import org.json.JSONObject
import java.util.Locale

/**
 * [cycles] is the cycle count out of all sources in [fields], or null if none of them has one. That is an answer only if the report of the
 * battery service came whole ([reportRead]).
 */
data class PrivilegedSnapshot(val kind: ProbeKind, val atMs: Long, val fields: List<Reading>, val diagnostics: List<String>, val cycles: BatteryCycles? = null,
    val reportRead: Boolean = true)

object PrivilegedSnapshotParser {
    fun parse(payload: String, expected: ProbeKind): PrivilegedSnapshot {
        require(payload.length <= 180_000) { "診斷回應過大" }
        val json = JSONObject(payload)
        require(json.getInt("schema") == 1 && json.getString("kind") == expected.name) { "診斷回應格式不符" }
        val mode = ShizukuMode.fromUid(json.getInt("uid"))
            ?: throw IllegalArgumentException("Shizuku 回應的執行身分不支援")
        val vendor = BatteryVendor.of(json.optString("manufacturer"), json.optString("brand"))
        val shizukuSource = "Shizuku · ${mode.label} UID ${mode.uid}"
        val at = json.getLong("at"); require(at > 0) { "缺少讀取時間" }
        val array = json.getJSONArray("files")
        val allowed = ProbeContracts.files(expected, vendor).associateBy { it.path }
        require(array.length() <= allowed.size) { "節點數量不符" }
        val results = linkedMapOf<String, TemperatureFileResult>()
        repeat(array.length()) { i ->
            val item = array.getJSONObject(i); val path = item.getString("path")
            require(path in allowed && path !in results) { "未允許或重複的來源" }
            val raw = if (item.isNull("raw")) null else item.getString("raw").also { require(it.length <= 4096) }
            results[path] = TemperatureFileResult(raw, TemperatureReadStatus.valueOf(item.getString("status")))
        }
        val fields = mutableListOf<Reading>()
        val diagnostics = mutableListOf<String>()
        for ((path, result) in results) {
            val spec = allowed.getValue(path)
            if (spec.value == ProbeValue.TYPE) continue
            if (result.status != TemperatureReadStatus.OK) { diagnostics += "$path · ${result.status.title}"; continue }
            if (expected == ProbeKind.BATTERY && !results.isBattery(path)) { diagnostics += "$path · 電源類型未確認為 Battery，未採用"; continue }
            val value = format(spec.value, result.raw)
            if (value == null) { diagnostics += "$path · 格式或數值無效 · 原始值 ${result.raw?.take(160)}"; continue }
            val unit = when (spec.value) {
                ProbeValue.CHARGE_UAH -> "Linux power_supply：µAh → mAh；驅動設計值或最近滿充門檻，非本 App 實測。多電芯機型可能回報單芯或電池組，不自動倍乘。"
                ProbeValue.ENERGY_UWH -> "Linux power_supply：µWh → mWh，不與電荷容量混算。"
                ProbeValue.STATE_OF_HEALTH -> "Linux power_supply 標準百分比；為驅動回報，不以容量比自行推算，不同廠商算法不可直接比較。"
                ProbeValue.SAMSUNG_ASOC -> "Samsung ASOC 原始值，非本 App 實測 SOH。"
                ProbeValue.SAMSUNG_CYCLES -> "三星系統把累計用量除以 100 後交給驅動的完整循環次數；0 代表尚未寫入，不當作已確認零次。"
                ProbeValue.XIAOMI_RAW -> "小米系候選欄位；單位及語意未由此機型驗證，只顯示原始值。"
                ProbeValue.CYCLES -> "標準 cycle_count 回報；0 代表來源沒有可用循環資訊，不當作已確認零次。"
                ProbeValue.GPU_HZ -> "devfreq：Hz → MHz；手動快照，非目前持續頻率或 GPU 使用率。"
                ProbeValue.GPU_BUSY -> "KGSL busy / total 驅動取樣區間比，非 FPS。"
                else -> ""
            }
            fields += Reading("${spec.label} · ${if (expected == ProbeKind.BATTERY) path.split('/')[if (path.startsWith(POWER_SUPPLY)) 4 else 3] else "Shizuku"}", value,
                "$shizukuSource · ${vendor.title}\n$path", "$unit\n原始值 ${result.raw}")
        }
        var cycles: BatteryCycles? = null
        var reportRead = true
        if (expected == ProbeKind.BATTERY) {
            results.keys.map { it.substringBeforeLast('/') }.distinct().forEach { directory ->
                val type = results["$directory/type"]
                if (type?.status != TemperatureReadStatus.OK || !type.raw.equals("Battery", true)) return@forEach
                fun capacity(name: String) = results["$directory/$name"]
                    ?.takeIf { it.status == TemperatureReadStatus.OK }?.raw?.trim()?.toLongOrNull()
                    ?.takeIf { it >= 100_000 }
                val full = capacity("charge_full") ?: return@forEach
                val design = capacity("charge_full_design") ?: return@forEach
                val ratio = full.toDouble() / design * 100
                fields += Reading("容量比估計 · ${directory.substringAfterLast('/')}",
                    String.format(Locale.ROOT, "%.1f%%", ratio),
                    "$shizukuSource · $directory", "同一電池來源的滿充容量除以設計容量。")
            }
            val dump = json.getJSONObject("dump")
            var report: ParsedBatteryReport? = null
            if (dump.getString("status") == "OK") {
                val text = dump.getString("text"); require(text.length <= 48 * 1024)
                report = runCatching { BugreportParser.parseReport(text.byteInputStream(), onlyBattery = true) }.getOrNull()
                if (report == null) diagnostics += "dumpsys battery · 報告格式無法解析，保留其他可用來源"
                val cutOff = BugreportParser.wasCutOff(text)
                if (cutOff) diagnostics += "dumpsys battery · 讀取逾時"
                reportRead = report != null && !cutOff && BugreportParser.wasAnswered(text)
                report?.fields?.forEach { evidence ->
                    if (evidence.values.isNotEmpty()) fields += Reading("${evidence.key} · 系統報告", evidence.values.joinToString(" / "),
                        "$shizukuSource · dumpsys battery", evidence.note + "\n" + evidence.lines.joinToString("\n"))
                    else diagnostics += "dumpsys battery · ${evidence.key} · ${evidence.status.title}"
                }
            } else {
                reportRead = false
                diagnostics += "dumpsys battery · ${if (dump.getString("status") == "TIMEOUT") "讀取逾時" else MissingValue.FAILED}"
            }
            cycles = cycles(vendor, report, results, at, shizukuSource)
            cycles?.let { fields.add(0, BatteryPresentation.fromAdb(it)) }
        }
        return PrivilegedSnapshot(expected, at, fields, diagnostics, cycles, reportRead)
    }

    private const val POWER_SUPPLY = "/sys/class/power_supply/"
    /** A charger has files of the same names. Only power supplies say what they are; the other places belong to the battery alone. */
    private fun Map<String, TemperatureFileResult>.isBattery(path: String): Boolean = !path.startsWith(POWER_SUPPLY) ||
        this[path.substringBeforeLast('/') + "/type"]?.let { it.status == TemperatureReadStatus.OK && CycleOrigin.isBattery(path, it.raw) } == true

    /** On a Samsung phone its own counter comes first; the driver may have lost the number it was given. */
    private fun cycles(vendor: BatteryVendor, report: ParsedBatteryReport?, results: Map<String, TemperatureFileResult>, at: Long, reader: String): BatteryCycles? {
        fun reported(key: String) = report?.fields?.firstOrNull { it.key == key }?.values.orEmpty()
        val origins = (if (vendor == BatteryVendor.SAMSUNG) listOf(CycleOrigin.SAMSUNG_USAGE, CycleOrigin.SAMSUNG_DRIVER) else emptyList()) +
            CycleOrigin.REPORT + CycleOrigin.files
        return origins.firstNotNullOfOrNull { origin ->
            val raw = when (origin) {
                CycleOrigin.SAMSUNG_USAGE -> reported(BugreportParser.USAGE)
                CycleOrigin.REPORT -> reported(BugreportParser.CYCLES)
                else -> listOfNotNull(results[origin.place]?.takeIf { it.status == TemperatureReadStatus.OK && results.isBattery(origin.place) }?.raw?.trim()?.toIntOrNull())
            }
            BatteryCycles.of(origin, raw, at, reader)
        }
    }
    internal fun format(kind: ProbeValue, raw: String?): String? {
        if (kind == ProbeValue.GPU_BUSY) return GpuMetrics.busyFraction(raw)?.let { String.format(Locale.ROOT, "%.1f%%", it * 100) }
        val n = raw?.trim()?.toLongOrNull()?.takeIf { it >= 0 } ?: return null
        return when (kind) {
            ProbeValue.CHARGE_UAH -> n.takeIf { it >= 100_000 }?.let(DisplayFormat::charge)
            ProbeValue.ENERGY_UWH -> n.takeIf { it >= 100_000 }?.let(DisplayFormat::energy)
            ProbeValue.GPU_HZ -> String.format(Locale.ROOT, "%.0f MHz", n / 1_000_000.0)
            ProbeValue.SAMSUNG_ASOC -> n.takeIf { it <= 100 }?.toString()
            ProbeValue.CYCLES, ProbeValue.SAMSUNG_CYCLES -> if (n == 0L) "未提供（原始 0）" else "$n 次（來源回報）"
            ProbeValue.STATE_OF_HEALTH -> n.takeIf { it <= 100 }?.let { "$it%（驅動回報）" }
            ProbeValue.XIAOMI_RAW -> n.toString()
            else -> null
        }
    }
}
