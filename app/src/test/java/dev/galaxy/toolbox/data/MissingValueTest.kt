package dev.galaxy.toolbox.data

import dev.galaxy.toolbox.model.*
import org.junit.Assert.*
import org.junit.Test

class MissingValueTest {
    private class FakeFiles(private val files: Map<String, TemperatureFileResult>) : TemperatureFiles {
        override fun read(path: String) = files[path] ?: TemperatureFileResult(null, TemperatureReadStatus.NOT_FOUND)
        override fun list(path: String) = TemperatureDirectoryResult(emptyList(), TemperatureReadStatus.NOT_FOUND)
        override fun canonical(path: String) = path
    }
    private fun raw(text: String) = TemperatureFileResult(text, TemperatureReadStatus.OK)
    private fun now(cpu: Int) = "/sys/devices/system/cpu/cpu$cpu/cpufreq/scaling_cur_freq"
    private fun limit(cpu: Int) = "/sys/devices/system/cpu/cpu$cpu/cpufreq/cpuinfo_max_freq"

    @Test fun placeholderFrequencyIsMissingAndNotZeroMegahertz() {
        val cores = HardwareRepository.cpuCores(FakeFiles(mapOf(now(0) to raw("1"), limit(0) to raw("1"),
            now(1) to raw("1804800"), limit(1) to raw("3000000"))), 2)
        assertNull(cores[0].currentKHz); assertNull(cores[0].maximumKHz)
        assertEquals("暫無讀值", MissingValue.reason(cores[0].status))
        assertEquals(1_804_800L, cores[1].currentKHz)
        val alone = HardwareRepository.cpuCores(FakeFiles(mapOf(now(0) to raw("1"))), 1).single()
        assertNull(alone.currentKHz)
        assertEquals("this phone has no real clock to offer", "此裝置未提供", MissingValue.reason(alone.status))
    }
    @Test fun sleepingCoreIsNotCalledUnsupportedWhileOthersAnswer() {
        val cores = HardwareRepository.cpuCores(FakeFiles(mapOf(now(0) to raw("1804800"))), 2)
        assertEquals("暫無讀值", MissingValue.reason(cores[1].status))
    }
    @Test fun everyReasonHasItsOwnWords() {
        val denied = TemperatureFileResult(null, TemperatureReadStatus.PERMISSION_DENIED)
        assertEquals("系統不允許讀取", MissingValue.reason(HardwareRepository.cpuCores(FakeFiles(mapOf(now(0) to denied)), 1).single().status))
        assertEquals("此裝置未提供", MissingValue.reason(HardwareRepository.cpuCores(FakeFiles(emptyMap()), 1).single().status))
        assertEquals("需要 Android 14 以上", MissingValue.reason(TemperatureReadStatus.NEEDS_NEWER_ANDROID, 14))
        assertEquals("讀取失敗", MissingValue.reason(TemperatureReadStatus.UNAVAILABLE))
        assertEquals("系統不允許讀取", MissingValue.reason(Failures.reason(SecurityException())))
        assertEquals("讀取失敗", MissingValue.reason(Failures.reason(IllegalStateException("private text"))))
    }
    @Test fun readingShowsItsValueOrTheReason() {
        assertEquals("8", Reading("CPU 邏輯核心", "8", "Runtime").shown)
        val denied = Reading("CPU 邏輯核心", null, "Runtime", status = TemperatureReadStatus.PERMISSION_DENIED)
        assertTrue(denied.missing); assertEquals("系統不允許讀取", denied.shown)
        assertEquals("此裝置未提供", Reading("CPU 邏輯核心", " ", "Runtime").shown)
    }
    @Test fun longFilesAreReadToTheEndButSensorNodesOnlyOnce() {
        // The kernel hands out /proc/cpuinfo in pieces, whatever the size of the buffer is.
        val text = "processor : 0\n".repeat(900).toByteArray()
        var at = 0
        val long = NioTemperatureFiles.text(65_536) { bytes, offset ->
            val piece = minOf(4_000, text.size - at, bytes.size - offset)
            text.copyInto(bytes, offset, at, at + piece); at += piece
            if (piece == 0) -1 else piece
        }
        assertEquals(String(text).trim(), long.raw)
        var reads = 0
        assertEquals("4", NioTemperatureFiles.text(NioTemperatureFiles.SHORT) { bytes, offset -> reads++; bytes[offset] = '4'.code.toByte(); 1 }.raw)
        assertEquals(1, reads)
    }
    @Test fun liveGpuValuesAreOfferedOnlyWhereTheyCanExist() {
        val none = GpuSnapshot(1000)
        assertTrue(none.supported("Adreno (TM) 830")); assertFalse(none.supported("Mali-G715")); assertFalse(none.supported("PowerVR DXT-48-1536"))
        assertTrue("An unknown name leaves the question open", none.supported(null))
        val value = GpuAttempt(GpuMetric.CURRENT, "/sys/class/kgsl/x", GpuUnit.MHZ, "300", TemperatureReadStatus.OK, 1000, 300.0)
        assertTrue("A value that was read counts more than the name", GpuSnapshot(1000, listOf(value), listOf(value)).supported("Mali-G715"))
    }
}
