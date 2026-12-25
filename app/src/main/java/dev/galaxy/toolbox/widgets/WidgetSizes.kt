package dev.galaxy.toolbox.widgets

import android.appwidget.AppWidgetManager
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.widget.RemoteViews
import androidx.annotation.RequiresApi

/**
 * Collects the sizes one widget is prepared for. Since Android 12 the launcher gets a set and picks the best match for the
 * room it really has, also while the widget is being resized, rotated or unfolded; older versions get one for each orientation.
 */
internal object WidgetSizes {
    /** The platform accepts at most 16 sizes for one widget. */
    const val MOST = 16
    /**
     * Lower limits of the usual sizes, the most common ones first; the last ones only find a place when a launcher announces few sizes. The very
     * smallest is what a launcher shows when nothing else fits. The wide ones are for unfolded phones and tablets.
     */
    private val dashboard = listOf(56f to 40f, 60f to 80f, 125f to 80f, 130f to 130f, 240f to 80f, 240f to 110f, 240f to 170f, 300f to 250f,
        560f to 250f, 420f to 170f, 60f to 130f, 130f to 200f, 420f to 100f, 240f to 40f, 125f to 40f)
    private val bar = listOf(56f to 40f, 100f to 40f, 100f to 76f, 240f to 40f, 240f to 76f, 315f to 40f, 315f to 76f, 130f to 130f, 240f to 110f, 240f to 170f,
        420f to 76f, 560f to 170f, 170f to 76f, 170f to 40f)
    /** Some launchers report the cells without subtracting the 8 dp they keep free on every side. */
    private const val MARGIN = 16f
    private val narrowest = compareBy<SizeF>({ it.width }, { -it.height })
    private val lowest = compareBy<SizeF>({ it.height }, { -it.width })

    fun prepared(kind: WidgetKind, reported: List<SizeF>): Set<SizeF> {
        val announced = reported.filter(::usable).distinct().take(4)
        val inset = announced.take(2).map { SizeF(it.width - MARGIN, it.height - MARGIN) }.filter(::usable)
        val steps = (if (kind == WidgetKind.STRIP) bar else dashboard).map { (width, height) -> SizeF(width, height) }
        return (announced + inset + steps).distinct().take(MOST).toSet()
    }

    /** Sizes no screen has, and what is no number at all, come from launchers that have not measured the widget yet. */
    private fun usable(size: SizeF) = size.width in 40f..3_000f && size.height in 30f..3_000f

    fun remoteViews(options: Bundle, kind: WidgetKind, create: (Float, Float) -> RemoteViews): RemoteViews =
        if (Build.VERSION.SDK_INT >= 31) RemoteViews(prepared(kind, reported(options, kind)).associateWith { create(it.width, it.height) })
        else simple(options, kind, create)
    /** One arrangement for each orientation: for older versions, and wherever all sizes together are not accepted. */
    fun simple(options: Bundle, kind: WidgetKind, create: (Float, Float) -> RemoteViews): RemoteViews {
        val sizes = reported(options, kind)
        val portrait = sizes.minWith(narrowest)
        val landscape = sizes.minWith(lowest)
        return RemoteViews(create(landscape.width, landscape.height), create(portrait.width, portrait.height))
    }
    /** For the widget list, whose cells are a little smaller or larger than usual. */
    @RequiresApi(31)
    fun preview(kind: WidgetKind, create: (Float, Float) -> RemoteViews): RemoteViews {
        val (width, height) = usual(kind)
        return RemoteViews(listOf(.8f, .9f, 1f, 1.15f).map { SizeF(width * it, height * it) }.filter(::usable).associateWith { create(it.width, it.height) })
    }

    /** Smaller widgets that fill themselves never show a connected device, so nobody has to ask Bluetooth for them. */
    fun haveRoomForDevices(options: Bundle, kind: WidgetKind): Boolean = reported(options, kind).any { haveRoomForDevices(it.width, it.height) }
    fun haveRoomForDevices(width: Float, height: Float) = width * height >= 8_000f

    /** Every size the widget has on this phone, unfolded and rotated ones included. Older launchers and Android versions list none. */
    @Suppress("DEPRECATION")
    fun listed(options: Bundle): List<SizeF> =
        // The launcher filled the bundle, so anything may be in it.
        if (Build.VERSION.SDK_INT >= 31) runCatching { options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES).orEmpty().toList().filter(::usable) }.getOrDefault(emptyList())
        else emptyList()

    /** Foldables list the sizes of both screens; there the small one has the narrowest size upright and the lowest one lying. */
    fun onThisScreen(sizes: List<SizeF>, upright: Boolean, large: Boolean): SizeF? {
        val left = sizes.distinct().toMutableList()
        if (large && left.size > 2) left.remove(left.minWith(narrowest))
        if (large && left.size > 2) left.remove(left.minWith(lowest))
        return left.minWithOrNull(if (upright) narrowest else lowest)
    }

    /** The sizes the launcher announced, or upright and lying ones made from the older limits. */
    private fun reported(options: Bundle, kind: WidgetKind): List<SizeF> {
        val sizes = listed(options)
        if (sizes.isNotEmpty()) return sizes
        fun size(key: String, fallback: Float) = options.getInt(key, 0).takeIf { it > 0 }?.toFloat() ?: fallback
        val (usualWidth, usualHeight) = usual(kind)
        val width = size(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, usualWidth)
        val height = size(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, usualHeight)
        return listOf(SizeF(width, height), SizeF(size(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, width), size(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, height)))
            .filter(::usable).ifEmpty { listOf(SizeF(usualWidth, usualHeight)) }
    }

    /** A guess for launchers that tell nothing at all. */
    private fun usual(kind: WidgetKind) = when (kind) {
        WidgetKind.SINGLE -> 70f to 80f
        WidgetKind.BATTERY -> 150f to 150f
        WidgetKind.ROW -> 300f to 80f
        WidgetKind.RESOURCES -> 300f to 170f
        WidgetKind.OVERVIEW -> 300f to 280f
        WidgetKind.WIDE -> 340f to 170f
        WidgetKind.STRIP -> 340f to 80f
    }
}
