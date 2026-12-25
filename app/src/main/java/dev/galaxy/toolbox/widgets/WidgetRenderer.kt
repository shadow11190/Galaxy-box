package dev.galaxy.toolbox.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.Typeface
import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.net.Uri
import android.os.Build
import android.text.SpannableString
import android.text.Spanned
import android.text.format.DateFormat
import android.text.style.RelativeSizeSpan
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import dev.galaxy.toolbox.MainActivity
import dev.galaxy.toolbox.R
import dev.galaxy.toolbox.model.HardwareCategory
import dev.galaxy.toolbox.ui.AppLanguage
import dev.galaxy.toolbox.ui.AppText
import dev.galaxy.toolbox.ui.AppDisplayPreferences
import dev.galaxy.toolbox.ui.TemperatureText
import dev.galaxy.toolbox.ui.ToolboxRoute
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object WidgetRenderer {
    fun create(context: Context, kind: WidgetKind, id: Int, data: WidgetPresentation,
        width: Int = 280, height: Int = 280, settings: WidgetSettings = WidgetSettings.defaults(kind), preview: Boolean = false): RemoteViews =
        WidgetComposer(context, kind, id, data, settings, preview).views(width.toFloat(), height.toFloat())

    /** The address differs from the one of versions before 0.7.7: Android keeps an intent it already knows and would ignore its new flags. */
    fun configurationIntent(context: Context, id: Int) = Intent(context, WidgetConfigurationActivity::class.java)
        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        .setData(Uri.parse("galaxybox://widget/edit/$id"))
    /** The same settings, but first Android asks whether the app may read connected devices. */
    internal fun permissionIntent(context: Context, id: Int) = configurationIntent(context, id).setAction(WidgetConfigurationActivity.ACTION_ALLOW_DEVICES)
    /** Opens the app as its icon does, so that the icon finds the same screen again afterwards instead of starting a second one. */
    internal fun appIntent(context: Context, page: ToolboxRoute?) = Intent(context, MainActivity::class.java)
        .setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        .apply { if (page != null) putExtra(MainActivity.EXTRA_PAGE, page.savedKey()) }
}

/** Builds one widget in as many sizes as needed; texts are measured only once. [busy]: new values are being read. */
internal class WidgetComposer(private val context: Context, private val kind: WidgetKind, private val id: Int,
    private val data: WidgetPresentation, private val settings: WidgetSettings, private val preview: Boolean = false,
    wallpaper: WidgetWallpaper? = WidgetWallpaper.read(context), private val busy: Boolean = false) {
    private val language = AppDisplayPreferences.language(context)
    private val density = context.resources.displayMetrics.density
    private val fontScale = context.resources.configuration.fontScale
    private val look = WidgetGlass.look(context, settings, wallpaper)
    /** For white text that was chosen for a wallpaper that is not bright. */
    private val veil = if (wallpaper?.prefersDarkText == true) 0 else WidgetGlass.veil(look)
    private val regular = Paint().apply { typeface = Typeface.create("sans-serif", Typeface.NORMAL); textSize = 100f }
    private val strong = Paint().apply { typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); textSize = 100f; fontFeatureSettings = "tnum" }
    private val widths = HashMap<Pair<String, Boolean>, Float>()
    private val text = WidgetTextWidth { value, bold -> if (value.isEmpty()) 0f else widths.getOrPut(value to bold) { (if (bold) strong else regular).measureText(value) / 100f } }
    private val heights = listOf(regular.fontMetrics, strong.fontMetrics).let { fonts -> WidgetHeights(density, fonts.maxOf { -it.ascent } / 100f, fonts.maxOf { it.descent } / 100f) }
    /** The widget of devices has no choice of values, so it always fills itself. */
    private val automatic = settings.automatic || kind == WidgetKind.STRIP
    private val entries by lazy(::entries)
    private val content: WidgetContent by lazy { content(entries) }
    /** Small widgets that fill themselves do not ask for a permission, because they would not show a device either. */
    private val modest: WidgetContent by lazy { content(entries.filterNot(Entry::asks)) }

    /**
     * One value of the widget: [item] is for the arrangement, the rest for the drawing. [excuse]: it also tells screen readers the [reason] for missing
     * devices. [asks]: it stands for devices the app may not read, and a tap on it leads to the permission.
     */
    private class Entry(val item: WidgetContent.Item, val glyph: Int, val accent: Int, val description: String, val excuse: Boolean = false, val asks: Boolean = false)

    private fun localize(value: String) = AppText.translate(value, language)
    private fun px(dp: Float) = (dp * density).roundToInt()
    /**
     * Empty room around a view in dp. From Android 12 on the launcher turns it into pixels itself, like the sizes of texts, so everything still fits
     * together where its density is not the one of the app: on the other screen of a foldable, or in a launcher that scales its widgets.
     */
    private fun RemoteViews.room(view: Int, start: Float? = null, top: Float? = null, end: Float? = null, bottom: Float? = null) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return setViewPadding(view, px(max(0f, start ?: 0f)), px(max(0f, top ?: 0f)), px(max(0f, end ?: 0f)), px(max(0f, bottom ?: 0f)))
        fun side(type: Int, size: Float?) { if (size != null) setViewLayoutMargin(view, type, max(0f, size), TypedValue.COMPLEX_UNIT_DIP) }
        side(RemoteViews.MARGIN_START, start); side(RemoteViews.MARGIN_TOP, top); side(RemoteViews.MARGIN_END, end); side(RemoteViews.MARGIN_BOTTOM, bottom)
    }
    /** The same for a [method] that takes one size. */
    private fun RemoteViews.size(view: Int, method: String, size: Float) =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setIntDimen(view, method, size, TypedValue.COMPLEX_UNIT_DIP) else setInt(view, method, px(size))
    private fun layout(resource: Int) = RemoteViews(context.packageName, resource)
    private fun toned(dark: Int, light: Int) = layout(if (look.onDark) dark else light)

    fun views(width: Float, height: Float): RemoteViews = if (kind == WidgetKind.STRIP && reason == null) bar(width, height) else dashboard(width, height)

    // ---- what there is to show ---------------------------------------------------------------------------------------

    private fun entries(): List<Entry> {
        // A widget that fills itself leaves out what this phone does not tell; a chosen value stays and shows a dash.
        val fields = if (automatic) WidgetField.entries.filter { it in ALWAYS || data.metric(it).value != UNKNOWN } else WidgetField.entries.filter { it in settings.fields }
        val values = fields.map { field ->
            val metric = data.metric(field)
            val detail = if (field in DETAILED) localize(metric.detail).takeUnless { it == UNKNOWN }.orEmpty() else ""
            val label = localize(metric.label)
            val value = localize(if (field == WidgetField.TEMPERATURE) TemperatureText.display(metric.value, AppDisplayPreferences.temperatureUnit(context)) else metric.value)
            val spoken = if (value == UNKNOWN) localize("未知") else if (field == WidgetField.UPTIME) spokenUptime ?: value else value
            Entry(WidgetContent.Item(field, label, localize(field.shortTitle), value, detail, metric.progress, field.worth),
                WidgetRing.glyph(field, data.charging == "充電中"), if (field == WidgetField.BATTERY && isLow(metric.progress)) look.lowBattery else look.accent(field),
                listOf(label, spoken, detail).filter(String::isNotBlank).joinToString(" "), excuse = kind == WidgetKind.STRIP && field == WidgetField.BATTERY)
        }
        val devices = data.connectedBatteries
        // The widget of devices starts with them; the phone's other values take the room that is left.
        if (kind == WidgetKind.STRIP) return if (reason != null) values else devices.mapIndexed { index, device -> entry(device, 1.6f - index * .05f, if (index == 0) WidgetField.BATTERY else null) } +
            values.filter { it.item.field != WidgetField.BATTERY }
        // A widget that fills itself stops asking as soon as somebody said no.
        if (if (automatic) data.accessoryStatus == AccessoryStatus.NEEDS_PERMISSION else settings.showDevices && needsPermission) return values + localize("藍牙電量").let {
            Entry(WidgetContent.Item(null, it, localize("藍牙"), localize("點此允許"), worth = .5f), R.drawable.ic_widget_accessory, look.accent(null), "$it ${localize("點此允許")}", asks = true) }
        // Devices somebody chose show a dash while none is there, like every other value nobody knows.
        if (reason != null) return values + localize("已連線裝置").let { Entry(WidgetContent.Item(null, it, localize("藍牙"), UNKNOWN, worth = .5f), R.drawable.ic_widget_accessory, look.accent(null), "$it ${localize("未知")}", excuse = true) }
        val others = if (automatic || settings.showDevices) devices.drop(1) else emptyList()
        return values + others.filter { it.percent != null || !automatic }.mapIndexed { index, device -> entry(device, .5f - index * .05f) }
    }
    /** A device; [field] is set for the phone in the widget of devices, where its charge fills the ring. Screen readers always get the full name. */
    private fun entry(device: ConnectedBattery, worth: Float, field: WidgetField? = null): Entry {
        val name = nameOf(device)
        val state = if (field == null) "" else localize(data.charging).takeUnless { it == UNKNOWN }.orEmpty()
        return Entry(WidgetContent.Item(field, name, shortNames[data.connectedBatteries.indexOf(device)], device.percent?.let { "$it%" } ?: UNKNOWN,
            state, device.percent, worth), WidgetRing.glyph(device.kind), if (isLow(device.percent)) look.lowBattery else look.accent(null),
            listOfNotNull(describe(device), state.ifEmpty { null }).joinToString(" "))
    }
    /** For places without room for the full names, in the order of the devices. */
    private val shortNames: List<String> by lazy { shortNames(data.connectedBatteries.map(::nameOf)) }
    /** With the script nothing has to guess which Chinese is meant. */
    private val spoken = Locale.forLanguageTag(when (language) { AppLanguage.ZH_TW -> "zh-Hant-TW"; AppLanguage.ZH_CN -> "zh-Hans-CN"; AppLanguage.EN -> "en" })
    /** "2 days, 4 hours, 4 minutes" in the app's language; screen readers would make letters out of the short form. */
    private val spokenUptime get() = data.uptimeMillis?.let { milliseconds ->
        val minutes = milliseconds / 60_000
        val parts = listOf(minutes / 1_440 to MeasureUnit.DAY, minutes / 60 % 24 to MeasureUnit.HOUR, minutes % 60 to MeasureUnit.MINUTE)
        MeasureFormat.getInstance(spoken, MeasureFormat.FormatWidth.WIDE)
            .formatMeasures(*parts.filter { it.first > 0 }.ifEmpty { parts.takeLast(1) }.map { (number, unit) -> Measure(number, unit) }.toTypedArray())
    }
    /** Why there are no devices although this widget is meant to show them. The widget of devices then shows the phone's own values. */
    private val reason = if ((kind == WidgetKind.STRIP || !automatic && settings.showDevices) && data.connectedBatteries.size < 2) localize(data.accessoryStatus?.text ?: "尚無已連線裝置") else null
    private val needsPermission get() = data.accessoryStatus?.canBeAllowed == true
    /** The same as long as no header of the size that is being drawn shows it. */
    private var unsaid: String? = null
    /** The time of the sample while it has no place in the size that is being drawn: the first value then tells screen readers how old everything is. */
    private var untold: String? = null
    private fun description(entry: Entry): String = listOfNotNull(entry.description, unsaid.takeIf { entry.excuse }, untold).joinToString(" ").also { untold = null }
    private val WidgetField.worth get() = when (this) {
        WidgetField.BATTERY, WidgetField.MEMORY -> 1f
        WidgetField.TEMPERATURE, WidgetField.STORAGE -> .95f
        WidgetField.CPU -> .7f
        WidgetField.UPTIME -> .6f
        WidgetField.TRAFFIC -> .55f
    }
    private fun isLow(percent: Int?) = (percent ?: 100) < LOW_BATTERY
    private fun nameOf(device: ConnectedBattery) = device.name.let { if (it == PHONE || it == "藍牙裝置") localize(it) else it }
    private fun describe(device: ConnectedBattery) = "${nameOf(device)} ${device.percent?.let { "$it%" } ?: localize("未知")}"

    private fun pattern(parts: String, locale: Locale = Locale.getDefault()) = DateFormat.getBestDateTimePattern(locale, parts).replace('\u202F', ' ')
    /** Where the system's language puts AM and PM: 6:20 AM, but 上午6:20. */
    private val halfDay by lazy { pattern("hm") }
    /** Month and day in the order of the system's language: 10/28, but 28/10 in Great Britain. */
    private val monthDay by lazy { pattern("MMdd") }
    private val weekday get() = "$monthDay EEE"
    private val weekdayAndHalf get() = "$weekday a"

    /** What screen readers say about the time of the sample: never a sign that they cannot name. */
    private val spokenTime by lazy {
        when {
            data.failed -> listOfNotNull(localize("更新失敗，請按重新取樣"), sampledAt?.let { localize("快照 $it") }).joinToString(" ")
            data.sampledAtMillis == null -> localize("尚未取樣，請按重新取樣")
            else -> content.sampled
        }
    }
    /** The time of the sample is written like the clock, its date like the date. The words for AM and PM belong to the text around them, so they speak the app's language. */
    private val sampledAt by lazy { sampled(monthDay)?.let { "$it $sampledHour" } }
    private val sampledHour by lazy {
        val locale = Locale.getDefault().takeIf { it.language == spoken.language } ?: spoken
        data.sampledAtMillis?.let { SimpleDateFormat(if (DateFormat.is24HourFormat(context)) "HH:mm" else pattern("hm", locale), locale).format(Date(it)) }
    }
    private fun sampled(pattern: String) = data.sampledAtMillis?.let { DateFormat.format(pattern, it).toString() }

    private fun content(entries: List<Entry>): WidgetContent {
        val day = DateFormat.is24HourFormat(context)
        val now = Calendar.getInstance()
        // Clock and date change without us, so the widest possible text decides.
        fun widest(pattern: String, moments: List<Calendar>, bold: Boolean) = moments.map { DateFormat.format(pattern, it).toString() }.maxBy { text.of(it, bold) }
        val hours = (0..23 step 11).map { hour -> (now.clone() as Calendar).apply { set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, 58) } }
        val days = (0..6).map { offset -> (now.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, offset) } }
        val clock = kind != WidgetKind.STRIP && (automatic || settings.showClock)
        val model = if (kind == WidgetKind.STRIP) null else data.model.takeIf { if (automatic) it != UNKNOWN else settings.showModel }
        // With nothing else to show the widget says why, in the place of the phone's name.
        val excuse = reason?.takeIf { kind == WidgetKind.STRIP || model == null && entries.size == 1 }
        val hour = if (day) "HH:mm" else halfDay
        // Values that could not be read again stay, so the place of their time says that they are old.
        val state = if (data.failed) "更新失敗" to "點 ↻ 重試" else if (data.sampledAtMillis == null) "尚未取樣" to "點 ↻ 更新" else null
        return WidgetContent(entries.map(Entry::item), automatic,
            time = if (clock) widest(if (day) "HH:mm" else HOUR, hours, true) else null,
            timeWithMarker = if (clock) widest(hour, hours, true) else null,
            date = widest(weekday, days, false),
            dateWithMarker = if (day) widest(weekday, days, false) else widest(weekdayAndHalf, days + hours, false),
            model = excuse ?: model, logoWidth = if (excuse == null && model != null) WidgetBrandBitmap.width(context, data.brandMark) else 0f, modelWorth = if (excuse != null) REASON_WORTH else MODEL_WORTH,
            sampled = localize(if (data.failed) "更新失敗 · 點 ↻ 重試" else sampledAt?.let { "快照 $it" } ?: data.updated),
            sampledDated = state?.first?.let(::localize) ?: sampledAt.orEmpty(),
            sampledDay = state?.first?.let(::localize) ?: sampled(monthDay).orEmpty(), sampledTime = state?.second?.let(::localize) ?: sampledHour.orEmpty())
    }

    // ---- values ------------------------------------------------------------------------------------------------------

    private val radius = context.resources.getDimension(R.dimen.widget_corner_radius) / density
    internal fun planOf(width: Float, height: Float) = WidgetLayoutPlan.forSize(width, height, fontScale,
        if (automatic && !WidgetSizes.haveRoomForDevices(width, height)) modest else content, text, heights, radius)
    /** An own selection of exactly the values the widget shows in this size. */
    fun chosen(width: Float, height: Float): WidgetSettings {
        val plan = planOf(width, height)
        val shown = plan.shown.map { entries[it].item.field }
        val headers = headers(plan.blocks)
        return settings.copy(automatic = false, fields = shown.filterNotNull().toSet(), showDevices = null in shown,
            showClock = headers.any { it.timeSize > 0f || it.date }, showModel = headers.any(WidgetBlock.Header::model))
    }
    private fun headers(blocks: List<WidgetBlock>): List<WidgetBlock.Header> = blocks.flatMap { block ->
        if (block is WidgetBlock.Beside) headers(block.left + block.right) else listOfNotNull(block as? WidgetBlock.Header) }

    private fun dashboard(width: Float, height: Float): RemoteViews {
        val plan = planOf(width, height)
        unsaid = reason.takeUnless { it == content.model && headers(plan.blocks).any(WidgetBlock.Header::model) }
        untold = spokenTime.takeUnless { plan.sampled != WidgetBlock.Sampled.NONE }
        val views = glass(R.layout.widget_glass, R.layout.widget_glass_veiled, width, height)
        views.room(R.id.widget_metrics, plan.side, plan.top, plan.side, plan.bottom)
        val only = plan.shown.singleOrNull()?.let(entries::get)
        val asks = kind == WidgetKind.STRIP && needsPermission
        split = only == null && !asks
        column(views, R.id.widget_metrics, plan.blocks)
        refresh(views, plan.refresh, plan.side, height, R.id.widget_metrics)
        clicks(views, if (kind == WidgetKind.STRIP) DEVICES else only?.page, asks = only?.asks == true || asks && settings.click != WidgetClick.NONE)
        return views
    }

    /**
     * The glass around all parts. When somebody changes to a very bright wallpaper while the app is not running, launchers that know the function
     * below take the [veiled] layout at once, so white text can still be read until the next update brings dark text.
     */
    private fun glass(resource: Int, veiled: Int, width: Float, height: Float) = layout(resource).also {
        if (veil > 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            it.setLightBackgroundLayoutId(veiled)
            it.setInt(R.id.widget_veil, "setImageAlpha", veil)
        }
        WidgetGlass.apply(context, it, look, width, height)
    }

    /** Equal gaps between all parts; a single one stands in the middle. [loose]: as much room above and below as in between. [lineGap]: fixed distance between the lines below a ring. */
    private fun column(views: RemoteViews, column: Int, blocks: List<WidgetBlock>, loose: Boolean = false, lineGap: Float = 0f) {
        views.removeAllViews(column)
        val centered = loose || blocks.size == 1 && (blocks.single() as? WidgetBlock.Beside)?.fills != true && (blocks.single() !is WidgetBlock.Header || column == R.id.widget_metrics)
        if (centered) views.addView(column, layout(R.layout.widget_space))
        blocks.forEachIndexed { index, block ->
            val fills = block is WidgetBlock.Beside && block.fills
            val fixed = lineGap > 0f && index > 1
            if (index > 0 && !fills && !fixed) views.addView(column, layout(R.layout.widget_space))
            val part = when (block) {
                is WidgetBlock.Dial -> dial(block)
                is WidgetBlock.Dials -> dials(block)
                is WidgetBlock.Values -> values(block)
                is WidgetBlock.Header -> header(block)
                is WidgetBlock.Beside -> beside(block)
            }
            if (index > 0 && fills) part.room(R.id.widget_row, top = WidgetMeasures.HEADER_GAP - block.inkTop)
            if (fixed) part.room(R.id.widget_row, top = lineGap)
            // A launcher keeps the header with its running clock instead of building a new one with every update.
            if (block is WidgetBlock.Header && column == R.id.widget_metrics && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) views.addStableView(column, part, HEADER)
            else views.addView(column, part)
        }
        // A single value below a header stands in the middle of the room that is left.
        if (centered || blocks.size == 2 && blocks[0] is WidgetBlock.Header && blocks[1].let { it is WidgetBlock.Dial || it is WidgetBlock.Values && it.style == WidgetBlock.Style.DISC && it.items.size == 1 })
            views.addView(column, layout(R.layout.widget_space))
    }

    private fun beside(block: WidgetBlock.Beside): RemoteViews {
        val row = layout(if (block.fills) R.layout.widget_beside else R.layout.widget_beside_short)
        // The first and the last letters of both columns stand level.
        fun side(resource: Int, blocks: List<WidgetBlock>, gap: Float, loose: Boolean = false, lineGap: Float = 0f) = layout(resource).also {
            it.room(R.id.widget_column, top = block.inkTop - blocks.first().inkTop, end = gap, bottom = block.inkBottom - blocks.last().inkBottom)
            column(it, R.id.widget_column, blocks, loose, lineGap)
            row.addView(R.id.widget_row, it)
        }
        side(R.layout.widget_column_dial, block.left, block.gap, lineGap = block.lineGap)
        side(R.layout.widget_column, block.right, 0f, block.loose)
        return row
    }

    private fun dials(block: WidgetBlock.Dials): RemoteViews {
        val row = layout(R.layout.widget_line)
        for (dial in block.dials) row.addView(R.id.widget_row, layout(R.layout.widget_dial_slot).also { it.addView(R.id.widget_row, dial(dial)) })
        return row
    }

    private fun dial(block: WidgetBlock.Dial): RemoteViews {
        val entry = entries[block.item]
        val views = toned(R.layout.widget_dial_dark, R.layout.widget_dial_light)
        target(views, R.id.widget_dial, entry, block.height)
        val known = !block.plate && entry.item.percent != null
        views.setViewVisibility(R.id.widget_metric_progress, if (known) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.widget_dial_plate, if (known) View.GONE else View.VISIBLE)
        if (known) ring(views, block.size.toFloat(), entry.item.percent, entry.accent)
        else if (!block.plate) track(views, R.id.widget_dial_plate, block.size.toFloat())
        else plate(views, block.size.toFloat(), entry.accent)
        views.room(R.id.widget_cell, top = block.textTop)
        val below = block.foot?.let(entries::get)
        val named = block.named || below == null
        // The texts of a named opening are too small a target for screen readers, so the ring speaks for them.
        views.setContentDescription(R.id.widget_cell, listOfNotNull(description(entry), below?.takeIf { named }?.description).joinToString(" "))
        views.setViewVisibility(R.id.widget_metric_glyph, if (block.glyphSize > 0f) View.VISIBLE else View.GONE)
        if (block.glyphSize > 0f) symbol(views, R.id.widget_metric_glyph, entry.glyph, block.glyphSize, look.text)
        value(views, R.id.widget_metric_value, entry.item.value, block.valueSize)
        write(views, R.id.widget_metric_detail, entry.item.detail, block.stateSize, look.label)
        views.removeAllViews(R.id.widget_foot)
        if (block.footSize <= 0f) return views
        val foot = if (named) toned(R.layout.widget_foot_name_dark, R.layout.widget_foot_name_light) else toned(R.layout.widget_foot_value_dark, R.layout.widget_foot_value_light)
        if (named || below == null) {
            write(foot, R.id.widget_metric_label, if (block.footFull) entry.item.label else entry.item.shortLabel, block.footSize, look.label)
            write(foot, R.id.widget_metric_detail, if (below == null) entry.item.detail else if (block.footState) WidgetMeasures.both(entry.item, below.item) else below.item.value, block.footLabelSize, look.detail)
        } else {
            value(foot, R.id.widget_metric_value, below.item.value, block.footSize)
            write(foot, R.id.widget_metric_label, if (block.footFull) below.item.label else below.item.shortLabel, block.footLabelSize, look.label)
            foot.setContentDescription(R.id.widget_cell, description(below))
        }
        views.room(R.id.widget_foot, top = block.footTop)
        views.addView(R.id.widget_foot, foot)
        return views
    }

    /** An unknown value leaves the ring empty; it is never shown as zero. */
    private fun ring(views: RemoteViews, size: Float, percent: Int?, accent: Int) {
        track(views, R.id.widget_ring_track, size)
        val filled = (percent ?: 0).coerceIn(0, 100)
        symbol(views, R.id.widget_ring_arc, R.drawable.widget_ring_arc, size, accent)
        symbol(views, R.id.widget_ring_ends, R.drawable.widget_ring_ends, size, accent)
        views.setInt(R.id.widget_ring_arc, "setImageLevel", (filled * WidgetRing.ARC_LEVEL).roundToInt())
        views.setInt(R.id.widget_ring_ends, "setImageLevel", filled * WidgetRing.LEVEL)
        for (part in intArrayOf(R.id.widget_ring_arc, R.id.widget_ring_ends)) views.setViewVisibility(part, if (filled > 0) View.VISIBLE else View.GONE)
    }
    /** Stands for the ring of a value that has no percentage. */
    private fun plate(views: RemoteViews, size: Float, accent: Int) {
        symbol(views, R.id.widget_dial_plate, R.drawable.widget_plate, size, accent)
        views.setInt(R.id.widget_dial_plate, "setImageAlpha", WidgetRing.PLATE)
    }
    private fun track(views: RemoteViews, view: Int, size: Float) {
        symbol(views, view, R.drawable.widget_ring_track, size, look.text or OPAQUE)
        views.setInt(view, "setImageAlpha", WidgetRing.TRACK)
    }

    private fun values(block: WidgetBlock.Values): RemoteViews {
        val row = layout(R.layout.widget_line)
        val timed = block.time > 0f
        val places = block.items.size + if (timed) 1 else 0
        /** Every place gets the same share of the gaps, so all columns are equally wide. */
        fun start(place: Int) = block.between * place / places
        fun end(place: Int) = block.between * (places - 1 - place) / places
        block.items.forEachIndexed { place, item ->
            val cell = cell(entries[item], block)
            target(cell, R.id.widget_cell, entries[item], block.height)
            val bar = block.style == WidgetBlock.Style.LINE && entries[item].item.percent != null && block.detailSize == 0f
            cell.room(R.id.widget_cell, start(place), end = end(place), bottom = if (bar) WidgetMeasures.BELOW * block.valueSize else 0f)
            // Inside of the cell: a margin around it would take room from all places of the line, also from the sample time.
            val inner = if (place == 0 && block.endRoom > 0f) block.endRoom else block.near
            if (inner > 0f && block.style == WidgetBlock.Style.LINE) cell.room(R.id.widget_metric_texts, end = inner)
            row.addView(R.id.widget_row, cell)
        }
        if (timed) {
            val cell = toned(R.layout.widget_cell_time_dark, R.layout.widget_cell_time_light)
            cell.room(R.id.widget_row, start(places - 1), end = 0f)
            // Level with the refresh button: at the first line of the values beside it, or in the middle of the only one.
            val beside = if (block.style == WidgetBlock.Style.LINE) block.valueSize else block.nameSize
            val lines = if (block.sampled == WidgetBlock.Sampled.SPLIT) 2 else 1
            sampled(cell, block.sampled, block.time, max(0f, if (block.only) (block.height - lines * heights.line(block.time)) / 2 else (beside - block.time) * WidgetMeasures.CAPITAL),
                WidgetMeasures.BUTTON_ROOM, if (block.only) WidgetMeasures.BUTTON_ROOM else 0f)
            row.addView(R.id.widget_row, cell)
        } else if (block.spare > 0f) row.room(R.id.widget_row, end = block.spare)
        return row
    }

    private fun cell(entry: Entry, block: WidgetBlock.Values): RemoteViews {
        if (block.style == WidgetBlock.Style.DISC) return disc(entry, block)
        val line = block.style == WidgetBlock.Style.LINE
        val views = if (line) toned(R.layout.widget_cell_line_dark, R.layout.widget_cell_line_light) else toned(R.layout.widget_cell_block_dark, R.layout.widget_cell_block_light)
        views.setContentDescription(R.id.widget_cell, description(entry))
        symbol(views, R.id.widget_metric_glyph, entry.glyph, if (line) block.valueSize * WidgetMeasures.GLYPH_LINE else block.nameSize * WidgetMeasures.GLYPH_BLOCK, look.text)
        views.setTextViewText(R.id.widget_metric_label, when (block.names) {
            WidgetBlock.Names.FULL -> entry.item.label; WidgetBlock.Names.SHORT -> entry.item.shortLabel; WidgetBlock.Names.NONE -> "" })
        paint(views, R.id.widget_metric_label, block.nameSize, look.label)
        value(views, R.id.widget_metric_value, entry.item.value, block.valueSize)
        progress(views, entry, WidgetMeasures.bar(block.valueSize), if (line) WidgetMeasures.BAR_GAP else 0f)
        write(views, R.id.widget_metric_detail, entry.item.detail, block.detailSize, look.detail)
        if (line) views.room(R.id.widget_metric_detail, top = WidgetMeasures.DETAIL_GAP)
        return views
    }

    private fun disc(entry: Entry, block: WidgetBlock.Values): RemoteViews {
        val views = toned(R.layout.widget_cell_disc_dark, R.layout.widget_cell_disc_light)
        val ring = entry.item.percent != null
        views.setContentDescription(R.id.widget_cell, description(entry))
        views.setViewVisibility(R.id.widget_metric_progress, if (ring) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.widget_dial_plate, if (ring) View.GONE else View.VISIBLE)
        if (ring) ring(views, block.disc, entry.item.percent, entry.accent) else plate(views, block.disc, entry.accent)
        // The picture of an open ring is lower than a disc.
        views.size(R.id.widget_disc, "setMinimumHeight", block.disc)
        val glyph = block.disc * WidgetMeasures.DISC_GLYPH
        symbol(views, R.id.widget_metric_glyph, entry.glyph, glyph, look.text)
        views.room(R.id.widget_disc_symbol, top = (block.disc - glyph) / 2)
        value(views, R.id.widget_metric_value, entry.item.value, block.valueSize)
        views.room(R.id.widget_metric_value, top = WidgetMeasures.DISC_GAP)
        write(views, R.id.widget_metric_label, if (block.names == WidgetBlock.Names.FULL) entry.item.label else entry.item.shortLabel, block.nameSize, look.label)
        return views
    }

    private fun progress(views: RemoteViews, entry: Entry, thickness: Float, gap: Float) {
        val percent = entry.item.percent
        views.setViewVisibility(R.id.widget_metric_progress, if (percent == null) View.GONE else View.VISIBLE)
        if (percent == null) return
        views.room(R.id.widget_metric_progress, top = gap)
        for (part in intArrayOf(R.id.widget_bar_track, R.id.widget_bar_fill)) {
            views.size(part, "setMinimumHeight", thickness)
            views.setInt(part, "setColorFilter", if (part == R.id.widget_bar_track) look.text or OPAQUE else entry.accent)
        }
        views.setInt(R.id.widget_bar_track, "setImageAlpha", WidgetRing.TRACK)
        views.setInt(R.id.widget_bar_fill, "setImageLevel", percent.coerceIn(0, 100) * WidgetRing.LEVEL)
        views.setViewVisibility(R.id.widget_bar_fill, if (percent > 0) View.VISIBLE else View.GONE)
    }

    /** Clock, date, model and sample time. The clock is a TextClock: the launcher keeps it running without waking the app. */
    private fun header(block: WidgetBlock.Header): RemoteViews {
        val line = block.style == WidgetBlock.HeaderStyle.LINE
        val views = when (block.style) {
            WidgetBlock.HeaderStyle.LINE -> toned(R.layout.widget_header_line_dark, R.layout.widget_header_line_light)
            WidgetBlock.HeaderStyle.STACK -> toned(R.layout.widget_header_stack_dark, R.layout.widget_header_stack_light)
            WidgetBlock.HeaderStyle.WIDE -> toned(R.layout.widget_header_wide_dark, R.layout.widget_header_wide_light)
            WidgetBlock.HeaderStyle.COLUMN -> toned(R.layout.widget_header_column_dark, R.layout.widget_header_column_light)
            WidgetBlock.HeaderStyle.TIME -> if (block.model) toned(R.layout.widget_header_reason_dark, R.layout.widget_header_reason_light)
                else toned(R.layout.widget_header_time_dark, R.layout.widget_header_time_light)
        }
        if (block.style == WidgetBlock.HeaderStyle.TIME) {
            views.size(R.id.widget_header, "setMinimumHeight", block.height)
            sampled(views, block.sampled, block.textSize, WidgetMeasures.level(block.icon, block.textSize), WidgetMeasures.BUTTON_ROOM)
            if (block.model) {
                write(views, R.id.widget_updated, content.model.orEmpty(), block.textSize, look.label)
                write(views, R.id.widget_updated_time, if (block.sampled == WidgetBlock.Sampled.LONG) content.sampled else content.sampledDated, block.textSize, look.detail)
                views.setContentDescription(R.id.widget_updated, "${content.model} $spokenTime")
            }
            return views
        }
        // The sample time stands right before the refresh button and level with it.
        if (line) {
            views.size(R.id.widget_header, "setMinimumHeight", block.height)
            views.room(R.id.widget_header, end = if (entries.isEmpty()) 0f else WidgetMeasures.BUTTON_ROOM)
            sampled(views, block.sampled, block.textSize)
        } else sampled(views, block.sampled, block.textSize, if (block.style == WidgetBlock.HeaderStyle.WIDE) 0f else block.inkTop + WidgetMeasures.level(block.icon, block.textSize),
            block.icon + WidgetMeasures.TIME_GAP)
        if (block.style == WidgetBlock.HeaderStyle.WIDE) views.room(R.id.widget_header_texts, top = block.inkTop)
        views.setViewVisibility(R.id.widget_clock, if (block.timeSize > 0f) View.VISIBLE else View.GONE)
        if (block.timeSize > 0f) {
            paint(views, R.id.widget_clock, block.timeSize, look.text)
            if (!line) views.size(R.id.widget_clock, "setHeight", block.timeSize * WidgetMeasures.CLOCK_BOX)
        }
        // Setting the format also writes the time. A new clock would stay empty until the launcher tells it that it can be seen, which a launcher that is just starting may miss.
        views.setCharSequence(R.id.widget_clock, "setFormat12Hour", if (line) halfDay else HOUR)
        views.setCharSequence(R.id.widget_date, "setFormat12Hour", if (line) weekday else weekdayAndHalf)
        views.setCharSequence(R.id.widget_date, "setFormat24Hour", weekday)
        views.setViewVisibility(R.id.widget_date, if (block.date) View.VISIBLE else View.GONE)
        paint(views, R.id.widget_date, block.textSize, look.label)
        write(views, R.id.widget_model, content.model.takeIf { block.model }.orEmpty(), block.textSize, look.label)
        // On a single line the empty place of the model keeps the sample time at the end.
        views.setViewVisibility(R.id.widget_model_row, if (block.model) View.VISIBLE else if (line) View.INVISIBLE else View.GONE)
        val logo = if (block.logo) WidgetBrandBitmap.create(context, data.brandMark, look.label, block.textSize) else null
        views.setViewVisibility(R.id.widget_model_logo, if (logo == null) View.GONE else View.VISIBLE)
        if (logo != null) views.setImageViewBitmap(R.id.widget_model_logo, logo)
        if (line) block.item?.let(entries::get).let { lead ->
            views.setViewVisibility(R.id.widget_cell, if (lead == null) View.GONE else View.VISIBLE)
            if (lead == null) return@let
            symbol(views, R.id.widget_metric_glyph, lead.glyph, block.textSize * WidgetMeasures.GLYPH_BLOCK, look.label)
            write(views, R.id.widget_metric_value, lead.item.value, block.textSize, look.label)
            views.setContentDescription(R.id.widget_cell, description(lead))
        }
        return views
    }

    /**
     * The time of the sample. In places of its own it begins [top] below their upper edge and leaves [end] to the button; the time of day of a split
     * one has a line of its own below that, which ends [below] before the edge.
     */
    private fun sampled(views: RemoteViews, sampled: WidgetBlock.Sampled, size: Float, top: Float? = null, end: Float = 0f, below: Float = 0f) {
        views.setViewVisibility(R.id.widget_updated, if (sampled == WidgetBlock.Sampled.NONE) View.GONE else View.VISIBLE)
        views.setTextViewText(R.id.widget_updated, when (sampled) {
            WidgetBlock.Sampled.LONG -> content.sampled; WidgetBlock.Sampled.DATED -> content.sampledDated; WidgetBlock.Sampled.SPLIT -> content.sampledDay; WidgetBlock.Sampled.NONE -> "" })
        views.setContentDescription(R.id.widget_updated, spokenTime)
        paint(views, R.id.widget_updated, size, look.detail)
        if (top == null) return
        views.room(R.id.widget_updated, top = top, end = end)
        write(views, R.id.widget_updated_time, if (sampled == WidgetBlock.Sampled.SPLIT) content.sampledTime else "", size, look.detail)
        views.room(R.id.widget_updated_time, top = top + heights.line(size), end = below)
    }

    // ---- connected devices -------------------------------------------------------------------------------------------

    private fun bar(width: Float, height: Float): RemoteViews {
        val devices = data.connectedBatteries
        // The narrow place below the button has room for two short lines.
        val sampled = listOf(content.sampledDay, content.sampledTime)
        val plan = WidgetBarPlan.forSize(width, height, fontScale, devices.map(::nameOf), shortNames, sampled, text, heights, radius) ?: return dashboard(width, height)
        val views = glass(R.layout.widget_glass_bar, R.layout.widget_glass_bar_veiled, width, height)
        split = true
        views.removeAllViews(R.id.widget_battery_slots)
        devices.forEachIndexed { place, device ->
            val entry = entries[place]
            views.addView(R.id.widget_battery_slots, toned(R.layout.widget_battery_slot_dark, R.layout.widget_battery_slot_light).also {
                ring(it, plan.ring.toFloat(), device.percent, entry.accent)
                it.room(R.id.widget_battery_texts, top = plan.textTop)
                symbol(it, R.id.widget_battery_glyph, entry.glyph, plan.glyphSize, look.text)
                value(it, R.id.widget_battery_value, entry.item.value, plan.valueSize)
                write(it, R.id.widget_battery_name, plan.names[place], plan.nameSize, look.label)
                it.room(R.id.widget_foot, top = plan.nameTop)
                it.setContentDescription(R.id.widget_battery_slot, if (place == 0 && plan.time == 0f) "${describe(device)} $spokenTime" else describe(device))
                target(it, R.id.widget_battery_slot, entry, height)
            })
        }

        if (plan.time > 0f) views.addView(R.id.widget_battery_slots, toned(R.layout.widget_battery_end_dark, R.layout.widget_battery_end_light).also {
            it.setTextViewText(R.id.widget_updated, sampled.joinToString("\n"))
            it.setContentDescription(R.id.widget_updated, spokenTime)
            paint(it, R.id.widget_updated, plan.time, look.detail)
            it.room(R.id.widget_updated, WidgetMeasures.TIME_GAP, plan.timeTop)
        })
        views.room(R.id.widget_battery_slots, plan.side, end = plan.end + if (plan.time > 0f) 0f else WidgetMeasures.BUTTON_ROOM)
        refresh(views, plan.refresh, plan.refreshEnd, height, R.id.widget_battery_slots)
        clicks(views, DEVICES)
        return views
    }

    // ---- everything else ---------------------------------------------------------------------------------------------

    /**
     * The button keeps a 48 dp touch area; the small symbol below it stands in line with the values and [side] away from the end. Without a button
     * a turning sign takes the place of the [values] while new ones are being read, because a tap on the widget may ask for them as well.
     */
    private fun refresh(views: RemoteViews, plan: WidgetLayoutPlan.Refresh?, side: Float, height: Float, values: Int) {
        views.removeAllViews(R.id.widget_busy)
        views.removeAllViews(R.id.widget_waiting)
        val waiting = plan == null && busy
        views.setViewVisibility(values, if (waiting) View.INVISIBLE else View.VISIBLE)
        if (waiting) views.addView(R.id.widget_waiting, toned(R.layout.widget_waiting_dark, R.layout.widget_waiting_light))
        views.setContentDescription(R.id.widget_waiting, if (waiting) localize("更新中") else null)
        views.setViewVisibility(R.id.widget_refresh, if (plan == null) View.GONE else View.VISIBLE)
        views.setViewVisibility(R.id.widget_refresh_place, if (plan == null || busy) View.GONE else View.VISIBLE)
        views.setViewVisibility(R.id.widget_busy, if (plan == null || !busy) View.GONE else View.VISIBLE)
        if (plan == null) return
        val lower = (plan.center - TOUCH / 2).coerceIn(0f, max(0f, height - TOUCH))
        views.room(R.id.widget_button, top = lower)
        val free = TOUCH - plan.icon
        val top = (plan.center - lower - plan.icon / 2).coerceIn(0f, free)
        val end = min(side, free)
        if (busy) views.addView(R.id.widget_busy, toned(R.layout.widget_busy_dark, R.layout.widget_busy_light).also { it.room(R.id.widget_busy_sign, free - end, top, end, free - top) })
        views.room(R.id.widget_refresh_place, top = top, end = end)
        symbol(views, R.id.widget_refresh_symbol, R.drawable.ic_widget_refresh, plan.icon, settings.accentColor ?: (look.text or OPAQUE))
        views.setInt(R.id.widget_refresh_symbol, "setImageAlpha", if (settings.accentColor != null) 255 else REFRESH_ALPHA)
        views.setContentDescription(R.id.widget_refresh, localize(if (busy) "更新中" else "重新取樣小工具資料"))
    }

    /** A drawable of the app in any size and color. */
    private fun symbol(views: RemoteViews, view: Int, drawable: Int, size: Float, color: Int) {
        views.setImageViewResource(view, drawable)
        views.size(view, "setMaxWidth", size)
        views.size(view, "setMaxHeight", size)
        views.setInt(view, "setColorFilter", color)
    }
    /** A number with its unit a little smaller. */
    private fun value(views: RemoteViews, view: Int, value: String, size: Float) {
        val units = WidgetMeasures.units(value)
        views.setTextViewText(view, if (units.isEmpty()) value else SpannableString(value).apply {
            for (unit in units) setSpan(RelativeSizeSpan(WidgetMeasures.UNIT), unit.first, unit.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) })
        paint(views, view, size, look.text)
    }
    /** An empty text or a size of 0 takes no room. */
    private fun write(views: RemoteViews, view: Int, value: String, size: Float, color: Int) {
        val shown = value.isNotEmpty() && size > 0f
        views.setViewVisibility(view, if (shown) View.VISIBLE else View.GONE)
        views.setTextViewText(view, if (shown) value else "")
        if (shown) paint(views, view, size, color)
    }
    private fun paint(views: RemoteViews, view: Int, size: Float, color: Int) {
        views.setTextViewTextSize(view, TypedValue.COMPLEX_UNIT_DIP, size)
        views.setTextColor(view, color)
    }

    // ---- taps --------------------------------------------------------------------------------------------------------

    /** The page of the app that tells more about a value. */
    private val Entry.page get() = when (item.field) {
        WidgetField.BATTERY -> ToolboxRoute(2, HardwareCategory.CPU)
        WidgetField.TEMPERATURE -> ToolboxRoute(1, HardwareCategory.THERMAL)
        WidgetField.MEMORY, WidgetField.STORAGE -> ToolboxRoute(1, HardwareCategory.MEMORY)
        WidgetField.CPU -> ToolboxRoute(1, HardwareCategory.CPU)
        WidgetField.TRAFFIC -> ToolboxRoute(1, HardwareCategory.NETWORK)
        WidgetField.UPTIME -> ToolboxRoute(1, HardwareCategory.DEVICE)
        null -> DEVICES
    }
    /** Whether the values lead to pages of their own; a widget with a single one opens its page as a whole. */
    private var split = true
    /** One for all sizes; null opens the app where it was left. Their intents look the same to the system, so numbers keep them apart. */
    private val pages = HashMap<ToolboxRoute?, PendingIntent>()
    private fun open(page: ToolboxRoute?) = pages.getOrPut(page) {
        PendingIntent.getActivity(context, page?.let { it.page * 100 + it.hardwareCategory.ordinal } ?: 0, WidgetRenderer.appIntent(context, page), PENDING) }

    /** Every widget has a task of its own for its settings, so changes that are not saved yet are still there after a look at the home screen. */
    private fun edit(intent: Intent) = PendingIntent.getActivity(context, id, intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NEW_DOCUMENT), PENDING)
    private val permission by lazy { edit(WidgetRenderer.permissionIntent(context, id)) }

    /** Opens the page of [entry] with a tap on its place, if that is large enough for a finger. The question says itself what a tap does, so it always works. */
    private fun target(views: RemoteViews, view: Int, entry: Entry, height: Float) {
        if (!split || preview) return
        if (entry.asks) views.setOnClickPendingIntent(view, permission)
        else if (settings.click == WidgetClick.APP && height >= TOUCH) views.setOnClickPendingIntent(view, open(entry.page))
    }
    /** What a tap on everything else does; [page] is where the widget leads to as a whole, unless it [asks] for the permission. */
    private fun clicks(views: RemoteViews, page: ToolboxRoute?, asks: Boolean = false) {
        // Somebody is waiting for the answer, so the broadcast goes in front of the others. The address is new for the same reason as in configurationIntent.
        val sample = if (preview) null else PendingIntent.getBroadcast(context, id, Intent(context, WidgetUpdates.providerClass(kind)).setAction(WidgetUpdates.REFRESH)
            .addFlags(Intent.FLAG_RECEIVER_FOREGROUND).setData(Uri.parse("galaxybox://widget/sample/${kind.name}/$id")), PENDING)
        views.setOnClickPendingIntent(R.id.widget_root, if (preview) null else if (asks) permission else when (settings.click) {
            WidgetClick.APP -> open(page)
            WidgetClick.SETTINGS -> edit(WidgetRenderer.configurationIntent(context, id))
            WidgetClick.REFRESH -> sample
            WidgetClick.NONE -> null
        })
        views.setOnClickPendingIntent(R.id.widget_refresh, sample)
    }

    private companion object {
        const val PENDING = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        /** Where the app shows Bluetooth devices. */
        val DEVICES = ToolboxRoute(1, HardwareCategory.AUDIO)
        const val UNKNOWN = "—"
        const val PHONE = "手機"
        /** The format of a large clock on a phone with twelve hours; the date below it says whether it is morning. */
        const val HOUR = "h:mm"
        /** Tells a launcher which part is the header. */
        const val HEADER = 1
        /** Values every phone should have; without them the widget says so instead of hiding them. */
        val ALWAYS = setOf(WidgetField.BATTERY, WidgetField.TEMPERATURE, WidgetField.MEMORY, WidgetField.STORAGE)
        /** The other details only name their source. */
        val DETAILED = setOf(WidgetField.BATTERY, WidgetField.MEMORY, WidgetField.STORAGE)
        /** Points of the phone's name and of the reason, compared with 1 for the most useful value. */
        const val MODEL_WORTH = .15f
        const val REASON_WORTH = 2.5f
        const val LOW_BATTERY = 20
        /** Size of the refresh button in widget_glass.xml. */
        const val TOUCH = 48f
        const val REFRESH_ALPHA = 0xD0
    }
}
