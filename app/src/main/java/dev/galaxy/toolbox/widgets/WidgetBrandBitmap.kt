package dev.galaxy.toolbox.widgets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.core.content.ContextCompat
import dev.galaxy.toolbox.data.BrandMarks
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/** Draws the shared brand vector without its empty border, as tall as the model name next to it. */
internal object WidgetBrandBitmap {
    /** The part of the square vector that is really drawn, from 0 to 1. */
    private class Area(val left: Float, val top: Float, val width: Float, val height: Float) {
        val ratio = width / height
        /** Height next to a text 1 dp tall: word marks match its capitals, round marks may be a little taller. */
        val rise = (if (ratio > 2.5f) .8f else 1.05f).coerceAtMost(WIDEST / ratio)
    }
    private val areas = ConcurrentHashMap<String, Area>()

    /** Width of the mark next to a text 1 dp tall; 0 without a known mark. */
    fun width(context: Context, mark: String?): Float = mark?.let { area(context, it) }?.let { it.rise * it.ratio } ?: 0f

    fun create(context: Context, mark: String?, color: Int, textSize: Float): Bitmap? {
        val area = mark?.let { area(context, it) } ?: return null
        val drawable = drawable(context, mark) ?: return null
        val metrics = context.resources.displayMetrics
        val height = area.rise * textSize * metrics.density
        val square = height / area.height
        val left = -area.left * square
        val top = -area.top * square
        drawable.setTint(color)
        drawable.setBounds(left.roundToInt(), top.roundToInt(), (left + square).roundToInt(), (top + square).roundToInt())
        return Bitmap.createBitmap((height * area.ratio).roundToInt().coerceAtLeast(1), height.roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            .also { it.density = metrics.densityDpi; drawable.draw(Canvas(it)) }
    }

    private fun drawable(context: Context, mark: String) =
        BrandMarks.drawableResource(mark)?.let { ContextCompat.getDrawable(context, it) }?.mutate()

    private fun area(context: Context, mark: String): Area? = areas[mark] ?: run {
        val drawable = drawable(context, mark) ?: return null
        drawable.setTint(Color.WHITE)
        val source = Bitmap.createBitmap(PROBE, PROBE, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, PROBE, PROBE)
        drawable.draw(Canvas(source))
        val pixels = IntArray(PROBE * PROBE).also { source.getPixels(it, 0, PROBE, 0, 0, PROBE, PROBE) }
        var left = PROBE
        var top = PROBE
        var right = -1
        var bottom = -1
        for (y in 0 until PROBE) for (x in 0 until PROBE) if (Color.alpha(pixels[y * PROBE + x]) > 12) {
            left = minOf(left, x); top = minOf(top, y)
            right = maxOf(right, x); bottom = maxOf(bottom, y)
        }
        if (right < left || bottom < top) return null
        val size = PROBE.toFloat()
        Area(left / size, top / size, (right - left + 1) / size, (bottom - top + 1) / size).also { areas[mark] = it }
    }

    private const val PROBE = 192
    /** Very long word marks get lower instead of pushing the model name away. */
    private const val WIDEST = 5.4f
}
