package dev.galaxy.toolbox.data

import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import dev.galaxy.toolbox.ui.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

/** The motion alone, frame by frame, without a screen. The expected numbers were measured on iOS 26. */
class LiquidPhysicsTest {
    private val clock = BroadcastFrameClock()
    private var scale = 1f
    private val scope = CoroutineScope(Dispatchers.Unconfined + clock + object : MotionDurationScale {
        override val scaleFactor get() = scale
    })
    private var now = 0L
    private fun run(seconds: Float, each: () -> Unit = {}) = repeat((seconds * 120).toInt()) {
        now += 1_000_000_000L / 120
        clock.sendFrame(now); each()
    }
    private fun bar() = SelectionMotion(5, 0, scope, 4f).also { it.layout(352f, 56f, false) }
    @After fun end() = scope.cancel()

    @Test fun selectionIsAsWideAsUIKitDrawsIt() {
        assertEquals(77f, bar().itemWidth, .1f)
        val four = SelectionMotion(4, 0, scope, 4f).also { it.layout(352f, 56f, false) }
        assertEquals(98f, four.itemWidth, .1f)
        // Every tab keeps 48 dp, however narrow the bar is.
        for (width in listOf(245f, 280f, 312f)) assertTrue((width - 2 * overhangOf(width, 5)) / 5 >= 48f)
    }

    @Test fun heldSelectionRisesUnderTheFingerAndTheBarSwells() {
        val bar = bar()
        bar.down(Offset(176f, 28f))
        run(1f)
        assertEquals(1f, bar.lift, .01f)
        assertEquals(176f, bar.lensCenter, .5f)
        assertEquals(2, bar.slotUnderFinger())
        // 14.1 dp wider in all.
        assertEquals(1f + 14.1f / 360f, bar.barScaleX, .002f)
        assertEquals(1f, bar.press, .01f)
        bar.settle(2)
        run(2f)
        assertEquals(0f, bar.lift, .001f); assertEquals(1f, bar.barScaleX, .001f); assertEquals(0f, bar.press, .001f)
        assertEquals(2f, bar.index, .001f)
        assertFalse("The loop sleeps once everything rests", bar.active)
    }

    @Test fun aTapLiftsTheLensForAMomentToo() {
        val bar = bar()
        bar.down(Offset(320f, 28f)); run(.05f)
        bar.settle(4)
        var highest = 0f
        run(3f) { highest = maxOf(highest, bar.lift) }
        assertTrue("$highest", highest > .8f)
        assertEquals(4f, bar.index, .001f)
        assertFalse(bar.active)
    }

    @Test fun theBodyStretchesWhenItStartsAndBulgesWhenItBrakes() {
        val bar = bar()
        bar.down(Offset(38f, 28f)); run(.5f)
        var longest = 0f; var shortest = 9f
        repeat(24) { i -> bar.move(Offset(38f + 11.5f * i, 28f)); run(.01f) { longest = maxOf(longest, bar.bodyX) } }
        run(.6f) { shortest = minOf(shortest, bar.bodyX) }
        assertTrue("$longest", longest > 1.03f)
        assertTrue("$shortest", shortest < .97f)
        run(1.5f)
        assertEquals(1f, bar.bodyX, .002f); assertEquals(1f, bar.bodyY, .002f)
    }

    /** Numbers read from UIKit's own layers, frame by frame, in the iOS 26 simulator. */
    @Test fun motionMatchesTheRecordedCurves() {
        // Pressing: the bar overshoots by about 8 % after 0.17 to 0.20 s.
        val held = bar()
        held.down(Offset(38f, 28f))
        val growth = held.also { run(2f) }.barScaleX - 1f
        held.finish(0)
        held.down(Offset(38f, 28f))
        var peak = 0f; var peakAt = 0f; var time = 0f
        run(1f) { time += 1f / 120; if (held.barScaleY - 1f > peak) { peak = held.barScaleY - 1f; peakAt = time } }
        assertEquals(.08f, peak / growth - 1f, .01f); assertEquals(.173f, peakAt, .012f)
        // Releasing: it falls about 9.5 % below its size after 0.225 s.
        held.settle(0)
        var low = 1f; var lowAt = 0f; time = 0f
        run(1f) { time += 1f / 120; if (held.barScaleY - 1f < low) { low = held.barScaleY - 1f; lowAt = time } }
        assertEquals(.095f, -low / growth, .01f); assertEquals(.225f, lowAt, .012f)
        // The lens starts 15 ms after the touch and has 90 % of its size 0.155 s later.
        held.finish(0); held.down(Offset(38f, 28f))
        time = 0f; var lifted = 0f
        run(.6f) { time += 1f / 120; if (lifted == 0f && held.lift >= .9f) lifted = time }
        assertEquals(.17f, lifted, .012f)
        // Landing after a tap 1, 2 and 4 tabs away: the lens is squeezed to 0.96, 0.92 and 0.84 of its width.
        for ((tabs, squeezed) in listOf(1 to .960f, 2 to .921f, 4 to .837f)) {
            val bar = bar()
            bar.down(Offset(bar.overhang + (tabs + .5f) * (352f - 2 * bar.overhang) / 5f, 28f)); run(.06f); bar.settle(tabs)
            var narrow = 9f; run(2f) { narrow = minOf(narrow, bar.bodyX) }
            assertEquals("$tabs tabs", squeezed, narrow, .006f)
        }
    }

    @Test fun nothingLiftsWithoutGlassOrWithoutAnimations() {
        for (case in listOf("no glass", "no animations")) {
            scale = if (case == "no animations") 0f else 1f
            val bar = bar().also { it.liquid = case != "no glass" }
            bar.down(Offset(176f, 28f))
            run(.6f) { assertEquals(case, 0f, bar.lift, 0f); assertEquals(case, 1f, bar.barScaleX, 0f) }
            assertEquals(case, 176f, bar.lensCenter, .5f)
            bar.settle(2); run(1.5f)
            assertEquals(case, 2f, bar.index, .001f)

            val thumb = ThumbMotion(scope, 0f, ThumbMotion.SwitchTravel).also { it.liquid = case != "no glass" }
            thumb.press(); run(.4f) { assertEquals(case, 0f, thumb.lift, 0f) }
            thumb.release(); thumb.slideTo(1f); run(1.5f)
            assertEquals(case, 1f, thumb.place, 0f)
        }
    }

    @Test fun aThumbStaysUpAsLongAsItIsHeld() {
        val thumb = ThumbMotion(scope, 0f, ThumbMotion.SwitchTravel, minimum = .15f).also { it.liquid = true }
        thumb.press(); run(2f)
        assertEquals(1f, thumb.lift, .01f)
        thumb.release(); thumb.slideTo(1f); run(2f)
        assertEquals(0f, thumb.lift, .001f); assertFalse(thumb.raised)
        assertEquals(1f, thumb.place, 0f); assertEquals(1f, thumb.sweep, .001f)
    }

    @Test fun buttonGlassSwellsAndComesBackToRest() {
        val glass = GlassPress(scope).also { it.layout(96f, 48f) }
        glass.down(Offset(24f, 24f)); run(1f)
        assertTrue(glass.scaleX > 1.05f && glass.scaleY > 1.05f); assertEquals(1f, glass.press, .01f)
        glass.up(); run(2.5f)
        assertEquals(1f, glass.scaleX, .001f); assertEquals(1f, glass.scaleY, .001f); assertEquals(0f, glass.press, .001f)
        assertEquals(Offset.Zero, glass.shift)
    }
}