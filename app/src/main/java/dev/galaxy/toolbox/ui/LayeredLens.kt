package dev.galaxy.toolbox.ui

import android.util.Log
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.withSaveLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import com.kyant.backdrop.Backdrop
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * [glassLens] without shaders. The page and the [signs] on it are kept in layers of the graphics processor and drawn once for each
 * ring of the lens, a little larger or smaller every time (see [lensRings]). So the lens is sharp and never behind the finger. It splits
 * the light by doing that for red, green and blue on their own; the signs lie right over the glass in each of them.
 */
@Composable internal fun Modifier.layeredLens(source: Backdrop, signs: Backdrop?, amount: () -> Float, edge: Dp, reach: Dp,
    layer: GraphicsLayerScope.() -> Unit, surface: DrawScope.(Float) -> Unit): Modifier {
    val tokens = LocalAppDesignTokens.current
    val onFailure = LocalGlass.current.onFailure
    val pagePart = rememberGraphicsLayer()
    val signPart = rememberGraphicsLayer()
    val colorParts = List(3) { rememberGraphicsLayer() }
    val density = LocalDensity.current
    val lens = remember(pagePart, signPart, density) { LensLayers(pagePart, signPart, colorParts, density) }
    SideEffect { lens.onFailure = onFailure }
    return graphicsLayer(layer)
        .drawWithCache {
            val shadow = CapsuleShadow.outer(size, tokens.lensShadowRadius.toPx(), tokens.lensShadowDrop.toPx(), tokens.lensShadow)
            val light = CapsuleLight(size, tokens.glassEdgeWidth.toPx(), tokens.glassEdgeLight, tokens.glassEdgeFalloff)
            onDrawWithContent {
                val strength = material(amount())
                shadow?.draw(this, strength)
                drawContent()
                light.draw(this, strength, tokens.glassEdgeBlend)
            }
        }
        .graphicsLayer { clip = true; shape = RoundedCornerShape(50) }
        .onGloballyPositioned { lens.place = it }
        .drawWithCache {
            val depth = CapsuleShadow.inner(size, tokens.lensInnerShadowRadius.toPx(), tokens.lensShadowDrop.toPx(), tokens.lensInnerShadow)
            onDrawBehind {
                val raised = amount()
                val strength = material(raised)
                val fringe = tokens.lensFringe.toPx()
                val outward = maxOf(-reach.toPx(), 0f)
                val fringeDepth = tokens.lensFringeDepth.toPx()
                lens.draw(this, source, signs, layer, margin = ceil(outward + fringe / 2f).toInt(), signMargin = ceil(fringe / 2f).toInt(),
                    page = LensBend(edge.toPx() * strength, reach.toPx() * raised, fringe * strength, fringeDepth),
                    sign = LensBend(tokens.lensEdge.toPx() * strength, tokens.lensReach.toPx() * raised, fringe * strength, fringeDepth),
                    raised = raised, surface = surface)
                depth?.draw(this, strength)
            }
        }
}

/** A bend as [glassBend] understands it. */
private data class LensBend(val edge: Float, val reach: Float, val fringe: Float, val fringeDepth: Float)

/** What a lens shows: [page] and [signs] as they are, and [colors] with the bent red, green and blue part of both. */
private class LensLayers(private val page: GraphicsLayer, private val signs: GraphicsLayer, private val colors: List<GraphicsLayer>, private val screen: Density) {
    /** Every new place needs a new drawing, also of an unchanged lens. */
    var place by mutableStateOf<LayoutCoordinates?>(null, neverEqualPolicy())
    var onFailure: () -> Unit = {}
    private var failed = false
    private var bent: List<Any?>? = null

    init {
        (colors + page + signs).forEach { it.compositingStrategy = CompositingStrategy.Offscreen }
        colors.forEachIndexed { index, color -> color.colorFilter = ONLY[index]; color.blendMode = BlendMode.Plus }
    }

    fun draw(scope: DrawScope, source: Backdrop, signSource: Backdrop?, layer: GraphicsLayerScope.() -> Unit, margin: Int, signMargin: Int,
        page: LensBend, sign: LensBend, raised: Float, surface: DrawScope.(Float) -> Unit) = with(scope) {
        val place = place?.takeIf { it.isAttached } ?: return@with
        val bends = !failed && page.edge >= 1f
        try {
            keep(this@LensLayers.page, source, place, layer, margin)
            if (signSource != null) keep(signs, signSource, place, layer, signMargin)
            val now = listOf(size, page, sign, raised, surface, signSource != null)
            // While a finished lens is only moved, its rings stay as they are and show the new page.
            if (bends && now != bent) {
                bent = null
                val base = lensRings(size.minDimension / 2f, page.edge, page.reach, page.fringe, page.fringeDepth, stepFor(page)).map { it to clip(it) }
                val over = if (signSource == null) emptyList()
                    else lensRings(size.minDimension / 2f, sign.edge, sign.reach, sign.fringe, sign.fringeDepth, stepFor(sign)).map { it to clip(it) }
                colors.forEachIndexed { index, color ->
                    color.record(screen, layoutDirection, IntSize(size.width.roundToInt(), size.height.roundToInt())) {
                        rings(this@LensLayers.page, margin, base, index)
                        surface(raised)
                        // On a surface of their own, because the signs are mostly empty: there each ring has to replace what the one around it left.
                        if (over.isNotEmpty()) drawContext.canvas.withSaveLayer(Rect(Offset.Zero, size), Paint()) { rings(signs, signMargin, over, index, replace = true) }
                    }
                }
                bent = now
            }
        } catch (problem: Exception) {
            Log.w("LayeredLens", "the lens does not bend", problem)
            if (!failed) { failed = true; onFailure() }
        }
        // The three colors add up on an empty layer.
        if (bends && !failed) drawContext.canvas.withSaveLayer(Rect(Offset.Zero, size), Paint()) { colors.forEach { drawLayer(it) } }
        else {
            // An exact copy of what lies below. So the lens appears and disappears unnoticed.
            translate(-margin.toFloat(), -margin.toFloat()) { drawLayer(this@LensLayers.page) }
            surface(raised)
            if (signSource != null) translate(-signMargin.toFloat(), -signMargin.toFloat()) { drawLayer(signs) }
        }
    }

    /** Draws [source] into [target], with [margin] px more on every side for a lens that looks outward. Its size stays that of the lens. */
    private fun DrawScope.keep(target: GraphicsLayer, source: Backdrop, place: LayoutCoordinates, layer: GraphicsLayerScope.() -> Unit, margin: Int) =
        target.record(screen, layoutDirection, IntSize(size.width.roundToInt() + 2 * margin, size.height.roundToInt() + 2 * margin)) {
            inset(margin.toFloat()) { with(source) { drawBackdrop(screen, place, layer) } }
        }

    private fun DrawScope.clip(ring: LensRing): Path? = if (ring.depth <= 0f) null else Path().apply {
        addRoundRect(RoundRect(Rect(ring.depth, ring.depth, size.width - ring.depth, size.height - ring.depth), CornerRadius(size.minDimension / 2f - ring.depth)))
    }

    private fun DrawScope.rings(picture: GraphicsLayer, margin: Int, rings: List<Pair<LensRing, Path?>>, color: Int, replace: Boolean = false) {
        for ((ring, clip) in rings) {
            val pull = when (color) { 0 -> ring.red; 1 -> ring.green; else -> ring.blue }
            // The whole ring looks further in, by its rim: the picture grows around the middle of the lens.
            val growX = 1f / (1f - pull / (size.width / 2f - ring.middle)).coerceAtLeast(.02f)
            val growY = 1f / (1f - pull / (size.height / 2f - ring.middle)).coerceAtLeast(.02f)
            val show: DrawScope.() -> Unit = { scale(growX, growY) { translate(-margin.toFloat(), -margin.toFloat()) { drawLayer(picture) } } }
            if (clip == null) show() else clipPath(clip) { if (replace) drawRect(Color.Transparent, blendMode = BlendMode.Clear); show() }
        }
    }

    /** Steps of one pixel cannot be told from a smooth bend. A strong bend on a fine screen may take slightly larger ones. */
    private fun stepFor(bend: LensBend) = maxOf(1f, abs(bend.reach) / 40f)

    private companion object {
        val ONLY = List(3) { color -> ColorFilter.colorMatrix(ColorMatrix(FloatArray(20).also { it[color * 5 + color] = 1f; it[18] = 1f })) }
    }
}
