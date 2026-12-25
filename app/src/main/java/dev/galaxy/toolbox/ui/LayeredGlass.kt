package dev.galaxy.toolbox.ui

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * The material of [glassSurface] without shaders: the page behind it comes blurred and bent from [GlassCopies]. The tone is
 * applied while drawing, so it can change on every frame. [rim] is only for the plain surface after a failure.
 */
@Composable internal fun Modifier.layeredGlass(shape: Shape, backdrop: Backdrop, base: Color, tone: () -> FloatArray, shade: () -> Float,
    rim: Brush, layer: (GraphicsLayerScope.() -> Unit)?, record: LayerBackdrop?, glow: (DrawScope.() -> Unit)?): Modifier {
    val tokens = LocalAppDesignTokens.current
    val appearance = LocalGlassAppearance.current
    val look = with(LocalDensity.current) {
        val blur = tokens.glassLensBlur.toPx()
        GlassLook(blur, blurSpread(blur) / 2f, tokens.glassLensEdge, tokens.glassLensReach, minOf(1f, FINE / density))
    }
    val piece = rememberGlassPiece(backdrop, base, layer, appearance?.area, look)
    if (appearance != null) FollowBrightness(appearance) { piece.brightness }
    return onGloballyPositioned { piece.rest = it }
        .then(if (layer != null) Modifier.graphicsLayer(layer) else Modifier)
        .drawWithCache {
            val shadow = CapsuleShadow.outer(size, tokens.glassShadowRadius.toPx(), tokens.glassShadowDrop.toPx(), tokens.glassShadow.copy(alpha = 1f))
            val light = CapsuleLight(size, tokens.glassEdgeWidth.toPx(), tokens.glassEdgeLight, tokens.glassEdgeFalloff)
            onDrawWithContent {
                shadow?.draw(this, shade())
                drawContent()
                if (!piece.failed) light.draw(this, 1f, tokens.glassEdgeBlend)
            }
        }
        .graphicsLayer { clip = true; this.shape = shape }
        .then(if (record != null) Modifier.layerBackdrop(record) else Modifier)
        .onGloballyPositioned { piece.moving = it }
        .drawBehind {
            if (piece.failed) {
                drawRect(tokens.cardSurface)
                // Only the inner half stays visible, because the surface is clipped to its shape.
                drawOutline(shape.createOutline(size, layoutDirection, this), rim, style = Stroke(tokens.glassHighlightWidth.toPx() * 2f))
            } else {
                val filter = ColorFilter.colorMatrix(ColorMatrix(tone()))
                val picture = piece.current()?.also { appearance?.last = it } ?: appearance?.last?.takeIf { it.cut.height == size.height.roundToInt() }
                if (picture == null) drawRect(base.copy(alpha = 1f), colorFilter = filter)
                else { fill(picture.softImage, filter); picture.edgeImage?.let { fill(it, filter) } }
            }
            glow?.invoke(this)
        }
}

/** [glassSheet] without shaders. The page behind stays in place while the sheet slides in, between two copies as well. */
@Composable internal fun Modifier.layeredSheet(shape: Shape, backdrop: Backdrop, tint: Color): Modifier {
    val tokens = LocalAppDesignTokens.current
    val base = (LocalPageTokens.current ?: tokens).background
    val look = with(LocalDensity.current) { GlassLook(tokens.sheetBlur.toPx(), SHEET_REDUCTION * density) }
    val piece = rememberGlassPiece(backdrop, base, null, null, look)
    var place by remember { mutableStateOf(Offset.Zero) }
    return onGloballyPositioned { piece.rest = it; piece.moving = it; place = it.positionInRoot() }.drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val cover = ColorFilter.tint(tint, BlendMode.SrcOver)
        onDrawBehind {
            val picture = piece.current()
            when {
                piece.failed -> drawOutline(outline, tint.copy(alpha = 1f))
                picture == null -> drawOutline(outline, tint.compositeOver(base.copy(alpha = 1f)))
                else -> drawOutline(outline, picture.brush(picture.origin - place), colorFilter = cover)
            }
        }
    }
}

/** Registers a piece of glass for the copies of its window, or of its own if the window has none. */
@Composable private fun rememberGlassPiece(backdrop: Backdrop, base: Color, layer: (GraphicsLayerScope.() -> Unit)?, area: SampleArea?,
    look: GlassLook): GlassPiece {
    val copies = LocalGlassCopies.current ?: rememberGlassCopies()
    val density = LocalDensity.current
    val piece = remember(copies, backdrop, density, area, look) { GlassPiece(backdrop, density, area, look) }
    SideEffect { piece.layer = layer; piece.base = base }
    DisposableEffect(copies, piece) {
        copies.add(piece)
        onDispose { copies.remove(piece) }
    }
    return piece
}

/** Detail of the bent edge in pixels per dp. More would not be seen behind the blur. */
private const val FINE = 2f
/** The blur of a sheet is so wide that one pixel of its copy can stand for this many dp. */
private const val SHEET_REDUCTION = 3f

private fun DrawScope.fill(image: ImageBitmap, filter: ColorFilter?) = drawImage(image, IntOffset.Zero, IntSize(image.width, image.height),
    IntOffset.Zero, IntSize(size.width.roundToInt(), size.height.roundToInt()), colorFilter = filter)

/** The blurred page as a color for shapes of any kind, [shift] px away from its place. A new one for every picture, because the pixels change. */
private fun GlassPicture.brush(shift: Offset): Brush = object : ShaderBrush() {
    override fun createShader(size: Size): Shader = BitmapShader(soft, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
        setLocalMatrix(Matrix().apply { setScale(cut.width.toFloat() / cut.smallWidth, cut.height.toFloat() / cut.smallHeight); postTranslate(shift.x, shift.y) })
    }
}

/**
 * A soft shadow as a small picture that is drawn larger. It is made once for each size and without the graphics processor,
 * because Android 8 has no soft edges there.
 */
internal class CapsuleShadow private constructor(private val image: ImageBitmap, private val at: Offset, private val scale: Float) {
    fun draw(scope: DrawScope, strength: Float) = with(scope) {
        if (strength > 0f) drawImage(image, IntOffset.Zero, IntSize(image.width, image.height), IntOffset(at.x.roundToInt(), at.y.roundToInt()),
            IntSize((image.width * scale).roundToInt(), (image.height * scale).roundToInt()), alpha = strength.coerceAtMost(1f))
    }

    companion object {
        /** Around the glass and [drop] px lower. */
        fun outer(size: Size, radius: Float, drop: Float, color: Color) = make(size, radius, color, 3f * blurSpread(radius), drop) { shape, scale ->
            shape.capsule(size, scale, drop)
        }

        /** Within the glass, along the edge that a shape [drop] px lower leaves free. */
        fun inner(size: Size, radius: Float, drop: Float, color: Color) = make(size, radius, color, 0f, 0f) { shape, scale ->
            shape.capsule(size, scale, 0f)
            shape.op(Path().apply { capsule(size, scale, drop) }, Path.Op.DIFFERENCE)
        }

        private fun Path.capsule(size: Size, scale: Float, drop: Float) {
            val round = size.minDimension / 2f / scale
            addRoundRect(0f, drop / scale, size.width / scale, (size.height + drop) / scale, round, round, Path.Direction.CW)
        }

        private fun make(size: Size, radius: Float, color: Color, around: Float, drop: Float, shape: (Path, Float) -> Unit): CapsuleShadow? {
            if (size.minDimension < 1f || radius <= 0f || color.alpha <= 0f) return null
            val spread = blurSpread(radius)
            val scale = maxOf(1f, spread / 3f)
            val margin = ceil(around / scale)
            val bitmap = Bitmap.createBitmap(ceil(size.width / scale + 2 * margin).toInt(), ceil((size.height + drop) / scale + 2 * margin).toInt(), Bitmap.Config.ARGB_8888)
            val path = Path().also { shape(it, scale) }
            val canvas = android.graphics.Canvas(bitmap)
            canvas.translate(margin, margin)
            canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color.toArgb()
                val small = (spread / scale - .5f) / .57735f
                if (small > 0f) maskFilter = BlurMaskFilter(small, BlurMaskFilter.Blur.NORMAL)
            })
            return CapsuleShadow(bitmap.asImageBitmap(), Offset(-margin * scale, -margin * scale), scale)
        }
    }
}

/**
 * Light along the edge of a capsule, brightest where the edge faces the light from the upper left and on the opposite corner.
 * It runs around the two round ends and keeps its strength between them.
 */
internal class CapsuleLight(private val size: Size, width: Float, color: Color, falloff: Float) {
    private val upright = size.height > size.width
    private val round = size.minDimension / 2f
    private val line = ceil(minOf(width, round)).coerceAtLeast(1f)
    private val straight = SolidColor(color.copy(alpha = color.alpha * strength(PI.toFloat() / 2f, falloff)))
    private val first = sweep(Offset(round, round), color, falloff)
    private val second = sweep(Offset(size.width - round, size.height - round), color, falloff)

    fun draw(scope: DrawScope, strength: Float, blendMode: BlendMode) {
        if (strength <= 0f || size.minDimension < 2f) return
        val from = ceil(round)
        val to = maxOf(floor((if (upright) size.height else size.width) - round), from)
        // The three parts meet at whole pixels, so there is no seam.
        part(scope, 0f, from, first, strength, blendMode)
        part(scope, from, to, straight, strength, blendMode)
        part(scope, to, if (upright) size.height else size.width, second, strength, blendMode)
    }

    private fun part(scope: DrawScope, from: Float, to: Float, brush: Brush, strength: Float, blendMode: BlendMode) = with(scope) {
        if (to > from) clipRect(if (upright) 0f else from, if (upright) from else 0f, if (upright) size.width else to, if (upright) to else size.height) {
            drawRoundRect(brush, Offset(line / 2f, line / 2f), Size(size.width - line, size.height - line), CornerRadius(round - line / 2f),
                alpha = strength, style = Stroke(line), blendMode = blendMode)
        }
    }

    companion object {
        /** [angle] says where the edge looks: 0 to the right, a quarter turn to the bottom. */
        fun strength(angle: Float, falloff: Float): Float = abs(cos(angle - PI.toFloat() / 4f)).pow(falloff)

        private fun sweep(center: Offset, color: Color, falloff: Float): Brush = Brush.sweepGradient(*Array(STEPS + 1) {
            val share = it.toFloat() / STEPS
            share to color.copy(alpha = color.alpha * strength(share * 2f * PI.toFloat(), falloff))
        }, center = center)

        private const val STEPS = 48
    }
}
