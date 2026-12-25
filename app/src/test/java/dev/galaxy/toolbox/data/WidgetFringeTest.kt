package dev.galaxy.toolbox.data

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.PointF
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import dev.galaxy.toolbox.R
import dev.galaxy.toolbox.ui.AppText
import dev.galaxy.toolbox.widgets.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Distance between two measured places in dp. */
private const val STEP = .5f
private const val MOST_JUMP = 15f
private const val MOST_STRAY = 12f
private const val MOST_GLOW = 50

/**
 * Home screens of other makers cut widgets with round corners of their own, in their own density and at their own scale. The light on the edge
 * of the glass has to stay in one piece there: a bright line that suddenly ends looks like a white, ragged fringe.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class FringeHost {
    internal val context: Context get() = RuntimeEnvironment.getApplication()

    @Before fun language() {
        context.getSharedPreferences("display", 0).edit().putString("language", "zh-TW").commit()
        AppText.install(context)
    }

    /** [cut]: radius of the home screen's corners in dp. [smooth]: the longer, softer curve some makers use instead of a quarter of a circle. */
    internal data class Home(val cut: Float, val smooth: Boolean = false, val dpi: Int = 320, val scale: Float = 1f) {
        override fun toString() = "${cut.toInt()} dp${if (smooth) " smooth" else ""}${if (dpi != 320) " at $dpi dpi" else ""}${if (scale != 1f) " x $scale" else ""}"
    }
    internal val homes = listOf(12f, 16f, 20f, 24f, 28f, 32f, 36f).flatMap { cut -> listOf(Home(cut), Home(cut, smooth = true)) } +
        listOf(.85f, .92f, 1.1f).flatMap { scale -> listOf(Home(20f, scale = scale), Home(28f, scale = scale), Home(32f, smooth = true, scale = scale)) } +
        listOf(240, 420, 480).flatMap { dpi -> listOf(Home(20f, dpi = dpi), Home(28f, dpi = dpi), Home(32f, smooth = true, dpi = dpi, scale = .92f)) }

    internal class Glass(val name: String, val settings: WidgetSettings, val wallpaper: WidgetWallpaper?)
    internal val navy = 0xFF14213D.toInt()
    internal val glasses = listOf(
        Glass("clear on dark", WidgetSettings(), WidgetWallpaper(listOf(navy), false)),
        Glass("clear on light", WidgetSettings(), WidgetWallpaper(listOf(0xFFF3F6FB.toInt()), true)),
        Glass("blue", WidgetSettings(backgroundColor = 0xFF2F7BF6.toInt()), WidgetWallpaper(listOf(navy), false)),
        Glass("plain", WidgetSettings(background = WidgetBackground.SOLID, opacity = 80), WidgetWallpaper(listOf(navy), false)))
    /** A wallpaper is hardly ever the same everywhere, so each glass also lies on a darker and on a brighter place. */
    internal val papers = listOf(0xFF0B0F18.toInt(), 0xFF5B6B7A.toInt(), 0xFFB9C4CE.toInt())

    internal val data = WidgetPresentation("78%", "31.2 °C", "55%", "6.1 / 11.1 GiB", "57%", "可用 97.8 GiB", "2.84", "放電中", "快照 12/24 06:20", 78, 55, 57,
        model = "Galaxy S26 Ultra", sampledAtMillis = 1792380000000L)

    internal fun descendants(view: View): List<View> = listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { descendants(view.getChildAt(it)) } else emptyList()

    /** The home screen's own shape: everything outside of it is cut away. */
    private fun shape(home: Home, width: Float, height: Float, density: Float): Path {
        val r = home.cut * density
        if (!home.smooth) return Path().apply { addRoundRect(RectF(0f, 0f, width, height), r, r, Path.Direction.CW) }
        // One corner in units of the radius, measured from the corner along both edges.
        val curve = floatArrayOf(1.08849f, 0f, .86841f, 0f, .63149f, .07491f, .37282f, .16906f, .16906f, .37282f, .07491f, .63149f, 0f, .86841f, 0f, 1.08849f, 0f, 1.52866f)
        return Path().apply {
            /** [out] runs along the edge we come from, [on] along the next one. */
            fun corner(x: Float, y: Float, outX: Float, outY: Float, onX: Float, onY: Float) {
                fun px(i: Int) = x + (outX * curve[i] + onX * curve[i + 1]) * r
                fun py(i: Int) = y + (outY * curve[i] + onY * curve[i + 1]) * r
                lineTo(x + outX * 1.52866f * r, y + outY * 1.52866f * r)
                for (i in intArrayOf(0, 6, 12)) cubicTo(px(i), py(i), px(i + 2), py(i + 2), px(i + 4), py(i + 4))
            }
            moveTo(width / 2, 0f)
            corner(width, 0f, -1f, 0f, 0f, 1f)
            corner(width, height, 0f, -1f, -1f, 0f)
            corner(0f, height, 1f, 0f, 0f, -1f)
            corner(0f, 0f, 0f, 1f, 1f, 0f)
            close()
        }
    }

    /** What a home screen shows. [rim]: with the light on the edge, or only the film below it. [content]: with all values or only the empty glass. */
    internal fun shown(glass: Glass, home: Home, paper: Int, width: Int = 180, height: Int = 180, rim: Boolean = true, app: Context = context, change: (View) -> Unit = {}, content: Boolean = false): Bitmap {
        val on = context.createConfigurationContext(Configuration(context.resources.configuration).apply { densityDpi = home.dpi })
        val density = on.resources.displayMetrics.density
        val holder = FrameLayout(on)
        holder.addView(WidgetComposer(app, WidgetKind.OVERVIEW, 1, data, glass.settings, preview = true, wallpaper = glass.wallpaper).views(width.toFloat(), height.toFloat()).apply(on, holder))
        val w = (width * density).roundToInt()
        val h = (height * density).roundToInt()
        repeat(2) {
            holder.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            holder.layout(0, 0, w, h)
        }
        val view = holder.getChildAt(0)
        if (!content) for (id in intArrayOf(R.id.widget_metrics, R.id.widget_button)) view.findViewById<View>(id).visibility = View.INVISIBLE
        if (!rim) view.findViewById<View>(R.id.widget_rim).visibility = View.GONE
        change(view)
        val picture = Bitmap.createBitmap((w * home.scale).roundToInt(), (h * home.scale).roundToInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(picture)
        canvas.save()
        canvas.scale(picture.width / w.toFloat(), picture.height / h.toFloat())
        view.draw(canvas)
        canvas.restore()
        val outside = shape(home, picture.width.toFloat(), picture.height.toFloat(), density).apply { fillType = Path.FillType.INVERSE_WINDING }
        canvas.drawPath(outside, Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) })
        canvas.drawColor(paper, PorterDuff.Mode.DST_OVER)
        return picture
    }

    /** Brightness of a picture between its pixels as well. */
    private class Light(picture: Bitmap) {
        val width = picture.width
        private val height = picture.height
        private val pixels = IntArray(width * height).also { picture.getPixels(it, 0, width, 0, 0, width, height) }
        private fun at(x: Int, y: Int) = pixels[y.coerceIn(0, height - 1) * width + x.coerceIn(0, width - 1)].let { (Color.red(it) * 54 + Color.green(it) * 183 + Color.blue(it) * 19) / 256f }
        fun at(x: Float, y: Float): Float {
            val left = kotlin.math.floor(x - .5f).toInt()
            val top = kotlin.math.floor(y - .5f).toInt()
            val u = x - .5f - left
            val v = y - .5f - top
            return (at(left, top) * (1 - u) + at(left + 1, top) * u) * (1 - v) + (at(left, top + 1) * (1 - u) + at(left + 1, top + 1) * u) * v
        }
    }

    /** The edge people see: the inner one of the home screen's cut and of our own round corners. */
    private fun visible(home: Home, picture: Bitmap): PathMeasure {
        val density = home.dpi / 160f
        val width = picture.width.toFloat()
        val height = picture.height.toFloat()
        val own = min(context.resources.getDimension(R.dimen.widget_corner_radius) / context.resources.displayMetrics.density * density * home.scale, min(width, height) / 2)
        return PathMeasure(Path().apply { op(shape(home, width, height, density), Path().apply { addRoundRect(RectF(0f, 0f, width, height), own, own, Path.Direction.CW) }, Path.Op.INTERSECT) }, true)
    }
    /** What the light adds to the bare film along the visible edge. */
    internal class Edge(
        /** Mean brightness of the outermost 2 dp at every measured place. */
        val light: FloatArray,
        /** The places in dp. */
        val places: List<PointF>,
        /** The most that is left outside of the glass. */
        val stray: Float) {
        /** The largest difference between two places that are 3 dp apart: a line that ends, or a piece that is left over. */
        val jump get() = light.indices.maxOf { abs(light[it] - light[(it + (3 / STEP).toInt()) % light.size]) }
    }
    internal fun edge(glass: Glass, home: Home, paper: Int, width: Int = 180, height: Int = 180, app: Context = context): Edge {
        val picture = shown(glass, home, paper, width, height, app = app)
        val bare = Light(shown(glass, home, paper, width, height, rim = false, app = app))
        val lit = Light(picture)
        val density = home.dpi / 160f
        val line = visible(home, picture)
        val place = FloatArray(2)
        val along = FloatArray(2)
        val places = ArrayList<PointF>()
        var stray = 0f
        val light = FloatArray((line.length / (STEP * density)).toInt()) { i ->
            line.getPosTan(i * STEP * density, place, along)
            places += PointF(place[0] / density, place[1] / density)
            // The side of the center is the inside.
            val turn = if ((picture.width / 2f - place[0]) * -along[1] + (picture.height / 2f - place[1]) * along[0] > 0) density else -density
            fun added(depth: Float): Float {
                val x = place[0] - along[1] * depth * turn
                val y = place[1] + along[0] * depth * turn
                return if (x < 0 || y < 0 || x > picture.width || y > picture.height) 0f else lit.at(x, y) - bare.at(x, y)
            }
            for (depth in 1..4) stray = max(stray, added(-1.5f * depth))
            (0..7).map { added(.125f + it * .25f) }.average().toFloat()
        }
        return Edge(light, places, stray)
    }
    internal fun File.write(picture: Bitmap) { outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    internal fun report(name: String) = File("build/reports/visual-checks/$name").apply { parentFile?.mkdirs() }

    /** Measures all [edges] and keeps the list; the worst come first. */
    internal fun check(name: String, edges: List<Pair<String, Edge>>) {
        val sorted = edges.sortedByDescending { max(it.second.jump / MOST_JUMP, it.second.stray / MOST_STRAY) }
        val lines = sorted.map { (place, edge) -> "ends ${edge.jump.roundToInt()}, outside ${edge.stray.roundToInt()}: $place" }
        report("fringe-$name.txt").writeText(lines.joinToString("\n"))
        val worst = sorted.filter { it.second.jump > MOST_JUMP || it.second.stray > MOST_STRAY }.size
        assertEquals("$worst of ${edges.size} edges are not in one piece:\n" + lines.take(30).joinToString("\n") + "\n", 0, worst)
    }
}

class WidgetFringeTest : FringeHost() {
    /** The two lit corners of every glass on every home screen. */
    @Test fun picturesOfForeignCorners() {
        val columns = listOf(Home(20f), Home(28f), Home(32f), Home(36f), Home(28f, smooth = true), Home(20f, scale = .92f), Home(28f, dpi = 420), Home(28f, dpi = 240))
        val rows = listOf(glasses[0] to papers[0], glasses[0] to papers[1], glasses[1] to papers[1], glasses[2] to papers[0])
        val cell = 212
        val sheet = Bitmap.createBitmap(columns.size * cell, rows.size * cell * 2, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        canvas.drawColor(0xFF7A2E2E.toInt())
        for ((row, look) in rows.withIndex()) for ((column, home) in columns.withIndex()) {
            val picture = shown(look.first, home, look.second)
            val part = (70 * home.dpi / 160f).roundToInt()
            for ((line, from) in listOf(Rect(0, 0, part, part), Rect(picture.width - part, picture.height - part, picture.width, picture.height)).withIndex())
                canvas.drawBitmap(picture, from, Rect(column * cell, (row * 2 + line) * cell, (column + 1) * cell - 2, (row * 2 + line + 1) * cell - 2), Paint(Paint.FILTER_BITMAP_FLAG))
        }
        report("fringe-corners.png").write(sheet)
    }

    @Test fun noCutLeavesBrightPiecesAtTheEdge() = check("cuts", glasses.flatMap { glass -> papers.flatMap { paper -> homes.map { home ->
        "${glass.name} on ${Integer.toHexString(paper)}, home screen $home" to edge(glass, home, paper) } } })

    /** The glass must not lose its look: both lit corners are clearly brighter than their neighbors at the same height. */
    @Test @Config(sdk = [26, 34]) fun twoCornersStayLit() {
        for (glass in glasses.take(3)) {
            val edge = edge(glass, Home(28f), papers[1])
            /** Mean light on the arc of one corner. */
            fun corner(right: Boolean, below: Boolean) = edge.light.indices.filter { i -> edge.places[i].let { (if (right) it.x > 152 else it.x < 28) && (if (below) it.y > 152 else it.y < 28) } }.map { edge.light[it] }.average()
            val top = corner(right = false, below = false) to corner(right = true, below = false)
            val bottom = corner(right = true, below = true) to corner(right = false, below = true)
            report("fringe-lit-${glass.name}.txt").writeText("$top $bottom")
            assertTrue("${glass.name}: $top $bottom", top.first > top.second + 10 && bottom.first > bottom.second + 5 && top.first in 17.0..42.0)
        }
    }
    /** Dark letters have a glow for wallpapers that turned dark. It must not look like a white border around them. */
    @Test fun darkLettersHaveNoWhiteBorder() {
        val glass = glasses.single { it.name == "clear on light" }
        val home = Home(28f)
        val found = papers.map { paper ->
            val with = shown(glass, home, paper, content = true)
            val without = shown(glass, home, paper, content = true, change = { view -> descendants(view).filterIsInstance<TextView>().forEach { it.setShadowLayer(0f, 0f, 0f, 0) } })
            report("fringe-letters-${Integer.toHexString(paper)}.png").write(with)
            val a = IntArray(with.width * with.height).also { with.getPixels(it, 0, with.width, 0, 0, with.width, with.height) }
            val b = IntArray(with.width * with.height).also { without.getPixels(it, 0, with.width, 0, 0, with.width, with.height) }
            a.indices.maxOf { Color.green(a[it]) - Color.green(b[it]) }
        }
        report("fringe-glow.txt").writeText("$found")
        assertTrue("$found", found.max() <= MOST_GLOW)
    }
}

/** The same for low, narrow and foreign corners. */
class WidgetFringeSizesTest : FringeHost() {
    /** One row of cells is lower than two corners. */
    @Test fun lowAndNarrowWidgetsHaveOneEdgeToo() = check("low", glasses.take(3).flatMap { glass -> listOf(180 to 40, 180 to 50, 180 to 58, 180 to 70, 180 to 85, 180 to 90, 180 to 102, 46 to 85, 60 to 60, 76 to 85).flatMap { (width, height) ->
        listOf(Home(12f), Home(20f), Home(28f), Home(28f, dpi = 420), Home(20f, scale = .85f)).map { home -> "${glass.name} $width x $height, home screen $home" to edge(glass, home, papers[0], width, height) } } })

    /** Some makers change system sizes for their home screen only, so the app and the home screen may read different corners. */
    @Test @Config(sdk = [26, 34]) fun lightFollowsTheCornersTheHomeScreenReads() = check("sizes", listOf(16f, 22f, 40f).flatMap { radius ->
        val app = object : ContextWrapper(context) {
            @Suppress("DEPRECATION")
            private val other = context.resources.let { own -> object : Resources(own.assets, own.displayMetrics, own.configuration) {
                override fun getDimension(id: Int) = if (id == R.dimen.widget_corner_radius) radius * displayMetrics.density else super.getDimension(id)
            } }
            override fun getResources(): Resources = other
        }
        glasses.take(3).flatMap { glass -> listOf(Home(16f), Home(28f)).map { home -> "${glass.name}, app $radius dp, home screen $home" to edge(glass, home, papers[0], app = app) } }
    })
}

class WidgetDensityTest : FringeHost() {
    /** Foldables have a density for each screen, and some launchers have one of their own: rings, texts and gaps have to stay in proportion there. */
    @Test @Config(sdk = [34, 36]) fun contentFitsInEveryDensity() {
        val devices = data.copy(traffic = "12.4 GiB", uptime = "2 天 4 小時", connectedBatteries = listOf(ConnectedBattery("手機", 78, ConnectedBattery.Kind.PHONE),
            ConnectedBattery("Buds3 Pro", 42, ConnectedBattery.Kind.HEADPHONES), ConnectedBattery("Watch Ultra", 15, ConnectedBattery.Kind.WATCH)))
        val problems = ArrayList<String>()
        for (kind in WidgetKind.entries) for ((width, height) in listOf(75 to 85, 110 to 110, 160 to 85, 160 to 185, 146 to 280, 335 to 50, 335 to 85, 335 to 185, 335 to 290, 303 to 426, 620 to 276)) {
            val views = WidgetComposer(context, kind, 1, devices, WidgetSettings.defaults(kind), preview = true, wallpaper = null).views(width.toFloat(), height.toFloat())
            for (dpi in listOf(240, 280, 420, 480, 560)) {
                val on = context.createConfigurationContext(Configuration(context.resources.configuration).apply { densityDpi = dpi })
                val holder = FrameLayout(on)
                holder.addView(views.apply(on, holder))
                val density = on.resources.displayMetrics.density
                repeat(2) {
                    holder.measure(View.MeasureSpec.makeMeasureSpec((width * density).toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec((height * density).toInt(), View.MeasureSpec.EXACTLY))
                    holder.layout(0, 0, holder.measuredWidth, holder.measuredHeight)
                }
                // One pixel is up to 0.7 dp here.
                problems += WidgetChecks.problems(holder.getChildAt(0), nearCorner = 1.8f).map { "$kind ${width}x$height at $dpi dpi: $it" }
            }
        }
        report("fringe-densities.txt").writeText(problems.joinToString("\n"))
        assertTrue("${problems.size}:\n" + problems.take(30).joinToString("\n"), problems.isEmpty())
    }
}
