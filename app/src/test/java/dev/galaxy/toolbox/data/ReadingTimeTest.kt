package dev.galaxy.toolbox.data

import dev.galaxy.toolbox.ui.formatImportTime
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId

class ReadingTimeTest {
    @Test fun readingTimeIsShownInTheZoneOfThePhone() {
        assertEquals("2026/10/19 19:15:51", formatImportTime("2026-10-19T11:15:51.553062Z", ZoneId.of("Asia/Taipei")))
        assertEquals("時間格式無法辨識", formatImportTime("not a time"))
    }
}
