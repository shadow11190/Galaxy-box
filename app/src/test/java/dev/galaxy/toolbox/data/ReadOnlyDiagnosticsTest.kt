package dev.galaxy.toolbox.data

import dev.galaxy.toolbox.diagnostics.*
import dev.galaxy.toolbox.model.*
import dev.galaxy.toolbox.ui.parseCpuTimeInState
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReadOnlyDiagnosticsTest {
    @Test fun cpuTimeCountersKeepZeroAndRejectMalformedRows() {
        val rows = sequenceOf("300000 0", "1200000\t45", "bad row", "1800000 -1", "600000 2 extra")
        assertEquals(listOf(1_200_000L to 45L, 300_000L to 0L), parseCpuTimeInState(rows))
    }

    private fun payload(kind: ProbeKind = ProbeKind.BATTERY, values: Map<String, String> = emptyMap(), dump: String = "", manufacturer: String = "Samsung"): JSONObject {
        val items = JSONArray()
        values.forEach { (path, raw) -> items.put(JSONObject().put("path", path).put("raw", raw).put("status", "OK")) }
        return JSONObject().put("schema", 1).put("kind", kind.name).put("uid", 2000).put("at", 1000).put("manufacturer", manufacturer).put("files", items)
            .put("dump", JSONObject().put("status", "OK").put("text", dump))
    }
    private val battery = "/sys/class/power_supply/battery"
    @Test fun batteryDataUsesContractUnitsAndDoesNotInferHealth() {
        val data = payload(values = mapOf("$battery/type" to "Battery", "$battery/charge_full_design" to "5000000",
            "$battery/charge_full" to "4850000", "$battery/energy_full_design" to "19000000",
            "$battery/batt_asoc" to "97", "$battery/battery_cycle" to "312", "$battery/cycle_count" to "0"))
        val result = PrivilegedSnapshotParser.parse(data.toString(), ProbeKind.BATTERY)
        assertEquals(8, result.fields.size)
        assertEquals("5000 mAh", result.fields.first { it.label.startsWith("設計電荷") }.value)
        assertEquals("4850 mAh", result.fields.first { it.label.startsWith("驅動回報滿充容量") }.value)
        assertEquals("19000 mWh", result.fields.first { it.label.startsWith("設計能量") }.value)
        assertEquals("312 次（來源回報）", result.fields.first { it.label.startsWith("Samsung 驅動循環次數") }.value)
        assertEquals("the answer comes first", "循環次數" to "312 次", result.fields[0].let { it.label to it.value })
        assertEquals("未提供（原始 0）", result.fields.first { it.label == "循環次數 · battery" }.value)
        assertEquals("97.0%", result.fields.single { it.label.startsWith("容量比估計") }.value)
        assertFalse(result.fields.any { it.label.contains("SOH") })
    }
    @Test fun wrongPowerSupplyTypeCannotBecomeBatteryCapacity() {
        for (type in listOf("USB", "Unknown", "")) {
            val data = payload(values = mapOf("$battery/type" to type, "$battery/charge_full_design" to "5000000"))
            assertTrue(PrivilegedSnapshotParser.parse(data.toString(), ProbeKind.BATTERY).fields.isEmpty())
        }
    }
    @Test fun missingTypeAndPermissionDeniedStayOutOfUsableRows() {
        val data = payload(values = mapOf("$battery/charge_full" to "1234"))
        val item = data.getJSONArray("files").getJSONObject(0)
        item.put("status", "PERMISSION_DENIED").put("raw", JSONObject.NULL)
        val result = PrivilegedSnapshotParser.parse(data.toString(), ProbeKind.BATTERY)
        assertTrue(result.fields.isEmpty()); assertTrue(result.diagnostics.any { it.contains("系統不允許讀取") })
    }
    @Test fun dumpAndSysfsValuesRemainSeparateInsteadOfAveragedOrOverwritten() {
        val data = payload(values = mapOf("$battery/type" to "Battery", "$battery/cycle_count" to "12"),
            dump = "Current Battery Service state:\ncycle count: 0\nmSavedBatteryAsoc: [96]\nmSavedBatteryUsage: [12345]")
        val result = PrivilegedSnapshotParser.parse(data.toString(), ProbeKind.BATTERY)
        val cycles = result.fields.filter { it.label.startsWith("循環次數 · ") }
        assertEquals(2, cycles.size)
        assertTrue(cycles.any { it.value == "12 次（來源回報）" }); assertTrue(cycles.any { it.value == "0" })
        assertTrue(result.fields.any { it.label == "Samsung ASOC · 系統報告" && it.value == "96" })
    }
    @Test fun conflictingReportValuesDoNotGetSelectedButOtherSourcesSurvive() {
        val data = payload(values = mapOf("$battery/type" to "Battery", "$battery/charge_full_design" to "5000000"),
            dump = "Current Battery Service state:\ncycle count: [4, 5]")
        val result = PrivilegedSnapshotParser.parse(data.toString(), ProbeKind.BATTERY)
        assertEquals(1, result.fields.size)
        assertTrue(result.diagnostics.any { it.contains("衝突") })
    }
    @Test fun malformedOrOversizedMetadataIsRejected() {
        val invalid = listOf(payload().put("schema", 2), payload().put("uid", 1001), payload().put("kind", "GPU"), payload().put("at", 0),
            payload(values = mapOf("/data/private" to "secret")))
        invalid.forEach { data -> assertThrows(IllegalArgumentException::class.java) { PrivilegedSnapshotParser.parse(data.toString(), ProbeKind.BATTERY) } }
        assertThrows(IllegalArgumentException::class.java) { PrivilegedSnapshotParser.parse("x".repeat(180001), ProbeKind.BATTERY) }
    }
    @Test fun shizukuRootModeIsAcceptedAndClearlySourced() {
        assertEquals(ShizukuMode.ROOT, ShizukuMode.fromUid(0))
        assertEquals(ShizukuMode.ADB, ShizukuMode.fromUid(2000))
        assertNull(ShizukuMode.fromUid(1001))
        val root = payload(values = mapOf("$battery/type" to "Battery", "$battery/cycle_count" to "8")).put("uid", 0)
        val result = PrivilegedSnapshotParser.parse(root.toString(), ProbeKind.BATTERY)
        assertTrue(result.fields.any { it.source.contains("Root UID 0") && it.value == "8 次（來源回報）" })
    }
    @Test fun duplicateSourcesAreRejected() {
        val data = payload(values = mapOf("$battery/type" to "Battery"))
        val files = data.getJSONArray("files"); files.put(files.getJSONObject(0))
        assertThrows(IllegalArgumentException::class.java) { PrivilegedSnapshotParser.parse(data.toString(), ProbeKind.BATTERY) }
    }
    @Test fun gpuZeroFrequencyAndBusyUseDifferentUnits() {
        val result = PrivilegedSnapshotParser.parse(payload(ProbeKind.GPU, mapOf(
            "/sys/class/kgsl/kgsl-3d0/devfreq/cur_freq" to "0",
            "/sys/class/kgsl/kgsl-3d0/gpubusy" to "25 100")).toString(), ProbeKind.GPU)
        assertTrue(result.fields.any { it.value == "0 MHz" }); assertTrue(result.fields.any { it.value == "25.0%" })
        assertTrue(result.fields.all { it.source.contains("Shizuku") })
    }
    @Test fun zeroUndefinedCapacityInvalidAsocAndNegativeValuesAreNotInvented() {
        assertNull(PrivilegedSnapshotParser.format(ProbeValue.CHARGE_UAH, "0"))
        assertNull(PrivilegedSnapshotParser.format(ProbeValue.SAMSUNG_ASOC, "101"))
        assertEquals("0", PrivilegedSnapshotParser.format(ProbeValue.SAMSUNG_ASOC, "0"))
        assertNull(PrivilegedSnapshotParser.format(ProbeValue.GPU_BUSY, "1 0"))
        assertNull(PrivilegedSnapshotParser.format(ProbeValue.CYCLES, "-1"))
        assertNull(PrivilegedSnapshotParser.format(ProbeValue.CHARGE_UAH, "999999999999999999999999"))
    }
    @Test fun supportedOperationsCannotSetBatteryOrRunCallerProvidedCommands() {
        assertEquals(listOf("/system/bin/dumpsys", "-t", "5", "battery"), ProbeContracts.batteryCommand)
        assertTrue(ProbeContracts.batteryFiles.all { it.path.startsWith("/sys/class/power_supply/") || it.path == "/sys/class/oplus_chg/battery/battery_cc" })
        assertTrue(ProbeContracts.gpuFiles.all { it.path.startsWith("/sys/class/kgsl/kgsl-3d0/") })
        assertFalse(ProbeContracts.batteryFiles.any { it.path.endsWith("batt_full_capacity") })
    }
    @Test fun unavailableRowsDisappearButTheCycleCountStays() {
        val readings = listOf(Reading("SOH", null, "API"), Reading("empty", " ", "API"), BatteryPresentation.cycleCount(0, 36))
        val visible = BatteryPresentation.visible(readings)
        assertEquals("循環次數", visible.single().label)
        assertNull("zero is how Android says that there is no count", visible.single().value)
        assertNull(BatteryPresentation.cycleCount(-1, 36).value)
    }
    @Test fun missingCycleCountStaysOnThePageAndSaysWhy() {
        val old = BatteryPresentation.cycleCount(null, 33)
        assertEquals(listOf(old), BatteryPresentation.visible(listOf(old)))
        assertEquals("需要 Android 14 以上", old.shown)
        // Android itself has it since version 14, but a phone maker may have sent it before.
        assertEquals("7 次", BatteryPresentation.cycleCount(7, 33).shown)
        val silent = BatteryPresentation.cycleCount(null, 36)
        assertEquals("此裝置未提供", silent.shown)
        assertTrue(silent.detail.contains("用 ADB"))
        assertEquals("312 次", BatteryPresentation.cycleCount(312, 36).shown)
    }
    @Test fun firmwareLinkUsesOnlyValidatedLocalModelWithoutCscOrInput() {
        assertEquals("SM-S9480", FirmwareLinks.deviceModel("Samsung", "sm-s9480/DS"))
        assertEquals("https://samfw.com/firmware/SM-S9480", FirmwareLinks.catalogue("SM-S9480"))
        assertNull(FirmwareLinks.deviceModel("other", "SM-S9480"))
        assertNull(FirmwareLinks.deviceModel("Samsung", "SM-S9480/../../evil"))
        assertThrows(IllegalArgumentException::class.java) { FirmwareLinks.catalogue("SM-S9480?x=1") }
    }
    @Test fun digitalAudioKeepsChannelsIndependentAndDoesNotTreatSilenceAsMissing() {
        val left = AudioSignal.tone(0)
        assertTrue(left.indices.filter { it % 2 == 1 }.all { left[it].toInt() == 0 })
        assertTrue(left.indices.filter { it % 2 == 0 }.any { left[it].toInt() != 0 })
        val right = AudioSignal.tone(1)
        assertTrue(right.indices.filter { it % 2 == 0 }.all { right[it].toInt() == 0 })
        assertEquals(Double.NEGATIVE_INFINITY, AudioSignal.dbfs(ShortArray(20), 20)!!, 0.0)
        assertNull(AudioSignal.dbfs(ShortArray(2), 0))
        assertTrue(AudioSignal.dbfs(left, left.size)!! < 0)
    }
    @Test fun capabilitiesHideUnavailableTestsAndDoNotSplitBiometricModalitiesOrWirelessClaims() {
        val minimum = TestCatalogue.available(TestCapabilities())
        assertEquals(setOf(DeviceTest.SYSTEM, DeviceTest.BATTERY, DeviceTest.DISPLAY, DeviceTest.CHARGING), minimum.toSet())
        val full = TestCatalogue.available(TestCapabilities(true, true, true, true, true, true, true, true, true, true, true, true, true, true, true))
        assertEquals(21, full.count { it.toolGroup == null })
        assertTrue(full.contains(DeviceTest.WIFI_SCAN))
        assertFalse(minimum.contains(DeviceTest.WIFI_SCAN))
        assertEquals(1, full.count { it == DeviceTest.BIOMETRIC })
        assertTrue(full.contains(DeviceTest.STYLUS)); assertFalse(minimum.contains(DeviceTest.STYLUS))
    }
    @Test fun zeroTrafficIsDifferentFromUnsupported() {
        assertNull(ConnectionDetails.traffic(-1)); assertNotNull(ConnectionDetails.traffic(0))
    }
}
