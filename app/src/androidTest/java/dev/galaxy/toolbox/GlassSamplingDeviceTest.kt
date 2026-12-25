package dev.galaxy.toolbox

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import dev.galaxy.toolbox.ui.*
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/** Runs in real time, because a ripple belongs to the drawing thread and not to the test clock. */
class GlassSamplingDeviceTest {
    /**
     * The glass reads the brightness of the page from tiny copies. A held card keeps its ripple running, and with it the
     * drawing thread repeats the copy for every frame. Copies that nobody takes out would stop the drawing for seconds.
     */
    @Test fun aHeldCardDoesNotStopTheDrawing() {
        assumeTrue(GlassCompatibility.shadersSupported)
        hold(GlassRenderer.SHADER)
    }

    /** Without shaders the copies are larger and come after every frame. */
    @Test fun aHeldCardDoesNotStopTheGlassOfOlderVersions() = hold(GlassRenderer.LAYERED)

    private fun hold(renderer: GlassRenderer) {
        val running = AtomicBoolean(true)
        val frames = AtomicInteger()
        val longest = AtomicLong()
        val latest = AtomicLong(SystemClock.uptimeMillis())
        val middle = FloatArray(2)
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    var time by remember { mutableLongStateOf(0L) }
                    LaunchedEffect(Unit) {
                        while (running.get()) {
                            withFrameNanos { time = it }
                            val now = SystemClock.uptimeMillis()
                            longest.accumulateAndGet(now - latest.getAndSet(now), ::maxOf)
                            frames.incrementAndGet()
                        }
                    }
                    GalaxyBoxTheme(dark = false) {
                        val source = rememberLayerBackdrop()
                        Box(Modifier.fillMaxSize()) {
                            Box(Modifier.fillMaxSize().layerBackdrop(source).background(Color.White)) {
                                Box(Modifier.align(Alignment.Center).size(240.dp).clickable {})
                                Text("$time") // Draws the window again for every frame.
                            }
                            CompositionLocalProvider(LocalGlassTier provides GlassTier.REFRACTIVE, LocalGlassRenderer provides renderer,
                                LocalGlass provides GlassEnvironment(true, source)) {
                                AdaptiveGlass(rememberGlassAppearance(SampleArea.ELEMENT), { null }) {
                                    Box(Modifier.padding(60.dp).size(96.dp, 48.dp).glassSurface(RoundedCornerShape(50), source))
                                }
                            }
                        }
                    }
                }
                val view = activity.window.decorView
                view.post { middle[0] = view.width / 2f; middle[1] = view.height / 2f }
            }
            try {
                val launched = SystemClock.uptimeMillis()
                while ((frames.get() <= 60 || middle[0] == 0f) && SystemClock.uptimeMillis() - launched < 20_000) Thread.sleep(50)
                assertTrue("The page is drawing", frames.get() > 60 && middle[0] > 0f)
                val start = SystemClock.uptimeMillis()
                // Does not wait for the app, which is just what may hang.
                fun touch(action: Int) = InstrumentationRegistry.getInstrumentation().uiAutomation.injectInputEvent(
                    MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, middle[0], middle[1], 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }, false)
                longest.set(0)
                assertTrue("The card is touched", touch(MotionEvent.ACTION_DOWN))
                Thread.sleep(5000) // Long enough for two samples while the ripple runs.
                val pause = maxOf(longest.get(), SystemClock.uptimeMillis() - latest.get())
                touch(MotionEvent.ACTION_UP)
                assertTrue("Longest pause between two frames while the card is held: $pause ms", pause < 2000)
            } finally {
                running.set(false) // The activity closes only after a quiet moment.
            }
        }
    }
}
