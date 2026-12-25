/*
 * Ported to Kotlin and shortened from Liquidum (MIT, Copyright (c) 2026 Mohammed AL-Samarraie):
 * lib/src/tab_bar/physics.dart, lib/src/tab_bar/spring.dart, lib/src/lens/, lib/src/controls/motion.dart
 * and lib/src/glass_press.dart. Its author read the numbers from UIKit on iOS 26.5.
 * Galaxy box modifications: right-to-left rows, equal slots, a frame loop that sleeps while a finger
 * rests, animator scale and surfaces that must not lift. See THIRD_PARTY_NOTICES.md.
 */
package dev.galaxy.toolbox.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/** Longest step of the simulation, in seconds. The soft body has to follow every change of speed. */
private const val SLICE = .004f

internal data class SpringTuning(val frequency: Float, val damping: Float) {
    companion object {
        /** UIKit's stiffness and damping for a mass of 1. */
        fun physical(stiffness: Float, damping: Float) = SpringTuning(sqrt(stiffness), damping / (2f * sqrt(stiffness)))
        fun response(seconds: Float, damping: Float) = SpringTuning((2 * PI).toFloat() / seconds, damping)
    }
}

/** A spring that is advanced by hand, so several can react to each other within one frame. */
internal class GlassSpring(var tuning: SpringTuning, value: Float = 0f, private val tolerance: Float = 1e-3f) {
    var value = value; private set
    var velocity = 0f
    var target = value
    val settled: Boolean get() = value == target && velocity == 0f

    fun snap(to: Float) { value = to; target = to; velocity = 0f }
    fun start(from: Float, speed: Float, to: Float) { value = from; velocity = speed; target = to }

    fun step(seconds: Float) {
        if (settled) return
        val w = tuning.frequency
        val z = tuning.damping
        val y = value - target
        val decay = exp(-z * w * seconds)
        val next: Float
        if (abs(z - 1f) < 1e-3f) {
            val slope = velocity + w * y
            next = decay * (y + slope * seconds)
            velocity = decay * (velocity - w * slope * seconds)
        } else {
            val rate = w * sqrt(abs(1f - z * z))
            val a = rate * seconds
            val c = if (z < 1f) cos(a) else kotlin.math.cosh(a)
            val s = (if (z < 1f) sin(a) else kotlin.math.sinh(a)) / rate
            next = decay * (y * c + (velocity + z * w * y) * s)
            velocity = decay * (velocity * c - (w * w * y + z * w * velocity) * s)
        }
        value = target + next
        if (abs(next) <= tolerance && abs(velocity) <= tolerance * 20f) snap(target)
    }
}

/**
 * A lens as a soft body. Not its speed but every change of speed deforms it: it stretches when it
 * starts, bulges when it brakes and drifts a little against the motion.
 */
internal class SoftBody(private val driftPerState: Float) {
    private val state = GlassSpring(SpringTuning.physical(157.91f, 25.13f), tolerance = 1e-4f)
    private val x = GlassSpring(Ease, 1f, 1e-4f)
    private val y = GlassSpring(Ease, 1f, 1e-4f)
    private val shift = GlassSpring(Ease, tolerance = 1e-2f)
    private var smoothed = 0f
    private var kicked = 0f

    val scaleX: Float get() = x.value
    val scaleY: Float get() = y.value
    val drift: Float get() = shift.value
    val settled: Boolean get() = state.settled && x.settled && y.settled && shift.settled && abs(smoothed) < 1f

    fun reset() { state.snap(0f); x.snap(1f); y.snap(1f); shift.snap(0f); smoothed = 0f; kicked = 0f }

    /** [velocity] of the lens on screen in dp per second. */
    fun step(seconds: Float, velocity: Float) {
        val m = state.value.coerceIn(-LIMIT, LIMIT)
        state.target = 0f
        x.target = 1f + .6f * m
        y.target = if (m >= 0f) 1f - flatten(m) else 1f + BULGE * tanh(-m / BULGE)
        shift.target = driftPerState * m
        state.step(seconds); x.step(seconds); y.step(seconds); shift.step(seconds)
        smoothed += (velocity - smoothed) * (1f - exp(-seconds / .02f))
        state.velocity += GAIN * (smoothed - kicked)
        kicked = smoothed
    }

    private fun flatten(m: Float) = if (m <= KNEE) m else KNEE + (FLAT - KNEE) * tanh((m - KNEE) / (FLAT - KNEE))

    private companion object {
        val Ease = SpringTuning.response(.314f, 1.15f)
        const val GAIN = .0173f
        const val LIMIT = .46f
        const val KNEE = .3f
        const val FLAT = .4f
        const val BULGE = .28f
    }
}

/** Advances a simulation once per frame until it has nothing left to do, then sleeps. */
internal class FrameLoop(private val scope: CoroutineScope, private val advance: (seconds: Float, still: Boolean) -> Boolean) {
    private var job: Job? = null
    private var turn = 0
    var running by mutableStateOf(false); private set

    fun wake() {
        if (job?.isActive == true) return
        running = true
        val mine = ++turn
        job = scope.launch {
            try {
                var last = 0L
                var more = true
                while (more) {
                    // 0 means that animations are switched off in the system settings.
                    val scale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
                    val now = withFrameNanos { it }
                    val elapsed = if (last == 0L) 1f / 120f else ((now - last) / 1e9f).coerceIn(0f, .1f)
                    last = now
                    more = advance(if (scale > 0f) elapsed / scale else elapsed, scale == 0f)
                }
            } finally { if (mine == turn) running = false } // A newer loop may have started before this one ended.
        }
    }
    fun stop() { ++turn; job?.cancel(); running = false }
}

private fun inSlices(seconds: Float, step: (Float) -> Unit) {
    val count = max(1, kotlin.math.ceil(seconds / SLICE).toInt())
    repeat(count) { step(seconds / count) }
}

/**
 * The selection of a row of equal slots and the glass bar around it, in dp from the start of the row.
 * A touched selection rises into a lens, slides under the finger and stays there; the bar swells,
 * leans toward the finger and lights up. Without [liquid] the selection only slides.
 */
@Stable internal class SelectionMotion(private val count: Int, initial: Int, scope: CoroutineScope, private val inset: Float) {
    var liquid = true
    private var selected = initial.coerceIn(0, count - 1)
    private var width = count * 72f
    private var height = 56f
    private var rtl = false
    private var frame by mutableIntStateOf(0)
    private val loop = FrameLoop(scope, ::advance)

    private var finger by mutableStateOf<Offset?>(null)
    private var fingerStart = Offset.Zero
    private var light = Offset.Zero
    private var startSlot = 0
    private var leftStart = false
    private var sincePress = 0f
    private var hang = 0f
    /** Where the selection belongs. It sits there plus [offset]. */
    private var anchor = center(selected)

    private val offset = GlassSpring(Slide, tolerance = .02f)
    // The system's own lens trails a dragged finger a little. This one does not, but it bends as if it did.
    private val trailing = GlassSpring(Slide, anchor, .02f)
    private val rise = GlassSpring(Lift, tolerance = 1e-3f)
    private val size = GlassSpring(Lift, tolerance = 1e-3f)
    private val swell = GlassSpring(Swell, 1f, 1e-4f)
    private val leanX = GlassSpring(Lean, tolerance = 1e-5f)
    private val leanY = GlassSpring(Lean, tolerance = 1e-5f)
    private val glow = GlassSpring(GlowIn)
    private val spread = GlassSpring(Spread)
    private val body = SoftBody(driftPerState = -14.8f)
    private var history = ArrayDeque<Pair<Float, Float>>()
    private var clock = 0f

    val touched: Boolean get() = finger != null
    /** True while anything moves or a finger is down. */
    val active: Boolean get() = touched || loop.running
    /** The selection's place as a fractional slot number. */
    val index: Float get() { frame; return indexAt(place) }
    /** Slots per second while the selection slides to its slot. */
    val slideSpeed: Float get() { frame; return if (touched) 0f else offset.velocity / slot * if (rtl) -1f else 1f }
    /** 0 is the flat resting selection, 1 clear glass. */
    val lift: Float get() { frame; return rise.value.coerceIn(0f, 1f) }
    /** How far the lens has grown; it can fall slightly below 0 on the way back. */
    val growth: Float get() { frame; return size.value.coerceAtLeast(-.25f) }
    val lensCenter: Float get() { frame; return place + body.drift }
    val bodyX: Float get() { frame; return body.scaleX }
    val bodyY: Float get() { frame; return body.scaleY }
    val barScaleX: Float get() { frame; return swell.value * (1f + abs(leanX.value)) / (1f + abs(leanY.value)) }
    val barScaleY: Float get() { frame; return swell.value * (1f + abs(leanY.value)) / (1f + abs(leanX.value)) }
    val barShift: Offset get() { frame; return Offset(DRIFT * leanX.value * barWidth, DRIFT * leanY.value * barHeight) }
    val press: Float get() { frame; return glow.value.coerceIn(0f, 1f) }
    /** Place of the fingertip light in the row, and how far it has spread: 0 under a finger, up to 3 as it fades. */
    val lightCenter: Offset get() { frame; return Offset(inRow(light.x), light.y) }
    val lightSpread: Float get() { frame; return spread.value.coerceAtLeast(0f) }

    /** Items are wider than their share of the bar, so neighbors overlap. The row keeps this much free at both ends. */
    val overhang: Float get() { frame; return overhangOf(width, count) }
    val itemWidth: Float get() = slot + 2 * overhang
    private val slot: Float get() = (width - 2 * overhangOf(width, count)) / count
    private val barWidth: Float get() = width + 2 * inset
    private val barHeight: Float get() = height + 2 * inset
    private val place: Float get() = restingPlace + offset.value
    // The bar swells around its middle, so the point under the finger is not the finger's own x.
    private val restingPlace: Float get() = finger?.let { withinBar(inRow(it.x)) } ?: anchor
    private fun inRow(x: Float) = width / 2f + (x - width / 2f - barShift.x) / barScaleX
    private fun withinBar(x: Float) = x.coerceIn(itemWidth / 2f - inset, width - itemWidth / 2f + inset)
    private fun center(index: Int) = overhangOf(width, count) + ((if (rtl) count - 1 - index else index) + .5f) * slot
    private fun indexAt(x: Float): Float = ((x - overhangOf(width, count)) / slot - .5f).let { if (rtl) count - 1 - it else it }
    private fun nearest(x: Float): Int = indexAt(x).roundToInt().coerceIn(0, count - 1)

    fun layout(width: Float, height: Float, rtl: Boolean) {
        if (width <= 0f || width == this.width && height == this.height && rtl == this.rtl) return
        this.width = width; this.height = height; this.rtl = rtl
        anchor = center(selected)
        if (!active) { offset.snap(0f); trailing.snap(anchor) }
        frame++
    }

    fun down(position: Offset) {
        val from = place; val speed = offset.velocity
        fingerStart = position; light = position; startSlot = nearest(position.x); leftStart = false
        sincePress = 0f; hang = 0f; history.clear()
        finger = position
        spread.snap(0f)
        offset.tuning = Slide; trailing.tuning = Slide
        offset.start(from - restingPlace, speed, 0f)
        frame++; loop.wake()
    }
    fun move(position: Offset) {
        if (finger == null || finger == position) return
        if (withinBar(position.x) != withinBar(finger!!.x)) trailing.tuning = Trail
        finger = position; light = position
        frame++; loop.wake()
    }
    /** The slot under the finger, or null without one. */
    fun slotUnderFinger(): Int? = finger?.let { nearest(withinBar(inRow(it.x))) }

    /** Ends a touch, if there is one, and lets the selection slide to [index]. */
    fun settle(index: Int) {
        val from = place; val speed = offset.velocity + fingerSpeed()
        if (touched) hang = if (sincePress < HANG) HANG else 0f
        finger = null; history.clear()
        selected = index.coerceIn(0, count - 1)
        anchor = center(selected)
        offset.tuning = Slide; trailing.tuning = Slide
        offset.start(from - anchor, speed, 0f)
        frame++; loop.wake()
    }
    /** Follows something else, such as a back gesture, without an animation of its own. */
    fun follow(index: Float) {
        anchor = overhangOf(width, count) + (if (rtl) count - 1 - index else index).plus(.5f) * slot
        offset.snap(0f); trailing.snap(anchor)
        frame++
    }
    fun finish(index: Int) {
        loop.stop(); finger = null; hang = 0f; history.clear()
        selected = index.coerceIn(0, count - 1); anchor = center(selected)
        offset.snap(0f); trailing.snap(anchor); rise.snap(0f); size.snap(0f); swell.snap(1f)
        leanX.snap(0f); leanY.snap(0f); glow.snap(0f); spread.snap(0f); body.reset()
        frame++
    }

    private fun fingerSpeed(): Float {
        val first = history.firstOrNull() ?: return 0f
        val last = history.last()
        return if (last.first - first.first < .004f) 0f else (last.second - first.second) / (last.first - first.first)
    }

    private fun advance(seconds: Float, still: Boolean): Boolean {
        val touch = finger
        if (still) {
            finish(selected)
            if (touch != null) { finger = touch; anchor = center(selected) }
            return false
        }
        inSlices(seconds) { h -> step(h) }
        clock += seconds
        if (touch != null) {
            history.addLast(clock to restingPlace)
            while (history.size > 2 && clock - history.first().first > .05f) history.removeFirst()
        }
        frame++
        val fingerRests = touch == null || abs(fingerSpeed()) < .5f && sincePress > .1f
        return !(fingerRests && hang <= 0f && body.settled && offset.settled && trailing.settled && rise.settled && size.settled &&
            swell.settled && leanX.settled && leanY.settled && glow.settled && spread.settled)
    }

    private fun step(h: Float) {
        val touch = finger
        val down = touch != null
        val lifted = liquid && (down && sincePress >= LIFT_DELAY || !down && hang > 0f)
        swell.tuning = if (down) Swell else Unswell
        swell.target = if (down && liquid) 1f + GROWTH / barWidth else 1f
        leanX.tuning = if (down) Lean else Unswell
        leanY.tuning = leanX.tuning
        leanX.target = if (touch != null && liquid) lean(touch.x - fingerStart.x, max(-inset - touch.x, touch.x - width - inset)) else 0f
        leanY.target = if (touch != null && liquid) lean(touch.y - fingerStart.y, max(-inset - touch.y, touch.y - height - inset)) else 0f
        rise.target = if (lifted) 1f else 0f
        size.tuning = if (!down && hang > 0f) HangingGrowth else Lift
        size.target = rise.target
        glow.tuning = if (down) GlowIn else GlowOut
        glow.target = if (down && liquid) 1f else 0f
        if (down && nearest(trailing.value) != startSlot) leftStart = true
        spread.target = if (!down) (if (glow.settled) 0f else 3f) else if (leftStart) 1f else 0f
        if (!down && glow.settled) spread.snap(0f)
        trailing.target = restingPlace
        // The selection waits a moment before it starts toward a finger.
        if (!down || sincePress >= SLIDE_DELAY) { offset.step(h); trailing.step(h) }
        listOf(rise, size, swell, leanX, leanY, glow, spread).forEach { it.step(h) }
        if (liquid) body.step(h, trailing.velocity * barScaleX + DRIFT * barWidth * leanX.velocity +
            (trailing.value - width / 2f) * swell.velocity)
        sincePress += h
        if (hang > 0f) hang -= h
    }

    private fun lean(moved: Float, outside: Float) = sign(moved) * (2.77e-5f * abs(moved) + 8.2e-5f * outside.coerceAtLeast(0f))

    private companion object {
        val Slide = SpringTuning.response(.405f, .85f)
        val Trail = SpringTuning.response(.2618f, .75f)
        val Lift = SpringTuning.physical(631.65f, 50.265f)
        val HangingGrowth = SpringTuning(sqrt(157.91f), 1f)
        val Swell = SpringTuning.physical(541.54f, 29.09f)
        val Unswell = SpringTuning.physical(304.62f, 20.94f)
        val Lean = SpringTuning.response(.314f, 1f)
        val GlowIn = SpringTuning.response(.181f, .865f)
        val GlowOut = SpringTuning.response(.499f, 1f)
        val Spread = SpringTuning.response(.53f, .96f)
        /** A quick tap keeps the lens up for this long after the finger has left. */
        const val HANG = .22f
        const val LIFT_DELAY = .015f
        const val SLIDE_DELAY = .024f
        const val DRIFT = 1.075f
        /** A touched bar gets this much wider, whatever its width. */
        const val GROWTH = 14.1f
    }
}

/** Free space at both ends of a row of [count] overlapping items in a bar whose inside is [width] dp wide. */
internal fun overhangOf(width: Float, count: Int): Float {
    if (count < 2) return 0f
    val overlap = when (count) { 2, 3 -> 8f * (count - 1); 4 -> 40f; else -> 33f }
    val item = (width + overlap) / count
    return ((item - (width - item) / (count - 1)) / 2f).coerceIn(0f, max(0f, (width / count - 48f) * count / 2f))
}

/** A touched glass button or group of buttons, in dp from its top left corner. */
@Stable internal class GlassPress(scope: CoroutineScope) {
    var pixels = androidx.compose.ui.unit.IntSize.Zero
    private var bounds = Size.Zero
    private var frame by mutableIntStateOf(0)
    private val loop = FrameLoop(scope, ::advance)
    private var finger: Offset? = null
    private var start = Offset.Zero
    private var light = Offset.Zero
    private var alongX = 1f
    private var alongY = 0f
    private val swell = GlassSpring(Rise, 1f, 1e-4f)
    private val glow = GlassSpring(GlowIn)
    private val spread = GlassSpring(Spread)
    private val stretch = GlassSpring(Rise, tolerance = 1e-4f)
    private val shiftX = GlassSpring(Rise, tolerance = 1e-2f)
    private val shiftY = GlassSpring(Rise, tolerance = 1e-2f)

    /** 0 for glass as short as a button, 1 for glass as tall as a panel. */
    private val largeness: Float get() = if (max(bounds.width, bounds.height) <= 115f) 0f
        else ((min(bounds.width, bounds.height) - 44f) / 116f).coerceIn(0f, 1f)
    val scaleX: Float get() { frame; return swell.value * (1f + stretch.value).pow(alongX * alongX - alongY * alongY) }
    val scaleY: Float get() { frame; return swell.value * (1f + stretch.value).pow(alongY * alongY - alongX * alongX) }
    val shift: Offset get() { frame; return Offset(shiftX.value, shiftY.value) }
    val press: Float get() { frame; return glow.value.coerceIn(0f, 1f) }
    val lightCenter: Offset get() { frame; return light }
    val lightSpread: Float get() { frame; return spread.value.coerceAtLeast(0f) }

    fun layout(width: Float, height: Float) { bounds = Size(width, height) }
    fun down(position: Offset) {
        finger = position; start = position; light = position
        spread.snap(0f); loop.wake()
    }
    fun move(position: Offset) { if (finger != null) { finger = position; loop.wake() } }
    fun up() { if (finger != null) { finger = null; loop.wake() } }

    private fun advance(seconds: Float, still: Boolean): Boolean {
        val touch = finger
        val longest = max(bounds.width, bounds.height).coerceAtLeast(1f)
        val growth = 16f - 12f * largeness
        val fall = SpringTuning.physical(246.74f + 57.88f * largeness, 11.78f + 9.16f * largeness)
        swell.tuning = if (touch != null) Rise else fall
        swell.target = if (touch != null) 1f + growth / longest else 1f
        glow.tuning = if (touch != null) GlowIn else GlowOut
        glow.target = if (touch != null) 1f else 0f
        listOf(stretch, shiftX, shiftY).forEach { it.tuning = if (touch != null) Follow else fall; it.target = 0f }
        if (touch != null) {
            light = Offset(touch.x.coerceIn(0f, bounds.width), touch.y.coerceIn(0f, bounds.height))
            val dx = touch.x - start.x; val dy = touch.y - start.y
            val distance = hypot(dx, dy)
            if (distance > .001f) { alongX = dx / distance; alongY = dy / distance }
            stretch.target = .1f * tanh(distance * distance / 20000f)
            val reach = min(.025f * distance, 3f)
            shiftX.target = alongX * reach; shiftY.target = alongY * reach
            spread.target = if (light == touch) 0f else 1f
        } else spread.target = 3f
        val all = listOf(swell, glow, spread, stretch, shiftX, shiftY)
        if (still) { all.forEach { it.snap(if (it === swell) 1f else if (it === glow) glow.target else 0f) }; frame++; return false }
        inSlices(seconds) { h -> all.forEach { it.step(h) } }
        frame++
        if (touch == null && glow.settled) spread.snap(0f)
        return all.any { !it.settled }
    }

    private companion object {
        val Rise = SpringTuning.physical(541.54f, 29.09f)
        val GlowIn = SpringTuning.response(.095f, 1f)
        val GlowOut = SpringTuning.response(.499f, 1f)
        val Spread = SpringTuning.response(.53f, .96f)
        val Follow = SpringTuning.response(.4f, .375f)
    }
}

@Composable internal fun rememberGlassPress(): GlassPress {
    val scope = rememberCoroutineScope()
    return remember { GlassPress(scope) }
}

/**
 * The thumb of a control: a place that slides or follows a finger, and a body that rises into a lens
 * while it is touched. Places are in the unit of the control, [where] gives the same place in dp.
 */
@Stable internal class ThumbMotion(scope: CoroutineScope, initial: Float, slide: SpringTuning,
    private val up: SpringTuning = SmallUp, private val down: SpringTuning = SmallDown,
    /** A tap keeps the lens up at least this long. */
    private val minimum: Float = 0f, width: Float = 37f) {
    var liquid = false
    var where: () -> Float = { 0f }
    var dragging = false; private set
    /** True from the touch until the thumb is flat again. */
    var raised by mutableStateOf(false); private set
    var pull by mutableStateOf(0f); private set
    private var frame by mutableIntStateOf(0)
    private val loop = FrameLoop(scope, ::advance)
    private val position = GlassSpring(slide, initial)
    private val color = GlassSpring(Sweep, initial)
    private val rise = GlassSpring(up)
    private val body = SoftBody(driftPerState = -.16f * width)
    private var pressed = false
    private var sincePress = Float.MAX_VALUE
    private var seen: Float? = null

    val place: Float get() { frame; return position.value }
    val sweep: Float get() { frame; return color.value.coerceIn(0f, 1f) }
    val lift: Float get() { frame; return rise.value.coerceIn(0f, 1f) }
    val growth: Float get() { frame; return rise.value.coerceAtLeast(-.25f) }
    val bodyX: Float get() { frame; return body.scaleX }
    val bodyY: Float get() { frame; return body.scaleY }
    val drift: Float get() { frame; return body.drift }

    fun press() {
        if (!pressed) { pressed = true; sincePress = 0f; if (liquid) raised = true }
        wake()
    }
    fun release() { pressed = false; dragging = false; pull = 0f; wake() }
    fun dragTo(to: Float, pull: Float = 0f) {
        dragging = true; this.pull = pull
        position.snap(to); frame++; wake()
    }
    fun slideTo(to: Float, tuning: SpringTuning? = null) {
        tuning?.let { position.tuning = it }
        sweepTo(to)
        if (position.target != to) { position.target = to; wake() }
    }
    fun sweepTo(to: Float) { if (color.target != to) { color.target = to; wake() } }

    private fun wake() { if (!loop.running) seen = null; loop.wake() }

    private fun advance(seconds: Float, still: Boolean): Boolean {
        if (still) {
            position.snap(position.target); color.snap(color.target); rise.snap(0f); body.reset()
            raised = false; frame++
            return false
        }
        val at = where()
        val velocity = seen?.let { (at - it) / seconds.coerceAtLeast(1e-3f) } ?: 0f
        seen = at
        rise.target = if (liquid && raised && (pressed || sincePress < minimum)) 1f else 0f
        rise.tuning = if (rise.target > 0f) up else down
        inSlices(seconds) { h ->
            position.step(h); color.step(h); rise.step(h)
            if (raised) body.step(h, velocity)
        }
        if (sincePress < Float.MAX_VALUE) sincePress += seconds
        frame++
        val settled = position.settled && color.settled && rise.settled && velocity == 0f && (!raised || body.settled)
        if (settled && !pressed && sincePress >= minimum) { raised = false; body.reset() }
        return !settled || !pressed && sincePress < minimum
    }

    companion object {
        val SwitchTravel = SpringTuning.physical(452f, 44.8f)
        val SwitchDown = SpringTuning.physical(209f, 19.5f)
        val SegmentTap = SpringTuning.physical(235f, 26f)
        val SegmentSnap = SpringTuning.physical(613f, 48.7f)
        val Large = SpringTuning.physical(631.65f, 50.265f)
        private val SmallUp = SpringTuning.physical(800f, 31f)
        private val SmallDown = SpringTuning.physical(157.91f, 17.59f)
        private val Sweep = SpringTuning.physical(49f, 14f)
    }
}