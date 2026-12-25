package dev.galaxy.toolbox.ui

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import dev.galaxy.toolbox.ToolboxState
import dev.galaxy.toolbox.model.TimePoint
import dev.galaxy.toolbox.model.runs
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/** A scale with round numbers in even steps, from [first] to [last] times [step]. */
internal data class ChartAxis(val first: Int, val last: Int, val step: Double) {
    val minimum: Double get() = first * step
    val maximum: Double get() = last * step
    val numbersDescending: List<Double> get() = (last downTo first).map { it * step }

    companion object {
        /**
         * The finest scale around the given values that needs no more than [most] numbers. It covers at least [least], so
         * that the noise of a steady reading does not look like a change. With [zero] the scale also reaches zero.
         */
        fun from(minimum: Double, maximum: Double, most: Int, least: Double = 1.0, zero: Boolean = false): ChartAxis {
            require(minimum.isFinite() && maximum.isFinite() && minimum <= maximum)
            var low = if (zero) minOf(minimum, 0.0) else minimum
            var high = if (zero) maxOf(maximum, 0.0) else maximum
            val missing = (least - (high - low)).coerceAtLeast(0.0)
            if (!zero) { low -= missing / 2; high += missing / 2 } else if (-low > high) low -= missing else high += missing
            // A scale on both sides of zero has three numbers at least.
            val numbers = most.coerceAtLeast(3)
            var magnitude = 10.0.pow(floor(log10((high - low) / numbers)))
            while (true) {
                // With a little air above and below the curve, unless that would take a coarser scale.
                for (part in listOf(1, 2, 5)) for (air in listOf(.1, 0.0)) {
                    val step = part * magnitude
                    val first = if (zero && low == 0.0) 0 else floor(low / step - air).toInt()
                    val last = if (zero && high == 0.0) 0 else ceil(high / step + air).toInt()
                    if (last - first < numbers) return ChartAxis(first, last, step)
                }
                magnitude *= 10
            }
        }
    }
}

/** How the values of a curve are written, and the scale they are drawn on. */
internal abstract class ChartQuantity {
    /** Above and below zero mean different things, so that the line between them has to be seen. */
    open val crossesZero = false
    /** A value of the curve as a number of the scale. */
    open fun shown(value: Double): Double = value
    /** A value in words. Temperatures are in °C here; they are converted where every text of the app is. */
    abstract fun text(value: Double): String
    /** A number beside the scale. */
    abstract fun mark(number: Double, step: Double): String
    /** Takes and returns numbers as they are [shown], no more than [most]. */
    abstract fun axis(lowest: Double, highest: Double, most: Int): ChartAxis
}

internal data class TemperatureQuantity(val unit: TemperatureDisplayUnit) : ChartQuantity() {
    override fun shown(value: Double) = TemperatureText.displayNumber(value, unit)
    override fun text(value: Double): String = String.format(Locale.ROOT, "%.1f °C", value)
    override fun mark(number: Double, step: Double): String = String.format(Locale.ROOT, if (step < 1) "%.1f°" else "%.0f°", number)
    override fun axis(lowest: Double, highest: Double, most: Int) =
        ChartAxis.from(lowest, highest, most, least = if (unit == TemperatureDisplayUnit.CELSIUS) 1.0 else 2.0)
}

/** A share from 0 to 1 on the whole scale, so that a small change does not look like a large one. */
internal object MemoryQuantity : ChartQuantity() {
    override fun shown(value: Double) = value * 100
    override fun text(value: Double): String = String.format(Locale.ROOT, "%.0f%%", value * 100)
    override fun mark(number: Double, step: Double): String = String.format(Locale.ROOT, "%.0f%%", number)
    override fun axis(lowest: Double, highest: Double, most: Int) = if (most >= 5) ChartAxis(0, 4, 25.0) else ChartAxis(0, 2, 50.0)
}

/** Watts with a sign: the battery is charged above zero and drained below. */
internal object PowerQuantity : ChartQuantity() {
    override val crossesZero = true
    override fun text(value: Double): String = String.format(Locale.ROOT, "%+.1f W", value)
    override fun mark(number: Double, step: Double): String = String.format(Locale.ROOT, if (step < 1) "%.1f W" else "%.0f W", number)
    override fun axis(lowest: Double, highest: Double, most: Int) = ChartAxis.from(lowest, highest, most, zero = true)
}

/** Where a moment lies on the canvas. The numbers of the scale take the room up to [left]. */
private class TimeScale(private val fromMs: Long, private val toMs: Long, val left: Float, val inset: Float) {
    private fun width(canvas: Float) = (canvas - inset - left).coerceAtLeast(1f)
    fun x(atMs: Long, canvas: Float) = left + ((atMs - fromMs).toDouble() / (toMs - fromMs).coerceAtLeast(1) * width(canvas)).toFloat()
    fun at(x: Float, canvas: Float) = (fromMs + ((x - left) / width(canvas) * (toMs - fromMs)).toLong()).coerceIn(fromMs, toMs)
}

/** A reading on the canvas; [top] and [bottom] belong to the extremes of joined readings. */
private class Place(val x: Float, val y: Float, val top: Float, val bottom: Float)

/**
 * The curve of [points] between two moments. A tap or a sideways drag shows the reading of that moment in the line above.
 * TalkBack reads [name] and [period] with the extremes and steps from reading to reading, the way it moves a slider.
 *
 * [moments] stand below the start, the middle and the end, [time] writes the moment of a reading. If the end is the
 * present, the curve is [live] and its newest reading gets a dot.
 */
@Composable internal fun TimeSeriesChart(
    name: String, period: String, points: List<TimePoint>, fromMs: Long, toMs: Long, moments: List<String>,
    quantity: ChartQuantity, ink: Color, time: (Long) -> String, live: Boolean, fill: Boolean = false,
) {
    val language = LocalAppLanguage.current
    val unit = LocalTemperatureDisplayUnit.current
    fun words(text: String) = TemperatureText.display(AppText.translate(text, language), unit)
    fun spoken(parts: List<String>) = parts.joinToString(if (language == AppLanguage.EN) ", " else "，") { words(it) }
    fun text(value: Double?) = value?.let(quantity::text) ?: "—"

    // The point before the start lets the line enter from the side.
    val drawn = remember(points, fromMs, toMs) {
        val start = points.indexOfFirst { it.middleMs >= fromMs }
        if (start < 0) emptyList() else points.subList((start - 1).coerceAtLeast(0), points.size).filter { it.middleMs <= toMs }
    }
    val readings = remember(drawn, fromMs) { drawn.filter { it.value != null && it.middleMs >= fromMs } }
    var cursor by rememberSaveable { mutableStateOf<Long?>(null) }
    if (readings.isEmpty()) return
    val lowest = remember(readings) { readings.minOf { it.low ?: Double.MAX_VALUE } }
    val highest = remember(readings) { readings.maxOf { it.high ?: -Double.MAX_VALUE } }
    val selected = cursor?.takeIf { it in fromMs..toMs }?.let { at -> readings.minBy { abs(it.middleMs - at) } }
    fun reading(point: TimePoint): List<String> {
        val (low, high) = text(point.low) to text(point.high)
        return listOf(time(point.middleMs)) + if (low == high) listOf(text(point.value)) else listOf("平均 ${text(point.value)}", "最低 $low", "最高 $high")
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val line = GalaxyTypography.bodySmall.copy(fontFeatureSettings = "tnum")
        val range = "最低 ${text(lowest)} · 最高 ${text(highest)}"
        Box(Modifier.fillMaxWidth()) {
            // Both texts always take their room, so that the curve stays where it is when a moment is chosen.
            val widest = remember(readings) { readings.maxBy { (it.high ?: 0.0) - (it.low ?: 0.0) } }
            listOf(range, reading(widest).joinToString(" · ")).forEach { GalaxyText(it, Modifier.alpha(0f).clearAndSetSemantics { }, style = line) }
            GalaxyText(selected?.let { reading(it).joinToString(" · ") } ?: range,
                color = if (selected == null) Muted else GalaxyPalette.onSurface, style = line)
        }

        val measurer = rememberTextMeasurer(cacheSize = 24)
        val density = LocalDensity.current
        val label = GalaxyTypography.labelSmall.copy(color = Muted, fontFeatureSettings = "tnum")
        val letters = remember(measurer, label) { measurer.measure("0", label).size.height }
        val plotHeight = 112.dp * density.fontScale.coerceIn(1f, 1.5f)
        val most = with(density) { ((plotHeight.toPx() - letters) / (letters * 1.25f)).toInt() + 1 }
        val axis = remember(quantity, lowest, highest, most) { quantity.axis(quantity.shown(lowest), quantity.shown(highest), most) }
        val numbers = remember(axis, quantity, measurer, label) { axis.numbersDescending.map { it to measurer.measure(quantity.mark(it, axis.step), label) } }
        val below = remember(moments, language, measurer, label) { moments.map { measurer.measure(words(it), label) } }
        val gap = with(density) { 6.dp.toPx() }
        val left = numbers.maxOf { it.second.size.width } + gap
        val scale = remember(fromMs, toMs, left, density) { TimeScale(fromMs, toMs, left, with(density) { 4.dp.toPx() }) }
        val height = plotHeight + 4.dp + with(density) { below.maxOf { it.size.height }.toDp() }

        val description = spoken(listOf(name, period, "最低 ${text(lowest)}", "最高 ${text(highest)}") +
            listOfNotNull(readings.last().takeIf { live && it.isNow(toMs) }?.let { "目前 ${text(it.value)}" }))
        val state = selected?.let { spoken(reading(it)) } ?: words("未選擇時間點")
        // Stays as it was chosen: a position that crept on with every sample would be announced again and again.
        val position = remember(cursor, selected == null) {
            selected?.let { ((it.middleMs - fromMs).toFloat() / (toMs - fromMs).coerceAtLeast(1)).coerceIn(.05f, .95f) } ?: 1f
        }
        val choose by rememberUpdatedState { x: Float, canvas: Float, tapped: Boolean ->
            val next = readings.minBy { abs(it.middleMs - scale.at(x, canvas)) }
            // A second tap on the chosen moment, as exactly as a finger can hit it, gives it up again.
            val again = tapped && selected != null &&
                (next == selected || abs(scale.x(selected.middleMs, canvas) - x) < with(density) { 20.dp.toPx() })
            cursor = if (again) null else next.middleMs
        }
        val chosen by rememberUpdatedState(selected)
        val muted = Muted
        Spacer(Modifier.fillMaxWidth().height(height)
            .semantics {
                contentDescription = description
                stateDescription = state
                progressBarRangeInfo = ProgressBarRangeInfo(position, 0f..1f)
                setProgress { target ->
                    val at = selected?.middleMs ?: toMs
                    val wanted = at + ((target - position) * (toMs - fromMs)).toLong()
                    // At least one reading further, so that a gap does not hold anyone up.
                    val next = readings.filter { if (target > position) it.middleMs > at else it.middleMs < at }.minByOrNull { abs(it.middleMs - wanted) }
                    if (next != null && target != position) cursor = next.middleMs
                    next != null && target != position
                }
            }
            .pointerInput(Unit) { detectTapGestures { choose(it.x, size.width.toFloat(), true) } }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(onDragStart = { choose(it.x, size.width.toFloat(), false) }) { change, _ ->
                    change.consume()
                    choose(change.position.x, size.width.toFloat(), false)
                }
            }
            .drawWithCache {
                val top = letters / 2f
                val bottom = plotHeight.toPx() - top
                val right = size.width - scale.inset
                fun y(value: Double) = top + ((axis.maximum - quantity.shown(value)) / (axis.maximum - axis.minimum) * (bottom - top)).toFloat()
                fun place(point: TimePoint) = point.value?.let { Place(scale.x(point.middleMs, size.width), y(it), y(point.high ?: it), y(point.low ?: it)) }
                val curve = Path()
                val spread = Path()
                val area = Path()
                val alone = ArrayList<Place>()
                drawn.runs().forEach { run ->
                    val places = run.mapNotNull(::place)
                    if (places.size < 2) { alone += places; return@forEach }
                    places.forEachIndexed { index, it -> if (index == 0) curve.moveTo(it.x, it.y) else curve.lineTo(it.x, it.y) }
                    if (places.any { it.top != it.bottom }) {
                        places.forEachIndexed { index, it -> if (index == 0) spread.moveTo(it.x, it.top) else spread.lineTo(it.x, it.top) }
                        places.asReversed().forEach { spread.lineTo(it.x, it.bottom) }
                        spread.close()
                    }
                    if (fill) {
                        area.moveTo(places.first().x, bottom)
                        places.forEach { area.lineTo(it.x, it.y) }
                        area.lineTo(places.last().x, bottom)
                        area.close()
                    }
                }
                val wash = Brush.verticalGradient(listOf(ink.copy(alpha = .24f), ink.copy(alpha = 0f)), top, bottom)
                val newest = readings.last().takeIf { live && it.isNow(toMs) }?.let(::place)
                val stroke = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                onDrawBehind {
                    val hair = 1.dp.toPx()
                    numbers.forEach { (number, text) ->
                        val y = top + ((axis.maximum - number) / (axis.maximum - axis.minimum) * (bottom - top)).toFloat()
                        val border = number == 0.0 && axis.minimum < 0 && quantity.crossesZero
                        drawLine(muted.copy(alpha = if (border) .7f else .23f), Offset(scale.left, y), Offset(right, y), hair)
                        drawText(text, topLeft = Offset(scale.left - gap - text.size.width, y - text.size.height / 2f))
                    }
                    val middle = (scale.left + right) / 2
                    listOf(scale.left, middle, right).forEach { drawLine(muted.copy(alpha = .13f), Offset(it, top), Offset(it, bottom), hair) }
                    val row = plotHeight.toPx() + 4.dp.toPx()
                    val (start, half, end) = below
                    drawText(start, topLeft = Offset(scale.left, row))
                    drawText(end, topLeft = Offset(size.width - end.size.width, row))
                    val room = 8.dp.toPx() + half.size.width / 2f
                    if (middle - room > scale.left + start.size.width && middle + room < size.width - end.size.width)
                        drawText(half, topLeft = Offset(middle - half.size.width / 2f, row))
                    clipRect(scale.left, 0f, size.width, plotHeight.toPx()) {
                        if (fill) drawPath(area, wash)
                        drawPath(spread, ink.copy(alpha = .2f))
                        drawPath(curve, ink, style = stroke)
                        alone.forEach { drawCircle(ink, 2.dp.toPx(), Offset(it.x, it.y)) }
                    }
                    newest?.let {
                        drawCircle(ink.copy(alpha = .24f), 6.dp.toPx(), Offset(it.x, it.y))
                        drawCircle(ink, 3.dp.toPx(), Offset(it.x, it.y))
                    }
                    chosen?.let(::place)?.let {
                        drawLine(muted, Offset(it.x, 0f), Offset(it.x, plotHeight.toPx()), hair)
                        drawCircle(ink.copy(alpha = .3f), 8.dp.toPx(), Offset(it.x, it.y))
                        drawCircle(ink, 4.5.dp.toPx(), Offset(it.x, it.y))
                    }
                }
            })
        GalaxyText("點按或左右拖曳，查看當時的數值。", color = Muted, style = GalaxyTypography.bodySmall)
    }
}

private fun TimePoint.isNow(nowMs: Long) = nowMs - untilMs <= TimePoint.CONNECTED_MS

/** The last minutes of something that is measured all the time, with a choice of how many. */
@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun RecentTrend(name: String, points: List<TimePoint>, nowMs: Long, quantity: ChartQuantity,
    missing: String, note: String, fill: Boolean = false) {
    var minutes by rememberSaveable { mutableIntStateOf(5) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FlowRow(Modifier.fillMaxWidth().selectableGroup(), Arrangement.spacedBy(4.dp), Arrangement.spacedBy(4.dp)) {
            listOf(1, 5, 15, 60).forEach { choice ->
                val period = AppText.translate("最近 $choice 分鐘", LocalAppLanguage.current)
                GalaxyChoiceChip(minutes == choice, { minutes = choice }, "$choice 分", Modifier.semantics { contentDescription = period })
            }
        }
        val fromMs = nowMs - minutes * 60_000L
        if (points.none { it.value != null && it.middleMs in fromMs..nowMs }) GalaxyText(missing, color = Muted, style = GalaxyTypography.bodySmall)
        else {
            val half = if (minutes == 1) "−30 秒" else "−${(minutes / 2.0).toString().removeSuffix(".0")} 分"
            TimeSeriesChart(name, "最近 $minutes 分鐘", points, fromMs, nowMs, listOf("−$minutes 分", half, "現在"), quantity, Mint,
                { temperatureTime(it) }, live = true, fill = fill)
            GalaxyText(note, color = Muted, style = GalaxyTypography.bodySmall)
        }
    }
}

@Composable internal fun MemoryTrend(name: String, state: ToolboxState) = RecentTrend(name, state.history, state.temperatureNowMs, MemoryQuantity,
    "收集樣本中…", "含系統與快取使用量。App 不在畫面上時不取樣，圖上會留空。", fill = true)
