package dev.galaxy.toolbox.ui

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.random.Random

/** The glass of older Android versions against the formulas that the newer ones calculate in shaders. */
class GlassOpticsTest {
    private fun color(red: Int, green: Int, blue: Int) = (0xFF shl 24) or (blue shl 16) or (green shl 8) or red
    private fun channel(color: Int, index: Int) = color ushr 8 * index and 0xFF

    /** The shader text of GLASS_BEND, line by line. Place in the picture that a pixel at [px], [py] shows. */
    private fun shader(width: Float, height: Float, edge: Float, reach: Float, px: Float, py: Float): Pair<Float, Float> {
        val halfX = width / 2; val halfY = height / 2
        val x = px - halfX; val y = py - halfY
        val radius = min(halfX, halfY)
        val lineX = x - x.coerceIn(radius - halfX, halfX - radius)
        val lineY = y - y.coerceIn(radius - halfY, halfY - radius)
        val away = hypot(lineX, lineY)
        val t = (1f - max(radius - away, 0f) / edge).coerceIn(0f, 1f)
        var outX = lineX / max(away, .001f) + x / max(hypot(x, y), .001f)
        var outY = lineY / max(away, .001f) + y / max(hypot(x, y), .001f)
        val length = max(hypot(outX, outY), .001f)
        outX /= length; outY /= length
        val shift = reach * (1f - sqrt(1f - t * t))
        return x - outX * shift + halfX to y - outY * shift + halfY
    }

    @Test fun blurIsAGaussian() {
        val random = Random(7)
        for ((width, height, spread) in listOf(Triple(61, 17, 2f), Triple(9, 70, 2f), Triple(47, 90, 4.8f), Triple(5, 5, 4.8f))) {
            val picture = IntArray(width * height) { color(random.nextInt(256), if (it % width < width / 2) 255 else 0, random.nextInt(2) * 255) }
            val blurred = IntArray(width * height).also { SmallBlur(width, height, spread).apply(picture, 0, width, it) }
            val reach = (4 * spread).toInt()
            val shares = FloatArray(2 * reach + 1) { exp(-(it - reach) * (it - reach) / (2f * spread * spread)) }
            for (y in 0 until height) for (x in 0 until width) for (channel in 0..2) {
                var sum = 0f; var all = 0f
                for (dy in -reach..reach) for (dx in -reach..reach) {
                    val share = shares[dx + reach] * shares[dy + reach]
                    val at = (y + dy).coerceIn(0, height - 1) * width + (x + dx).coerceIn(0, width - 1)
                    sum += share * channel(picture[at], channel); all += share
                }
                assertEquals("$width x $height, spread $spread at $x, $y", sum / all, channel(blurred[y * width + x], channel).toFloat(), 1.6f)
            }
        }
    }

    @Test fun blurKeepsPlainColorsAndReadsItsPieceOfALargerPicture() {
        val large = IntArray(40 * 30) { color(1, 2, 3) }
        for (y in 0 until 11) for (x in 0 until 23) large[(5 + y) * 40 + 7 + x] = color(255, 0, 129)
        val blurred = IntArray(23 * 11).also { SmallBlur(23, 11, 2f).apply(large, 5 * 40 + 7, 40, it) }
        assertArrayEquals(IntArray(23 * 11) { color(255, 0, 129) }, blurred)
    }

    @Test fun edgeBendsLikeTheShader() {
        for ((width, height) in listOf(720 to 128, 144 to 600, 192 to 96, 130 to 130)) {
            val short = min(width, height)
            val edge = .25f * short; val reach = .8f * short
            val fromWidth = width / 3; val fromHeight = height / 3
            // Red tells the place from the left and green from the top.
            val source = IntArray(fromWidth * fromHeight) { color(it % fromWidth * 255 / (fromWidth - 1), it / fromWidth * 255 / (fromHeight - 1), 77) }
            val bend = EdgeBend(width, height, edge, reach, width, height, fromWidth, fromHeight)
            val bent = IntArray(width * height).also { bend.apply(source, it) }
            var seen = 0
            for (y in 0 until height) for (x in 0 until width) {
                val px = x + .5f; val py = y + .5f
                val radius = short / 2f
                val depth = radius - hypot(px - px.coerceIn(radius, width - radius), py - py.coerceIn(radius, height - radius))
                if (depth < 0f) continue
                val pixel = bent[y * width + x]
                if (depth >= edge) { assertEquals("only the edge bends", 0, pixel); continue }
                val (fromX, fromY) = shader(width.toFloat(), height.toFloat(), edge, reach, px, py)
                assertEquals("$width x $height at $x, $y", 0xFF, channel(pixel, 3))
                assertEquals("$width x $height at $x, $y", fromX / width * 255f, channel(pixel, 0).toFloat(), 255f / fromWidth + 2f)
                assertEquals("$width x $height at $x, $y", fromY / height * 255f, channel(pixel, 1).toFloat(), 255f / fromHeight + 2f)
                assertEquals(77, channel(pixel, 2))
                seen++
            }
            assertTrue(seen > 1000)
        }
    }

    /** What the shader shows on the shortest way inward, [depth] px inside the outline: this much further in. */
    private fun pull(depth: Float, edge: Float, reach: Float, fringe: Float, fringeDepth: Float, side: Float): Float {
        fun shift(at: Float): Float { val t = (1f - max(at, 0f) / edge).coerceIn(0f, 1f); return reach * (1f - sqrt(1f - t * t)) }
        val split = side * .5f * fringe * (1f - depth / fringeDepth).coerceIn(0f, 1f)
        return split + shift(depth + split)
    }

    @Test fun ringsFollowTheBendOfTheLens() {
        val density = 2.625f
        for ((edge, reach) in listOf(36f to -9f, 11.2f to 17.5f, 6.9f to 19f)) for (raised in listOf(.1f, .5f, 1f)) {
            val radius = 94.5f
            val material = min(4 * raised, 1f)
            val e = edge * density * material; val r = reach * density * raised
            val fringe = 2.7f * density * material; val fringeDepth = 14f * density
            val rings = lensRings(radius, e, r, fringe, fringeDepth)
            assertEquals("starts at the outline", 0f, rings.first().depth, 0f)
            assertTrue("inward and never closer than a pixel", rings.dropLast(1).zipWithNext().all { (a, b) -> b.depth >= a.depth + 1f })
            assertTrue("${rings.size} rings", rings.size < 70)
            if (max(e, fringeDepth) < radius) rings.last().let { assertTrue("the middle is an exact copy", it.red == 0f && it.green == 0f && it.blue == 0f) }
            var depth = .25f
            while (depth < radius) {
                val ring = rings.last { it.depth <= depth }
                for ((side, shown) in listOf(1f to ring.red, 0f to ring.green, -1f to ring.blue)) {
                    // Right somewhere within one pixel, because the bend is infinitely steep at the outline.
                    val error = (-20..20).minOf { abs(shown - pull(max(depth + it / 20f, 0f), e, r, fringe, fringeDepth, side)) }
                    assertTrue("edge $edge, raised $raised, depth $depth, side $side: off by $error", error <= 1f)
                }
                depth += .5f
            }
        }
    }

    @Test fun aLensThatDoesNotBendNeedsNoRings() {
        assertEquals(1, lensRings(50f, 0f, 0f, 0f, 14f).size)
        assertEquals(0f, bendShift(3f, 0f, 20f), 0f)
        assertEquals(0f, blurSpread(0f), 0f)
    }
}
