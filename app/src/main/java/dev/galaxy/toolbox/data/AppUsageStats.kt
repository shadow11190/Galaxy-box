package dev.galaxy.toolbox.data

import android.app.AppOpsManager
import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.app.usage.UsageEvents.Event
import android.app.usage.UsageEventsQuery
import android.app.usage.UsageStatsManager
import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import android.os.Process
import android.os.UserHandle
import dev.galaxy.toolbox.model.TemperatureReadStatus
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

internal enum class UsagePeriod(val title: String) {
    DAY("今天"), WEEK("本週"), MONTH("本月");

    fun start(now: Long, zone: ZoneId): Long {
        val date = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val firstDay = when (this) {
            DAY -> date
            WEEK -> date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            MONTH -> date.withDayOfMonth(1)
        }
        return firstDay.atStartOfDay(zone).toInstant().toEpochMilli()
    }
}

internal enum class UsageMetric(val title: String) {
    SCREEN("前景使用時間"), WIFI("Wi-Fi"), MOBILE("行動數據")
}

internal data class UsageEntry(val label: String, val source: String, val value: Long)
/** Without [rows] the [reason] says why. [firstRecorded] is set when the records of the system begin after [from]. */
internal data class UsageRanking(val from: Long, val to: Long, val rows: List<UsageEntry>?, val firstRecorded: Long? = null,
    val reason: TemperatureReadStatus? = null)

/** One entry of Android's log: a [window] of an [app] came to the front or left it, or the screen went off. */
internal data class ScreenEvent(val type: Int, val at: Long, val app: String = "", val window: String = "")

// Android 9 and older use other names for the first two, but the same numbers.
private val SCREEN_EVENTS = intArrayOf(Event.ACTIVITY_RESUMED, Event.ACTIVITY_PAUSED, Event.ACTIVITY_STOPPED,
    Event.SCREEN_NON_INTERACTIVE, Event.DEVICE_SHUTDOWN)
/** So long Android may take to stop a window that has been replaced by the next one. */
private const val STOPPED_AFTER_PAUSE_MS = 15_000L

/**
 * How long each app was in front between [from] and [to]. The [events] come in the order they happened and may begin
 * before [from], so that an app counts which was opened earlier and is still there.
 */
internal fun timeInFront(events: List<ScreenEvent>, from: Long, to: Long): Map<String, Long> {
    val totals = mutableMapOf<String, Long>()
    val windows = mutableMapOf<String, MutableSet<String>>()
    val since = mutableMapOf<String, Long>()
    val paused = mutableMapOf<Pair<String, String>, Long>()
    fun left(app: String, at: Long) {
        windows.remove(app)
        val time = minOf(at, to) - maxOf(since.remove(app) ?: return, from)
        if (time > 0) totals.merge(app, time, Long::plus)
    }
    fun closed(event: ScreenEvent) {
        val open = windows[event.app] ?: return
        if (open.remove(event.window) && open.isEmpty()) left(event.app, event.at)
    }
    events.forEach { event ->
        val window = event.app to event.window
        when (event.type) {
            Event.ACTIVITY_RESUMED -> {
                windows.getOrPut(event.app) { mutableSetOf() }.add(event.window)
                since.putIfAbsent(event.app, event.at)
            }
            Event.ACTIVITY_PAUSED -> { paused[window] = event.at; closed(event) }
            // Normally the pause has ended the time already. By then the app may show a new window of the same name,
            // which goes on. Only an app that crashed is stopped without a pause.
            Event.ACTIVITY_STOPPED -> {
                val pausedAt = paused.remove(window)
                if (pausedAt == null || event.at - pausedAt > STOPPED_AFTER_PAUSE_MS) closed(event)
            }
            Event.SCREEN_NON_INTERACTIVE, Event.DEVICE_SHUTDOWN -> since.keys.toList().forEach { left(it, event.at) }
        }
    }
    since.keys.toList().forEach { left(it, to) }
    return totals
}

internal object AppUsageStats {
    /** An app may be open since before midnight; this also shows whether the records reach back that far. */
    private const val LOOK_BACK_MS = 12 * 3_600_000L

    @Suppress("DEPRECATION")
    fun allowed(context: Context): Boolean = runCatching {
        context.getSystemService(AppOpsManager::class.java)
            .checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName) == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    /** Read Android's existing history on IO. No background collection. */
    fun read(context: Context, period: UsagePeriod, metric: UsageMetric, now: Long = System.currentTimeMillis()): UsageRanking {
        val start = period.start(now, ZoneId.systemDefault())
        if (!allowed(context)) return UsageRanking(start, now, null, reason = TemperatureReadStatus.PERMISSION_DENIED)
        return runCatching {
            when (metric) {
                UsageMetric.SCREEN -> foreground(context, period, start, now)
                UsageMetric.WIFI -> dataUsage(context, ConnectivityManager.TYPE_WIFI, start, now)
                UsageMetric.MOBILE -> if (Build.VERSION.SDK_INT >= 29)
                    dataUsage(context, ConnectivityManager.TYPE_MOBILE, start, now)
                    else UsageRanking(start, now, null, reason = TemperatureReadStatus.NEEDS_NEWER_ANDROID)
            }
        }.getOrElse { UsageRanking(start, now, null, reason = Failures.reason(it)) }
    }

    /**
     * Android's daily statistics do not begin at midnight but 24 hours or more after the last ones did. Today is
     * therefore counted out of the single events. Those are kept for a few days only, so longer periods use the
     * daily statistics and only take the hours before the first of them out of the events.
     */
    private fun foreground(context: Context, period: UsagePeriod, start: Long, end: Long): UsageRanking {
        val usage = context.getSystemService(UsageStatsManager::class.java)
        val days = if (period == UsagePeriod.DAY) emptyList()
            else usage.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, end).orEmpty()
                .filter { it.firstTimeStamp in start until end && it.lastTimeStamp >= it.firstTimeStamp }
        val firstDay = days.minOfOrNull { it.firstTimeStamp }
        val events = runCatching { screenEvents(usage, start - LOOK_BACK_MS, firstDay ?: end) }.getOrElse {
            if (days.isEmpty()) throw it
            Failures.log(it); emptyList()
        }
        val totals = timeInFront(events, start, firstDay ?: end).toMutableMap()
        days.forEach { if (it.totalTimeInForeground > 0) totals.merge(it.packageName, it.totalTimeInForeground, Long::plus) }
        return UsageRanking(start, end, totals.entries.sortedByDescending { it.value }.take(20).map {
            UsageEntry(label(context, it.key), it.key, it.value)
        }, (events.firstOrNull()?.at ?: firstDay)?.takeIf { it > start })
    }

    private fun screenEvents(usage: UsageStatsManager, from: Long, to: Long): List<ScreenEvent> {
        val log = checkNotNull(if (Build.VERSION.SDK_INT >= 35)
            usage.queryEvents(UsageEventsQuery.Builder(from, to).setEventTypes(*SCREEN_EVENTS).build())
            else usage.queryEvents(from, to))
        val event = Event()
        return buildList {
            while (log.getNextEvent(event)) if (event.eventType in SCREEN_EVENTS)
                add(ScreenEvent(event.eventType, event.timeStamp, event.packageName.orEmpty(), event.className.orEmpty()))
        }
    }

    private fun dataUsage(context: Context, networkType: Int, start: Long, end: Long): UsageRanking {
        val manager = context.getSystemService(NetworkStatsManager::class.java)
        val totals = mutableMapOf<Int, Long>()
        manager.querySummary(networkType, null, start, end).use { stats ->
            val bucket = NetworkStats.Bucket()
            while (stats.hasNextBucket() && stats.getNextBucket(bucket)) {
                val uid = bucket.uid
                if (uid < 10_000 || UserHandle.getUserHandleForUid(uid) != Process.myUserHandle()) continue
                val bytes = bucket.rxBytes.coerceAtLeast(0) + bucket.txBytes.coerceAtLeast(0)
                if (bytes > 0) totals.merge(uid, bytes, Long::plus)
            }
        }
        val pm = context.packageManager
        return UsageRanking(start, end, totals.entries.sortedByDescending { it.value }.take(20).map { (uid, bytes) ->
            val packages = pm.getPackagesForUid(uid).orEmpty().distinct()
            val title = when (packages.size) {
                0 -> "UID $uid"
                1 -> label(context, packages.single())
                else -> AppUsageStats.sharedLabel(context, uid)
            }
            val source = if (packages.isEmpty()) "" else "UID $uid · " + packages.joinToString(", ")
            UsageEntry(title, source, bytes)
        })
    }

    private fun sharedLabel(context: Context, uid: Int) =
        dev.galaxy.toolbox.ui.AppText.forContext(context, "共用 UID") + " $uid"

    @Suppress("DEPRECATION")
    private fun label(context: Context, packageName: String): String = runCatching {
        context.packageManager.getApplicationInfo(packageName, 0)
            .loadLabel(context.packageManager).toString()
    }.getOrDefault(packageName)
}
