package dev.galaxy.toolbox.ui

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * Glass for the cards of a page. There may be a dozen of them on the screen and they move with every scroll, so they do not
 * sample the window like the floating glass does. All share one small picture of the background, blurred and toned once,
 * and each card shows the part of it that lies behind it. That works in the same way on every Android version.
 */

/** Glass for the cards inside, or null where cards are plain surfaces. */
internal val LocalCardGlass = staticCompositionLocalOf<CardGlass?> { null }

/** Inside a card of glass: the least readable [shade] that its text may stand on, and the tokens of the [page] around it. */
@Immutable internal data class CardGround(val shade: Color, val page: AppDesignTokens)
internal val LocalCardGround = staticCompositionLocalOf<CardGround?> { null }

/** The background as the cards show it, many times smaller than the window. */
internal class CardPicture(val bitmap: Bitmap)

@Stable internal class CardGlass(plain: Color) {
    /** Null without a background picture, and until the first one is ready. Then the glass has the color [plain]. */
    var picture by mutableStateOf<CardPicture?>(null, referentialEqualityPolicy()); private set
    var plain by mutableStateOf(plain); private set
    var shade by mutableStateOf(plain); private set
    /** What the picture covers. */
    internal var area: LayoutCoordinates? = null
    internal var size by mutableStateOf(IntSize.Zero)

    fun show(picture: CardPicture?, plain: Color, shade: Color) { this.picture = picture; this.plain = plain; this.shade = shade }

    private var begun = plain
    /** Another theme. Text changes its color at once, so it must not stand on the picture made for the theme before. */
    fun begin(plain: Color) { if (plain != begun) { begun = plain; show(null, plain, plain) } }

    /** Lays [picture] over the whole [area], as seen from [place] in it. A window that has just changed its size stretches the picture it still has. */
    fun align(matrix: Matrix, picture: CardPicture, place: Offset) {
        matrix.setScale(size.width.toFloat() / picture.bitmap.width, size.height.toFloat() / picture.bitmap.height)
        matrix.postTranslate(-place.x, -place.y)
    }

    /** Place of a card within the picture. */
    fun placeOf(card: LayoutCoordinates): Offset = area?.takeIf { it.isAttached }?.localPositionOf(card, Offset.Zero) ?: card.positionInRoot()
}

/** Everything that decides how the background looks through the cards. */
private data class CardOrder(val preset: BackgroundPreset?, val media: BackgroundMedia?, val size: IntSize, val page: Color, val tone: CardTone, val blur: Float, val density: Float)

/** Glass for the cards over a background with this picture. Its place has to be marked with [cardGlassArea]. */
@Composable internal fun rememberCardGlass(preset: BackgroundPreset?, media: BackgroundMedia?): CardGlass {
    val tokens = LocalAppDesignTokens.current
    val density = LocalDensity.current.density
    val tone = remember(tokens) { CardTone(tokens.dark, tokens.cardSurface, tokens.cardGlassShade, tokens.cardGlassClear) }
    val page = tokens.background.copy(alpha = 1f)
    val glass = remember { CardGlass(tone.over(page)) }
    glass.begin(tone.over(page))
    val order by rememberUpdatedState(CardOrder(preset, media, glass.size, page, tone, tokens.cardGlassBlur.value * density, density))
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(glass, lifecycle) {
        val lab = CardLab()
        // The newest order comes next, whatever has been asked for meanwhile.
        snapshotFlow { order }.collect { now ->
            val plain = now.tone.over(now.page)
            fun show(made: Pair<CardPicture, Color>) { if (order.tone == now.tone && order.page == now.page) glass.show(made.first, plain, made.second) }
            if (now.preset == null || now.media == null || now.size.width <= 0 || now.size.height <= 0) return@collect glass.show(null, plain, plain)
            try {
                if (now.media.movie == null) show(withContext(Dispatchers.Default) { lab.draw(now); lab.develop(now) })
                else while (currentCoroutineContext().isActive && order == now) {
                    lab.draw(now) // Here, because the background draws the same film on this thread.
                    show(withContext(Dispatchers.Default) { lab.develop(now) })
                    // The film rests while the window does. Only another order does not wait for that.
                    val other = snapshotFlow { order }.filter { it != now }
                    if (withTimeoutOrNull(FILM_PAUSE) { other.first() } == null)
                        merge(other, lifecycle.currentStateFlow.filter { it.isAtLeast(Lifecycle.State.RESUMED) }).first()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (problem: Throwable) { // Also too little memory. The cards stay plain then.
                Log.w("CardGlass", "no picture of the background", problem)
                glass.show(null, plain, plain)
            }
        }
    }
    return glass
}

private const val FILM_PAUSE = 100L

/** Marks what the picture behind the cards covers. */
internal fun Modifier.cardGlassArea(glass: CardGlass?): Modifier = if (glass == null) this else onGloballyPositioned { glass.area = it; glass.size = it.size }

/**
 * How a card changes the background behind it. Dark glass adds a share of the background to its own dark, light glass takes
 * a share of the background's darkness from its own light. The share is [clear] at most, and as large as it can be without
 * any part getting past the [limit], where text would no longer be readable.
 */
internal data class CardTone(val dark: Boolean, val card: Color, val limit: Float, val clear: Float) {
    /** In the dark a little darker than the usual card, because whatever lies behind it adds to it. */
    private val own = if (dark) card.brighter(OWN) else card
    private val room = if (dark) (limit - brightnessOf(own)).coerceAtLeast(0f) else (brightnessOf(own) - limit).coerceAtLeast(0f)

    /** [farthest] is the brightness that differs most from the theme: the brightest one in the dark, the darkest one in the light. */
    fun share(farthest: Float): Float = minOf(clear, room / (if (dark) farthest else 1f - farthest).coerceAtLeast(.01f))

    /** One channel of the result, 0 to 1. [luma] is the brightness of the pixel. */
    fun mix(own: Float, channel: Float, luma: Float, share: Float): Float =
        (own + share * (luma - (if (dark) 0f else 1f) + CHROMA * (channel - luma))).coerceIn(0f, 1f)

    fun over(color: Color): Color {
        val luma = brightnessOf(color)
        val share = share(luma)
        return Color(mix(own.red, color.red, luma, share), mix(own.green, color.green, luma, share), mix(own.blue, color.blue, luma, share))
    }

    fun apply(pixels: IntArray, count: Int, share: Float) {
        val red = own.red; val green = own.green; val blue = own.blue
        for (i in 0 until count) {
            val c = pixels[i]
            val r = (c shr 16 and 255) / 255f; val g = (c shr 8 and 255) / 255f; val b = (c and 255) / 255f
            val luma = .2126f * r + .7152f * g + .0722f * b
            pixels[i] = (255 shl 24) or ((mix(red, r, luma, share) * 255f).roundToInt() shl 16) or
                ((mix(green, g, luma, share) * 255f).roundToInt() shl 8) or (mix(blue, b, luma, share) * 255f).roundToInt()
        }
    }

    private companion object {
        const val OWN = .9f
        /** The colors get through more strongly than the brightness, as in the glass of the bars. */
        const val CHROMA = 1.6f
        fun Color.brighter(factor: Float) = Color(red * factor, green * factor, blue * factor)
    }
}

/** Makes the picture behind the cards. Keeps its arrays, because a film needs a new one again and again. */
private class CardLab {
    private var sheet: Bitmap? = null
    private var blur: SmallBlur? = null
    private var blurKey: Triple<Int, Int, Float>? = null
    private var pixels = IntArray(0)
    private var soft = IntArray(0)

    /** One pixel stands for this many px of the window. The blur is several pixels wide, so nobody can count them. */
    private fun spread(order: CardOrder): Float {
        val own = blurSpread(order.blur)
        val chosen = blurSpread(order.preset!!.blur * order.density)
        return sqrt(own * own + chosen * chosen)
    }
    private fun reduction(order: CardOrder) = (spread(order) / SPREAD).coerceAtLeast(1f)
    private fun width(order: CardOrder) = (order.size.width / reduction(order)).roundToInt().coerceAtLeast(2)
    private fun height(order: CardOrder) = (order.size.height / reduction(order)).roundToInt().coerceAtLeast(2)

    /** Larger than needed, because a photo that shrinks to so few pixels at once would keep only some of its own. */
    fun draw(order: CardOrder) {
        val more = if (order.media!!.movie == null) 4 else 2
        val width = width(order) * more; val height = height(order) * more
        val target = sheet?.takeIf { it.width == width && it.height == height } ?: Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { sheet = it }
        val canvas = Canvas(target)
        canvas.scale(width.toFloat() / order.size.width, height.toFloat() / order.size.height)
        drawBackground(canvas, order.media, order.preset!!, order.page, order.tone.dark, order.size.width.toFloat(), order.size.height.toFloat())
    }

    fun develop(order: CardOrder): Pair<CardPicture, Color> {
        val width = width(order); val height = height(order)
        var small = sheet!!
        while (small.width > width) small = Bitmap.createScaledBitmap(small, small.width / 2, small.height / 2, true)
        val count = width * height
        if (pixels.size != count) { pixels = IntArray(count); soft = IntArray(count) }
        small.getPixels(pixels, 0, width, 0, 0, width, height)
        val spread = spread(order) / reduction(order)
        val key = Triple(width, height, spread)
        val blur = blur?.takeIf { blurKey == key } ?: SmallBlur(width, height, spread).also { blur = it; blurKey = key }
        blur.apply(pixels, 0, width, soft)
        val dark = order.tone.dark
        // A film may become brighter later on. Its glass must not pump, so it is ready for everything from the start.
        val film = order.media!!.movie != null
        val veil = backgroundVeil(order.preset!!, dark)
        val bound = brightnessOf(order.page) * veil + (1f - veil) * if (dark) order.preset.brightness.coerceAtMost(1f) else 0f
        val farthest = if (film) bound else farthest(soft, count, dark).let { brightnessOf(Color(soft[it])) }
        order.tone.apply(soft, count, order.tone.share(farthest))
        val shade = if (film) order.tone.limit.let { Color(it, it, it) } else Color(soft[farthest(soft, count, dark)])
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.setPixels(soft, 0, width, 0, 0, width, height)
        return CardPicture(bitmap) to shade
    }

    /** Place of the brightest pixel in the [dark] theme, otherwise of the darkest one, weighed about as the eye does it. */
    private fun farthest(pixels: IntArray, count: Int, dark: Boolean): Int {
        var found = 0
        var most = Int.MIN_VALUE
        for (i in 0 until count) {
            val c = pixels[i]
            val r = c shr 16 and 255; val g = c shr 8 and 255; val b = c and 255
            val light = 213 * r * r + 715 * g * g + 72 * b * b
            val far = if (dark) light else -light
            if (far > most) { most = far; found = i }
        }
        return found
    }

    private companion object { const val SPREAD = 2.5f }
}

/** One ring of the bent edge of a card: [depth] px inside its outline, [width] px wide, showing what lies [shift] px further in. */
internal class CardRing(val depth: Float, val width: Float, val shift: Float)

/** The bend in steps that nobody can tell apart behind the blur. Each ring reaches a little under the next one. */
internal fun cardRings(edge: Float, reach: Float, step: Float): List<CardRing> {
    val rings = lensRings(edge * 2f, edge, reach, 0f, 1f, step).dropLast(1)
    return rings.mapIndexed { i, ring ->
        val end = rings.getOrNull(i + 1)?.depth ?: edge
        CardRing((ring.depth + end + 1f) / 2f, end - ring.depth + 1f, ring.green)
    }
}

/** The surface of a card of glass: the background behind it, bent along the edge, and the light on its rim. */
@Composable internal fun Modifier.cardGlass(glass: CardGlass, radius: Dp): Modifier {
    val tokens = LocalCardGround.current?.page ?: LocalAppDesignTokens.current
    val shape = remember(radius) { GalaxySquircleShape(radius) }
    var place by remember { mutableStateOf(Offset.Zero) }
    // A layer of its own, so that only the surface is drawn anew while the page scrolls, not what stands on it.
    return onGloballyPositioned { place = glass.placeOf(it) }.graphicsLayer { }.drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val path = (outline as Outline.Generic).path.asAndroidPath()
        val line = tokens.glassEdgeWidth.toPx().coerceAtLeast(1f)
        val rim = shape.createOutline(Size((size.width - line).coerceAtLeast(1f), (size.height - line).coerceAtLeast(1f)), layoutDirection, this)
        val light = cardLight(size, radius.toPx(), tokens.cardGlassLight, tokens.glassEdgeFalloff)
        val edge = minOf(tokens.cardGlassEdge.toPx(), size.minDimension / 4f)
        val rings = cardRings(edge, minOf(tokens.cardGlassReach.toPx(), size.minDimension / 4f), tokens.cardGlassStep.toPx())
        val corner = minOf(radius.toPx(), size.minDimension / 2f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val matrix = Matrix()
        val box = RectF()
        var shown: CardPicture? = null
        var shader: BitmapShader? = null
        onDrawBehind {
            val picture = glass.picture
            if (picture == null) drawOutline(outline, glass.plain) else drawIntoCanvas { canvas ->
                if (picture !== shown) { shown = picture; shader = BitmapShader(picture.bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
                val native = canvas.nativeCanvas
                fun look(shift: Float) {
                    glass.align(matrix, picture, place)
                    // Larger around the middle: at every edge the picture comes from that much further in.
                    if (shift > 0f) matrix.postScale(1f / (1f - 2f * shift / size.width), 1f / (1f - 2f * shift / size.height), size.width / 2f, size.height / 2f)
                    shader!!.setLocalMatrix(matrix)
                    paint.shader = shader
                }
                paint.style = Paint.Style.FILL
                look(0f)
                native.drawPath(path, paint)
                paint.style = Paint.Style.STROKE
                rings.forEach { ring ->
                    look(ring.shift)
                    paint.strokeWidth = ring.width
                    box.set(ring.depth, ring.depth, size.width - ring.depth, size.height - ring.depth)
                    val round = (corner - ring.depth).coerceAtLeast(0f)
                    native.drawRoundRect(box, round, round, paint)
                }
            }
            inset(line / 2f) { drawOutline(rim, light, style = Stroke(line), blendMode = tokens.glassEdgeBlend) }
        }
    }
}

/** The surface of a card for a lens on it, which stands at [place] of the background. More than the lens itself, because it may look outward. */
internal fun DrawScope.drawCard(glass: CardGlass, place: Offset) {
    val picture = glass.picture
    val from = Offset(-size.width / 2f, -size.height / 2f)
    if (picture == null) drawRect(glass.plain, from, size * 2f)
    else drawRect(object : ShaderBrush() {
        override fun createShader(size: Size): Shader = BitmapShader(picture.bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            .apply { setLocalMatrix(Matrix().also { glass.align(it, picture, place) }) }
    }, from, size * 2f)
}

/**
 * Light along the edge of a card, brightest where the edge faces the upper left and on the opposite corner. Seen from the
 * middle every direction meets the edge once, so one gradient that turns around the middle is enough for all of it.
 */
private fun cardLight(size: Size, radius: Float, color: Color, falloff: Float): Brush {
    val halfWidth = size.width / 2f; val halfHeight = size.height / 2f
    val round = minOf(radius, halfWidth, halfHeight)
    val stops = ArrayList<Pair<Float, Color>>()
    fun add(share: Float, normal: Float) { stops += share to color.copy(alpha = color.alpha * CapsuleLight.strength(normal, falloff)) }
    add(0f, 0f)
    for (corner in 0 until 4) for (step in 0..CORNER_STEPS) {
        val normal = (corner + step.toFloat() / CORNER_STEPS) * PI.toFloat() / 2f
        val x = (if (corner == 0 || corner == 3) 1f else -1f) * (halfWidth - round) + round * cos(normal)
        val y = (if (corner < 2) 1f else -1f) * (halfHeight - round) + round * sin(normal)
        val angle = atan2(y, x) / (2f * PI.toFloat())
        add((if (angle < 0f) angle + 1f else angle).coerceAtLeast(stops.last().first), normal)
    }
    add(1f, 0f)
    return Brush.sweepGradient(*stops.toTypedArray(), center = Offset(halfWidth, halfHeight))
}
private const val CORNER_STEPS = 6

/**
 * The content of every card. On [glass], surfaces within it are glass as well, and colored text keeps its distance to the
 * brightest part behind it. The content stays the same one when the glass is switched on or off.
 */
@Composable internal fun CardContent(glass: CardGlass?, content: @Composable () -> Unit) {
    val around = LocalCardGround.current
    val tokens = LocalAppDesignTokens.current
    val page = around?.page ?: tokens
    val shade = glass?.shade
    val ground = remember(shade, page, around) {
        // A film may turn as bright as the limit, a picture only as bright as it is.
        if (shade == null) around else CardGround(if (page.dark) page.cardGlassInset.compositeOver(shade) else shade, page)
    }
    val within = remember(shade == null, page, tokens) { if (shade == null) tokens else page.copy(insetSurface = page.cardGlassInset) }
    CompositionLocalProvider(LocalCardGround provides ground, LocalAppDesignTokens provides within, content = content)
}
/** Sheets and dialogs opened from a card: they lie over the page, so their cards are plain again. */
@Composable internal fun PlainCards(content: @Composable () -> Unit) {
    val page = LocalCardGround.current?.page ?: LocalAppDesignTokens.current
    CompositionLocalProvider(LocalCardGlass provides null, LocalCardGround provides null, LocalAppDesignTokens provides page, content = content)
}
