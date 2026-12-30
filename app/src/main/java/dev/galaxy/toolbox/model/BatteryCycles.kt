package dev.galaxy.toolbox.model

/** Where a cycle count can come from when the battery broadcast has none. [perCycle]: how much of the raw number makes one cycle. */
enum class CycleOrigin(val place: String, val perCycle: Int = 1) {
    /**
     * Percentage points discharged since the battery was new. Samsung's own battery service divides them by 100 and hands the result to the
     * driver as the cycle count. The numbers come from /efs, so they outlive a restart and a reset of the phone.
     */
    SAMSUNG_USAGE("dumpsys battery · mSavedBatteryUsage", 100),
    /** What the battery service handed to the driver. It can be 0 or -1 while the number above is right. */
    SAMSUNG_DRIVER("/sys/class/power_supply/battery/battery_cycle"),
    REPORT("dumpsys battery"),
    BATTERY_DRIVER("/sys/class/power_supply/battery/cycle_count"),
    BMS_DRIVER("/sys/class/power_supply/bms/cycle_count"),
    OPLUS_DRIVER("/sys/class/oplus_chg/battery/battery_cc");

    companion object {
        /** Files of the driver with whole cycles. Few phones let an app read them, some let the ADB shell. */
        val files = listOf(BATTERY_DRIVER, BMS_DRIVER, OPLUS_DRIVER)

        /**
         * [type]: what the power supply with the file [path] says it is; a charger can have a counter too. Qualcomm's fuel gauge calls itself
         * BMS instead of Battery. Its cycles are those of the battery, but its capacities are not always, so this is only for the cycles.
         */
        fun isBattery(path: String, type: String?): Boolean = type.equals("Battery", true) || path == BMS_DRIVER.place && type.equals("BMS", true)
    }
}

/** A cycle count that did not come from the broadcast. [raw] has several numbers if the phone lists several and they differ. */
data class BatteryCycles(val origin: CycleOrigin, val raw: List<Int>, val atMs: Long, val reader: String = "") {
    private val counts = raw.map { it / origin.perCycle }.distinct()
    val text: String get() = if (counts.all { it == 0 }) "不到 1 次" else "${counts.joinToString(" / ")} 次"

    companion object {
        /** More than any phone battery survives; such a number has another unit or is a placeholder. */
        const val MOST = 10_000

        /** Zero is how drivers and Android say that they have no count, and Samsung's service starts at 1 when nothing is stored. */
        fun of(origin: CycleOrigin, raw: List<Int>, atMs: Long, reader: String = ""): BatteryCycles? {
            val used = raw.filter { it >= if (origin.perCycle > 1) 2 else 1 }.distinct()
            return if (used.isEmpty() || used.any { it / origin.perCycle > MOST }) null else BatteryCycles(origin, used, atMs, reader)
        }
    }
}
