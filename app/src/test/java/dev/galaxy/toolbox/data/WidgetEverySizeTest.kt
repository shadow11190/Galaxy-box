package dev.galaxy.toolbox.data

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.graphics.RectF
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextClock
import android.widget.TextView
import dev.galaxy.toolbox.R
import dev.galaxy.toolbox.model.*
import dev.galaxy.toolbox.widgets.*
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Finds texts that are shortened, cut off, pushed out of the widget or into its round corners, or that lie on top of each other. */
internal object WidgetChecks {
    /** What is wrong with a widget that has been laid out; empty when everything is fine. [nearCorner]: how close a text may come to the edge inside of a round corner, in dp. */
    fun problems(root: View, nearCorner: Float = 2.5f): List<String> {
        val found = ArrayList<String>()
        val inks = ArrayList<Pair<String, RectF>>()
        fun walk(view: View, left: Int, top: Int) {
            // The light on the edge is larger than the windows it is cut to; WidgetFringeTest looks at it.
            if (view.visibility != View.VISIBLE || view.id == R.id.widget_lights) return
            val right = left + view.width
            val bottom = top + view.height
            // The place that is touched is higher than the lowest widgets; what can be seen of the button is its symbol.
            if ((left + view.paddingLeft < 0 || top + view.paddingTop < 0 || right - view.paddingRight > root.width || bottom - view.paddingBottom > root.height) && view.id != R.id.widget_refresh)
                found += "outside ${nameOf(view)}"
            if (view is TextView && view.text.isNotEmpty()) {
                val layout = view.layout
                val room = view.width - view.paddingLeft - view.paddingRight
                if (layout == null) { found += "not laid out ${nameOf(view)}"; return }
                val lines = 0 until layout.lineCount
                if (lines.any { layout.getEllipsisCount(it) > 0 } || lines.any { layout.getLineMax(it) > room + 1 }) found += "shortened ${nameOf(view)}"
                // Below the digits of a clock there is nothing to lose.
                val needed = if (view is TextClock) layout.getLineBaseline(0) else layout.height
                if (needed > view.height - view.paddingTop - view.paddingBottom) found += "clipped ${nameOf(view)}"
                val size = view.textSize
                val x = left + view.totalPaddingLeft
                val y = top + view.totalPaddingTop
                // A dash is only a short line at half the height of the letters.
                val dash = view.text.toString() == "—"
                inks += nameOf(view) to RectF(x + lines.minOf(layout::getLineLeft), y + layout.getLineBaseline(0) - size * if (dash) .42f else .72f,
                    x + lines.maxOf(layout::getLineRight), y + layout.getLineBaseline(lines.last) + size * if (dash) -.24f else .06f)
            } else if (view is ImageView && view.id in SYMBOLS) {
                val inset = (view.width - view.paddingLeft - view.paddingRight) * .12f
                inks += nameOf(view) to RectF(left + view.paddingLeft + inset, top + view.paddingTop + inset, right - view.paddingRight - inset, bottom - view.paddingBottom - inset)
            } else if (view.id == R.id.widget_bar_track) inks += "bar" to RectF(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())
            if (view.id == R.id.widget_dial || view.id == R.id.widget_battery_slot) insideRing(view, found)
            if (view is ViewGroup) for (i in 0 until view.childCount) view.getChildAt(i).let { walk(it, left + it.left, top + it.top) }
        }
        walk(root, 0, 0)
        val density = root.resources.displayMetrics.density
        val radius = min(root.resources.getDimension(R.dimen.widget_corner_radius), min(root.width, root.height) / 2f)
        for ((name, ink) in inks) if (name.startsWith("'")) {
            val x = max(radius - ink.left, ink.right - root.width + radius)
            val y = max(radius - ink.top, ink.bottom - root.height + radius)
            if (x > 0 && y > 0 && hypot(x, y) > radius - nearCorner * density) found += "$name in the corner, ${"%.1f".format((radius - hypot(x, y)) / density)} dp left"
        }
        for (i in inks.indices) for (j in i + 1 until inks.size) {
            val (first, a) = inks[i]
            val (second, b) = inks[j]
            if (minOf(a.right, b.right) - max(a.left, b.left) > 1f && minOf(a.bottom, b.bottom) - max(a.top, b.top) > 1f) found += "$first on $second"
        }
        return found
    }

    /** Number, symbol and state have to stay clear of the ring around them. */
    private fun insideRing(dial: View, found: MutableList<String>) {
        val track = dial.findViewById<View>(R.id.widget_ring_track)?.takeIf { shown(it, dial) }
        val ring = track ?: dial.findViewById<View>(R.id.widget_dial_plate)?.takeIf { shown(it, dial) } ?: return
        val size = ring.width.toFloat()
        // Inside a ring there is less room than on a plate.
        val free = size * if (track == null) .47f else .405f
        val (x, y) = place(ring, dial).let { (left, top) -> left + size / 2 to top + size / 2 }
        for (id in intArrayOf(R.id.widget_metric_value, R.id.widget_metric_detail, R.id.widget_battery_value)) {
            val text = dial.findViewById<View>(id) as? TextView ?: continue
            if (!shown(text, dial) || text.text.isEmpty() || text.layout == null) continue
            val (left, top) = place(text, dial)
            val start = left + text.totalPaddingLeft + text.layout.getLineLeft(0)
            val end = left + text.totalPaddingLeft + text.layout.getLineRight(0)
            val base = top + text.totalPaddingTop + text.layout.getLineBaseline(0)
            val far = listOf(start, end).maxOf { corner -> max(hypot(corner - x, base - y), hypot(corner - x, base - .72f * text.textSize - y)) }
            if (far > free + 1) found += "touches the ring ${nameOf(text)}"
        }
    }
    private fun shown(view: View, root: View): Boolean {
        var next: View? = view
        while (next != null) { if (next.visibility != View.VISIBLE) return false; if (next === root) return true; next = next.parent as? View }
        return false
    }
    private fun place(view: View, root: View): Pair<Float, Float> {
        var x = 0f; var y = 0f
        var next: View = view
        while (next !== root) { x += next.left; y += next.top; next = next.parent as View }
        return x to y
    }
    private fun nameOf(view: View) = (view as? TextView)?.let { "'${it.text}'" } ?: runCatching { view.resources.getResourceEntryName(view.id) }.getOrDefault(view.javaClass.simpleName)
    private val SYMBOLS = setOf(R.id.widget_metric_glyph, R.id.widget_battery_glyph, R.id.widget_refresh_symbol)
}

/** Launchers, screens, folds and rotation give a widget almost any size, so many of them are laid out for real. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class WidgetEverySize(private val language: String, private val font: Float, private val start: Int, private val mirrored: Boolean = false, private val hours: String = "12") {
    private val base: Context get() = RuntimeEnvironment.getApplication()
    private val snapshot = Snapshot(batteryPercent = 100, batteryTemperature = 31.2f, memory = ByteUsage.of(6_600_000_000, 11_900_000_000),
        storage = ByteUsage.of(140_000_000_000, 245_000_000_000), cores = listOf(CpuCoreSample(0, 2_840_000, 3_300_000)),
        battery = listOf(Reading("充放電狀態", "放電中", "")), sampledAtMillis = 1792380000000L)
    private val phone = ConnectedBattery("手機", 100, ConnectedBattery.Kind.PHONE)
    private val plain = WidgetPresentation.from(snapshot, model = "Galaxy S26 Ultra", brandMark = "SAMSUNG", trafficBytes = 13_300_000_000, uptimeMillis = 1_187_440_000L)
        .copy(connectedBatteries = listOf(phone), accessoryStatus = AccessoryStatus.NONE)
    private val devices = plain.copy(connectedBatteries = listOf(phone, ConnectedBattery("Buds3 Pro", 42, ConnectedBattery.Kind.HEADPHONES), ConnectedBattery("Watch Ultra", 5, ConnectedBattery.Kind.WATCH)))
    private val unknown = WidgetPresentation.from(Snapshot()).copy(accessoryStatus = AccessoryStatus.NEEDS_PERMISSION)

    @After fun clearLanguage() { base.getSharedPreferences("display", 0).edit().remove("language").commit(); Settings.System.putString(base.contentResolver, Settings.System.TIME_12_24, null) }

    /** Evenly spread over all sizes, more of them small, and different in every class. */
    private fun sizes(count: Int, smallest: Int, seed: Int) = (0 until count).map { index ->
        fun spread(step: Double) = ((start + seed * 37 + index) * step % 1.0).let { it * kotlin.math.sqrt(it) }
        smallest + (spread(.7548776662) * (1000 - smallest)).toInt() to 40 + (spread(.5698402910) * 560).toInt()
    }

    private fun check(kind: WidgetKind, smallest: Int, seed: Int, settings: WidgetSettings, alwaysDated: Boolean = true, withDevices: List<Pair<Int, Int>> = emptyList()) {
        Settings.System.putString(base.contentResolver, Settings.System.TIME_12_24, hours)
        base.getSharedPreferences("display", 0).edit().putString("language", language).commit()
        dev.galaxy.toolbox.ui.AppText.install(base)
        val context = base.createConfigurationContext(Configuration(base.resources.configuration).apply { fontScale = font; if (mirrored) setLocale(java.util.Locale.forLanguageTag("ar")) })
        val activity = Robolectric.buildActivity(Activity::class.java).setup()
        val density = context.resources.displayMetrics.density
        val composers = listOf("plain" to plain, "devices" to devices, "unknown" to unknown).map { (name, data) -> name to WidgetComposer(context, kind, 1, data, settings, preview = true, wallpaper = null) }
        val sizes = sizes(COUNT, smallest, seed).mapIndexed { index, size -> composers[index % composers.size] to size } + withDevices.map { composers[1] to it }
        val problems = sizes.flatMap { (what, size) ->
            val (name, composer) = what
            val (width, height) = size
            val holder = FrameLayout(context)
            if (mirrored) holder.layoutDirection = View.LAYOUT_DIRECTION_RTL
            activity.get().setContentView(holder)
            holder.addView(composer.views(width.toFloat(), height.toFloat()).apply(context, holder))
            val w = (width * density).toInt()
            val h = (height * density).toInt()
            repeat(2) {
                holder.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
                holder.layout(0, 0, w, h)
            }
            // From two by two cells on a widget that fills itself always says when its values were read.
            val undated = alwaysDated && width >= 110 && height >= 130 && composer.planOf(width.toFloat(), height.toFloat()).sampled == WidgetBlock.Sampled.NONE && !visible(holder, R.id.widget_battery_slots)
            (WidgetChecks.problems(holder.getChildAt(0)) + listOfNotNull("no sample time".takeIf { undated })).map { "$kind $name ${width}x$height: $it" }
        }
        activity.pause().stop().destroy()
        java.io.File("build/reports/visual-checks/every-size-$language-$font-$kind.txt").apply { parentFile?.mkdirs() }.writeText("${sizes.size} sizes, ${problems.size} problems\n" + problems.joinToString("\n"))
        assertTrue("${problems.size} in ${sizes.size} sizes\n" + problems.take(12).joinToString("\n"), problems.isEmpty())
    }

    private fun visible(root: View, id: Int) = root.findViewById<View>(id)?.visibility == View.VISIBLE

    @Test fun automaticFits() = check(WidgetKind.OVERVIEW, 50, 1, WidgetSettings.defaults(WidgetKind.OVERVIEW))
    @Test fun ownSelectionFits() = check(WidgetKind.RESOURCES, 60, 2, WidgetSettings(fields = WidgetField.entries.toSet(), showDevices = true), alwaysDated = false)
    /** With the additional sizes three names just do not have room beside each other. */
    @Test fun devicesFit() = check(WidgetKind.STRIP, 56, 3, WidgetSettings.defaults(WidgetKind.STRIP),
        withDevices = listOf(188 to 85, 192 to 75, 196 to 75, 196 to 85, 197 to 85, 200 to 85, 205 to 85))

    private companion object { const val COUNT = 120 }
}

class WidgetEverySizeTraditionalTest : WidgetEverySize("zh-TW", 1f, 0)
class WidgetEverySizeEnglishTest : WidgetEverySize("en", 1.15f, 500)
class WidgetEverySizeLargeFontTest : WidgetEverySize("en", 1.6f, 1000)
class WidgetEverySizeSimplifiedTest : WidgetEverySize("zh-CN", 1.3f, 1500, hours = "24")
/** The phone is set to Arabic; the widget is English then and must not be mirrored by halves. */
class WidgetEverySizeRightToLeftTest : WidgetEverySize("en", 1f, 2000, mirrored = true, hours = "24")
