package dev.galaxy.toolbox.ui

import android.graphics.Bitmap
import android.os.Looper
import android.view.View
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLog
import java.nio.IntBuffer
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

/** The copies of the page must never hold up the app, never go round in circles and never be left lying. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 34], qualifiers = "w411dp-h891dp-hdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GlassCopiesTest {
    @get:Rule val rule = createComposeRule()

    /** Draws at once like the real one, but its pictures can get lost or come again. */
    private inner class TestPaper(override val width: Int, override val height: Int, private val receiver: (IntBuffer, Int) -> Unit) : CopyPaper {
        private var last = IntArray(0)
        private val real = BitmapPaper(width, height) { pixels, stride ->
            last = IntArray(pixels.capacity()) { pixels.get(it) }
            if (deliver) receiver(pixels, stride)
        }
        var open = true
        override fun draw(paint: (android.graphics.Canvas) -> Unit) { check(open); real.draw(paint) }
        override fun close() { open = false }
        fun again() = receiver(IntBuffer.wrap(last), width)
    }

    private val papers = mutableListOf<TestPaper>()
    private var deliver = true
    private var problem: Throwable? = null
    private val waiting = ArrayDeque<Runnable>()
    private var busy = false
    private lateinit var copies: GlassCopies
    private var page by mutableStateOf(Color.Red)
    private var glass by mutableStateOf(true)
    private var width by mutableStateOf(200.dp)
    private var second by mutableStateOf(false)
    /** So many of the next pictures of the first glass come to nothing, as if there was no memory for them. */
    private var spoiled = 0
    /** The page behind the first glass cannot be drawn. */
    private var torn = false

    private fun member(owner: Any, name: String) = owner.javaClass.getDeclaredField(name).apply { isAccessible = true }
    private fun pieces() = (member(copies, "pieces").get(copies) as List<*>).map { it as GlassPiece }
    private fun develop(job: Runnable) {
        val piece = pieces().first()
        val cut = piece.cut()
        if (spoiled > 0 && cut != null) {
            spoiled--
            val optics = PieceOptics(cut, member(piece, "look").get(piece) as GlassLook)
            member(optics, "seen").set(optics, IntArray(0))
            member(piece, "optics").set(piece, optics)
        }
        job.run()
    }
    /** Every glass shows a page of this brightness. */
    private fun assertAllShow(brightness: Float) = pieces().forEach { assertEquals("${problems()}", brightness, it.brightness, .02f) }

    private lateinit var view: View
    private var due = true
    /** Red and blue change places in the pictures of the test environment, green does not. */
    private companion object { const val GREEN = .7152f }

    private fun show() {
        rule.setContent {
            view = LocalView.current
            copies = remember {
                GlassCopies(view, Executor { if (busy) waiting += it else develop(it) }) { width, height, receiver ->
                    problem?.let { throw it }
                    TestPaper(width, height, receiver).also { papers += it }
                }
            }
            DisposableEffect(copies) { copies.run(true); onDispose { copies.run(false) } }
            GalaxyBoxTheme(false) {
                val source = rememberLayerBackdrop()
                val behind = remember(source) {
                    object : Backdrop by source {
                        override fun DrawScope.drawBackdrop(density: Density, coordinates: LayoutCoordinates?, layerBlock: (GraphicsLayerScope.() -> Unit)?) {
                            if (torn) throw OutOfMemoryError("test")
                            with(source) { drawBackdrop(density, coordinates, layerBlock) }
                        }
                    }
                }
                CompositionLocalProvider(LocalGlass provides GlassEnvironment(true, source), LocalGlassTier provides GlassTier.REFRACTIVE,
                    LocalGlassRenderer provides GlassRenderer.LAYERED, LocalGlassCopies provides copies) {
                    Box(Modifier.fillMaxSize()) {
                        Canvas(Modifier.fillMaxSize().layerBackdrop(source)) { drawRect(page) }
                        if (glass) Box(Modifier.padding(40.dp).size(width, 64.dp).glassSurface(RoundedCornerShape(50), behind))
                        if (second) Box(Modifier.padding(start = 40.dp, top = 200.dp).size(120.dp, 64.dp).glassSurface(RoundedCornerShape(50), source))
                    }
                }
            }
        }
        rule.runOnIdle { view.viewTreeObserver.addOnPreDrawListener { due = true; true } }
        pass(500)
    }

    /** The test window plans its frames, but does not draw them. This does it, and only when a device would. */
    private fun pass(milliseconds: Int) = repeat(milliseconds / 20) {
        rule.waitForIdle()
        if (due) rule.runOnUiThread {
            due = false
            view.viewTreeObserver.dispatchOnDraw()
            view.rootView.draw(android.graphics.Canvas(screen ?: Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { screen = it }))
        }
        shadowOf(Looper.getMainLooper()).idleFor(20, TimeUnit.MILLISECONDS)
    }
    private var screen: Bitmap? = null

    private fun problems() = ShadowLog.getLogsForTag("GlassCopies").joinToString("\n") { "${it.msg} ${it.throwable?.stackTraceToString()}" }

    @Test fun aRestingPageIsNotCopiedAgain() {
        show()
        assertTrue("the glass shows the page: ${problems()}", copies.shown.get() >= 1)
        val drawn = copies.drawn.get(); val shown = copies.shown.get()
        pass(5000)
        assertEquals(drawn, copies.drawn.get()); assertEquals(shown, copies.shown.get())
        page = Color.Blue
        pass(500)
        assertEquals("one new picture", shown + 1, copies.shown.get())
        // The new picture is a new frame, and that frame is looked at once more.
        assertTrue("${copies.drawn.get() - drawn} copies", copies.drawn.get() - drawn in 1..3)
        assertEquals("nothing is left lying", copies.drawn.get(), copies.taken.get())
        assertEquals("one set of buffers", 1, papers.size)
    }

    @Test fun picturesThatComeAgainAndAgainChangeNothing() {
        show()
        val drawn = copies.drawn.get(); val shown = copies.shown.get()
        repeat(300) { papers.last().again() }
        pass(500)
        assertEquals(drawn + 300, copies.taken.get())
        assertEquals(drawn, copies.drawn.get()); assertEquals(shown, copies.shown.get())
    }

    @Test fun lostPicturesEndWithoutTheGraphicsProcessor() {
        deliver = false
        show()
        assertEquals(0, copies.shown.get())
        pass(3000)
        assertTrue("the buffers are closed", papers.none { it.open })
        assertTrue("still glass", copies.shown.get() >= 1)
        assertFalse(copies.solid)
        val drawn = copies.drawn.get()
        pass(3000)
        assertEquals(drawn, copies.drawn.get())
    }

    @Test fun aDeviceWithoutBuffersStillGetsGlass() {
        problem = UnsatisfiedLinkError("no driver")
        show()
        assertTrue(copies.shown.get() >= 1)
        assertFalse(copies.solid)
    }

    @Test fun oneMissingPictureDoesNotEndTheGlass() {
        second = true
        show()
        spoiled = 1
        page = Color.Green
        pass(1000)
        assertEquals(0, spoiled)
        assertFalse(copies.solid)
        // The page has not changed since the failure, and still the glass gets its picture.
        assertAllShow(GREEN)
    }

    @Test fun glassThatNeverGetsAPictureBecomesPlainAndComesBackWithTheApp() {
        second = true
        show()
        spoiled = Int.MAX_VALUE
        page = Color.Green
        pass(400)
        assertFalse("a moment is not enough", copies.solid)
        pass(2000)
        assertTrue(copies.solid)
        assertEquals("only the glass that has no picture", listOf(true, false), pieces().map { it.failed })
        assertEquals(GREEN, pieces()[1].brightness, .02f)
        val drawn = copies.drawn.get()
        pass(5000)
        assertEquals("no attempts without end", drawn, copies.drawn.get())
        assertEquals("the first miss and the end: ${problems()}", 2, ShadowLog.getLogsForTag("GlassCopies").count { it.throwable != null })

        spoiled = 0
        rule.runOnIdle { copies.run(false); copies.run(true) }
        assertFalse(copies.solid)
        pass(500)
        assertTrue(pieces().none { it.failed })
        assertAllShow(GREEN)
    }

    @Test fun aPageThatCannotBeCopiedForAMomentDoesNotEndTheGlass() {
        show()
        torn = true
        page = Color.Green
        pass(400)
        torn = false
        pass(1000)
        assertFalse(copies.solid)
        assertAllShow(GREEN)

        torn = true
        page = Color.Red
        pass(3000)
        assertTrue("without the graphics processor it does not work either", copies.solid)
        val drawn = copies.drawn.get()
        pass(3000)
        assertEquals(drawn, copies.drawn.get())
        glass = false
        pass(200)
        assertFalse("there is no plain glass left", copies.solid)
    }

    @Test fun aSlowProcessorOnlyGetsTheNewestPicture() {
        busy = true
        show()
        for (color in listOf(Color.Green, Color.Blue, Color.Cyan, Color.Yellow)) { page = color; pass(200) }
        assertTrue("copies go on", copies.drawn.get() >= 5)
        assertEquals("but only one job waits", 1, waiting.size)
        assertEquals(0, copies.shown.get())
        busy = false
        waiting.removeFirst().run()
        pass(500)
        assertEquals(1, copies.shown.get())
    }

    @Test fun everythingIsGivenBackAndComesBack() {
        show()
        glass = false
        pass(200)
        assertTrue("closed without glass", papers.none { it.open })
        val drawn = copies.drawn.get()
        page = Color.Green
        pass(500)
        assertEquals("nothing to copy", drawn, copies.drawn.get())
        glass = true
        pass(500)
        assertTrue(papers.last().open && copies.drawn.get() > drawn)

        val shown = copies.shown.get()
        rule.runOnIdle { copies.run(false) }
        assertTrue("closed in the background", papers.none { it.open })
        page = Color.Red
        pass(500)
        assertEquals(shown, copies.shown.get())
        rule.runOnIdle { copies.run(true) }
        pass(500)
        assertTrue("up to date again", copies.shown.get() > shown)
        assertEquals(1, papers.count { it.open })
    }

    @Test fun glassOfAnotherSizeGetsAnotherPicture() {
        show()
        for (size in listOf(330.dp, 90.dp, 240.dp)) {
            val shown = copies.shown.get()
            width = size
            pass(500)
            assertTrue("$size", copies.shown.get() > shown)
            assertEquals(1, papers.count { it.open })
        }
        val drawn = copies.drawn.get()
        pass(2000)
        assertEquals(drawn, copies.drawn.get())
    }
}
