package dev.galaxy.toolbox.ui

import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/*
 * Glass without shaders, see [GlassRenderer.LAYERED]: the blur and the bend of the newer versions, worked out for small
 * pictures. Colors are packed the way they lie in memory, with red in the lowest byte.
 */

/** Standard deviation of the blur that the platform makes of a [radius] in px. */
internal fun blurSpread(radius: Float): Float = if (radius > 0f) .57735f * radius + .5f else 0f

/** How much further in [glassBend] takes its picture from, [depth] px inside the outline. */
internal fun bendShift(depth: Float, edge: Float, reach: Float): Float {
    if (edge <= 0f) return 0f
    val t = (1f - depth.coerceAtLeast(0f) / edge).coerceIn(0f, 1f)
    return reach * (1f - sqrt(1f - t * t))
}

/** The place that shows at [x], [y] in a capsule of glass. Both are counted from the middle of the capsule. */
internal fun bendSource(x: Float, y: Float, halfWidth: Float, halfHeight: Float, edge: Float, reach: Float): Offset {
    val radius = min(halfWidth, halfHeight)
    // A capsule is a line with a thickness.
    val lineX = x - x.coerceIn(radius - halfWidth, halfWidth - radius)
    val lineY = y - y.coerceIn(radius - halfHeight, halfHeight - radius)
    val away = hypot(lineX, lineY)
    val shift = bendShift(radius - away, edge, reach)
    if (shift == 0f) return Offset(x, y)
    val far = hypot(x, y)
    val outX = lineX / max(away, .001f) + x / max(far, .001f)
    val outY = lineY / max(away, .001f) + y / max(far, .001f)
    val length = max(hypot(outX, outY), .001f)
    return Offset(x - outX / length * shift, y - outY / length * shift)
}

/**
 * A Gaussian blur for pictures of [width] x [height] pixels. What lies outside counts as the outermost pixels.
 */
internal class SmallBlur(private val width: Int, private val height: Int, spread: Float) {
    private val reach = ceil(3f * spread).toInt().coerceAtLeast(1)
    private val weights = LongArray(reach + 1)
    private val line = LongArray(max(width, height) + 2 * reach)
    private val upright = LongArray(width * height)
    private val turned = LongArray(width * height)

    init {
        val shares = FloatArray(reach + 1) { if (spread > 0f) exp(-it * it / (2f * spread * spread)) else if (it == 0) 1f else 0f }
        val all = 2f * shares.sum() - shares[0]
        for (k in 1..reach) weights[k] = (shares[k] / all * WHOLE).roundToInt().toLong()
        weights[0] = WHOLE - 2 * weights.sum()
    }

    /** Blurs the picture that begins at [start] of [source], with [stride] pixels from one line to the next. */
    fun apply(source: IntArray, start: Int, stride: Int, target: IntArray) {
        // The three colors share one number, 21 bits apart, so that one multiplication serves them all.
        for (y in 0 until height) {
            var from = start + y * stride
            for (to in y * width until (y + 1) * width) {
                val c = source[from++]
                upright[to] = ((c and 0xFF).toLong() shl 3) or ((c ushr 8 and 0xFF).toLong() shl 24) or ((c ushr 16 and 0xFF).toLong() shl 45)
            }
        }
        lines(upright, width, height, turned)
        lines(turned, height, width, upright)
        for (i in 0 until width * height) {
            val v = upright[i] + ROUND
            target[i] = OPAQUE or (v ushr 3 and 0xFF).toInt() or ((v ushr 24 and 0xFF).toInt() shl 8) or ((v ushr 45 and 0xFF).toInt() shl 16)
        }
    }

    /** Blurs along the lines and writes them as columns. So the second time does the other direction and turns the picture back. */
    private fun lines(source: LongArray, width: Int, height: Int, target: LongArray) {
        val line = line
        val weights = weights
        val reach = reach
        for (y in 0 until height) {
            val start = y * width
            line.fill(source[start], 0, reach)
            source.copyInto(line, reach, start, start + width)
            line.fill(source[start + width - 1], reach + width, width + 2 * reach)
            var to = y
            for (x in reach until reach + width) {
                var sum = line[x] * weights[0] + HALF
                for (k in 1..reach) sum += (line[x - k] + line[x + k]) * weights[k]
                target[to] = sum ushr 10 and LANES
                to += height
            }
        }
    }

    private companion object {
        /** Eleven bits for a color and ten for the weights just fit into the 21 of its lane. */
        const val WHOLE = 1024L
        const val LANES = 0x7FFL or (0x7FFL shl 21) or (0x7FFL shl 42)
        const val HALF = 512L or (512L shl 21) or (512L shl 42)
        const val ROUND = 4L or (4L shl 21) or (4L shl 42)
        const val OPAQUE = 0xFF shl 24
    }
}

/**
 * The bent edge of a capsule as a picture of its own with [width] x [height] pixels, made from a blurred picture of
 * [fromWidth] x [fromHeight]. The capsule itself has [glassWidth] x [glassHeight], [edge] and [reach] are in the same
 * unit. Nothing is bent further in, so the picture stays empty there and the blurred one shows through.
 */
internal class EdgeBend(glassWidth: Int, glassHeight: Int, edge: Float, reach: Float, val width: Int, val height: Int, private val fromWidth: Int, fromHeight: Int) {
    /** For every pixel the source pixel at the upper left (16 bits) and the shares of its right and lower neighbors (8 bits each). */
    private val places = IntArray(width * height) { NOTHING }

    init {
        require(fromWidth * fromHeight <= 0xFFFF && fromWidth > 1 && fromHeight > 1) { "$fromWidth x $fromHeight" }
        val halfWidth = glassWidth / 2f
        val halfHeight = glassHeight / 2f
        val radius = min(halfWidth, halfHeight)
        val stepX = glassWidth.toFloat() / width
        val stepY = glassHeight.toFloat() / height
        // The outline cuts through pixels, so the picture goes on a little outside.
        val margin = 2f * max(stepX, stepY)
        for (row in 0 until height) for (column in 0 until width) {
            val x = (column + .5f) * stepX - halfWidth
            val y = (row + .5f) * stepY - halfHeight
            val depth = radius - hypot(x - x.coerceIn(radius - halfWidth, halfWidth - radius), y - y.coerceIn(radius - halfHeight, halfHeight - radius))
            if (depth >= edge || depth < -margin) continue
            val from = bendSource(x, y, halfWidth, halfHeight, edge, reach)
            val u = ((from.x + halfWidth) * fromWidth / glassWidth - .5f).coerceIn(0f, fromWidth - 1.001f)
            val v = ((from.y + halfHeight) * fromHeight / glassHeight - .5f).coerceIn(0f, fromHeight - 1.001f)
            val left = u.toInt()
            val top = v.toInt()
            places[row * width + column] = (top * fromWidth + left shl 16) or
                (((u - left) * 256f).toInt().coerceAtMost(255) shl 8) or ((v - top) * 256f).toInt().coerceAtMost(255)
        }
    }

    fun apply(source: IntArray, target: IntArray) {
        val places = places
        val below = fromWidth
        for (i in places.indices) {
            val place = places[i]
            if (place == NOTHING) continue
            val at = place ushr 16
            val right = place ushr 8 and 0xFF
            target[i] = mix(mix(source[at], source[at + 1], right), mix(source[at + below], source[at + below + 1], right), place and 0xFF)
        }
    }

    private fun mix(a: Int, b: Int, share: Int): Int {
        val rest = 256 - share
        return ((a and EVEN) * rest + (b and EVEN) * share + HALVES ushr 8 and EVEN) or
            ((a ushr 8 and EVEN) * rest + (b ushr 8 and EVEN) * share + HALVES and EVEN.inv())
    }

    private companion object {
        const val NOTHING = -1
        const val EVEN = 0x00FF00FF
        const val HALVES = 0x00800080
    }
}

/**
 * One of the nested capsules that make up a raised lens. It begins [depth] px inside the outline and shows its picture
 * so that in the [middle] of its rim red, green and blue come from that much further in.
 */
internal class LensRing(val depth: Float, val middle: Float, val red: Float, val green: Float, val blue: Float)

/**
 * The bend of [glassBend] in steps, from the outline inwards. Each ring covers the ones before it. Two neighbors differ by
 * less than [step] px wherever a ring of one pixel is wide enough for that; the last one is an exact copy.
 */
internal fun lensRings(radius: Float, edge: Float, reach: Float, fringe: Float, fringeDepth: Float, step: Float = 1f): List<LensRing> {
    fun pull(depth: Float, side: Float): Float {
        val split = side * .5f * fringe * (1f - depth / fringeDepth).coerceIn(0f, 1f)
        return split + bendShift(depth + split, edge, reach)
    }
    val end = min(if (fringe > 0f) max(edge, fringeDepth) else edge, radius)
    val rings = ArrayList<LensRing>()
    var start = 0f
    while (start < end) {
        var next = start + 1f
        while (next < end && SIDES.all { abs(pull(next, it) - pull(start, it)) <= step }) next += .5f
        val middle = (start + min(next, end)) / 2f
        rings += LensRing(start, middle, pull(middle, 1f), pull(middle, 0f), pull(middle, -1f))
        start = next
    }
    if (end < radius) rings += LensRing(end, end, 0f, 0f, 0f)
    return rings
}

/** Red comes from further in, blue from further out. */
private val SIDES = floatArrayOf(1f, 0f, -1f)
