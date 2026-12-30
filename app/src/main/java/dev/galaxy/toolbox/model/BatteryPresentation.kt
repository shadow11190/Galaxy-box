package dev.galaxy.toolbox.model

object BatteryPresentation {
    const val CYCLES = "循環次數"
    /** Marks the values that only Shizuku can read. */
    private const val SHIZUKU = "Shizuku"
    /** People look for these, so they stay on the page and say why there is no value. */
    private val important = listOf(CYCLES, "剩餘電荷", "瞬時電流", "電壓")

    fun visible(readings: List<Reading>): List<Reading> = readings.filter { reading ->
        !reading.missing || important.any { reading.label.startsWith(it) }
    }

    /**
     * What the phone tells every app comes first; [direct] is the number from the battery broadcast. Zero there means that the driver has no
     * count, which is what Samsung phones answer. Then [file], a file of the driver, and at last [adb], the value kept from the last read
     * through ADB. [time] puts the time of that read into words.
     */
    fun cycleCount(direct: Int?, sdk: Int, samsung: Boolean = false, file: BatteryCycles? = null, adb: BatteryCycles? = null,
        time: (Long) -> String = { "" }): Reading = when {
        direct != null && direct in 1..BatteryCycles.MOST ->
            Reading(CYCLES, "$direct 次", "ACTION_BATTERY_CHANGED · CYCLE_COUNT", "系統直接回報，不需要 ADB。")
        file != null -> Reading(CYCLES, file.text, file.origin.place, "電池驅動直接回報，不需要 ADB。")
        adb != null -> fromAdb(adb).let { it.copy(readAtMs = adb.atMs, detail = (if ("Root" in adb.reader) "透過 Root 讀取 · ${time(adb.atMs)}" else "透過 ADB 讀取 · ${time(adb.atMs)}") + "\n" + it.detail) }
        samsung -> Reading(CYCLES, null, "dumpsys battery · mSavedBatteryUsage",
            "三星不把循環次數交給一般 App，要在「電池」頁用 ADB 讀取。", status = TemperatureReadStatus.NEEDS_ADB)
        else -> Reading(CYCLES, null, "ACTION_BATTERY_CHANGED · CYCLE_COUNT · Android 14+",
            "系統沒有直接回報，可在「電池」頁用 ADB 再試一次。有些手機連 ADB 也不提供。",
            status = if (sdk < 34) TemperatureReadStatus.NEEDS_NEWER_ANDROID else null, neededAndroid = 14)
    }

    fun fromAdb(cycles: BatteryCycles): Reading = Reading(CYCLES, cycles.text, "${cycles.reader}\n${cycles.origin.place}", listOfNotNull(
        when (cycles.origin) {
            CycleOrigin.SAMSUNG_USAGE -> "三星累計用量 ${cycles.raw.joinToString(" / ")} ÷ 100，捨去小數。"
            CycleOrigin.SAMSUNG_DRIVER -> "三星系統交給電池驅動的循環次數。"
            CycleOrigin.REPORT -> "系統電池報告列出的循環次數。"
            else -> "電池驅動回報的循環次數。"
        },
        "裝置列出多個不同的數值，無法確認各自對應哪個電池。".takeIf { cycles.raw.size > 1 },
    ).joinToString("\n"))

    /** The phone itself gives no count, so the way through ADB is offered next to it, also to read once more. */
    fun needsAdb(cycles: Reading): Boolean = cycles.label == CYCLES && (cycles.missing || cycles.source.startsWith(SHIZUKU))

    /** The rows of a [sample]. One that was started before the last read through ADB does not know its count yet; [shown] has it. */
    fun withLatestCycles(sample: List<Reading>, shown: List<Reading>): List<Reading> {
        val latest = shown.firstOrNull { it.readAtMs != null && needsAdb(it) } ?: return sample
        return sample.map { if (needsAdb(it) && (it.readAtMs ?: 0) < latest.readAtMs!!) latest else it }
    }
}
