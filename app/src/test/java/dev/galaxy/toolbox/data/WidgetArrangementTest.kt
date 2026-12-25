package dev.galaxy.toolbox.data

import dev.galaxy.toolbox.widgets.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The arrangement is pure arithmetic, so thousands of sizes can be tried: everything has to end inside the widget. */
class WidgetArrangementTest {
    private fun width(char: Char) = when { char.code > 0x2E80 -> 1f; char.isDigit() -> .575f; char == ' ' || char == '.' || char == ':' -> .26f; char == '%' -> .74f; char in "mwMW" -> .85f; char in "ilj" -> .27f; else -> .56f }
    internal val text = WidgetTextWidth { value, _ -> value.sumOf { width(it).toDouble() }.toFloat() }
    private fun item(field: WidgetField?, label: String, short: String, value: String, detail: String = "", percent: Int? = null, worth: Float = 1f) =
        WidgetContent.Item(field, label, short, value, detail, percent, worth)
    private val chinese = listOf(item(WidgetField.BATTERY, "電量", "電池", "78%", "放電中", 78), item(WidgetField.TEMPERATURE, "電池溫度", "溫度", "31.2 °C", worth = .95f),
        item(WidgetField.MEMORY, "記憶體", "記憶體", "55%", "6.1 / 11.1 GiB", 55), item(WidgetField.STORAGE, "儲存空間", "儲存", "57%", "可用 97.8 GiB", 57, .95f),
        item(WidgetField.CPU, "CPU 最高頻率", "CPU", "2.84 GHz", worth = .7f), item(WidgetField.TRAFFIC, "流量 · 自開機累計", "流量", "12.4 GiB", worth = .55f),
        item(WidgetField.UPTIME, "已開機", "已開機", "2 天 4 小時", worth = .6f))
    private val english = listOf(item(WidgetField.BATTERY, "Battery", "Battery", "100%", "Discharging", 100), item(WidgetField.TEMPERATURE, "Battery temperature", "Temperature", "31.2 °C", worth = .95f),
        item(WidgetField.MEMORY, "Memory", "Memory", "55%", "6.1 / 11.1 GiB", 55), item(WidgetField.STORAGE, "Storage", "Storage", "57%", "97.8 GiB free", 57, .95f),
        item(WidgetField.CPU, "Highest CPU frequency", "CPU", "2.84 GHz", worth = .7f), item(WidgetField.TRAFFIC, "Traffic since start", "Traffic", "12.4 GiB", worth = .55f),
        item(WidgetField.UPTIME, "Uptime", "Uptime", "13 d 14 h", worth = .6f))
    private val devices = listOf(item(null, "Buds3 Pro", "Buds3 Pro", "42%", percent = 42, worth = .5f), item(null, "Watch Ultra", "Watch Ultra", "15%", percent = 15, worth = .45f))
    private fun content(items: List<WidgetContent.Item>, automatic: Boolean, clock: Boolean = true, model: Boolean = true) = WidgetContent(items, automatic,
        if (clock) "23:58" else null, if (clock) "11:58 AM" else null, "10/28 Wed", "10/28 Wed AM", if (model) "Galaxy S26 Ultra" else null, if (model) 4.6f else 0f, "快照 10/19 上午6:20", "10/19 上午6:20", "10/19", "上午6:20")
    /** The widget of devices: they are worth the most, and the phone fills the first ring. */
    private val strip = listOf(item(WidgetField.BATTERY, "Phone", "Phone", "100%", "Discharging", 100, 1.6f), item(null, "Buds3 Pro", "Buds3 Pro", "42%", percent = 42, worth = 1.55f),
        item(null, "Watch Ultra", "Watch Ultra", "15%", percent = 15, worth = 1.5f)) + english.drop(1)
    internal val contents = mapOf("automatic" to content(chinese, true), "automatic with devices" to content(english + devices, true), "everything chosen" to content(chinese + devices, false),
        "one ring" to content(chinese.take(1), false, clock = false, model = false), "one value" to content(chinese.subList(4, 5), false, clock = false, model = false),
        "only the clock" to content(emptyList(), false), "without rings" to content(english.drop(4), false, clock = false), "only devices" to content(chinese.take(1) + devices, true, clock = false, model = false),
        "strip" to content(strip, true, clock = false, model = false))

    private fun WidgetBlock.ink() = height - inkTop - inkBottom
    private fun used(blocks: List<WidgetBlock>): Float = blocks.sumOf { it.height.toDouble() }.toFloat() - blocks.first().inkTop - blocks.last().inkBottom
    private fun problems(plan: WidgetLayoutPlan, width: Float, height: Float): List<String> {
        val found = ArrayList<String>()
        val blocks = plan.blocks
        if (blocks.isEmpty()) return listOf("empty")
        val room = width - 2 * plan.side
        val free = height - plan.top - plan.bottom
        fun check(text: String, needed: Float, available: Float) { if (needed > available + .01f) found += "$text needs $needed of $available" }
        val filled = blocks.lastOrNull() as? WidgetBlock.Beside
        if (filled?.fills != true) check("column", blocks.sumOf { it.height.toDouble() }.toFloat(), free)
        for (beside in blocks.filterIsInstance<WidgetBlock.Beside>()) {
            val tall = if (beside.fills) free - blocks.filter { it !== beside }.sumOf { it.height.toDouble() }.toFloat() - (if (blocks.size > 1) WidgetMeasures.HEADER_GAP - beside.inkTop else 0f) - beside.inkTop - beside.inkBottom else beside.ink()
            check("start column", used(beside.left), tall)
            check("end column", used(beside.right), tall)
            check("ring beside", (beside.left.first() as WidgetBlock.Dial).width + beside.gap + 30f, room)
        }
        for (row in blocks.filterIsInstance<WidgetBlock.Dials>()) check("rings side by side", row.dials.sumOf { it.width.toDouble() }.toFloat(), room)
        for (dial in (blocks + blocks.filterIsInstance<WidgetBlock.Beside>().flatMap { it.left + it.right }).filterIsInstance<WidgetBlock.Dial>() + blocks.filterIsInstance<WidgetBlock.Dials>().flatMap { it.dials }) {
            check("ring", dial.width, room + .5f)
            if (dial.textTop < dial.size * .08f) found += "symbol touches the ring at ${dial.size}"
        }
        plan.refresh?.let { if (it.center < it.icon / 2 || it.center > height - it.icon / 2) found += "button outside" }
        return found
    }

    @Test fun everythingEndsInsideTheWidget() {
        val problems = ArrayList<String>()
        for ((name, content) in contents) for (font in listOf(1f, 1.3f, 1.6f)) for (width in 44..1000 step 48) for (height in 36..600 step 44) {
            // Other sizes for every font, not always the same grid.
            val w = width + ((height * 7 + font * 90) % 36).toInt().toFloat()
            val h = height + ((width * 5 + font * 70) % 36).toInt().toFloat()
            val plan = WidgetLayoutPlan.forSize(w, h, font, content, text)
            assertEquals(plan.shown.size, plan.shown.distinct().size)
            problems += problems(plan, w, h).map { "$name $font ${w}x$h: $it" }
        }
        assertTrue("${problems.size}\n" + problems.take(12).joinToString("\n"), problems.isEmpty())
    }

    /** Whatever was chosen by hand has to be there as soon as the widget has a usual size. */
    @Test fun chosenValuesAreShown() {
        val missing = ArrayList<String>()
        for (name in listOf("everything chosen", "one ring", "one value", "without rings", "only devices")) for (font in listOf(1f, 1.3f)) for ((width, height) in listOf(145 to 185, 160 to 160, 245 to 185, 335 to 185, 303 to 426, 624 to 276)) {
            val content = contents.getValue(name)
            // A widget that fills itself prefers large texts when the user has a large font.
            if (content.automatic && font > 1f) continue
            val plan = WidgetLayoutPlan.forSize(width.toFloat(), height.toFloat(), font, content, text)
            if (plan.shown.size < content.items.size) missing += "$name $font ${width}x$height: ${plan.shown.size} of ${content.items.size}"
        }
        for (name in listOf("everything chosen", "one ring", "without rings")) for ((width, height) in listOf(200 to 380, 320 to 380, 335 to 290)) {
            val content = contents.getValue(name)
            val plan = WidgetLayoutPlan.forSize(width.toFloat(), height.toFloat(), 1.6f, content, text)
            if (plan.shown.size < content.items.size) missing += "$name in the largest font ${width}x$height: ${plan.shown.size} of ${content.items.size}"
        }
        assertTrue(missing.joinToString("\n"), missing.isEmpty())
    }

    /** Reading new values is possible in every widget that has room for a finger beside something else. */
    @Test fun refreshButtonIsThere() {
        val missing = ArrayList<String>()
        for (name in listOf("automatic", "automatic with devices", "everything chosen", "only devices", "without rings", "strip")) for (font in listOf(1f, 1.3f)) for (width in 120..1000 step 24) for (height in 44..600 step 16)
            if (WidgetLayoutPlan.forSize(width.toFloat(), height.toFloat(), font, contents.getValue(name), text).refresh == null) missing += "$name $font ${width}x$height"
        assertTrue("${missing.size}\n" + missing.take(30).joinToString("\n"), missing.isEmpty())
    }

    /** Old values must not look like new ones: from two by two cells on every widget that fills itself says when it read them. */
    @Test fun sampleTimeIsThere() {
        val missing = ArrayList<String>()
        for (name in listOf("automatic", "automatic with devices", "strip")) for (font in listOf(1f, 1.3f, 1.6f)) for (width in 110..1000 step 23) for (height in 130..600 step 19)
            if (WidgetLayoutPlan.forSize(width.toFloat(), height.toFloat(), font, contents.getValue(name), text).sampled == WidgetBlock.Sampled.NONE) missing += "$name $font ${width}x$height"
        assertTrue("${missing.size}\n" + missing.take(30).joinToString("\n"), missing.isEmpty())
    }

    /** Somebody who chose a larger system font really gets larger texts, not only fewer values. */
    @Test fun largeFontsMakeTextsLarger() {
        // 12 dp is the smallest text at the normal size.
        fun smallest(blocks: List<WidgetBlock>): Float = blocks.minOfOrNull { block -> when (block) {
            is WidgetBlock.Beside -> smallest(block.left + block.right)
            is WidgetBlock.Values -> block.valueSize
            else -> Float.MAX_VALUE
        } } ?: Float.MAX_VALUE
        val small = ArrayList<String>()
        for (name in listOf("automatic", "automatic with devices", "strip")) for (font in listOf(1.3f, 1.6f)) for ((width, height) in listOf(75 to 185, 145 to 185, 160 to 160, 245 to 115, 335 to 85, 335 to 185, 335 to 290, 303 to 426)) {
            val size = smallest(WidgetLayoutPlan.forSize(width.toFloat(), height.toFloat(), font, contents.getValue(name), text).blocks)
            if (size < 12f * font * .8f) small += "$name ${width}x$height at $font: $size"
        }
        assertTrue(small.joinToString("\n"), small.isEmpty())
    }
    /** A larger widget shows as much as a smaller one; a single value may give way to larger texts. */
    @Test fun largerShowsMore() {
        val content = contents.getValue("automatic with devices")
        val worse = ArrayList<String>()
        for (width in 60..620 step 20) for (height in 40..420 step 20) {
            fun shown(w: Int, h: Int) = WidgetLayoutPlan.forSize(w.toFloat(), h.toFloat(), 1f, content, text).shown.size
            val now = shown(width, height)
            if (shown(width + 40, height + 40) < now - 1) worse += "${width}x$height shows $now, ${width + 40}x${height + 40} ${shown(width + 40, height + 40)}"
        }
        assertTrue("${worse.size}\n" + worse.take(20).joinToString("\n"), worse.isEmpty())
    }
}
