package dev.galaxy.toolbox.data

import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import android.os.Build
import dev.galaxy.toolbox.ToolboxViewModel
import dev.galaxy.toolbox.diagnostics.PrivilegedSnapshot
import dev.galaxy.toolbox.diagnostics.PrivilegedSnapshotParser
import dev.galaxy.toolbox.diagnostics.ProbeKind
import dev.galaxy.toolbox.model.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import java.io.ByteArrayInputStream
import java.io.InputStream

@RunWith(RobolectricTestRunner::class) @Config(sdk = [34])
class BatteryCyclesTest {
    private val app: Context get() = RuntimeEnvironment.getApplication()
    private val maker = Build.MANUFACTURER
    @After fun restore() = ReflectionHelpers.setStaticField(Build::class.java, "MANUFACTURER", maker)

    /** An answer in the form that Samsung's battery service gives it, with a headline as some models write between their logs. The values are made up. */
    private val samsungReport = """
        Current Battery Service state:
          AC powered: false
          level: 76
          technology: Li-ion
        ------ Battery log ------
          mSavedBatteryBeginningDate: 0
        BatteryInfoBackUp
          mSavedBatteryAsoc: 100
          mSavedBatteryMaxTemp: 400
          mSavedBatteryMaxCurrent: 3000
          mSavedBatteryUsage: 23456
          mSavedFullStatusDuration: -1
          mSavedBatteryBsoh: 95.000
          FEATURE_SAVE_BATTERY_CYCLE: true
    """.trimIndent()
    private val supply = "/sys/class/power_supply/battery"

    private fun read(dump: String?, files: Map<String, String> = emptyMap(), manufacturer: String = "samsung"): PrivilegedSnapshot {
        val items = JSONArray()
        files.forEach { (path, raw) -> items.put(JSONObject().put("path", path).put("raw", raw).put("status", "OK")) }
        return PrivilegedSnapshotParser.parse(JSONObject().put("schema", 1).put("kind", "BATTERY").put("uid", 2000).put("at", 5000)
            .put("manufacturer", manufacturer).put("files", items)
            .put("dump", if (dump == null) JSONObject().put("status", "UNAVAILABLE") else JSONObject().put("status", "OK")
                .put("text", BugreportParser.usableLines(dump.byteInputStream(), 48 * 1024))).toString(), ProbeKind.BATTERY)
    }
    private fun usage(raw: String) = read("Current Battery Service state:\n  mSavedBatteryUsage: $raw").cycles?.text

    @Test fun samsungUsageInHundredthsBecomesCycles() {
        val result = read(samsungReport)
        assertEquals("234 次", result.cycles?.text)
        assertEquals(CycleOrigin.SAMSUNG_USAGE, result.cycles?.origin)
        val answer = result.fields[0]
        assertEquals("循環次數" to "234 次", answer.label to answer.value)
        assertEquals("三星累計用量 23456 ÷ 100，捨去小數。", answer.detail)
        assertEquals("Shizuku · ADB UID 2000\ndumpsys battery · mSavedBatteryUsage", answer.source)
        assertTrue("the raw number stays next to it", result.fields.any { it.label.startsWith("Samsung 使用量原始值") && it.value == "23456" })
    }

    @Test fun everyWayTheNumberIsWritten() {
        assertEquals("415 次", usage("[41548]"))
        assertEquals("415 次", usage("[41548, -1]"))
        assertEquals("a pair that agrees", "415 次", usage("[41548, 41548]"))
        assertEquals("a pair that does not is shown side by side, never added", "590 / 588 次", usage("[59000, 58800]"))
        assertEquals("4 次", usage("409"))
        assertEquals("不到 1 次", usage("57"))
        // Samsung's service starts at 1 when it has nothing stored.
        for (nothing in listOf("1", "0", "-1", "[-1]", "[unsupported]", "unsupported", "", "abc", "[123,]", "99999999999")) assertNull(nothing, usage(nothing))
        val odd = read("Current Battery Service state:\nmSavedBatteryUsage: 1249900")
        assertNull("12499 cycles is no battery", odd.cycles)
        assertTrue("but the number is not kept back", odd.fields.any { it.value == "1249900" })
    }

    @Test fun ofSeveralReadingsTheHighestIsTheLatest() {
        val text = "Current Battery Service state:\nmSavedBatteryUsage: [41200]\nmSavedBatteryUsage: [41548]\nmSavedBatteryUsage: -1\nmSavedBatteryUsage: [300]"
        assertEquals("415 次", read(text).cycles?.text)
    }

    @Test fun theDriverHelpsOutOnlyWhenTheCounterIsMissing() {
        fun files(cycles: String) = mapOf("$supply/type" to "Battery", "$supply/battery_cycle" to cycles)
        assertEquals("already whole cycles", "1446 次", read(null, files("1446")).cycles?.text)
        assertEquals("1446 次", read("mSavedBatteryUsage: 144680", files("0")).cycles?.text)
        assertEquals(CycleOrigin.SAMSUNG_USAGE, read("mSavedBatteryUsage: 144680", files("1400")).cycles?.origin)
        for (nothing in listOf("0", "-1", "")) assertNull(read(null, files(nothing)).cycles)
        assertNull("a charger", read(null, mapOf("$supply/type" to "USB", "$supply/battery_cycle" to "1446")).cycles)
    }

    @Test fun aReportThatIsNotWholeIsNoProofThatThereIsNoCount() {
        assertTrue(read("Current Battery Service state:\n  level: 50").reportRead)
        assertFalse("not handed over", read(null).reportRead)
        // The service has failed or is gone; dumpsys says so in words of its own and ends with 0 as well.
        for (failed in listOf("", "Can't find service: battery", "Error dumping service info: (Unknown error -2147483646) battery")) assertFalse(failed, read(failed).reportRead)
        // As dumpsys writes it; it still ends with 0.
        val expired = "\n*** SERVICE 'battery' DUMP TIMEOUT (5000ms) EXPIRED ***\n\n"
        val cut = read("Current Battery Service state:\n  level: 50$expired")
        assertNull(cut.cycles); assertFalse(cut.reportRead)
        assertTrue(cut.diagnostics.toString(), "dumpsys battery · 讀取逾時" in cut.diagnostics)
        assertEquals("what came before that is still right", "234 次", read(samsungReport + expired).cycles?.text)
    }

    @Test fun qualcommsGaugeCountsForTheBattery() {
        val gauge = "/sys/class/power_supply/bms"
        val result = read(null, mapOf("$gauge/type" to "BMS", "$gauge/cycle_count" to "212", "$gauge/charge_full" to "4400000"), "Xiaomi")
        assertEquals("212 次", result.cycles?.text)
        assertTrue("its capacity is not taken for that of the battery", result.fields.none { "容量" in it.label })
        assertEquals("212 次", CycleFiles(Files(mutableMapOf("$gauge/type" to ok("BMS"), "$gauge/cycle_count" to ok("212")))) { 0 }.read(1)?.text)
        assertNull("only there", read(null, mapOf("$supply/type" to "BMS", "$supply/cycle_count" to "212"), "Xiaomi").cycles)
    }

    @Test fun otherPhonesUseTheirOwnSources() {
        val driver = mapOf("$supply/type" to "Battery", "$supply/cycle_count" to "87")
        assertEquals("87 次", read("Current Battery Service state:\n  level: 50", driver, "Google").cycles?.text)
        assertEquals("91 次", read("Current Battery Service state:\n  cycle count: 91", driver, "Google").cycles?.text)
        assertEquals("640 次", read(null, mapOf("/sys/class/oplus_chg/battery/battery_cc" to "640"), "OnePlus").cycles?.text)
        assertNull("the unit of this one is not known", read(null, mapOf("$supply/type" to "Battery", "$supply/battery_cycle" to "12345"), "Xiaomi").cycles)
        assertNull("this counter is Samsung's", read("mSavedBatteryUsage: 23456", manufacturer = "Google").cycles)
    }

    @Test fun longLogsDoNotGetInTheWay() {
        val log = (1..60_000).joinToString("\n") { "12-24 08:$it battery level changed, a line as Samsung writes them by the thousand" }
        val text = "  level: 50\n$log\n${"x".repeat(40_000)}\n  mSavedBatteryUsage: [41548]\n$log"
        val limit = 48 * 1024
        assertTrue(text.length > 6_000_000)
        val kept = BugreportParser.usableLines(text.byteInputStream(), limit)
        assertEquals("level: 50\nmSavedBatteryUsage: [41548]\n", kept)
        val field = BugreportParser.parseReport(kept.byteInputStream(), onlyBattery = true).fields.single { it.key == BugreportParser.USAGE }
        assertEquals(41548, field.value)
        assertEquals("mSavedBatteryUsage: [41548]", field.lines.single())
    }

    @Test fun theReportIsReadToItsEndEvenWhenThereIsNoRoomLeft() {
        var rest = 0
        val input = object : InputStream() {
            private val data = ByteArrayInputStream((10_000 until 15_000).joinToString("") { "mSavedBatteryUsage: [$it]\n" }.toByteArray())
            override fun read() = data.read().also { rest = data.available() }
            override fun read(b: ByteArray, off: Int, len: Int) = data.read(b, off, len).also { rest = data.available() }
        }
        val kept = BugreportParser.usableLines(input, 100)
        assertTrue(kept.length <= 100); assertEquals(0, rest)
        assertEquals("whole lines only", 3, kept.trim().lines().size)
    }

    @Test fun whatThePhoneSaysItselfComesFirst() {
        val adb = BatteryCycles.of(CycleOrigin.SAMSUNG_USAGE, listOf(41548), 5000, "Shizuku · ADB UID 2000")
        val file = BatteryCycles.of(CycleOrigin.BATTERY_DRIVER, listOf(77), 5000)
        val direct = BatteryPresentation.cycleCount(46, 37, false, file, adb)
        assertEquals("46 次", direct.value); assertFalse(BatteryPresentation.needsAdb(direct))
        val driver = BatteryPresentation.cycleCount(0, 33, false, file, adb)
        assertEquals("77 次", driver.value); assertFalse(BatteryPresentation.needsAdb(driver))
        assertEquals(ReadingReliability.DRIVER, driver.reliability)
        for (none in listOf(null, 0, -1, 65_535)) {
            val stored = BatteryPresentation.cycleCount(none, 36, true, null, adb) { "12/30 13:20" }
            assertEquals("415 次", stored.value); assertTrue(BatteryPresentation.needsAdb(stored))
            assertEquals("透過 ADB 讀取 · 12/30 13:20\n三星累計用量 41548 ÷ 100，捨去小數。", stored.detail)
            val samsung = BatteryPresentation.cycleCount(none, 33, true)
            assertEquals("需要用 ADB 讀取", samsung.shown); assertTrue(BatteryPresentation.needsAdb(samsung))
        }
        assertEquals("需要 Android 14 以上", BatteryPresentation.cycleCount(null, 33).shown)
        assertEquals("此裝置未提供", BatteryPresentation.cycleCount(0, 34).shown)
        assertFalse(BatteryPresentation.needsAdb(Reading("電壓", null, "x")))
        val root = BatteryPresentation.cycleCount(0, 36, true, null, adb!!.copy(reader = "Shizuku · Root UID 0")) { "12/30 13:20" }
        assertEquals("透過 Root 讀取 · 12/30 13:20", root.detail.lines()[0])
    }

    @Test fun anOlderSampleDoesNotTakeTheNewCountAway() {
        fun row(raw: Int, at: Long) = BatteryPresentation.cycleCount(0, 36, true, null, BatteryCycles.of(CycleOrigin.SAMSUNG_USAGE, listOf(raw), at, "Shizuku · ADB UID 2000"))
        val level = Reading("電量", "50%", "x"); val none = BatteryPresentation.cycleCount(0, 36, true); val direct = BatteryPresentation.cycleCount(46, 36)
        val old = row(41000, 5000); val new = row(41548, 9000)
        fun shown(sample: Reading, before: Reading?) = BatteryPresentation.withLatestCycles(listOf(level, sample), listOfNotNull(level, before))
        assertEquals(listOf(level, new), shown(old, new)); assertEquals(listOf(level, new), shown(none, new))
        assertEquals(listOf(level, new), shown(new, old)); assertEquals(listOf(level, old), shown(old, none)); assertEquals(listOf(level, old), shown(old, null))
        assertEquals("the phone itself has the last word", listOf(level, direct), shown(direct, new))
    }

    @Test fun theLastReadThroughAdbIsKept() {
        val store = BatteryCycleStore(app)
        assertNull(store.read())
        val pair = BatteryCycles.of(CycleOrigin.SAMSUNG_USAGE, listOf(59000, 58800), 5000, "Shizuku · ADB UID 2000")!!
        store.write(pair)
        assertEquals(pair, BatteryCycleStore(app).read())
        app.getSharedPreferences("battery_cycles", 0).edit().putString("origin", "SOMETHING_ELSE").commit()
        assertNull(store.read())
        app.getSharedPreferences("battery_cycles", 0).edit().putInt("raw", 3).commit()
        assertNull("a file from somewhere else", store.read())
        assertNull(store.triedAtMs)
        store.triedAtMs = 7000
        assertEquals("known after a restart of the app", 7000L, BatteryCycleStore(app).triedAtMs)
        store.triedAtMs = null
        assertNull(store.triedAtMs)
    }

    private class Files(val content: MutableMap<String, TemperatureFileResult>) : TemperatureFiles {
        val asked = mutableListOf<String>()
        override fun read(path: String) = content[path].also { asked += path } ?: TemperatureFileResult(null, TemperatureReadStatus.NOT_FOUND)
        override fun list(path: String) = TemperatureDirectoryResult(emptyList(), TemperatureReadStatus.NOT_FOUND)
        override fun canonical(path: String) = path
    }
    private fun ok(raw: String) = TemperatureFileResult(raw, TemperatureReadStatus.OK)

    @Test fun refusedFilesAreNotTriedAgainAndOpenOnesNotTooOften() {
        var clock = 0L
        val files = Files(mutableMapOf("$supply/type" to ok("Battery"), "$supply/cycle_count" to TemperatureFileResult(null, TemperatureReadStatus.PERMISSION_DENIED),
            "/sys/class/power_supply/bms/type" to ok("Battery"), "/sys/class/power_supply/bms/cycle_count" to ok("120")))
        val cycles = CycleFiles(files) { clock }
        assertEquals("120 次", cycles.read(1)?.text)
        val first = files.asked.size
        clock = 599_999; files.content["/sys/class/power_supply/bms/cycle_count"] = ok("121")
        assertEquals("120 次", cycles.read(2)?.text); assertEquals(first, files.asked.size)
        clock = 600_000
        assertEquals("121 次", cycles.read(3)?.text)
        assertEquals("refused the first time", 1, files.asked.count { it == "$supply/cycle_count" })
        val closed = Files(mutableMapOf())
        val none = CycleFiles(closed) { clock }
        repeat(3) { assertNull(none.read(1)); clock += 600_000 }
        assertEquals("one try for each", 3, closed.asked.size)
        val charger = CycleFiles(Files(mutableMapOf("$supply/type" to ok("USB"), "$supply/cycle_count" to ok("9")))) { clock }
        assertNull(charger.read(1))
        val empty = CycleFiles(Files(mutableMapOf("$supply/type" to ok("Battery"), "$supply/cycle_count" to ok("0")))) { clock }
        assertNull("zero is no count", empty.read(1))
    }

    /** The complete way from the battery broadcast to the row on the page. */
    private fun row(sent: Int?): Reading {
        @Suppress("DEPRECATION") app.sendStickyBroadcast(Intent(Intent.ACTION_BATTERY_CHANGED).putExtra(BatteryManager.EXTRA_LEVEL, 50).putExtra(BatteryManager.EXTRA_SCALE, 100)
            .apply { sent?.let { putExtra("android.os.extra.CYCLE_COUNT", it) } })
        val battery = HardwareRepository(app).sample(includeGpu = false).battery
        assertEquals("right below the charge", listOf("電量", "循環次數"), battery.take(2).map { it.label })
        return battery[1]
    }
    @Test fun phonesThatReportTheCountShowItWithoutAdb() {
        ReflectionHelpers.setStaticField(Build::class.java, "MANUFACTURER", "Xiaomi")
        val row = row(46)
        assertEquals("46 次", row.value); assertFalse(BatteryPresentation.needsAdb(row))
    }
    @Test @Config(sdk = [26]) fun phonesThatReportItBeforeAndroid14AreBelieved() = assertEquals("46 次", row(46).value)
    @Test @Config(sdk = [26]) fun olderPhonesWithoutItSayWhy() = assertEquals("需要 Android 14 以上", row(null).shown)
    @Test fun samsungPhonesAnswerZeroAndShowWhatAdbHasRead() {
        ReflectionHelpers.setStaticField(Build::class.java, "MANUFACTURER", "samsung")
        assertEquals("需要用 ADB 讀取", row(0).shown)
        val kept = HardwareRepository(app).keepCycles(read(samsungReport).cycles!!)
        assertEquals("234 次", kept.value)
        val later = row(0)
        assertEquals(kept, later)
        assertTrue(later.detail, later.detail.startsWith("透過 ADB 讀取 · ") && later.detail.lines().size == 2)
    }

    @Test fun theCountIsReadByItselfOnceAnHour() {
        val hour = 3_600_000L
        val now = 100 * hour
        val samsung = BatteryPresentation.cycleCount(0, 36, true)
        fun due(row: Reading?, vararg readAt: Long?) = ToolboxViewModel.cyclesDue(row, readAt.toList(), now)
        assertTrue(due(samsung, null, null))
        assertFalse(due(samsung, now - hour + 1, null)); assertFalse(due(samsung, null, now))
        assertTrue(due(samsung, now - hour, null))
        assertTrue("the clock was set back", due(samsung, now + 5, null))
        assertFalse("the phone tells it itself", due(BatteryPresentation.cycleCount(46, 36), null, null))
        assertFalse("no sample yet", due(null, null, null))
    }
}
