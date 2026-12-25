package dev.galaxy.toolbox.data

import org.junit.Assert.*
import org.junit.Test

class BugreportParserTest {
    private fun parse(text: String) = BugreportParser.parseReport(text.byteInputStream()).fields
    @Test fun onlyBatteryServiceIsTrusted() {
        val fields = parse("""
            DUMP OF SERVICE unrelated:
            cycle count: 999
            DUMP OF SERVICE battery:
              cycle count: 0
              mSavedBatteryAsoc: 96
              mSavedBatteryUsage: 12345
            DUMP OF SERVICE batterystats:
              cycle count: 999
        """.trimIndent())
        assertEquals(0, fields[0].value)
        assertEquals(96, fields[1].value)
        assertEquals(12345, fields[2].value)
    }
    @Test fun missingUnsupportedAndOutOfRangeStayUnknown() {
        assertTrue(parse("cycle count: 72").all { it.value == null })
        assertTrue(parse("DUMP OF SERVICE battery:\ncycle count: -1\nmSavedBatteryAsoc: 101\nmSavedBatteryUsage: 999999999999999999").all { it.value == null })
    }
    @Test fun conflictingEvidenceDoesNotBecomeLatestValue() {
        val field = parse("DUMP OF SERVICE battery:\ncycle count: 12\ncycle count: 13")[0]
        assertNull(field.value)
        assertEquals(2, field.lines.size)
    }
    @Test fun skipsUnrelatedLongLinesWithoutLosingTheBatteryReport() {
        val report = BugreportParser.parseReport(("a".repeat(17000) + "\nDUMP OF SERVICE battery:\nmSavedBatteryAsoc: 96\n").byteInputStream())
        assertEquals(96, report.fields[1].value)
        assertEquals(1, report.diagnostics.skippedLongLines)
        assertTrue(report.fields.none { it.note.contains("超長行") })
    }
    @Test(expected = IllegalArgumentException::class) fun rejectsUnboundedBatteryLine() {
        parse("DUMP OF SERVICE battery:\n" + "a".repeat(17000))
    }
    @Test fun inputThatArrivesByteByByteGivesTheSameResult() {
        val text = "DUMP OF SERVICE battery:\ncycle count: 15".toByteArray()
        val shortReads = object : java.io.FilterInputStream(text.inputStream()) {
            override fun read(b: ByteArray, off: Int, len: Int) = `in`.read(b, off, minOf(len, 1))
        }
        assertEquals(15, BugreportParser.parseReport(shortReads).fields[0].value)
    }
}
