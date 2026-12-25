package dev.galaxy.toolbox.model

/**
 * One reading of a curve, or several neighbouring ones joined to save room: [value] is then their mean, [low] and [high]
 * are the extremes between [atMs] and [untilMs]. A failed reading has no value and stays a gap in the curve.
 */
data class TimePoint(
    val atMs: Long,
    val value: Double?,
    val untilMs: Long = atMs,
    val low: Double? = value,
    val high: Double? = value,
    val samples: Int = if (value == null) 0 else 1,
) {
    val middleMs: Long get() = atMs + (untilMs - atMs) / 2

    /** Both as one point. A failed reading beside a good one leaves no value of its own, only the time without readings. */
    fun joined(next: TimePoint): TimePoint = when {
        next.value == null -> if (value == null) copy(untilMs = next.untilMs) else this
        value == null || low == null || high == null || next.low == null || next.high == null -> next
        else -> TimePoint(atMs, (value * samples + next.value * next.samples) / (samples + next.samples), next.untilMs,
            minOf(low, next.low), maxOf(high, next.high), samples + next.samples)
    }

    companion object {
        /** Samples come every two seconds; a longer pause between two readings is a gap and not a line. */
        const val CONNECTED_MS = 6_000L
        const val EXACT_MS = 300_000L
        const val JOINED_MS = 10_000L
        const val KEPT_MS = 3_600_000L
        /** An hour takes about 480 points. */
        const val MOST = 600
    }
}

/**
 * The last hour with [next] added: every reading of the last five minutes and, before that, one point for every ten
 * seconds. What is older than [keptMs] or, after the clock was set back, lies in the future is dropped.
 */
internal fun List<TimePoint>.recent(next: TimePoint?, nowMs: Long, keptMs: Long = TimePoint.KEPT_MS): List<TimePoint> {
    val kept = ArrayList<TimePoint>(size + 1)
    fun keep(point: TimePoint) {
        if (point.untilMs < nowMs - keptMs || point.atMs > nowMs) return
        val last = kept.lastOrNull()
        if (last != null && point.untilMs < nowMs - TimePoint.EXACT_MS && last.atMs / TimePoint.JOINED_MS == point.atMs / TimePoint.JOINED_MS)
            kept[kept.lastIndex] = last.joined(point)
        else kept += point
    }
    forEach(::keep)
    if (next != null && next.atMs > (kept.lastOrNull()?.untilMs ?: Long.MIN_VALUE)) keep(next)
    return if (kept.size > TimePoint.MOST) kept.takeLast(TimePoint.MOST) else kept
}

/**
 * The whole curve in at most [most] points, two or more: neighbours are joined, no more of them than necessary. The newest
 * reading always stays as it came in.
 */
internal fun List<TimePoint>.within(most: Int): List<TimePoint> {
    var points = this
    var stepMs = 4_000L
    while (points.size > most) {
        val joined = ArrayList<TimePoint>(points.size)
        points.forEachIndexed { index, point ->
            val last = joined.lastOrNull()
            if (last != null && index < points.lastIndex && last.atMs / stepMs == point.atMs / stepMs) joined[joined.lastIndex] = last.joined(point)
            else joined += point
        }
        points = joined
        stepMs *= 2
    }
    return points
}

/** The readings that one line may connect. A failed reading or a long pause, as when the app was left, begins a new one. */
internal fun List<TimePoint>.runs(): List<List<TimePoint>> {
    val runs = ArrayList<MutableList<TimePoint>>()
    var last: TimePoint? = null
    forEach { point ->
        val open = last
        last = point.takeIf { it.value != null }
        when {
            point.value == null -> Unit
            open != null && point.atMs - open.untilMs <= TimePoint.CONNECTED_MS -> runs[runs.lastIndex].add(point)
            else -> runs.add(mutableListOf(point))
        }
    }
    return runs
}
