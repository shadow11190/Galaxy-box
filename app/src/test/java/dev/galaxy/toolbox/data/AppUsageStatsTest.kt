package dev.galaxy.toolbox.data

import android.app.AppOpsManager
import android.app.usage.UsageEvents.Event
import android.app.usage.UsageStatsManager
import android.os.Process
import dev.galaxy.toolbox.model.TemperatureReadStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowUsageStatsManager.EventBuilder
import org.robolectric.shadows.ShadowUsageStatsManager.UsageStatsBuilder
import java.time.LocalDateTime
import java.time.ZoneId

/** Wednesday, 23 December 2026, 14:00. The daily statistics of this phone begin at 9:30. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34, 36])
class AppUsageStatsTest {
    private val app = RuntimeEnvironment.getApplication()
    private val usage = shadowOf(app.getSystemService(UsageStatsManager::class.java))
    private val now = at(23, 14, 0)

    private fun at(day: Int, hour: Int, minute: Int) =
        LocalDateTime.of(2026, 12, day, hour, minute).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private fun access(mode: Int) = shadowOf(app.getSystemService(AppOpsManager::class.java))
        .setMode(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.packageName, mode)
    private fun event(type: Int, name: String, time: Long) =
        usage.addEvent(EventBuilder.buildEvent().setEventType(type).setPackage(name).setClass("$name.Main").setTimeStamp(time).build())
    private fun used(name: String, from: Long, to: Long) {
        event(Event.ACTIVITY_RESUMED, name, from)
        event(Event.STANDBY_BUCKET_CHANGED, name, from + 1)
        event(Event.ACTIVITY_PAUSED, name, to)
        event(Event.ACTIVITY_STOPPED, name, to + 400)
    }
    private fun statistic(name: String, from: Long, to: Long, minutes: Int) = usage.addUsageStats(UsageStatsManager.INTERVAL_DAILY,
        UsageStatsBuilder.newBuilder().setPackageName(name).setFirstTimeStamp(from).setLastTimeStamp(to).setTotalTimeInForeground(minutes * 60_000L).build())
    private fun read(period: UsagePeriod, metric: UsageMetric = UsageMetric.SCREEN) = AppUsageStats.read(app, period, metric, now)
    private fun UsageRanking.minutes() = rows!!.map { it.source to it.value / 60_000 }

    @Before fun allow() = access(AppOpsManager.MODE_ALLOWED)

    @Test fun todayIsCountedFromMidnightAlthoughTheStatisticBeganYesterday() {
        statistic("com.example.maps", at(22, 9, 30), at(23, 9, 29), 300)
        used("com.example.maps", at(22, 23, 50), at(23, 0, 20))
        used("com.example.mail", at(23, 8, 0), at(23, 8, 45))
        val today = read(UsagePeriod.DAY)
        assertEquals(at(23, 0, 0), today.from)
        assertEquals(now, today.to)
        assertEquals(listOf("com.example.mail" to 45L, "com.example.maps" to 20L), today.minutes())
        assertNull("the records reach back to midnight", today.firstRecorded)
    }

    @Test fun aLogThatBeginsLaterSaysSo() {
        used("com.example.mail", at(23, 10, 0), at(23, 10, 5))
        assertEquals(at(23, 10, 0), read(UsagePeriod.DAY).firstRecorded)
    }

    @Test fun aWeekUsesTheDailyStatisticsAndCountsNothingTwice() {
        statistic("com.example.maps", at(20, 9, 30), at(21, 9, 30), 500) // Began on Sunday, belongs to the last week.
        used("com.example.maps", at(21, 7, 0), at(21, 7, 30))
        statistic("com.example.maps", at(21, 9, 31), at(22, 9, 31), 60)
        used("com.example.maps", at(21, 12, 0), at(21, 13, 0)) // Already part of the statistic above.
        statistic("com.example.maps", at(22, 9, 32), at(23, 9, 32), 30)
        statistic("com.example.mail", at(22, 9, 32), at(23, 9, 32), 15)
        statistic("com.example.mail", at(23, 9, 33), at(23, 13, 59), 5)
        assertEquals(listOf("com.example.maps" to 120L, "com.example.mail" to 20L), read(UsagePeriod.WEEK).minutes())
    }

    @Test fun aWeekWithoutSingleEventsStillShowsTheStatistics() {
        statistic("com.example.maps", at(22, 9, 32), at(23, 9, 32), 30)
        val week = read(UsagePeriod.WEEK)
        assertEquals(listOf("com.example.maps" to 30L), week.minutes())
        assertEquals(at(22, 9, 32), week.firstRecorded)
    }

    @Test fun everyMissingRankingHasItsReason() {
        // This test environment has no statistics of the network, so asking for them fails.
        assertNull(read(UsagePeriod.DAY, UsageMetric.WIFI).rows)
        assertEquals(TemperatureReadStatus.UNAVAILABLE, read(UsagePeriod.DAY, UsageMetric.WIFI).reason)
        access(AppOpsManager.MODE_IGNORED)
        assertNull(read(UsagePeriod.DAY).rows)
        assertEquals(TemperatureReadStatus.PERMISSION_DENIED, read(UsagePeriod.DAY).reason)
    }

    @Config(sdk = [26]) @Test fun android8CountsTodayTooAndHasNoMobileData() {
        event(Event.ACTIVITY_RESUMED, "com.example.maps", at(22, 23, 50))
        event(Event.ACTIVITY_PAUSED, "com.example.maps", at(23, 0, 20))
        assertEquals(listOf("com.example.maps" to 20L), read(UsagePeriod.DAY).minutes())
        assertNull(read(UsagePeriod.DAY, UsageMetric.MOBILE).rows)
        assertEquals(TemperatureReadStatus.NEEDS_NEWER_ANDROID, read(UsagePeriod.DAY, UsageMetric.MOBILE).reason)
    }
}
