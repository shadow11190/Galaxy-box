/*
 * The brightness limits and the tone of adaptive glass follow Liquidum (MIT, Copyright (c) 2026 Mohammed
 * AL-Samarraie), lib/src/tab_bar/appearance.dart and lib/src/bars/page.dart, measured on iOS 26.5.
 * Galaxy box modifications: sampling through a small Compose layer, theme switch, color matrix.
 * See THIRD_PARTY_NOTICES.md.
 */
package dev.galaxy.toolbox.ui

import android.graphics.HardwareRenderer
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.hardware.HardwareBuffer
import android.media.Image
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import androidx.annotation.RequiresApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.geometry.Offset
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.kyant.backdrop.Backdrop
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.roundToInt

/** Brightness that glass adds and passes on: offset + luma * brightness + chroma * (channel - brightness). */
internal data class GlassTone(val offset: Float, val luma: Float, val chroma: Float, val shadow: Float) {
    companion object {
        /** Holds back everything the glass shows, white included. */
        private const val HOLD = .97f

        /** The page is squeezed into a narrower range around its own [brightness], then a thin fill covers it. */
        fun of(dark: Boolean, brightness: Float): GlassTone {
            // Small changes behind the glass must not make it flicker.
            val l = (brightness.coerceIn(0f, 1f) * 32f).roundToInt() / 32f
            val black = (1.032f * l - .15f).coerceIn(.1f, .85f)
            val white = (1.032f * l + .45f).coerceIn(0f, if (dark) .9f else 1.03f)
            val fill = if (dark) (.25f + .367f * l).coerceIn(.25f, .5f) else (.75f - .517f * l).coerceIn(.25f, .6f)
            val keep = (1f - fill) * HOLD
            val depth = if (dark) 0f else if (l > .9f) .05f else .3f
            return GlassTone(offset = black * keep + if (dark) 0f else fill * HOLD, luma = (white - black) * keep, chroma = keep,
                shadow = (if (dark) .381f else .469f) * (.093f + .966f * depth))
        }
    }
}

/**
 * Small glass takes its side from what lies behind it: light glass with dark symbols over a bright page and
 * the reverse over a dark one, whatever the theme says. The theme only decides how early it changes over.
 */
@Stable internal class GlassAppearance(systemDark: Boolean, pageBrightness: Float, val area: SampleArea) {
    var systemDark = systemDark; private set
    var dark by mutableStateOf(systemDark); private set
    var brightness by mutableStateOf(pageBrightness); private set
    /** Where the glass is. Set by the glass surface itself. */
    var coordinates: LayoutCoordinates? = null
    /** What layered glass showed last. It bridges the moment until glass that begins anew at another place has a picture of its own. */
    var last: GlassPicture? = null

    val tone: GlassTone get() = GlassTone.of(dark, brightness)

    fun reset(systemDark: Boolean, pageBrightness: Float) {
        if (systemDark == this.systemDark) return
        this.systemDark = systemDark; dark = systemDark; brightness = pageBrightness
    }
    fun see(value: Float) {
        if (!value.isFinite()) return
        if (abs(value - brightness) >= NOTICEABLE) brightness = value // Every new value redraws the glass.
        val (toDark, toLight) = if (systemDark) .584f to .867f else .210f to .492f
        dark = if (dark) value <= toLight else value < toDark
    }
}

/** The appearance of the glass element around the current content, if it adapts. */
internal val LocalGlassAppearance = staticCompositionLocalOf<GlassAppearance?> { null }
/** The bottom bar's appearance. The page needs it as well, for the fade under the bar. */
internal val LocalBarAppearance = staticCompositionLocalOf<GlassAppearance?> { null }
/** Tokens of the page, for glass whose own content has switched to the other side. */
internal val LocalPageTokens = staticCompositionLocalOf<AppDesignTokens?> { null }
internal val LocalThemeMode = staticCompositionLocalOf { "system" }

/** A bar looks at everything around and below it, other glass only a little past its own edge. */
internal enum class SampleArea { BAR, ELEMENT }

@Composable internal fun rememberGlassAppearance(area: SampleArea): GlassAppearance {
    val tokens = LocalAppDesignTokens.current
    val brightness = brightnessOf(tokens.background)
    val appearance = remember { GlassAppearance(tokens.dark, brightness, area) }
    appearance.reset(tokens.dark, brightness)
    return appearance
}

/** The gray that glass shows over the page behind it. */
@Composable internal fun glassGround(): Float {
    val appearance = LocalGlassAppearance.current
    val tokens = LocalAppDesignTokens.current
    val brightness = appearance?.brightness ?: brightnessOf(tokens.background)
    val tone = appearance?.tone ?: GlassTone.of(tokens.dark, brightness)
    return (tone.offset + tone.luma * brightness).coerceIn(0f, 1f)
}

internal fun brightnessOf(color: Color): Float = .2126f * color.red + .7152f * color.green + .0722f * color.blue

/** Everything inside takes the colors that suit the page behind it. [watch] changes whenever that page may have. */
@Composable internal fun AdaptiveGlass(appearance: GlassAppearance, watch: () -> Any?, content: @Composable () -> Unit) {
    val tier = LocalGlassTier.current
    val backdrop = LocalGlass.current.backdrop
    val page = LocalAppDesignTokens.current
    val themeMode = LocalThemeMode.current
    val adapts = backdrop != null && tier == GlassTier.REFRACTIVE
    // Layered glass knows the page anyway and passes its brightness on itself.
    if (adapts && LocalGlassRenderer.current == GlassRenderer.SHADER && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) WatchBrightness(appearance, backdrop!!, page.background, watch)
    val dark = if (adapts) appearance.dark else page.dark
    GalaxyBoxTheme(dark, LocalAppStyle.current, if (themeMode == "monet") themeMode else if (dark) "dark" else "light") {
        CompositionLocalProvider(LocalGlassAppearance provides appearance.takeIf { adapts }, LocalPageTokens provides page,
            LocalThemeMode provides themeMode, content = content)
    }
}

@RequiresApi(Build.VERSION_CODES.Q)
@Composable private fun WatchBrightness(appearance: GlassAppearance, backdrop: Backdrop, base: Color, watch: () -> Any?) {
    val density = LocalDensity.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val latestWatch by rememberUpdatedState(watch)
    LaunchedEffect(appearance, backdrop, base, density, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var sampler: PageSampler? = null
            try {
                while (true) {
                    val before = latestWatch()
                    delay(SAMPLE_PAUSE)
                    val reader = sampler ?: PageSampler().also { sampler = it }
                    reader.sample(backdrop, appearance, density, base)?.let { appearance.see(it) }
                    // Cards can also change without a scroll, so look again after a while.
                    withTimeoutOrNull(SAMPLE_REST) { snapshotFlow { latestWatch() }.first { it != before } }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Without samples the glass simply keeps the side of the theme.
            } finally {
                sampler?.close()
            }
        }
    }
}

/** The other way to [WatchBrightness]: takes what the copies of the page show, at the same pace. */
@Composable internal fun FollowBrightness(appearance: GlassAppearance, brightness: () -> Float) {
    val latest by rememberUpdatedState(brightness)
    LaunchedEffect(appearance) {
        snapshotFlow { latest() }.collect { appearance.see(it); delay(SAMPLE_PAUSE) }
    }
}

private const val NOTICEABLE = 1f / 48f
private const val SAMPLE_PAUSE = 100L
private const val SAMPLE_REST = 1500L
private const val SAMPLE_TIMEOUT = 500L
private const val SAMPLE_WIDTH = 48
private const val SAMPLE_HEIGHT = 12

/** Takes the tiny copies of the page out of their queue. Must not be the main thread, which may itself wait for the drawing. */
private val copyReader by lazy { Handler(HandlerThread("page-brightness").apply { start() }.looper) }

/**
 * Mean brightness of the page under the glass and a little around it, read from a tiny copy. The copy goes to a
 * buffer that the processor can read, so the main thread only hands it over and never waits for the drawing.
 *
 * While a ripple runs somewhere on the page, the drawing thread repeats the copy for every frame on its own. So each
 * copy is taken out as soon as it arrives: a full queue would stop the drawing of the whole app for seconds.
 */
@RequiresApi(Build.VERSION_CODES.Q)
private class PageSampler {
    private val images = ImageReader.newInstance(SAMPLE_WIDTH, SAMPLE_HEIGHT, PixelFormat.RGBA_8888, 2,
        HardwareBuffer.USAGE_GPU_COLOR_OUTPUT or HardwareBuffer.USAGE_CPU_READ_OFTEN)
    private val seen = Channel<Float>(Channel.CONFLATED)
    private val node = RenderNode("page-brightness").apply { setPosition(0, 0, SAMPLE_WIDTH, SAMPLE_HEIGHT) }
    private val renderer = HardwareRenderer()
    private val scope = CanvasDrawScope()

    init {
        images.setOnImageAvailableListener({ reader -> reader.acquireLatestImage()?.use { seen.trySend(it.brightness()) } }, copyReader)
        renderer.setContentRoot(node)
        renderer.setSurface(images.surface)
    }

    suspend fun sample(backdrop: Backdrop, appearance: GlassAppearance, density: Density, base: Color): Float? {
        val place = appearance.coordinates?.takeIf { it.isAttached && it.size.width > 0 && it.size.height > 0 } ?: return null
        val around = .2f * minOf(place.size.width, place.size.height)
        val glass = place.boundsInRoot()
        val screen = place.findRootCoordinates().size
        val bar = appearance.area == SampleArea.BAR
        val left = if (bar) glass.left else around
        val width = if (bar) screen.width.toFloat() else place.size.width + 2 * around
        val height = if (bar) screen.height - glass.top + around else place.size.height + 2 * around
        if (width <= 0f || height <= 0f) return null
        seen.tryReceive()
        draw(density) {
            drawRect(base)
            scale(SAMPLE_WIDTH / width, SAMPLE_HEIGHT / height, pivot = Offset.Zero) {
                translate(left, around) { with(backdrop) { drawBackdrop(density, place) } }
            }
        }
        return withTimeoutOrNull(SAMPLE_TIMEOUT) { seen.receive() }
    }

    private fun draw(density: Density, content: DrawScope.() -> Unit) {
        val canvas = node.beginRecording(SAMPLE_WIDTH, SAMPLE_HEIGHT)
        try {
            scope.draw(density, LayoutDirection.Ltr, Canvas(canvas), Size(SAMPLE_WIDTH.toFloat(), SAMPLE_HEIGHT.toFloat()), content)
        } finally {
            node.endRecording()
        }
        renderer.createRenderRequest().setWaitForPresent(false).syncAndDraw()
    }

    private fun Image.brightness(): Float {
        val plane = planes[0]
        val bytes = plane.buffer
        var sum = 0f
        for (y in 0 until height) for (x in 0 until width) {
            val at = y * plane.rowStride + x * plane.pixelStride
            sum += .2126f * (bytes.get(at).toInt() and 255) + .7152f * (bytes.get(at + 1).toInt() and 255) + .0722f * (bytes.get(at + 2).toInt() and 255)
        }
        return sum / 255f / (width * height)
    }

    fun close() {
        renderer.destroy()
        node.discardDisplayList()
        copyReader.post { images.close() } // Not while a copy is being read.
    }
}
/** Color that the page fades to under the bottom bar: the page's own, or a touch of black over dark pictures. */
@Composable internal fun navigationEdgeColor(): State<Color> {
    val tokens = LocalPageTokens.current ?: LocalAppDesignTokens.current
    val seen = LocalBarAppearance.current
    val target = when {
        seen == null -> tokens.navigationScrim
        !tokens.dark -> if (seen.brightness >= .675f) tokens.navigationScrim else tokens.navigationShade
        seen.brightness < .35f -> tokens.navigationScrim
        seen.brightness < .85f -> tokens.navigationScrim.copy(alpha = .6f)
        else -> tokens.navigationScrim.copy(alpha = .3f)
    }
    return animateColorAsState(target, spring(1f, 158f), label = "navigation-edge")
}
