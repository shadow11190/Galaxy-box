package dev.galaxy.toolbox.ui

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.PixelFormat
import android.hardware.HardwareBuffer
import android.media.Image
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.view.ViewTreeObserver
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.os.HandlerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.kyant.backdrop.Backdrop
import java.nio.Buffer
import java.nio.ByteOrder
import java.nio.IntBuffer
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.atomic.AtomicReferenceArray
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Shared by all glass of a window. A surface that finds none takes copies of its own. */
internal val LocalGlassCopies = staticCompositionLocalOf<GlassCopies?> { null }

/** The copies for all glass of this window. They rest while the window cannot be seen. */
@Composable internal fun rememberGlassCopies(): GlassCopies {
    val view = LocalView.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val copies = remember(view) { GlassCopies(view) }
    DisposableEffect(copies, lifecycle) {
        // Not only while resumed: until Android 9 the other half of a split screen is paused, but stays in sight.
        val observer = LifecycleEventObserver { _, _ -> copies.run(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); copies.run(false) }
    }
    return copies
}

/**
 * Small copies of the page for the glass on it, where the graphics processor cannot do that itself ([GlassRenderer.LAYERED]).
 *
 * After a frame of the window the page is drawn once more, much smaller and only where glass covers it, all pieces
 * into one picture. One thread takes that picture out, another one blurs and bends it, and the glass shows the result in
 * its next frame. A picture that looks like the one before ends the round, so nothing runs while the page rests.
 *
 * The main thread only hands the drawing over and never waits for a picture. The drawing thread serves the whole app and
 * would stop for seconds if pictures were left lying. It even repeats them on its own while a ripple runs. So they are taken
 * out by a thread that does nothing else, and everything that takes longer may only ever skip pictures.
 */
internal class GlassCopies(private val view: View, private val lab: Executor = GlassThreads.lab,
    private val paper: (Int, Int, (IntBuffer, Int) -> Unit) -> CopyPaper = ::ReaderPaper) {
    /** Not held back by the barrier that a coming frame puts up for ordinary messages. */
    private val main = HandlerCompat.createAsync(Looper.getMainLooper())
    private val pieces = ArrayList<GlassPiece>()
    private var running = false
    private var observer: ViewTreeObserver? = null

    /** Something was drawn since the last copy. */
    private var stale = false
    private var posted = false
    private var restUntil = 0L
    /** How often a copy has let a coming frame of the window go first. */
    private var waits = 0

    private var sheet: CopyPaper? = null
    private var software = false
    private var layout: CopyLayout? = null
    /** Pictures of an earlier layout may still be on their way. */
    private val layouts = AtomicReferenceArray<CopyLayout>(8)
    private var lastCopy = 0
    /** Number of the copy that has not arrived yet, or 0. */
    @Volatile private var awaited = 0
    private var lost = 0

    /** Some glass here has to do without a picture of the page for now and is a plain surface. */
    var solid by mutableStateOf(false); private set

    private val spare = ConcurrentLinkedQueue<IntArray>()
    private val newest = AtomicReference<TakenCopy>()

    /** How many copies were drawn, how many pictures were taken out and how many made the glass look different. */
    val drawn = AtomicInteger()
    val taken = AtomicInteger()
    val shown = AtomicInteger()

    private val onDraw = ViewTreeObserver.OnDrawListener {
        // The frame before is complete, so what it no longer shows is free again.
        pieces.forEach { it.settle() }
        if (waits > 0) { main.removeCallbacks(step); posted = false }
        request()
    }
    private val step = Runnable { posted = false; next() }
    private val again = Runnable { request() }
    private val overdue = Runnable {
        if (awaited != 0) { awaited = 0; if (++lost >= LOST_LIMIT) fail(IllegalStateException("copies do not arrive")) else request() }
    }
    private val develop = Runnable { develop() }

    fun add(piece: GlassPiece) { pieces += piece; request() }

    fun remove(piece: GlassPiece) {
        pieces -= piece
        solid = pieces.any { it.failed }
        if (pieces.isEmpty()) close()
    }

    fun run(active: Boolean) {
        if (active == running) return
        running = active
        if (active) {
            lost = 0; software = false
            // What was missing before, mostly memory, may be there again.
            pieces.forEach { it.startOver() }; solid = false
            observer = view.viewTreeObserver.also { it.addOnDrawListener(onDraw) }
            request()
        } else {
            (observer?.takeIf { it.isAlive } ?: view.viewTreeObserver).removeOnDrawListener(onDraw)
            observer = null
            main.removeCallbacks(step); posted = false
            main.removeCallbacks(again)
            close()
        }
    }

    /** The page may look different now. */
    fun request() {
        stale = true
        if (running && awaited == 0 && pieces.isNotEmpty()) schedule(0L)
    }

    private fun schedule(delay: Long) {
        if (posted) return
        posted = true
        // Never within the frame that is being drawn.
        main.postDelayed(step, delay)
    }

    private fun next() {
        if (!running || !stale || awaited != 0) return
        val pause = restUntil - SystemClock.uptimeMillis()
        if (pause > 0) return schedule(pause)
        // A change that the copy draws before the window does counts as done for both, and the window would never show it.
        if (view.rootView.isDirty && ++waits <= MOST_WAITS) return schedule(FRAME)
        waits = 0
        val plan = arrange() ?: return
        stale = false
        val begun = System.nanoTime()
        try {
            copy(plan)
        } catch (problem: Throwable) { // Also a missing or broken graphics driver must not end the app.
            return fail(problem)
        }
        // Handing over waits until the drawing thread is done with the frame. Where it is slow, every second or third frame has to do.
        val cost = (System.nanoTime() - begun) / 1_000_000f
        restUntil = SystemClock.uptimeMillis() + if (software) maxOf(3f * cost, 100f).toLong() else minOf(2f * cost, 100f).toLong()
        if (Log.isLoggable(TAG, Log.DEBUG)) Log.d(TAG, "copy ${drawn.get()}: ${plan.width} x ${plan.height}, handed over in $cost ms, taken ${taken.get()}, shown ${shown.get()}")
    }

    /** Where each piece lies in the common picture. A number tells the pictures of different plans apart. */
    private fun arrange(): CopyLayout? {
        val cuts = pieces.mapNotNull { piece -> piece.cut()?.let { Triple(piece, it, piece.place()) } }
        if (cuts.isEmpty()) return null
        layout?.let { now ->
            if (now.places.size == cuts.size && cuts.indices.all { i ->
                    val (piece, cut, origin) = cuts[i]
                    now.places[i].let { it.piece === piece && it.cut == cut && it.origin == origin }
                }) return now
        }
        var top = 1 // The first line holds the numbers.
        val places = cuts.map { (piece, cut, origin) -> CutPlace(piece, cut, top, origin).also { top += cut.allHeight } }
        val next = CopyLayout((layout?.number ?: 0) % NUMBERS + 1, maxOf(places.maxOf { it.cut.allWidth }, 2 * DIGITS), top, places)
        layout = next
        layouts.set(next.number % layouts.length(), next)
        return next
    }

    private fun copy(plan: CopyLayout) {
        val fits = sheet?.takeIf { it.width >= plan.width && it.height >= plan.height && it.width * it.height <= 4 * roomy(plan.width) * roomy(plan.height) }
        val target = fits ?: run {
            close()
            (if (software) ::BitmapPaper else paper)(roomy(plan.width), roomy(plan.height), ::take).also { sheet = it }
        }
        lastCopy = lastCopy % NUMBERS + 1
        awaited = lastCopy
        main.postDelayed(overdue, OVERDUE)
        drawn.incrementAndGet()
        target.draw { canvas ->
            for (place in plan.places) place.piece.paint(canvas, place)
            // Last, so that a drawing that broke off is never taken for a copy.
            mark(canvas, 0, plan.number); mark(canvas, DIGITS, lastCopy)
        }
    }

    private val ink = Paint().apply { isAntiAlias = false }
    /** Three gray pixels with four bits each, far enough apart to survive a little rounding. */
    private fun mark(canvas: android.graphics.Canvas, from: Int, number: Int) = repeat(DIGITS) { digit ->
        val gray = (number shr 4 * digit and 15) * 17
        ink.color = android.graphics.Color.rgb(gray, gray, gray)
        canvas.drawRect((from + digit).toFloat(), 0f, from + digit + 1f, 1f, ink)
    }
    private fun number(pixels: IntBuffer, from: Int): Int {
        var number = 0
        for (digit in 0 until DIGITS) number = number or (((pixels.get(from + digit) and 0xFF) + 8) / 17 shl 4 * digit)
        return number
    }

    /** On the thread that empties the queue: only what has to happen before the picture goes back. */
    private fun take(pixels: IntBuffer, stride: Int) {
        taken.incrementAndGet()
        val number = number(pixels, 0)
        val plan = layouts.get(number % layouts.length())?.takeIf { it.number == number && it.width <= stride }
        val copy = number(pixels, DIGITS)
        if (plan != null && plan.height * stride <= pixels.capacity() + stride - plan.width) {
            val size = plan.width * plan.height
            val room = spare.poll()?.takeIf { it.size >= size } ?: IntArray(size)
            for (y in 0 until plan.height) { pixels.goTo(y * stride); pixels.get(room, y * plan.width, plan.width) }
            // The lab always gets the newest one. What it had no time for is skipped.
            val skipped = newest.getAndSet(TakenCopy(plan, room))
            if (skipped != null) spare.offer(skipped.pixels) else lab.execute(develop)
        }
        // While a ripple runs, the same copy arrives many times.
        if (copy == awaited) main.post { arrived(copy) }
    }

    private fun arrived(copy: Int) {
        if (awaited != copy) return
        awaited = 0; lost = 0
        main.removeCallbacks(overdue)
        if (stale) request()
    }

    private fun develop() {
        val copy = newest.getAndSet(null) ?: return
        for (place in copy.layout.places) try {
            place.piece.develop(copy.pixels, copy.layout.width, place, main) { shown.incrementAndGet() }
        } catch (problem: Throwable) { // Also a lack of memory must not end the app, and the other glass gets its picture.
            main.post { missed(listOf(place.piece), problem) }
        }
        if (spare.size < 3) spare.offer(copy.pixels)
    }

    private fun fail(problem: Throwable) {
        close()
        if (software) return missed(pieces.toList(), problem)
        Log.w(TAG, "drawing the glass without the graphics processor", problem)
        software = true; lost = 0
        request()
    }

    /** These pieces got no picture. A lack of memory often lasts only a moment, so they become plain surfaces after a few attempts and not at once. */
    private fun missed(which: List<GlassPiece>, problem: Throwable) {
        val now = SystemClock.uptimeMillis()
        if (which.count { it in pieces && it.miss(now) } > 0) Log.w(TAG, "no picture of the page", problem)
        solid = pieces.any { it.failed }
        if (which.any { !it.failed }) { main.removeCallbacks(again); main.postDelayed(again, GlassPiece.MISSES_APART) }
    }

    private fun close() {
        awaited = 0
        main.removeCallbacks(overdue)
        sheet?.close()
        sheet = null
    }

    /** Grows in steps, because a new size means new buffers. */
    private fun roomy(pixels: Int) = (pixels + 31) / 32 * 32

    private companion object {
        const val TAG = "GlassCopies"
        const val NUMBERS = 0xFFF
        const val DIGITS = 3
        const val OVERDUE = 700L
        const val LOST_LIMIT = 3
        const val FRAME = 16L
        const val MOST_WAITS = 3
    }
}

/** The method of the same name in [IntBuffer] itself is newer than Android 9. */
private fun Buffer.goTo(place: Int) { position(place) }

private object GlassThreads {
    private fun start(name: String) = HandlerCompat.createAsync(HandlerThread(name, Process.THREAD_PRIORITY_DISPLAY).apply { start() }.looper)
    /** Takes the pictures out of their queue and does nothing else. */
    val taker: Handler by lazy { start("glass-copies") }
    private val worker by lazy { start("glass-lab") }
    val lab = Executor { worker.post(it) }
}

/** Something that small pictures are drawn on. The pixels reach the receiver with the distance between two lines. */
internal interface CopyPaper {
    val width: Int
    val height: Int
    fun draw(paint: (android.graphics.Canvas) -> Unit)
    fun close()
}

/** Drawn by the graphics processor, into buffers that the other processor can read. */
private class ReaderPaper(override val width: Int, override val height: Int, private val receiver: (IntBuffer, Int) -> Unit) : CopyPaper {
    private val images = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2,
        HardwareBuffer.USAGE_GPU_COLOR_OUTPUT or HardwareBuffer.USAGE_CPU_READ_OFTEN)
        else ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
    private val surface = images.surface

    init {
        images.setOnImageAvailableListener({ reader ->
            try {
                newest(reader)?.use { image ->
                    val plane = image.planes[0]
                    receiver(plane.buffer.order(ByteOrder.nativeOrder()).asIntBuffer(), plane.rowStride / 4)
                }
            } catch (problem: Throwable) { // Also too little memory.
                Log.w("GlassCopies", "a picture could not be read", problem) // It counts as lost.
            }
        }, GlassThreads.taker)
    }

    /** Like acquireLatestImage(), but it ends in any case. Every picture has its own call, so none is left behind. */
    private fun newest(reader: ImageReader): Image? {
        var newest: Image? = null
        repeat(3) {
            val next = reader.acquireNextImage() ?: return newest
            newest?.close()
            newest = next
        }
        return newest
    }

    override fun draw(paint: (android.graphics.Canvas) -> Unit) {
        val canvas = surface.lockHardwareCanvas()
        try { paint(canvas) } finally { surface.unlockCanvasAndPost(canvas) }
    }

    override fun close() {
        surface.release() // Ends the drawing first.
        GlassThreads.taker.post { images.close() } // Not while a picture is being read.
    }
}

/** Without the graphics processor. Slow, but it works everywhere. */
internal class BitmapPaper(override val width: Int, override val height: Int, private val receiver: (IntBuffer, Int) -> Unit) : CopyPaper {
    private val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    private val canvas = android.graphics.Canvas(bitmap)
    private val pixels = IntBuffer.allocate(width * height)
    override fun draw(paint: (android.graphics.Canvas) -> Unit) {
        bitmap.eraseColor(android.graphics.Color.TRANSPARENT)
        paint(canvas)
        pixels.goTo(0)
        bitmap.copyPixelsToBuffer(pixels)
        receiver(pixels, width)
    }
    override fun close() = Unit
}

/** The piece of the page behind one glass, in the pixels of the copy: the glass itself, and around it what only counts for the brightness. */
internal data class PageCut(val width: Int, val height: Int, val smallWidth: Int, val smallHeight: Int,
    val left: Int = 0, val top: Int = 0, val right: Int = 0, val bottom: Int = 0) {
    val allWidth get() = left + smallWidth + right
    val allHeight get() = top + smallHeight + bottom

    companion object {
        /** [reduction] says how many pixels of the page make one of the copy. The four sides are in pixels of the page. */
        fun of(width: Int, height: Int, reduction: Float, left: Float = 0f, top: Float = 0f, right: Float = 0f, bottom: Float = 0f): PageCut {
            val smallWidth = (width / reduction).roundToInt().coerceAtLeast(2)
            val smallHeight = (height / reduction).roundToInt().coerceAtLeast(2)
            fun across(px: Float) = ceil(px.coerceAtLeast(0f) * smallWidth / width).toInt()
            fun down(px: Float) = ceil(px.coerceAtLeast(0f) * smallHeight / height).toInt()
            return PageCut(width, height, smallWidth, smallHeight, across(left), down(top), across(right), down(bottom))
        }
    }
}

internal class CutPlace(val piece: GlassPiece, val cut: PageCut, val top: Int, val origin: Offset)
private class CopyLayout(val number: Int, val width: Int, val height: Int, val places: List<CutPlace>)
private class TakenCopy(val layout: CopyLayout, val pixels: IntArray)

/** The page as one glass shows it: [soft] is blurred, [edge] is what its rim shows instead. [origin] is where the glass was. */
internal class GlassPicture(val cut: PageCut, bend: EdgeBend?) {
    val soft: Bitmap = Bitmap.createBitmap(cut.smallWidth, cut.smallHeight, Bitmap.Config.ARGB_8888)
    val softImage = soft.asImageBitmap()
    private val edge: Bitmap? = bend?.let { Bitmap.createBitmap(it.width, it.height, Bitmap.Config.ARGB_8888) }
    val edgeImage = edge?.asImageBitmap()
    var origin = Offset.Zero
    var brightness = 0f

    fun fill(softPixels: IntArray, edgePixels: IntArray?) {
        soft.copyPixelsFromBuffer(IntBuffer.wrap(softPixels))
        if (edge != null && edgePixels != null) edge.copyPixelsFromBuffer(IntBuffer.wrap(edgePixels))
    }
}

/**
 * How a glass changes what lies behind it. [blur] is in px, and [reduction] px become one pixel of the copy. [edge] and [reach]
 * are the bend of its rim as shares of the shorter side, drawn with [fine] pixels for each px of the screen.
 */
internal data class GlassLook(val blur: Float, val reduction: Float, val edge: Float = 0f, val reach: Float = 0f, val fine: Float = 1f)

/**
 * One glass and what it shows of the page. Belongs to the main thread, except for [develop].
 * [rest] is the place of the glass in the window, [moving] the same inside the [layer] that lets it swell.
 */
internal class GlassPiece(private val backdrop: Backdrop, private val density: Density, private val area: SampleArea?,
    private val look: GlassLook) {
    var rest: LayoutCoordinates? = null
    var moving: LayoutCoordinates? = null
    var layer: (GraphicsLayerScope.() -> Unit)? = null
    /** The page itself may leave parts of the screen empty. */
    var base = Color.White

    /** A plain surface takes the place of the glass, because there was no picture several times in a row. */
    var failed by mutableStateOf(false); private set
    /** Mean brightness of the page behind the glass and a little around it, or not a number before the first copy. */
    var brightness by mutableFloatStateOf(Float.NaN); private set
    private var picture by mutableStateOf<GlassPicture?>(null, referentialEqualityPolicy())
    /** The one that the last drawing used. The drawing thread may read it at any time. */
    private var used: GlassPicture? = null
    private val leaving = ArrayList<GlassPicture>()

    private val free = ConcurrentLinkedQueue<GlassPicture>()
    private val ready = AtomicReference<GlassPicture>()
    private var optics: PieceOptics? = null
    private val scope = CanvasDrawScope()

    private var misses = 0
    private var missedAt = -MISSES_APART

    /** There was no picture this time. Several misses within a moment count as one. True for the first one and for the last, which ends the glass. */
    fun miss(now: Long): Boolean {
        if (failed || now - missedAt < MISSES_APART) return false
        misses++; missedAt = now
        failed = misses >= MOST_MISSES
        return misses == 1 || failed
    }
    fun startOver() { misses = 0; failed = false }

    /** What to show now. Only for the drawing of the glass, which is repeated when there is something new. */
    fun current(): GlassPicture? {
        val now = picture
        if (now !== used) { used?.let(leaving::add); used = now }
        return now
    }

    fun settle() { if (leaving.isNotEmpty()) { leaving.forEach(::recycle); leaving.clear() } }
    private fun recycle(old: GlassPicture) { if (free.size < 3) free.offer(old) }

    fun place(): Offset = rest?.takeIf { it.isAttached }?.positionInRoot() ?: Offset.Zero

    fun cut(): PageCut? {
        val place = rest?.takeIf { it.isAttached && it.size.width > 0 && it.size.height > 0 } ?: return null
        if (failed || moving?.isAttached != true) return null
        val (width, height) = place.size
        val around = .2f * minOf(width, height)
        return when (area) {
            null -> PageCut.of(width, height, look.reduction)
            SampleArea.ELEMENT -> PageCut.of(width, height, look.reduction, around, around, around, around)
            SampleArea.BAR -> {
                val at = place.positionInRoot()
                val screen = place.findRootCoordinates().size
                PageCut.of(width, height, look.reduction, at.x, around, screen.width - at.x - width, screen.height - at.y - height)
            }
        }
    }

    fun paint(canvas: android.graphics.Canvas, place: CutPlace) {
        val cut = place.cut
        val top = place.top
        val coordinates = moving?.takeIf { it.isAttached } ?: return
        canvas.save()
        canvas.clipRect(0, top, cut.allWidth, top + cut.allHeight)
        canvas.drawColor(base.copy(alpha = 1f).toArgb())
        canvas.translate(cut.left.toFloat(), (top + cut.top).toFloat())
        canvas.scale(cut.smallWidth.toFloat() / cut.width, cut.smallHeight.toFloat() / cut.height)
        // Glass that swells looks larger, but the page behind it stays where it is.
        scope.draw(density, LayoutDirection.Ltr, Canvas(canvas), Size(cut.width.toFloat(), cut.height.toFloat())) {
            with(backdrop) { drawBackdrop(this@GlassPiece.density, coordinates, layer) }
        }
        canvas.restore()
    }

    /** On the thread of the lab. */
    fun develop(pixels: IntArray, stride: Int, place: CutPlace, main: Handler, onShown: () -> Unit) {
        val cut = place.cut
        val known = optics?.takeIf { it.cut == cut } ?: PieceOptics(cut, look)
        // Only put back in the end: after a failure an unchanged page has to count as new.
        optics = null
        if (known.see(pixels, place.top * stride, stride)) {
            known.develop()
            val next = free.poll()?.takeIf { it.cut == cut } ?: GlassPicture(cut, known.bend)
            next.fill(known.soft, known.rim)
            next.origin = place.origin
            next.brightness = known.brightness
            // The main thread may be busy for longer than one frame. Then the newest picture replaces the one that waits.
            val missed = ready.getAndSet(next)
            if (missed != null) recycle(missed) else main.post { ready.getAndSet(null)?.let { show(it); onShown() } }
        }
        optics = known
    }

    private fun show(next: GlassPicture) {
        val before = picture
        picture = next
        misses = 0
        brightness = next.brightness
        if (before != null && before !== used) recycle(before)
    }

    companion object {
        const val MISSES_APART = 300L
        private const val MOST_MISSES = 4
    }
}

/** Blurs and bends one piece of the page again and again, always in the same arrays. */
internal class PieceOptics(val cut: PageCut, look: GlassLook) {
    private val seen = IntArray(cut.allWidth * cut.allHeight)
    private var empty = true
    private val blur = SmallBlur(cut.smallWidth, cut.smallHeight, blurSpread(look.blur) / look.reduction)
    val soft = IntArray(cut.smallWidth * cut.smallHeight)
    val bend = if (look.edge <= 0f) null else EdgeBend(cut.width, cut.height, look.edge * minOf(cut.width, cut.height), look.reach * minOf(cut.width, cut.height),
        (cut.width * look.fine).roundToInt().coerceAtLeast(2), (cut.height * look.fine).roundToInt().coerceAtLeast(2), cut.smallWidth, cut.smallHeight)
    val rim = bend?.let { IntArray(it.width * it.height) }
    var brightness = 0f; private set

    /** Remembers the piece that begins at [start]. False if it looks just like the one before. */
    fun see(pixels: IntArray, start: Int, stride: Int): Boolean {
        val width = cut.allWidth
        var changed = empty
        var y = 0
        while (!changed && y < cut.allHeight) {
            val row = y * width
            for (x in 0 until width) if (seen[row + x] != pixels[start + y * stride + x]) { changed = true; break }
            y++
        }
        if (!changed) return false
        empty = false
        for (line in 0 until cut.allHeight) pixels.copyInto(seen, line * width, start + line * stride, start + line * stride + width)
        return true
    }

    fun develop() {
        var red = 0L; var green = 0L; var blue = 0L
        for (c in seen) { red += c and 0xFF; green += c ushr 8 and 0xFF; blue += c ushr 16 and 0xFF }
        brightness = (.2126f * red + .7152f * green + .0722f * blue) / 255f / seen.size
        blur.apply(seen, cut.top * cut.allWidth + cut.left, cut.allWidth, soft)
        if (rim != null) bend?.apply(soft, rim)
    }
}
