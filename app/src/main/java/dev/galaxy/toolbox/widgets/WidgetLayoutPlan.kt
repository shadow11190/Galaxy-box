package dev.galaxy.toolbox.widgets

import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Width of a text drawn 1 dp tall, so all sizes can be tried without measuring again. */
internal fun interface WidgetTextWidth { fun of(text: String, strong: Boolean): Float }

/** Heights in dp as the launcher really lays them out: in whole pixels, with the line height of the system font. */
internal class WidgetHeights(private val density: Float = 2.625f, private val ascent: Float = .928f, private val descent: Float = .244f) {
    /** One line of text of this size. */
    fun line(size: Float): Float = (pixels(ascent * size) + pixels(descent * size)) / density
    fun whole(size: Float): Float = pixels(size) / density
    /** The largest text whose line fits. */
    fun textFor(height: Float): Float = (height - 1f / density) / (ascent + descent)
    private fun pixels(size: Float) = (size * density + .5f).toInt()
}

/** Everything a widget can show, already translated and in the order it is shown. */
internal class WidgetContent(
    val items: List<Item>,
    /** True: the widget picks what its room allows. False: everything was chosen by hand and is wanted. */
    val automatic: Boolean = false,
    /** Widest texts of the clock; null when there is none. With 12 hours the marker follows the time or, below a large clock, the date. */
    val time: String? = null, val timeWithMarker: String? = time, val date: String = "", val dateWithMarker: String = date,
    /**
     * The name of the phone, or another short text that belongs beside the refresh button. [logoWidth] is the width of the brand mark next to a
     * text 1 dp tall, 0 without a mark. [modelWorth] is what the text is worth in a widget that fills itself.
     */
    val model: String? = null, val logoWidth: Float = 0f,
    /** When the values were read: with a word for it, and only date and time. The date is always there, because values of yesterday must not look fresh. */
    val sampled: String = "", val sampledDated: String = "",
    /** The same on two lines for narrow places. */
    val sampledDay: String = "", val sampledTime: String = "",
    val modelWorth: Float = .15f,
) {
    /** [worth] decides what stays when there is not enough room for everything. A device has no [field]. */
    class Item(val field: WidgetField?, val label: String, val shortLabel: String, val value: String, val detail: String = "",
        val percent: Int? = null, val worth: Float = 1f)
}

/** Parts of a widget from top to bottom. All sizes are dp; text sizes already contain the user's font scale. */
internal sealed interface WidgetBlock {
    /** Full height of the text boxes, and the empty parts of them above the first and below the last letters. */
    val height: Float
    val inkTop: Float
    val inkBottom: Float

    /**
     * A ring that is open at the bottom, or a [plate] for a value without a percentage. Small ones have no symbol. [foot] is the value in the
     * opening; without one the opening names the ring's own value when [footSize] is not 0, and [footLabelSize] is for its detail. A [named] ring
     * has its own name there as well: [foot] then takes the place of the detail, or follows it with [footState].
     */
    data class Dial(val item: Int, val plate: Boolean, val size: Int, val valueSize: Float, val glyphSize: Float, val stateSize: Float, val textTop: Float,
        val foot: Int?, val footSize: Float, val footLabelSize: Float, val footFull: Boolean, val footTop: Float,
        val width: Float, override val height: Float, override val inkBottom: Float,
        val named: Boolean = false, val footState: Boolean = false) : WidgetBlock { override val inkTop get() = 0f }

    /** Equal rings side by side, every one in the middle of its part of the width. */
    data class Dials(val dials: List<Dial>) : WidgetBlock {
        override val height = dials.maxOf { it.height }
        override val inkTop get() = 0f
        override val inkBottom = dials.minOf { height - it.height + it.inkBottom }
    }

    /**
     * Values side by side. [disc] is the width of the small ring or disc behind the symbol, 0 without one. [spare] is the empty end of a line that
     * keeps the columns of the others or belongs to the refresh button; [time] is the size of the sample time in it, 0 without one.
     * [endRoom] is what the refresh button takes from a single value, [near] the empty end of every column that keeps values close to their names.
     * [only]: nothing else is in this low widget, so the refresh button and the sample time before it stand at half its height.
     */
    data class Values(val items: List<Int>, val style: Style, val names: Names, val valueSize: Float, val nameSize: Float, val detailSize: Float,
        val between: Float, val near: Float, val spare: Float, val sampled: Sampled, val time: Float, val endRoom: Float, val disc: Float,
        override val height: Float, override val inkTop: Float, override val inkBottom: Float, val only: Boolean = false) : WidgetBlock

    /** Clock, date, model and sample time; [item] is a value for which the list has no room. */
    data class Header(val style: HeaderStyle, val timeSize: Float, val textSize: Float, val date: Boolean, val model: Boolean, val logo: Boolean,
        val sampled: Sampled, val item: Int?, val icon: Float,
        override val height: Float, override val inkTop: Float, override val inkBottom: Float) : WidgetBlock

    /** Two columns; [fills] takes all the height that is left. */
    data class Beside(val left: List<WidgetBlock>, val right: List<WidgetBlock>, val gap: Float, val fills: Boolean, override val height: Float,
        /** The end column has far more room than it needs: some of it goes above and below its values. */
        val loose: Boolean = false,
        /** Distance between the lines below the ring that keeps them level with those beside them; 0 shares the room out evenly. */
        val lineGap: Float = 0f) : WidgetBlock {
        override val inkTop get() = max(left.first().inkTop, right.first().inkTop)
        override val inkBottom get() = max(left.last().inkBottom, right.last().inkBottom)
    }

    /** LINE: symbol, name and value on one line, bar below. BLOCK: name above a larger value, bar beside it. DISC: symbol in a small ring or on a disc, value and name below. */
    enum class Style { LINE, BLOCK, DISC }
    enum class Names { FULL, SHORT, NONE }
    /** SPLIT: the date before the refresh button, the time of day on a second line that may reach below the button. */
    enum class Sampled { LONG, DATED, SPLIT, NONE }
    /**
     * LINE: everything on one line. STACK: the clock above date and model. WIDE: date and model beside the clock. COLUMN: like STACK, but the model
     * has a line of its own. TIME: nothing but the sample time. It always stands right before the refresh button, so nobody takes it for another clock.
     */
    enum class HeaderStyle { LINE, STACK, WIDE, COLUMN, TIME }
}

/** Proportions the arrangement and the drawing have in common. */
internal object WidgetMeasures {
    /** Empty parts of a text box above the capitals and below the baseline, for a text 1 dp tall. */
    const val ABOVE = .22f
    const val BELOW = .24f
    /** Middle of the capital letters in their text box. */
    const val CAPITAL = .57f
    /** Clocks have no letters below the baseline, so their box ends there. */
    const val CLOCK_BOX = 1f
    /** Units are smaller than their number. */
    const val UNIT = .74f
    /** Symbols next to a value on the same line, and next to a name above its value. */
    const val GLYPH_LINE = .94f
    const val GLYPH_BLOCK = 1.22f
    const val GLYPH_GAP = 5f
    const val BAR_GAP = 2.5f
    const val DETAIL_GAP = 1.5f
    /** Smallest distance between a header and what is below it. */
    const val HEADER_GAP = 12f
    /** The refresh symbol, its distance to the sample time before it, and what both take. */
    const val BUTTON = 16f
    const val TIME_GAP = 6f
    const val BUTTON_ROOM = BUTTON + TIME_GAP
    /** Where a text of this [size] begins that stands level with a refresh button of the size [icon]. */
    fun level(icon: Float, size: Float) = max(0f, icon / 2 - CAPITAL * size)
    /** Lowest point of the ring, and the height of its picture, for a ring 1 dp wide. */
    const val RING_HEIGHT = .845f
    const val RING_PICTURE = 205f / 240
    /** "100%" with its small unit, for a text 1 dp tall. */
    const val FULL_NUMBER = 2.25f
    const val SMALLEST_RING = 48
    /** Smaller rings have no symbol, so that their number stays the largest text around. */
    const val SYMBOL_RING = 56
    /** Symbol on a disc, compared with the disc, and the distance to the value below. */
    const val DISC_GLYPH = .46f
    const val DISC_GAP = 1.5f
    /** Smallest distance between a text and the round corner of the widget. */
    private const val CORNER_GAP = 4f
    /** Keeps texts whole when the launcher draws them a little wider than measured here. */
    const val RESERVE = .97f
    fun bar(value: Float) = (value * .27f).coerceIn(3.4f, 7f)
    fun disc(value: Float) = min(value * 2.55f, 78f)
    /** How far below the top a text has to begin when it stands [margin] away from the side of a widget with this corner [radius]. The same is true with both swapped. */
    fun clear(margin: Float, radius: Float): Float {
        val beside = radius - margin
        val free = radius - CORNER_GAP
        return if (beside <= 0f || free <= 0f) 0f else if (beside >= free) radius else radius - sqrt(free * free - beside * beside)
    }
    fun side(width: Float, height: Float) = (min(width, height * 1.6f) * .09f).coerceIn(8f, 16f)
    fun edge(width: Float, height: Float) = (min(height, width * 1.3f) * .09f).coerceIn(if (height < 60f) 5f else 8f, 16f)

    /** Where the small units of a value are: everything behind a number, up to the blank before the next one. "2 days 4 hours" has two of them. */
    fun units(value: String): List<IntRange> {
        val found = ArrayList<IntRange>(2)
        var place = 0
        while (place < value.length) {
            if (!value[place].isDigit()) { place++; continue }
            while (place < value.length && (value[place].isDigit() || value[place] == '.')) place++
            val start = place
            while (place < value.length && !value[place].isDigit()) place++
            var end = place
            while (end > start && value[end - 1] == ' ') end--
            if (end > start) found += start until end
        }
        return found
    }
    /** Width of a value whose units are smaller, 1 dp tall. */
    fun value(text: WidgetTextWidth, value: String): Float {
        var width = 0f
        var place = 0
        for (unit in units(value)) {
            width += text.of(value.substring(place, unit.first), true) + UNIT * text.of(value.substring(unit), true)
            place = unit.last + 1
        }
        return width + text.of(value.substring(place), true)
    }
    /** The detail of a ring followed by the value that belongs to it. */
    fun both(ring: WidgetContent.Item, foot: WidgetContent.Item) = "${ring.detail} · ${foot.value}"
}

/**
 * Arranges a widget for the room a launcher really gives it.
 *
 * Launchers turn the same "4 x 2" into anything between 245 x 115 dp and 624 x 276 dp, so cell counts say nothing about
 * the size. Every arrangement is tried with measured texts; the one that shows the most at a comfortable size wins, and what
 * is left over makes rings and texts larger instead of staying empty.
 */
internal data class WidgetLayoutPlan(val side: Float, val top: Float, val bottom: Float, val blocks: List<WidgetBlock>, val refresh: Refresh?,
    val shown: Set<Int>, val score: Float) {
    /** The refresh button always stands at the end of the widget; [center] is its height. */
    data class Refresh(val icon: Float, val center: Float)
    /** How completely the widget shows when its values were read. */
    val sampled: WidgetBlock.Sampled get() = sampled(blocks)
    private fun sampled(blocks: List<WidgetBlock>): WidgetBlock.Sampled = blocks.minOfOrNull { block -> when (block) {
        is WidgetBlock.Header -> block.sampled
        is WidgetBlock.Values -> if (block.time > 0f) block.sampled else WidgetBlock.Sampled.NONE
        is WidgetBlock.Beside -> sampled(block.left + block.right)
        else -> WidgetBlock.Sampled.NONE
    } } ?: WidgetBlock.Sampled.NONE

    companion object {
        fun forSize(width: Float, height: Float, fontScale: Float, content: WidgetContent, text: WidgetTextWidth,
            heights: WidgetHeights = WidgetHeights(), radius: Float = 28f): WidgetLayoutPlan {
            val wanted = fontScale.coerceIn(.85f, 1.6f)
            var best: WidgetLayoutPlan? = null
            // Large system fonts stay large: a widget that fills itself rather leaves out a less useful value, only chosen ones are all kept.
            val loss = if (content.automatic) 6f else 2.2f
            for (font in listOf(wanted, 1.3f, 1.12f, 1f).filter { it <= wanted }.distinct()) for (wide in if (height < 110f) listOf(true, false) else listOf(false)) {
                // Much smaller texts than the user wants are only for widgets in which nothing else fits.
                if (content.automatic && best != null && font < wanted * SMALLEST_FONT) continue
                val cost = loss * (wanted - font) / wanted
                val next = WidgetArranger(width, height, radius, wide, font, content, text, heights, (best?.score ?: Float.NEGATIVE_INFINITY) + cost).best() ?: continue
                best = next.copy(score = next.score - cost)
            }
            return best ?: WidgetArranger(width, height, radius, false, min(wanted, 1f), content, text, heights, 0f).smallest()
        }
        const val SMALLEST_FONT = .8f
    }
}

/**
 * Texts have to stay clear of the round corners: with [wide] margins at both sides, or else with more room above and below them.
 * Arrangements that cannot get more than [toBeat] points are not worked out at all; that saves most of the time.
 */
private class WidgetArranger(width: Float, private val height: Float, radius: Float, wide: Boolean, private val font: Float, private val content: WidgetContent,
    text: WidgetTextWidth, private val heights: WidgetHeights, private var toBeat: Float) {
    /** [plain]: the value as a text among others, without its own weight and small units. */
    private class Widths(val label: Float, val short: Float, val value: Float, val plain: Float, val detail: Float)
    private class Found(val score: Float, val blocks: List<WidgetBlock>, val button: Boolean, val shown: Set<Int>)
    private class Rows(val score: Float, val blocks: List<WidgetBlock.Values>, val valueSize: Float)

    private val edge = WidgetMeasures.edge(width, height)
    private val curve = min(radius, min(width, height) / 2)
    private val side = max(WidgetMeasures.side(width, height), if (wide) WidgetMeasures.clear(edge, curve) else 0f)
    private val lift = max(0f, WidgetMeasures.clear(side, curve) - edge)
    private val room = width - 2 * side
    private val full = height - 2 * edge - ROUNDING
    private val area = (width - 2 * WidgetMeasures.side(width, height)) * full
    private val items = content.items
    private val widths = items.map { Widths(text.of(it.label, false), text.of(it.shortLabel, false), WidgetMeasures.value(text, it.value), text.of(it.value, false), text.of(it.detail, false)) }
    private val order = items.indices.sortedByDescending { worth(it) }
    private val sizes = SIZES.map { it * font }.filter { it >= SMALLEST }
    private val comforts = sizes.map(::comfort)
    /** A widget that fills itself has a clock from about four by three cells; below that it would only push values away. */
    private val wantsClock = content.time != null && (!content.automatic || width >= 230f && height >= 215f)
    private val wantsModel = content.model != null
    private val time = content.time?.let { text.of(it, true) } ?: 0f
    private val timeWithMarker = content.timeWithMarker?.let { text.of(it, true) } ?: 0f
    private val date = text.of(content.date, false)
    private val dateWithMarker = text.of(content.dateWithMarker, false)
    private val model = content.model?.let { text.of(it, false) } ?: 0f
    private val sampledLong = text.of(content.sampled, false)
    private val sampledDated = text.of(content.sampledDated, false)
    private val sampledDay = text.of(content.sampledDay, false)
    private val sampledTime = text.of(content.sampledTime, false)
    /** Width of a refresh button with the sample time before it in texts of this [size]. */
    private fun atButton(sampled: WidgetBlock.Sampled, size: Float, icon: Float = BUTTON) = when (sampled) {
        WidgetBlock.Sampled.LONG -> icon + WidgetMeasures.TIME_GAP + sampledLong * size
        WidgetBlock.Sampled.DATED -> icon + WidgetMeasures.TIME_GAP + sampledDated * size
        WidgetBlock.Sampled.SPLIT -> max(icon + WidgetMeasures.TIME_GAP + sampledDay * size, sampledTime * size)
        WidgetBlock.Sampled.NONE -> icon }
    /**
     * Nobody may take old values for new ones, so a widget that fills itself rather leaves out a value than their time. In the smallest ones only
     * screen readers may get it. Somebody who chose the values wants those first.
     */
    private val timeWorth = if (!content.automatic) .3f else if (width >= 110f && height >= 130f) 2.5f else .9f
    private val mostTime = timeWorth + .15f

    /** The value that fills the ring and the one for its opening: temperature belongs to the battery. */
    private val dial = items.indexOfFirst { it.percent != null && it.field != null }.takeIf { it >= 0 }
        ?: items.indexOfFirst { it.field == WidgetField.BATTERY }.takeIf { it >= 0 }
    private val foot = items.indexOfFirst { it.field == WidgetField.TEMPERATURE }.takeIf { it >= 0 && dial != null && items[dial].field == WidgetField.BATTERY }
    private val footFont = min(font, 1.4f)
    /** Values chosen by hand are all kept, and a narrow widget has no room for more: both may have a smaller ring. */
    private val smallestRing = if (!content.automatic || room < 52f) 40 else if (room < 125f) 44 else WidgetMeasures.SMALLEST_RING
    /** The value for the opening as a detail below the ring's name, alone and after the ring's own detail. */
    private val footDetail = foot?.let { text.of(items[it].value, false) } ?: 0f
    private val bothDetails = foot?.let { text.of(WidgetMeasures.both(items[dial!!], items[it]), false) } ?: 0f

    // ---- the search --------------------------------------------------------------------------------------------------

    private var best: Found? = null
    /** The header over the full width that is being tried. */
    private var header: WidgetBlock.Header? = null
    private var headerWorth = 0f
    private val covered get() = header != null
    /** What an arrangement below the header needs to become the best one. */
    private val needed get() = toBeat - headerWorth

    private fun offer(score: Float, blocks: List<WidgetBlock>, button: Boolean, shown: Collection<Int>) {
        if (score <= needed) return
        toBeat = score + headerWorth
        best = Found(toBeat, listOfNotNull(header) + blocks, covered && items.isNotEmpty() || button, shown.toSet() + listOfNotNull(header?.item))
    }

    /** Null when nothing beats the score that was given. */
    fun best(): WidgetLayoutPlan? {
        for (next in useful(topHeaders())) {
            header = next
            headerWorth = next?.let(::worth) ?: 0f
            // Rings are round themselves; only texts in the corners need the lift.
            val tall = full - if (next == null) 0f else lift + next.height - next.inkTop + WidgetMeasures.HEADER_GAP
            val between = tall - if (covered) lift else 2 * lift
            if (items.isEmpty()) { if (next != null && ink(next) + 2 * lift <= full) offer(0f, emptyList(), false, emptySet()) }
            else {
                // What usually wins comes first; the others are then given up early.
                if (between >= SMALLEST) { rings(between); beside(between); tower(between); corner(between) }
                if (tall >= SMALLEST) { stack(tall - lift); alone(tall) }
                if (between >= SMALLEST) grid(between)
            }
        }
        return best?.let(::plan)
    }

    /** Last resort for tiny widgets: one value or the clock as large as it fits. */
    fun smallest(): WidgetLayoutPlan {
        if (items.isEmpty()) {
            val clock = if (time > 0f) min(room * WidgetMeasures.RESERVE / time, full - 2 * lift) else 0f
            return plan(Found(-9f, if (clock < 9f) emptyList() else listOf(WidgetBlock.Header(WidgetBlock.HeaderStyle.STACK, clock, 11f, date = false, model = false, logo = false,
                WidgetBlock.Sampled.NONE, null, BUTTON, heights.whole(WidgetMeasures.CLOCK_BOX * clock), margin(ABOVE * clock), 0f)), clock < 9f, emptySet()))
        }
        val item = dial ?: 0
        val value = min(heights.textFor(full - 2 * lift), room * WidgetMeasures.RESERVE / (widths[item].value + GLYPH_LINE + .35f)).coerceAtLeast(7f)
        return plan(Found(-9f, listOf(WidgetBlock.Values(listOf(item), WidgetBlock.Style.LINE, WidgetBlock.Names.NONE, value, value * .72f, 0f, 0f, 0f, 0f, WidgetBlock.Sampled.NONE, 0f, 0f, 0f,
            heights.line(value), margin(ABOVE * value), margin(BELOW * value))), false, setOf(item)))
    }

    private fun plan(found: Found): WidgetLayoutPlan {
        val first = found.blocks.firstOrNull()
        /** How much of the lift a part needs at the top or bottom of the widget. */
        fun lifted(block: WidgetBlock?, atTop: Boolean): Float = when (block) {
            is WidgetBlock.Header -> lift
            // A single line stands in the middle, and texts below a disc are away from the corners unless the widget is very narrow.
            is WidgetBlock.Values -> if (first is WidgetBlock.Values && found.blocks.size == 1) 0f else if (block.style != WidgetBlock.Style.DISC) lift else if (block.items.size == 1) lift else 0f
            is WidgetBlock.Beside -> if (atTop) lifted(block.right.first(), true) else max(lifted(block.left.last(), false), lifted(block.right.last(), false))
            else -> 0f
        }
        val top = (edge + lifted(first, true) - (first?.inkTop ?: 0f)).coerceAtLeast(0f)
        // The button stands level with the line it belongs to.
        fun center(block: WidgetBlock?, offset: Float): Float = when (block) {
            is WidgetBlock.Header -> offset + when (block.style) {
                WidgetBlock.HeaderStyle.LINE -> block.height / 2
                WidgetBlock.HeaderStyle.TIME -> block.icon / 2
                WidgetBlock.HeaderStyle.WIDE -> (block.height + block.inkTop - if (block.model) heights.line(block.textSize) else 0f) / 2
                else -> block.inkTop + block.icon / 2
            }
            is WidgetBlock.Beside -> center(block.right.first(), offset + block.inkTop - block.right.first().inkTop)
            is WidgetBlock.Values -> offset + when (block.style) {
                WidgetBlock.Style.DISC -> block.disc / 2
                WidgetBlock.Style.BLOCK -> CAPITAL * block.nameSize
                WidgetBlock.Style.LINE -> CAPITAL * block.valueSize
            }
            else -> edge + BUTTON / 2
        }
        val header = first as? WidgetBlock.Header ?: (first as? WidgetBlock.Beside)?.right?.first() as? WidgetBlock.Header
        val icon = header?.icon ?: BUTTON
        val single = first.takeIf { found.blocks.size == 1 } as? WidgetBlock.Values
        val low = single != null && height < LOW
        // On a single low line the button stands beside everything, not only beside the texts.
        val blocks = if (low && single != null) listOf(single.copy(spare = if (single.endRoom > 0f) single.endRoom else single.spare, endRoom = 0f, only = true)) else found.blocks
        val last = blocks.lastOrNull()
        val bottom = (edge + lifted(last, false) - (last?.inkBottom ?: 0f)).coerceAtLeast(0f)
        // A single line is drawn in the middle of the room.
        val start = if (single == null) top else top + max(0f, height - top - bottom - single.height) / 2
        return WidgetLayoutPlan(side, top, bottom, blocks,
            if (found.button) WidgetLayoutPlan.Refresh(icon, if (low) height / 2 else center(first, start).coerceAtLeast(icon / 2 + 3f)) else null,
            found.shown, found.score)
    }

    // ---- what the parts are worth ------------------------------------------------------------------------------------

    /** No value takes the place of the refresh button. */
    private val buttonWorth = if (content.automatic) (items.maxOfOrNull { it.worth } ?: 1f) + BUTTON_WORTH else 2 * CHOSEN
    private fun worth(item: Int) = if (content.automatic) items[item].worth else CHOSEN + items[item].worth * .1f
    private fun worth(chosen: List<Int>) = chosen.sumOf { worth(it).toDouble() }.toFloat()
    /** The most a list of these values can get. */
    private fun most(chosen: List<Int>): Float { var sum = MOST_COMFORT; for (item in chosen) sum += limits[item]; return sum }
    private val limits = FloatArray(items.size) { worth(it) + FULL_NAME + if (detailed(it)) DETAIL else 0f }
    private fun detailed(item: Int) = items[item].percent != null && items[item].field != null && items[item].detail.isNotEmpty()
    private fun worth(header: WidgetBlock.Header): Float {
        var worth = buttonWorth
        if (header.timeSize > 0f) worth += (if (content.automatic) .8f else CHOSEN) + .25f * ln(header.timeSize / 30f)
        if (header.date) worth += .3f
        if (header.model) worth += (if (content.automatic) content.modelWorth else CHOSEN * .6f) + if (!header.logo) 0f else if (content.automatic) .05f else .3f
        // In a low widget a line for itself costs too much.
        if ((header.style == WidgetBlock.HeaderStyle.LINE || header.style == WidgetBlock.HeaderStyle.TIME) && height < 100f) worth -= .3f
        worth += worth(header.sampled)
        return worth + (header.item?.let { worth(it) - .12f } ?: 0f)
    }
    private fun worth(sampled: WidgetBlock.Sampled) = when (sampled) {
        WidgetBlock.Sampled.LONG -> mostTime; WidgetBlock.Sampled.DATED -> timeWorth + .12f; WidgetBlock.Sampled.SPLIT -> timeWorth; else -> 0f }
    private fun worth(block: WidgetBlock.Dial) = worth(block.item) + (block.foot?.let(::worth) ?: 0f) + RING_SIZE_WORTH * ln(block.size / 64f) +
        (if (block.stateSize > 0f) .14f else 0f) + if (block.footLabelSize > 0f || block.foot == null && block.footSize > 0f) .1f else 0f
    private fun worth(block: WidgetBlock.Dials) = RING_SIZE_WORTH * ln(block.dials.first().size / 64f) + ANOTHER_RING * (block.dials.size - 1) + block.dials.sumOf { ring ->
        (worth(ring.item) + (ring.foot?.let(::worth) ?: 0f) + (if (ring.footFull) FULL_NAME else SHORT_NAME) + if (ring.footLabelSize > 0f) DETAIL else 0f).toDouble() }.toFloat()
    private fun comfort(size: Float): Float { val scale = size / (15f * font); return if (scale >= 1f) .35f * ln(scale) else -2.4f * (1f - scale) }
    /** Room that stays empty although the gaps are wide enough already. */
    private fun waste(width: Float, height: Float) = WASTE * max(0f, width) * max(0f, height) / area
    /** The same above and below a ring, where a little room always looks right. */
    private fun around(ring: WidgetBlock.Dial, tall: Float) = waste(ring.width, tall * .9f - ink(ring))
    /** The [count] most useful values besides those shown already, in their usual order. */
    private fun pick(count: Int, without: Set<Int>): List<Int> {
        var key = count
        for (item in without) key = key or (1 shl (item + 5))
        return picks.getOrPut(key) { order.filter { it !in without }.take(count).sorted() }
    }
    private val picks = HashMap<Int, List<Int>>()
    private fun ink(block: WidgetBlock) = block.height - block.inkTop - block.inkBottom
    /** The empty parts of text boxes may lie in the margin, but not outside the widget. */
    private fun margin(empty: Float) = min(empty, edge)

    // ---- parts ---------------------------------------------------------------------------------------------------------

    /** Null when its texts do not fit. [named]: the opening also names its value; [widest]: its texts may be a little wider than the ring. */
    private fun dial(size: Float, foot: Int?, named: Boolean, widest: Float = Float.MAX_VALUE): WidgetBlock.Dial? {
        val item = dial ?: return null
        val real = min(size, LARGEST_RING).toInt()
        if (real < smallestRing) return null
        val glyph = if (real < WidgetMeasures.SYMBOL_RING) 0f else real * .16f
        val number = min(real * if (glyph > 0f) .272f else .32f, real * .66f / max(widths[item].value, WidgetMeasures.FULL_NUMBER))
        val wanted = (real * .082f).coerceIn(10f, 14f) * min(font, 1.25f)
        val state = if (real >= 72 && widths[item].detail in .01f..real * .55f / wanted) wanted else 0f
        val footSize = if (foot != null) min(footSize(real.toFloat()), number) else if (named) (9f + real * .03f).coerceIn(10.5f, 15f) * footFont else 0f
        val labelSize = if (named && foot != null) (footSize * .7f).coerceAtLeast(10.5f * min(footFont, 1.2f)) else 0f
        val nameSize = if (foot == null) footSize else labelSize
        val full = widths[foot ?: item].label * nameSize <= real * .9f
        val footWidth = max((if (full) widths[foot ?: item].label else widths[foot ?: item].short) * nameSize, if (foot == null) 0f else widths[foot].value * footSize)
        if (footWidth > min(real * 1.1f, widest * WidgetMeasures.RESERVE)) return null
        val footTop = heights.whole(real * RING + 2.5f - footSize * .18f)
        return WidgetBlock.Dial(item, false, real, number, glyph, state, (real - glyph - heights.line(number) - heights.line(state)) / 2 - real * .012f,
            foot, footSize, labelSize, full, footTop, max(real.toFloat(), footWidth),
            if (footSize == 0f) heights.whole(real * WidgetMeasures.RING_PICTURE) else footTop + heights.line(footSize) + heights.line(labelSize),
            margin(if (footSize == 0f) real * (WidgetMeasures.RING_PICTURE - RING) else BELOW * if (labelSize > 0f) labelSize else footSize))
    }
    /** Width of the lowest text in the opening of a ring. */
    private fun lastLine(ring: WidgetBlock.Dial): Float {
        val own = widths[ring.foot ?: ring.item]
        return if (ring.foot != null && ring.footLabelSize == 0f) own.value * ring.footSize
            else (if (ring.footFull) own.label else own.short) * if (ring.foot == null) ring.footSize else ring.footLabelSize
    }
    private fun footSize(size: Float) = (11.5f + size * .04f).coerceIn(13f, 24f) * footFont
    /** Largest ring whose opening text still ends within [height]. */
    private fun dialSize(height: Float, foot: Int?, named: Boolean = false) = when {
        foot != null -> (height - 2.5f - 8.74f * footFont - if (named) 13.4f * footFont else 0f) / (RING + .0304f * footFont)
        named -> (height - 2.5f - 8.4f * footFont) / (RING + .02f * footFont)
        else -> (height - 1f) / RING
    }
    /** Whether the refresh button fits beside a ring in the middle that begins [below] the top. */
    private fun clearOfCorner(ring: Int, below: Float = 0f) = below > BUTTON + 1.5f || room / 2 > BUTTON && hypot(room / 2 - BUTTON, below + ring / 2f - BUTTON) >= ring / 2f + 1.5f

    /** What a line contains decides its height: only texts, also a bar or ring, or details as well. */
    private enum class Kind { PLAIN, BARRED, EXPLAINED }

    /** Everything that depends only on the style and the text size of a line. Hundreds of attempts use the same few sizes. */
    private inner class Scale(val style: WidgetBlock.Style, val value: Float) {
        val name = (if (style == WidgetBlock.Style.LINE) value * .72f else 6.5f * font + value * .27f).coerceIn(10.6f * min(font, 1f), 15f * max(font, 1f))
        val detail = max(10f * min(font, 1f), name * .94f)
        val disc = if (style == WidgetBlock.Style.DISC) WidgetMeasures.disc(value) else 0f
        /** Smallest and best distance between two lines. */
        val least = value * if (style == WidgetBlock.Style.LINE) .06f else .3f
        val ideal = value * if (style == WidgetBlock.Style.LINE) .42f else .62f
        private val tall = FloatArray(Kind.entries.size) { kind -> when (style) {
            WidgetBlock.Style.BLOCK -> max(heights.line(name), heights.whole(name * GLYPH_BLOCK)) + heights.line(value) + if (kind == Kind.EXPLAINED.ordinal) heights.line(detail) else 0f
            WidgetBlock.Style.DISC -> heights.whole(disc) + heights.whole(WidgetMeasures.DISC_GAP) + heights.line(value) + heights.line(name)
            WidgetBlock.Style.LINE -> heights.line(value) + if (kind == Kind.PLAIN.ordinal) 0f else heights.whole(WidgetMeasures.BAR_GAP) + heights.whole(WidgetMeasures.bar(value)) +
                if (kind == Kind.EXPLAINED.ordinal) heights.whole(WidgetMeasures.DETAIL_GAP) + heights.line(detail) else heights.whole(BELOW * value)
        } }
        fun height(kind: Kind) = tall[kind.ordinal]
        /** Empty parts of the first and the last text box. Bars reach down to the end of their line, letters do not. */
        val above = when (style) { WidgetBlock.Style.BLOCK -> margin(ABOVE * name); WidgetBlock.Style.LINE -> margin(ABOVE * value); WidgetBlock.Style.DISC -> 0f }
        fun below(kind: Kind) = when {
            style == WidgetBlock.Style.DISC -> margin(BELOW * name)
            kind == Kind.EXPLAINED -> margin(BELOW * detail)
            style == WidgetBlock.Style.LINE && kind == Kind.BARRED -> 0f
            else -> margin(BELOW * value)
        }
    }
    private val scales = arrayOfNulls<Scale>(WidgetBlock.Style.entries.size * sizes.size)
    private fun scale(style: WidgetBlock.Style, size: Int): Scale {
        val place = style.ordinal * sizes.size + size
        return scales[place] ?: Scale(style, sizes[size]).also { scales[place] = it }
    }

    /** Values in lines, each line with its own number of [columns]. [free]: one place of the first line belongs to the refresh button. */
    private inner class Split(val chosen: List<Int>, val parts: List<List<Int>>, val columns: List<Int>, val free: Int, val mixed: Boolean,
        /** The refresh button stands behind the only line and takes no more room than it needs. */
        val tail: Boolean = false) {
        /** Places at the end that stay empty. */
        val holes = columns.sum() - free - chosen.size
        val widest = columns.max()
        val worth = worth(chosen)
        private val kinds = parts.map { part -> if (part.any { items[it].percent != null }) Kind.BARRED else Kind.PLAIN }
        private val explained = parts.mapIndexed { row, part -> if (part.any(::detailed)) Kind.EXPLAINED else kinds[row] }
        fun kinds(details: Boolean) = if (details) explained else kinds
        /** Details only where all values of a line have one, so every line stays even. */
        val details = if (parts.all { part -> part.all(::detailed) || part.none(::detailed) }) chosen.count(::detailed) else 0
    }
    /** The same columns in every line. With several of them the button gets a place of its own, together with the sample time when that fits. */
    private fun even(chosen: List<Int>, columns: Int, button: Boolean): Split {
        val free = if (button && columns > 1) 1 else 0
        val lines = (chosen.size + free + columns - 1) / columns
        return Split(chosen, List(lines) { row -> chosen.subList(if (row == 0) 0 else row * columns - free, min(chosen.size, (row + 1) * columns - free)) }, List(lines) { columns }, free, false)
    }
    /** Two and three values a line, so that every line is full; percentages do not share a line with other values. */
    private fun mixed(chosen: List<Int>): Split? {
        val parts = ArrayList<List<Int>>()
        var start = 0
        while (start < chosen.size) {
            var end = start
            while (end < chosen.size && (items[chosen[end]].percent != null) == (items[chosen[start]].percent != null)) end++
            while (start < end) {
                val count = when (end - start) { 1 -> return null; 2, 4 -> 2; else -> 3 }
                parts += chosen.subList(start, start + count)
                start += count
            }
        }
        val columns = parts.map { it.size }
        return if (columns.distinct().size < 2) null else Split(chosen, parts, columns, 0, true)
    }
    /** All ways to share [chosen] out over the lines, from one column to as many as the widget has room for. */
    private fun splits(chosen: List<Int>, button: Boolean): List<Split> = (if (button) buttonSplits else plainSplits).getOrPut(chosen) {
        (1..min(chosen.size + if (button) 1 else 0, (room / NARROWEST).toInt()).coerceIn(1, 9)).map { even(chosen, it, button) } +
            listOfNotNull(if (!button) mixed(chosen) else if (chosen.size > 1) Split(chosen, listOf(chosen), listOf(chosen.size), 0, mixed = false, tail = true) else null)
    }
    private val buttonSplits = HashMap<List<Int>, List<Split>>()
    private val plainSplits = HashMap<List<Int>, List<Split>>()

    /** One way to show values below each other. [above] is the height of what stands above them in the same column, [button] says that the refresh button stands in the first line. */
    private inner class Lines(private val split: Split, private val room: Float, private val tall: Float, private val style: WidgetBlock.Style,
        private val above: Float, button: Boolean, private val bonus: Float = 0f) {
        private val parts = split.parts
        private val gaps = parts.size - 1 + if (above > 0f) 1 else 0
        private val end = if (button && split.free == 0 && !split.tail) WidgetMeasures.BUTTON_ROOM else 0f
        private val tail = if (split.tail) WidgetMeasures.BUTTON_ROOM else 0f

        /** The value at the end of a line must not look as if it belonged to the next symbol. */
        private fun between(columns: Int) = if (columns < 2) 0f else if (style == WidgetBlock.Style.LINE) (room * .075f).coerceIn(COLUMN_GAP, LINE_GAP) else COLUMN_GAP
        private fun cell(row: Int): Float { val columns = split.columns[row]; return (room - tail - between(columns) * (columns - 1)) / columns }
        private fun natural(scale: Scale, details: Boolean): Float {
            val kinds = split.kinds(details)
            var sum = above - (if (above > 0f) 0f else scale.above) - scale.below(kinds.last())
            for (kind in kinds) sum += scale.height(kind)
            return sum
        }

        /** Symbol, name and value on one line. */
        private fun line(item: Int, scale: Scale, names: WidgetBlock.Names) = scale.value * GLYPH_LINE + WidgetMeasures.GLYPH_GAP + widths[item].value * scale.value +
            when (names) { WidgetBlock.Names.FULL -> widths[item].label * scale.name + 7f; WidgetBlock.Names.SHORT -> widths[item].short * scale.name + 7f; else -> 0f }
        /** Without bars nothing needs the whole width of a column, and a value at its far end would look as if it belonged to the next symbol. */
        private fun near(row: Int, scale: Scale, names: WidgetBlock.Names) =
            if (style != WidgetBlock.Style.LINE || split.columns[row] < 2 || row == 0 && end > 0f || split.kinds(false).any { it != Kind.PLAIN }) 0f
            else max(0f, cell(row) - parts[row].maxOf { line(it, scale, names) } / WidgetMeasures.RESERVE - 9f)

        private fun fits(row: Int, scale: Scale, names: WidgetBlock.Names, details: Boolean): Boolean {
            val part = parts[row]
            val free = cell(row) * WidgetMeasures.RESERVE
            for (place in part.indices) {
                val own = widths[part[place]]
                val value = own.value * scale.value
                val label = when (names) { WidgetBlock.Names.FULL -> own.label; WidgetBlock.Names.SHORT -> own.short; else -> 0f } * scale.name
                val taken = if (row == 0 && place == 0) end else 0f
                val need = when (style) {
                    WidgetBlock.Style.BLOCK -> max(scale.name * GLYPH_BLOCK + 4f + label + taken, value + if (items[part[place]].percent != null) 8f + scale.value else 0f)
                    WidgetBlock.Style.LINE -> line(part[place], scale, names) + taken
                    WidgetBlock.Style.DISC -> max(max(label, value), scale.disc)
                }
                if (need > free || details && detailed(part[place]) && own.detail * scale.detail > free) return false
            }
            return true
        }
        /** Lines with less room for each value may use the short names. */
        private fun names(row: Int, scale: Scale, names: WidgetBlock.Names, details: Boolean) = when {
            fits(row, scale, names, details) -> names
            split.mixed && names == WidgetBlock.Names.FULL && fits(row, scale, WidgetBlock.Names.SHORT, details) -> WidgetBlock.Names.SHORT
            else -> null
        }
        private fun fits(scale: Scale, names: WidgetBlock.Names, details: Boolean): Boolean {
            if (natural(scale, details) + gaps * scale.least > tall) return false
            for (row in parts.indices) if (names(row, scale, names, details) == null) return false
            return true
        }
        fun fitsNamed() = fits(scale(style, 0), WidgetBlock.Names.SHORT, false)

        /** Short texts leave a hole in a wide column, and between a name and its value. */
        private fun loose(scale: Scale): Float {
            var sum = 0f
            for (row in parts.indices) {
                val cell = cell(row)
                for (item in parts[row]) {
                    val text = widths[item].value * scale.value
                    val label = widths[item].label * scale.name
                    sum += when {
                        items[item].percent != null && style != WidgetBlock.Style.DISC -> 0f
                        split.columns[row] > 1 -> if (style == WidgetBlock.Style.LINE && text + label < cell * .7f) .15f else 0f
                        style == WidgetBlock.Style.BLOCK -> if (max(text, label) < cell * .35f) .5f else if (max(text, label) < cell * .6f) .15f else 0f
                        style == WidgetBlock.Style.DISC -> if (max(text, label) < cell * .5f) .2f else 0f
                        else -> if (text + label < cell * .42f) .05f else 0f
                    }
                }
            }
            return sum
        }

        /** The place that belongs to the refresh button also has the sample time, as complete as it fits. */
        private val sampled = if (split.free == 0) WidgetBlock.Sampled.NONE else TIMES.firstOrNull {
            val two = it == WidgetBlock.Sampled.SPLIT
            // On the only line of a low widget the button stands in the middle, so neither of two lines may reach below it.
            val need = if (two && parts.size == 1 && height < LOW && room == this@WidgetArranger.room) WidgetMeasures.BUTTON_ROOM + max(sampledDay, sampledTime) * NAME * font else atButton(it, NAME * font)
            (!two || style == WidgetBlock.Style.BLOCK) && need <= cell(0) * WidgetMeasures.RESERVE } ?: WidgetBlock.Sampled.NONE
        // High lists look calmer with a header above than with the button between their values.
        private val worth = split.worth + bonus - HOLE * split.holes + worth(sampled) - if (split.free == 1 && parts.size > 2) .35f else 0f

        /** How comfortable a text size is, and what it costs to leave room empty. */
        private fun points(size: Int, details: Boolean): Float {
            val scale = scale(style, size)
            val spare = tall - natural(scale, details) - gaps * scale.least
            return comforts[size] - waste(room, spare - gaps * scale.ideal - scale.value * .3f) - loose(scale) -
                waste(split.holes * cell(parts.lastIndex), scale.height(split.kinds(details).last()))
        }
        private inline fun rows(score: Float, scale: Scale, details: Boolean, names: (Int) -> WidgetBlock.Names): Rows {
            val kinds = split.kinds(details)
            return Rows(score, parts.mapIndexed { row, part ->
                val columns = split.columns[row]
                val shown = names(row)
                WidgetBlock.Values(part, style, shown, scale.value, scale.name, if (kinds[row] == Kind.EXPLAINED) scale.detail else 0f,
                    between(columns), near(row, scale, shown), tail + (cell(row) + between(columns)) * (columns - part.size), if (row == 0) sampled else WidgetBlock.Sampled.NONE,
                    if (row == 0 && sampled != WidgetBlock.Sampled.NONE) NAME * font else 0f, if (row == 0) end else 0f,
                    scale.disc, scale.height(kinds[row]), scale.above, scale.below(kinds[row]))
            }, scale.value)
        }

        /** The most comfortable way to show the values with their names; null when none fits or gets more than [needed] points. */
        fun best(largest: Float, needed: Float): Rows? {
            if (style == WidgetBlock.Style.DISC && (split.free > 0 || end > 0f)) return null
            val limit = min(largest, when (style) { WidgetBlock.Style.LINE -> LARGEST_LINE; WidgetBlock.Style.BLOCK -> LARGEST_BLOCK; WidgetBlock.Style.DISC -> LARGEST_DISC } * font)
            val more = if (style == WidgetBlock.Style.DISC) 0 else split.details
            var best: Rows? = null
            for (names in NAMED) for (details in if (more > 0) BOTH else WITHOUT) {
                val most = worth + (if (details) DETAIL * more else 0f) + split.chosen.size * if (names == WidgetBlock.Names.FULL) FULL_NAME else SHORT_NAME
                val size = largestFitting(limit, (best?.score ?: needed) - most) { fits(scale(style, it), names, details) }
                if (size < 0) continue
                val score = most + points(size, details)
                if (score > (best?.score ?: needed)) scale(style, size).let { scale -> best = rows(score, scale, details) { row -> names(row, scale, names, details) ?: names } }
            }
            return best
        }

        /** Last resort for narrow lists: only the symbols, and a short name on every line that has room for it unless it is [bare]. */
        fun symbols(largest: Float, needed: Float, bare: Boolean = false): Rows? {
            var best: Rows? = null
            for (size in sizes.indices) {
                val scale = scale(style, size)
                if (scale.value > min(largest, LARGEST_LINE * font) || !fits(scale, WidgetBlock.Names.NONE, false)) break
                fun named(row: Int) = !bare && fits(row, scale, WidgetBlock.Names.SHORT, false)
                val score = worth + points(size, false) + SHORT_NAME * parts.indices.sumOf { if (named(it)) parts[it].size else 0 }
                if (score > (best?.score ?: needed)) best = rows(score, scale, false) { if (named(it)) WidgetBlock.Names.SHORT else WidgetBlock.Names.NONE }
            }
            return best
        }
    }

    /** Place of the largest text size up to [largest] that fits; -1 when it would have to be so small that it is no more comfortable than [least]. */
    private inline fun largestFitting(largest: Float, least: Float, fits: (Int) -> Boolean): Int {
        var low = comforts.indexOfFirst { it > least }
        if (low < 0 || sizes[low] > largest || !fits(low)) return -1
        var high = sizes.lastIndex
        while (low < high) {
            val middle = (low + high + 1) / 2
            if (sizes[middle] <= largest && fits(middle)) low = middle else high = middle - 1
        }
        return low
    }
    /**
     * The best style and number of columns for a list. Symbols alone are better than nothing, but only when names do not fit at all.
     * [aligned] is the number of rings above it: only values in the same columns, or on one full line, look as if they belonged to them.
     */
    private fun list(chosen: List<Int>, room: Float, tall: Float, above: Float, button: Boolean, most: Int = 4, styles: List<WidgetBlock.Style> = TEXTS,
        largest: Float = Float.MAX_VALUE, needed: Float = Float.NEGATIVE_INFINITY, aligned: Int = 0, symbols: Boolean = true): Rows? {
        if (chosen.isEmpty() || most(chosen) + (if (button) mostTime else 0f) + (if (aligned > 0) ALIGNED else 0f) <= needed) return null
        val splits = splits(chosen, button)
        val columns = max(1, min(most, (room / NARROWEST).toInt()))
        var best: Rows? = null
        for (even in if (aligned > 1) BOTH else WITHOUT) if (best == null) for (style in styles) for (split in splits) if (split.widest <= columns) {
            val same = split.widest == aligned && split.holes == 0 && !split.mixed
            if (even && !same && split.parts.size > 1) continue
            Lines(split, room, tall, style, above, button, if (same) ALIGNED else 0f).best(largest, best?.score ?: needed)?.let { best = it }
        }
        if (best != null || !symbols || splits[0].worth + MOST_COMFORT <= needed) return best
        if (splits.any { it.widest <= columns && !it.mixed && Lines(it, room, tall, WidgetBlock.Style.LINE, above, button).fitsNamed() }) return null
        return Lines(splits[0], room, tall, WidgetBlock.Style.LINE, above, button).symbols(largest, needed)
    }
    /** Tries fewer and fewer values and stops once they are comfortably large, or at [STOP] because fewer values cannot win either. */
    private inline fun fewer(available: Int, build: (Int) -> Float?) {
        for (count in available downTo 1) if ((build(count) ?: 0f) >= 15.5f * font) return
    }

    // ---- arrangements ------------------------------------------------------------------------------------------------

    /** Nothing but the ring: one cell. */
    private fun alone(tall: Float) {
        if (dial == null) return plate(tall)
        for (foot in listOf(foot, null).distinct()) for (named in BOTH) for (step in DIAL_STEPS) {
            val ring = dial(min(room, dialSize(tall, foot, named)) * step, foot, named, widest = room) ?: continue
            val free = max(0f, tall - ink(ring)) / 2
            // The text in the opening stays clear of the round corners as well.
            if (edge + (if (covered) 0f else free) < WidgetMeasures.clear(side + (room - lastLine(ring)) / 2, curve)) continue
            val button = !covered && clearOfCorner(ring.size, free)
            offer(worth(ring) + (if (button) buttonWorth else 0f) - around(ring, tall) - waste(room - ring.size, tall) * .5f, listOf(ring), button, setOfNotNull(ring.item, ring.foot))
        }
    }
    /** A value without a percentage has no ring to fill; it stands on a plate in its color. */
    private fun plate(tall: Float) {
        val name = (8f + min(room, tall) * .032f).coerceIn(11f, 15f) * footFont
        val size = min(min(room, tall - 1f - heights.line(name)), 190f).toInt()
        val free = room * WidgetMeasures.RESERVE
        val full = widths[0].label * name <= free
        if (size < smallestRing || !full && widths[0].short * name > free) return
        val number = min(size * .27f, size * .84f / widths[0].value)
        val glyph = size * .24f
        val button = !covered && clearOfCorner(size)
        val plate = WidgetBlock.Dial(0, true, size, number, glyph, 0f, (size - glyph - heights.line(number)) / 2 - size * .02f, null, name, 0f, full, size + 1f,
            size.toFloat(), heights.whole(size + 1f) + heights.line(name), margin(BELOW * name))
        offer(worth(0) + RING_SIZE_WORTH * ln(size / 64f) + (if (button) buttonWorth else 0f) - waste(room - size, tall) * .5f, listOf(plate), button, setOf(0))
    }

    /** Ring on top, list below: higher than wide. */
    private fun stack(tall: Float) {
        if (dial == null || room > tall * 1.05f || room > 360f) return
        val taken = setOfNotNull(dial, foot)
        // The refresh button stands in the free corner beside the ring, or together with the sample time above it.
        for (inner in if (covered) listOf(null) else buttonLines(room) + null) {
            val rest = tall - (inner?.let { it.height - it.inkTop + lift + 5f } ?: 0f)
            for (step in DIAL_STEPS) for (named in if (foot != null) BOTH else WITHOUT) {
                val ring = dial(min(room, rest * .7f) * step, foot, named, widest = room) ?: continue
                val button = !covered && (inner != null || clearOfCorner(ring.size))
                val base = worth(ring) + (inner?.let(::worth) ?: if (button) buttonWorth else 0f) - waste(room - ring.size, ink(ring)) * .35f
                fewer(items.size - taken.size) { count ->
                    val chosen = pick(count, taken)
                    if (base + most(chosen) <= needed) return@fewer STOP
                    val list = list(chosen, room, rest, ring.height, false, most = if (room > 150f) 3 else 1, styles = ALL, needed = needed - base)
                    if (list != null) offer(base + list.score, listOfNotNull(inner, ring) + list.blocks, button, taken + chosen)
                    list?.valueSize
                }
            }
        }
    }

    /** Ring with short lines beside it, the other values below over the full width: small squares. */
    private fun corner(tall: Float) {
        if (dial == null || room > 240f || tall < 74f || tall > room * 2.2f) return
        val taken = setOfNotNull(dial, foot)
        for (step in DIAL_STEPS) {
            val ring = dial(min(room * .56f, dialSize(tall * .72f, foot)) * step, foot, false) ?: continue
            val gap = 7f + ring.size * .04f
            val rest = room - ring.width - gap
            if (rest < 36f) continue
            for (inner in if (covered) listOf(null) else buttonLines(rest) + null) for (beside in 2 downTo if (inner == null || inner.sampled == WidgetBlock.Sampled.NONE) 1 else 0) {
                val small = items.indices.filter { it !in taken && items[it].percent != null && items[it].field != null }.take(beside)
                if (small.size < beside) continue
                val above = inner?.run { height - inkTop } ?: 0f
                val button = inner == null && !covered
                val base = worth(ring) + (inner?.let(::worth) ?: if (button) buttonWorth else 0f) - .25f
                if (base + most(items.indices - taken) <= needed) continue
                fun right(largest: Float): Rows? {
                    // Beside a small ring there may be room for the sample time only.
                    if (small.isEmpty()) return min(largest, sizes.last()).let { Rows(comfort(it), emptyList(), it) }
                    val named = list(small, rest, ink(ring), above, button, most = 1, largest = largest)
                    return Lines(splits(small, button)[0], rest, ink(ring), WidgetBlock.Style.LINE, above, button).symbols(largest, named?.score ?: Float.NEGATIVE_INFINITY, bare = true) ?: named
                }
                fun block(right: Rows): WidgetBlock.Beside {
                    val end = listOfNotNull(inner) + right.blocks
                    return WidgetBlock.Beside(listOf(ring), end, gap, false, ink(ring) + end.first().inkTop + max(ring.inkBottom, end.last().inkBottom))
                }
                val widest = right(Float.MAX_VALUE)?.takeIf { small.isNotEmpty() || inner != null && ink(inner) <= ink(ring) } ?: continue
                fewer(items.size - taken.size - small.size) { count ->
                    val chosen = pick(count, taken + small)
                    var right = widest
                    var block = block(right)
                    val below = list(chosen, room, tall, block.height - block.inkTop, false, most = 1, styles = LINES, largest = right.valueSize * 1.1f, needed = needed - base - most(small) + MOST_COMFORT)
                    if (below != null) {
                        if (right.valueSize > below.valueSize * 1.15f) { right = right(below.valueSize * 1.15f) ?: right; block = block(right) }
                        // The text size counts once, not for each part.
                        offer(base + right.score - comfort(right.valueSize) + below.score, listOf(block) + below.blocks, !covered, taken + small + chosen)
                    }
                    below?.valueSize
                }
            }
        }
    }

    /** Ring with a few values beside it, the others in even columns below both: large widgets that are higher than wide. */
    private fun tower(tall: Float) {
        if (dial == null || room <= 240f || tall < room * .9f) return
        val taken = setOfNotNull(dial, foot)
        for (named in if (foot != null) BOTH else WITHOUT) for (step in DIAL_STEPS) {
            val ring = dial(min(room * .57f, dialSize(tall * .7f, foot, named)) * step, foot, named) ?: continue
            val gap = 9f + ring.size * .05f
            val rest = room - ring.width - gap
            for (inner in if (covered) listOf(null) else useful(innerHeaders(rest, ink(ring)))) {
                val lead = taken + listOfNotNull(inner?.item)
                val above = inner?.run { height - inkTop } ?: 0f
                val button = inner == null && !covered
                val base = worth(ring) + (inner?.let(::worth) ?: if (button) buttonWorth else 0f)
                for (count in 2..3) fewer(items.size - lead.size - count) { more ->
                    val all = pick(count + more, lead)
                    if (base + most(all) + (if (button) mostTime else 0f) <= needed) return@fewer STOP
                    val near = all.take(count)
                    val far = all.drop(count)
                    var right = list(near, rest, ink(ring), above, button, most = 1, needed = needed - base - most(far) + MOST_COMFORT) ?: return@fewer null
                    fun block() = WidgetBlock.Beside(listOf(ring), listOfNotNull(inner) + right.blocks, gap, false,
                        ink(ring) + (inner ?: right.blocks.first()).inkTop + max(ring.inkBottom, right.blocks.last().inkBottom))
                    var block = block()
                    val below = list(far, room, tall, block.height - block.inkTop, false, most = 4, styles = ALL, largest = right.valueSize, needed = needed - base - right.score + comforts.first()) ?: return@fewer null
                    if (below.valueSize < right.valueSize) {
                        right = list(near, rest, ink(ring), above, button, most = 1, largest = below.valueSize) ?: return@fewer null
                        block = block()
                    }
                    // The text size counts once, not for each part.
                    offer(base + right.score + below.score - comfort(below.valueSize), listOf(block) + below.blocks, !covered, lead + all)
                    below.valueSize
                }
            }
        }
    }

    /** Two to five equal rings side by side, the other values in even lines below: wide and large widgets. */
    private fun rings(tall: Float) {
        val bars = items.indices.filter { items[it].percent != null }
        if (dial == null || dial !in bars || bars.size < 2 || room < 190f || tall < 92f) return
        // Values of the phone stay together, and so do devices.
        val phone = items[bars[1]].field != null
        for (count in listOf(bars.size, bars.count { it == dial || (items[it].field != null) == phone }).distinct()) {
            val cell = (room - RING_GAP * (count - 1)) / count
            if (count > 5 || cell !in 62f..WIDEST_CELL) continue
            for (inner in if (covered) listOf(null) else useful(innerHeaders(room, 0f)).filterNotNull()) {
                val rest = tall - (inner?.let { it.height - it.inkTop + WidgetMeasures.HEADER_GAP } ?: 0f)
                for (warm in listOf(foot, null).distinct()) for (step in DIAL_STEPS) {
                    val row = dials(bars.take(count), cell * step, cell, warm) ?: continue
                    if (ink(row) > rest) continue
                    val shown = bars.take(count) + listOfNotNull(warm, inner?.item)
                    val base = worth(row) + (inner?.let(::worth) ?: 0f) - waste((cell - row.dials.first().size) * count, ink(row)) * .35f
                    if (shown.size == items.size) offer(base - waste(room, rest * .9f - ink(row)), listOfNotNull(inner, row), true, shown)
                    fewer(items.size - shown.size) { more ->
                        val chosen = pick(more, shown.toSet())
                        if (base + most(chosen) + ALIGNED <= needed) return@fewer STOP
                        val list = list(chosen, room, rest, row.height, false, most = 5, styles = ALL, needed = needed - base, aligned = count)
                        if (list != null) offer(base + list.score, listOfNotNull(inner, row) + list.blocks, true, shown + chosen)
                        list?.valueSize
                    }
                }
            }
        }
    }
    /**
     * Null when the texts below the rings do not fit. Every opening names its ring. [foot] is another value that follows below the name of the
     * first one, after its own detail when both fit.
     */
    private fun dials(chosen: List<Int>, wanted: Float, cell: Float, foot: Int?): WidgetBlock.Dials? {
        val size = min(wanted, LARGEST_OF_SEVERAL).toInt()
        if (size < SMALLEST_OF_SEVERAL) return null
        val number = min(size * .272f, size * .66f / max(chosen.maxOf { widths[it].value }, WidgetMeasures.FULL_NUMBER))
        val glyph = size * .16f
        val textTop = (size - glyph - heights.line(number)) / 2 - size * .012f
        val name = (9.2f + size * .03f).coerceIn(10.6f, 14.5f) * footFont
        val detail = max(10f, name * .88f)
        val free = cell * WidgetMeasures.RESERVE
        val full = chosen.all { widths[it].label * name <= free }
        if (!full && chosen.any { widths[it].short * name > free } || foot != null && footDetail * detail > free) return null
        val more = chosen.any { widths[it].detail > 0f } && chosen.all { it == dial && foot != null || widths[it].detail * detail <= free }
        val footTop = heights.whole(size * RING + 2.5f - name * .18f)
        return WidgetBlock.Dials(chosen.map { item ->
            val own = foot.takeIf { item == dial }
            val second = if (own != null || more && widths[item].detail > 0f) detail else 0f
            WidgetBlock.Dial(item, false, size, number, glyph, 0f, textTop, own, name, second, full, footTop,
                size.toFloat(), footTop + heights.line(name) + heights.line(second), margin(BELOW * if (second > 0f) second else name),
                named = own != null, footState = own != null && widths[item].detail > 0f && bothDetails * detail <= free)
        })
    }

    /** Ring at the start, list at the end, and what is left over below the ring. */
    private fun beside(tall: Float) {
        if (dial == null || room < 93f) return
        // In low widgets the ring needs the height of the text in its opening; that value then moves to the list.
        val foot = foot.takeIf { dialSize(tall, foot) >= smallestRing }
        val taken = setOfNotNull(dial, foot)
        for (named in if (foot != null) BOTH else WITHOUT) for (step in DIAL_STEPS) {
            val ring = dial(min(room * .57f, dialSize(tall, foot, named)) * step, foot, named) ?: continue
            val gap = 9f + ring.size * .05f
            val rest = room - ring.width - gap
            if (ink(ring) > tall + .1f || rest < 42f) continue
            for (inner in if (covered) listOf(null) else useful(innerHeaders(rest, tall))) {
                val lead = taken + listOfNotNull(inner?.item)
                val above = inner?.run { height - inkTop } ?: 0f
                val button = inner == null && !covered
                val base = worth(ring) + (inner?.let(::worth) ?: if (button) buttonWorth else 0f)
                val available = items.size - lead.size
                if (base + most(pick(available, lead)) + (if (button) mostTime else 0f) <= needed) continue
                val places = ((tall - ring.height) / heights.line(SMALLEST)).toInt().coerceIn(0, max(0, min(3, available - 1)))
                for (under in 0..places) fewer(available - under) { count ->
                    val all = pick(count + under, lead)
                    if (base + most(all) + (if (button) mostTime else 0f) <= needed) return@fewer STOP
                    // Connected devices belong to the battery and stay together; without them the last values go below the ring.
                    val devices = all.filter { items[it].field == null }
                    if (under in 1 until devices.size) return@fewer null
                    val lower = if (under == 0) emptyList() else all.filter { items[it].field != null }.takeLast(under - devices.size) + devices
                    val chosen = all - lower.toSet()
                    if (under > 0 && chosen.size <= under) return@fewer null
                    val rightNeeds = needed - base - most(lower) + MOST_COMFORT
                    var right = list(chosen, rest, tall, above, button, needed = rightNeeds) ?: return@fewer null
                    // Lines that stand beside each other look best in the same style, but names are more important.
                    val lowerNeeds = needed - base - right.score + comforts.first()
                    val below = if (lower.isEmpty()) null else list(lower, ring.width, tall, ring.height, false, most = 1, largest = right.valueSize, needed = lowerNeeds,
                        styles = if (right.blocks[0].style == WidgetBlock.Style.BLOCK) BLOCKS else LINES, symbols = false) ?:
                        list(lower, ring.width, tall, ring.height, false, most = 1, largest = right.valueSize, needed = lowerNeeds) ?: return@fewer null
                    // Both columns use the same size.
                    if (below != null && below.valueSize < right.valueSize) right = list(chosen, rest, tall, above, button, largest = below.valueSize, needed = rightNeeds) ?: return@fewer null
                    val end = listOfNotNull(inner) + right.blocks
                    val loose = inner == null && right.blocks.size == 2 && right.blocks.sumOf { it.height.toDouble() } < tall * .5f
                    // The text size counts once, not for each column.
                    offer(base + right.score + (below?.let { it.score - comfort(it.valueSize) } ?: -around(ring, tall)),
                        listOf(WidgetBlock.Beside(listOf(ring) + below?.blocks.orEmpty(), end, gap, true, tall, loose, if (below == null || loose) 0f else level(ring, below.blocks, end, tall))),
                        !covered, lead + all)
                    right.valueSize
                }
            }
        }
    }
    /** Distance between the lines below the ring that puts them level with the last lines beside them; 0 when they are not alike or have no room for that. */
    private fun level(ring: WidgetBlock.Dial, lower: List<WidgetBlock.Values>, end: List<WidgetBlock>, tall: Float): Float {
        if (lower.size < 2 || end.size <= lower.size) return 0f
        val beside = end.takeLast(lower.size)
        if (lower.indices.any { row -> (beside[row] as? WidgetBlock.Values)?.style != lower[row].style || beside[row].height != lower[row].height }) return 0f
        fun sum(blocks: List<WidgetBlock>) = blocks.sumOf { it.height.toDouble() }.toFloat()
        val gap = (tall + ROUNDING - sum(end) + end.first().inkTop + end.last().inkBottom) / (end.size - 1)
        return if (ring.height + sum(lower) - lower.last().inkBottom + gap * (lower.size - 1) + 2f <= tall) gap else 0f
    }

    /** No ring: very low widgets, or nothing that has a percentage. */
    private fun grid(tall: Float) {
        // On a low strip one long name must not keep several other values out.
        val longest = if (height < 70f && items.size > 2) items.indices.filter { it != dial }.maxByOrNull { widths[it].short } else null
        for (button in if (covered) WITHOUT else BOTH) for (without in listOfNotNull(emptySet(), longest?.let(::setOf))) {
            val base = (if (button) buttonWorth else 0f) - if (dial != null) RING_WORTH else 0f
            fewer(items.size - without.size) { count ->
                val chosen = pick(count, without)
                if (base + most(chosen) + (if (button) mostTime else 0f) <= needed) return@fewer STOP
                val list = list(chosen, room, tall, 0f, button, most = 9, styles = ALL, needed = needed - base)
                if (list != null) offer(base + list.score, list.blocks, button, chosen)
                list?.valueSize
            }
        }
    }

    // ---- headers -------------------------------------------------------------------------------------------------------

    /** Of headers that take the same height only the best one is worth trying. */
    private fun useful(headers: List<WidgetBlock.Header?>): List<WidgetBlock.Header?> {
        val kept = ArrayList<WidgetBlock.Header?>()
        for (next in headers.sortedByDescending { it?.let(::worth) ?: 0f })
            if (next == null || kept.none { it != null && it.item == next.item && it.height - it.inkTop <= next.height - next.inkTop }) kept += next
        return kept
    }

    private fun line(room: Float, item: Int?, clock: Boolean, model: Boolean, sampled: WidgetBlock.Sampled, day: Boolean = clock, logo: Boolean = false): WidgetBlock.Header? {
        val alone = item == null && !clock && !model && !day
        if (alone && items.isNotEmpty()) return button(room, sampled)
        if (sampled == WidgetBlock.Sampled.SPLIT) return null
        val text = headerText(room)
        val time = if (clock) text * 1.36f else 0f
        val need = (if (clock) timeWithMarker * time + 7f else 0f) + (if (day) date * text + 9f else 0f) +
            (if (model) named(text, logo) + 6f else 0f) +
            (item?.let { widths[it].plain * text + text * GLYPH_BLOCK + 14f } ?: 0f) +
            (if (items.isEmpty()) 0f else if (sampled == WidgetBlock.Sampled.NONE) WidgetMeasures.BUTTON_ROOM else atButton(sampled, text) + 8f)
        if (need > room * WidgetMeasures.RESERVE) return null
        return WidgetBlock.Header(WidgetBlock.HeaderStyle.LINE, time, text, day, model, logo, sampled, item, BUTTON, heights.whole(max(BUTTON, heights.line(max(text, time)))), 2f, 2f)
    }

    private fun headerText(room: Float) = (11f + (room - 250f) * .01f).coerceIn(11f, 12.5f) * min(font, 1.35f)
    /** The refresh button with nothing but the sample time before it, in texts that may be a little smaller to fit in. */
    private fun button(room: Float, sampled: WidgetBlock.Sampled): WidgetBlock.Header? {
        val wanted = headerText(room)
        val split = sampled == WidgetBlock.Sampled.SPLIT
        if (split && sampledDay == 0f) return null
        val free = room * WidgetMeasures.RESERVE
        val before = free - WidgetMeasures.BUTTON_ROOM
        val text = min(wanted, when (sampled) {
            WidgetBlock.Sampled.LONG -> before / sampledLong; WidgetBlock.Sampled.DATED -> before / sampledDated
            WidgetBlock.Sampled.SPLIT -> min(before / sampledDay, free / sampledTime); WidgetBlock.Sampled.NONE -> wanted })
        if (text < max(SMALLEST_TIME, wanted * if (split) .8f else .95f)) return null
        val bottom = heights.whole(WidgetMeasures.level(BUTTON, text)) + heights.line(text) * if (split) 2 else 1
        return WidgetBlock.Header(WidgetBlock.HeaderStyle.TIME, 0f, text, date = false, model = false, logo = false, sampled, null, BUTTON,
            if (sampled == WidgetBlock.Sampled.NONE) BUTTON else max(BUTTON, bottom), 2f, if (split) BELOW * text else 2f)
    }
    /** The refresh button with the sample time on one line, or on two where a column is too narrow, or alone. */
    private fun buttonLines(room: Float): List<WidgetBlock.Header> = listOfNotNull(button(room, WidgetBlock.Sampled.LONG) ?: button(room, WidgetBlock.Sampled.DATED))
        .ifEmpty { listOfNotNull(button(room, WidgetBlock.Sampled.SPLIT), button(room, WidgetBlock.Sampled.NONE)) }

    /** Why there is nothing to show stands before the refresh button; where the sample time does not fit in beside it, that gets a line of its own below. */
    private fun reason(room: Float): WidgetBlock.Header? {
        val wanted = headerText(room)
        val free = room * WidgetMeasures.RESERVE
        val text = min(wanted, min((free - WidgetMeasures.BUTTON_ROOM) / model, free / sampledDated))
        if (text < max(SMALLEST_TIME, wanted * .9f)) return null
        return WidgetBlock.Header(WidgetBlock.HeaderStyle.TIME, 0f, text, date = false, model = true, logo = false, if (sampledLong * text <= free) WidgetBlock.Sampled.LONG else WidgetBlock.Sampled.DATED,
            null, BUTTON, max(BUTTON, heights.whole(WidgetMeasures.level(BUTTON, text)) + heights.line(text) * 2), 2f, BELOW * text)
    }

    /** One line or a clock in the column beside the ring; null leaves the button in the first line of the list. */
    private fun innerHeaders(room: Float, tall: Float): List<WidgetBlock.Header?> {
        val found = ArrayList<WidgetBlock.Header?>()
        if (content.automatic || !wantsClock && !wantsModel) {
            found += null
            val uptime = if (content.automatic) items.indexOfLast { it.field == WidgetField.UPTIME } else -1
            if (uptime >= 0) for (sampled in TIMES) line(room, uptime, clock = false, model = false, sampled)?.let(found::add)
            found += buttonLines(room)
        }
        if (wantsModel && (content.automatic || !wantsClock)) for (item in listOf(null, items.indexOfLast { it.field == WidgetField.UPTIME }.takeIf { it >= 0 && content.automatic }).distinct())
            for (sampled in WidgetBlock.Sampled.entries) line(room, item, clock = false, model = true, sampled)?.let(found::add)
        if (wantsClock) for (clock in clocks((room * WidgetMeasures.RESERVE - WidgetMeasures.BUTTON_ROOM) / time, tall * .3f)) {
            val text = (clock * .28f).coerceIn(11f, 13.5f) * min(font, 1.3f)
            for (sampled in WidgetBlock.Sampled.entries) for (named in listOf(wantsModel, false).distinct()) for (logo in if (named) logos else WITHOUT)
                clock(room, clock, text, sampled, named, logo, BUTTON + 1f)?.let(found::add)
        }
        return found
    }
    /** Clock and sample time above date and model, which get a line each where one is too short for both. */
    private fun clock(room: Float, clock: Float, text: Float, sampled: WidgetBlock.Sampled, named: Boolean, logo: Boolean, icon: Float): WidgetBlock.Header? {
        val free = room * WidgetMeasures.RESERVE
        val day = dateWithMarker * text
        val label = if (named) named(text, logo) else 0f
        if (time * clock + besideClock(sampled, text, icon) > free || max(day, label) > free) return null
        // Two lines of the sample time end where the date below the clock begins.
        if (sampled == WidgetBlock.Sampled.SPLIT && (sampledDay == 0f || margin(ABOVE * clock) + WidgetMeasures.level(icon, text) + 2 * heights.line(text) - BELOW * text > WidgetMeasures.CLOCK_BOX * clock)) return null
        val below = named && day + 12f + label > free
        return WidgetBlock.Header(if (below) WidgetBlock.HeaderStyle.COLUMN else WidgetBlock.HeaderStyle.STACK, clock, text, date = true, model = named, logo = logo, sampled, null, icon,
            heights.whole(WidgetMeasures.CLOCK_BOX * clock) + heights.line(text) * if (below) 2 else 1, margin(ABOVE * clock), margin(BELOW * text))
    }
    /** Width of the refresh button with the sample time before it, and of the distance to what stands on the same line. */
    private fun besideClock(sampled: WidgetBlock.Sampled, text: Float, icon: Float): Float = if (items.isEmpty()) 0f else atButton(sampled, text, icon) + 8f
    /** A few clock sizes up to the largest that fits. */
    private fun clocks(byWidth: Float, byHeight: Float): List<Float> {
        val largest = min(min(byWidth, byHeight), 86f)
        return if (largest < SMALLEST_CLOCK) emptyList() else listOf(largest, largest * .84f, largest * .7f).filter { it >= SMALLEST_CLOCK }.map { (it * 2).toInt() / 2f }
    }

    /** With the brand mark of the phone where one is known. */
    private val logos = if (wantsModel && content.logoWidth > 0f) BOTH else WITHOUT
    private fun named(text: Float, logo: Boolean) = model * text + if (logo) content.logoWidth * text + 5f else 0f

    /** Headers over the full width; null stands for none. */
    private fun topHeaders(): List<WidgetBlock.Header?> {
        val found = ArrayList<WidgetBlock.Header?>()
        found += null
        // Narrow widgets that fill themselves have no other arrangement in which the sample time always finds a place.
        if (content.automatic && items.isNotEmpty() && room < 240f) buttonLines(room).filterTo(found) { it.sampled != WidgetBlock.Sampled.NONE }
        // Without values there is nothing to read again, so nothing needs a button or a sample time.
        val times = if (items.isEmpty()) listOf(WidgetBlock.Sampled.NONE) else WidgetBlock.Sampled.entries
        if (!content.automatic || items.isEmpty() || content.modelWorth > 1f) for (sampled in times) for (logo in logos)
            for (clock in listOf(wantsClock, false).distinct()) for (day in listOf(clock, false).distinct()) for (named in listOf(wantsModel, false).distinct())
                if ((clock || named || sampled != WidgetBlock.Sampled.NONE) && (named || !logo)) line(room, null, clock, named, sampled, day, logo)?.let(found::add)
        if (content.modelWorth > 1f && wantsModel && items.isNotEmpty()) reason(room)?.let(found::add)
        val icon = BUTTON + 2f
        if (wantsClock) for (clock in clocks((room * WidgetMeasures.RESERVE - besideClock(WidgetBlock.Sampled.NONE, 0f, icon)) / time, full * if (items.isEmpty()) .62f else .24f)) {
            val text = (clock * .24f).coerceIn(11f, 15f) * min(font, 1.3f)
            for (sampled in times) for (named in listOf(wantsModel, false).distinct()) for (logo in if (named) logos else WITHOUT) {
                clock(room, clock, text, sampled, named, logo, icon)?.let(found::add)
                val beside = (room - time * clock - 14f) * WidgetMeasures.RESERVE
                val line = heights.line(text)
                if (sampled != WidgetBlock.Sampled.SPLIT && clock * (WidgetMeasures.CLOCK_BOX - ABOVE) >= (if (named) 2 * line else max(line, icon)) &&
                    dateWithMarker * text + besideClock(sampled, text, icon) <= beside && (!named || named(text, logo) + icon + 4f <= beside))
                    found += WidgetBlock.Header(WidgetBlock.HeaderStyle.WIDE, clock, text, true, named, logo, sampled, null, icon,
                        heights.whole(WidgetMeasures.CLOCK_BOX * clock), margin(ABOVE * clock), 0f)
            }
        }
        return found
    }

    private companion object {
        val SIZES = listOf(12f, 12.5f, 13f, 13.5f, 14f, 14.5f, 15f, 15.5f, 16f, 17f, 18f, 20f, 22f, 24f, 26f, 28f, 30f)
        const val LARGEST_LINE = 18f
        const val LARGEST_BLOCK = 30f
        const val LARGEST_DISC = 30f
        const val LARGEST_RING = 220f
        const val LARGEST_OF_SEVERAL = 200f
        /** Rings that stand further apart than this do not look like one row. */
        const val WIDEST_CELL = 340f
        /** Widgets with a single line below this height have the refresh button in the middle. */
        const val LOW = 70f
        const val SMALLEST_OF_SEVERAL = 58f
        const val RING_GAP = 12f
        const val SMALLEST = 12f
        /** The paddings around the parts are rounded to whole pixels as well. */
        const val ROUNDING = 1f
        const val SMALLEST_CLOCK = 28f
        val DIAL_STEPS = listOf(1f, .92f, .84f, .76f, .68f, .6f)
        const val ABOVE = WidgetMeasures.ABOVE
        const val BELOW = WidgetMeasures.BELOW
        const val CAPITAL = WidgetMeasures.CAPITAL
        const val GLYPH_LINE = WidgetMeasures.GLYPH_LINE
        const val GLYPH_BLOCK = WidgetMeasures.GLYPH_BLOCK
        const val BUTTON = WidgetMeasures.BUTTON
        const val RING = WidgetMeasures.RING_HEIGHT
        const val NAME = 10.8f
        const val COLUMN_GAP = 13f
        const val LINE_GAP = 24f
        /** A column with less room is not worth trying. */
        const val NARROWEST = 50f
        const val WASTE = 3.6f
        /** How much more the refresh button is worth than the best value. */
        const val BUTTON_WORTH = .35f
        const val RING_WORTH = 2.2f
        const val RING_SIZE_WORTH = 1.1f
        /** Every ring beside the first one. */
        const val ANOTHER_RING = .3f
        /** Every empty place at the end of a list. */
        const val HOLE = .3f
        /** Values in the same columns as the rings above them. */
        const val ALIGNED = .4f
        const val STOP = Float.MAX_VALUE
        const val CHOSEN = 2.2f
        const val FULL_NAME = .24f
        const val SHORT_NAME = .22f
        const val DETAIL = .09f
        /** The most points that large texts can get. */
        const val MOST_COMFORT = .25f
        val BOTH = listOf(true, false)
        val WITHOUT = listOf(false)
        val NAMED = listOf(WidgetBlock.Names.FULL, WidgetBlock.Names.SHORT)
        val TIMES = listOf(WidgetBlock.Sampled.LONG, WidgetBlock.Sampled.DATED, WidgetBlock.Sampled.SPLIT)
        /** The sample time is not worth much where nobody can read it. */
        const val SMALLEST_TIME = 10.4f
        val LINES = listOf(WidgetBlock.Style.LINE)
        val BLOCKS = listOf(WidgetBlock.Style.BLOCK)
        val TEXTS = listOf(WidgetBlock.Style.BLOCK, WidgetBlock.Style.LINE)
        val ALL = listOf(WidgetBlock.Style.BLOCK, WidgetBlock.Style.DISC, WidgetBlock.Style.LINE)
    }
}

/**
 * Names for places without room for the full ones. The brand is the same for all of them, and the code in brackets only stays where two devices
 * would otherwise look the same.
 */
internal fun shortNames(names: List<String>): List<String> {
    val most = 11
    val end = 4
    fun distinct(kept: List<String>) = kept.distinct().size == names.distinct().size
    val plain = names.map { if (it.startsWith("Galaxy ", ignoreCase = true)) it.drop(7).trim().ifEmpty { it } else it }.takeIf(::distinct) ?: names
    val code = Regex("""\s*\(([0-9A-Fa-f]{4})\)$""")
    val bare = plain.map { it.replace(code, "").ifEmpty { it } }
    val told = plain.mapIndexed { place, name -> if (bare.count { it == bare[place] } < 2) bare[place] else name.replace(code, " $1") }
    val cut = told.map { if (it.length > most) it.take(most - 1).trimEnd() + "…" else it }
    // Names that only differ at their end keep that end.
    return told.mapIndexed { place, name -> if (name.length <= most || cut.count { it == cut[place] } < 2) cut[place] else name.take(most - end - 1).trimEnd() + "…" + name.takeLast(end) }
}

/**
 * Devices side by side as rings with their [names] below. The refresh button stands at the end, [refreshEnd] away from it, and the sample time in one
 * or two lines below it; [time] is its text size, 0 without one. [side] and [end] are the empty margins of the widget.
 */
internal data class WidgetBarPlan(val side: Float, val end: Float, val ring: Int, val valueSize: Float, val glyphSize: Float, val textTop: Float,
    val names: List<String>, val nameSize: Float, val nameTop: Float, val time: Float, val timeTop: Float, val refresh: WidgetLayoutPlan.Refresh, val refreshEnd: Float) {
    companion object {
        /** Bars up to this height have button and sample time in the middle, higher ones at the top like all other widgets. */
        private const val LOW = 110f
        /**
         * Null when the rings with their names would get too small or leave much of the widget empty: the devices are then arranged like all other values.
         * A device whose full name is too long for its place gets the one of [short].
         */
        fun forSize(width: Float, height: Float, fontScale: Float, full: List<String>, short: List<String>, sampled: List<String>, text: WidgetTextWidth,
            heights: WidgetHeights = WidgetHeights(), radius: Float = 28f): WidgetBarPlan? {
            val font = fontScale.coerceIn(.85f, 1.3f)
            val edge = WidgetMeasures.edge(width, height)
            val side = WidgetMeasures.side(width, height)
            val tall = height - 2 * edge
            val wanted = (10.8f + (height - 85f) * .02f).coerceIn(10.8f, 13f) * font
            fun named(free: Float) = full.indices.map { if (text.of(full[it], false) * wanted <= free) full[it] else short[it] }
            fun longest(names: List<String>) = names.maxOf { text.of(it, false) }
            val small = 10.8f * font
            val group = WidgetMeasures.BUTTON + TIME_BELOW + sampled.size * heights.line(small)
            val top = if (height <= LOW) (height - group) / 2 else edge
            val lines = sampled.maxOf { text.of(it, false) } * small
            // The lowest line stays clear of the round corner.
            val corner = max(side, WidgetMeasures.clear(height - top - group + WidgetMeasures.BELOW * small, min(radius, height / 2)))
            fun slot(end: Float) = (width - side - end) / full.size
            // The sample time is only there where the names do not come too close to it.
            val beside = slot(corner + lines + WidgetMeasures.TIME_GAP) - 8f
            val time = small.takeIf { group <= tall && beside >= longest(named(beside)) * wanted } ?: 0f
            val end = if (time > 0f) corner else side
            val slot = slot(end + if (time > 0f) lines + WidgetMeasures.TIME_GAP else WidgetMeasures.BUTTON_ROOM)
            val names = named(if (time > 0f) beside else slot * WidgetMeasures.RESERVE)
            // Long names get a little smaller. Before they would be cut or hard to read, a list gives them more room.
            val name = min(wanted, slot * WidgetMeasures.RESERVE / longest(names))
            if (name < min(wanted, 10f)) return null
            val size = min(min((tall - 2.5f - .76f * name) / WidgetMeasures.RING_HEIGHT, slot - 5f), 120f).toInt()
            if (size < 44 || size * WidgetMeasures.RING_HEIGHT < tall * (if (height <= LOW) .5f else .62f) || size < slot * .6f) return null
            val value = size * .29f
            val glyph = size * .2f
            return WidgetBarPlan(side, end, size, value, glyph, (size - glyph - heights.line(value)) / 2 - size * .012f, names, name,
                size * WidgetMeasures.RING_HEIGHT + 2.5f - name * .18f, time, top + WidgetMeasures.BUTTON + TIME_BELOW,
                WidgetLayoutPlan.Refresh(WidgetMeasures.BUTTON, if (time > 0f) top + WidgetMeasures.BUTTON / 2 else if (height <= LOW) height / 2 else edge + WidgetMeasures.BUTTON / 2),
                if (time > 0f) end + max(0f, lines - WidgetMeasures.BUTTON) / 2 else side)
        }
        /** Distance between the refresh symbol and the sample time below it. */
        private const val TIME_BELOW = 1.5f
    }
}
