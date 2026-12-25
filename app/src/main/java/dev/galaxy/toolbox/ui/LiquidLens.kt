/*
 * The lens over a combined backdrop follows Kyant's AndroidLiquidGlass catalog (Apache-2.0), LiquidBottomTabs.kt.
 * Its proportions and the touch glow follow Liquidum (MIT, Copyright (c) 2026 Mohammed AL-Samarraie),
 * shaders/lens_material.glsl and shaders/backdrop.frag. Galaxy box modifications: theme tokens, own bending
 * shader, gradient glow without a shader, failure handling. See THIRD_PARTY_NOTICES.md.
 */
package dev.galaxy.toolbox.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.BackdropEffectScope
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.runtimeShaderEffect
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Clear glass over [source]. At [amount] 0 it is an exact copy of what lies below, so it can appear
 * and disappear unnoticed; at 1 its edge bends and splits the light. [surface] is drawn on top. Without shaders the
 * [signs] that otherwise get an [insideLens] belong to it as well.
 *
 * The lens keeps one layout size and changes its shape through [layer] only. Every new size would need new
 * textures on the graphics processor, and a lens that stretches would ask for them on every frame.
 */
@Composable internal fun Modifier.glassLens(shape: Shape, source: Backdrop, amount: () -> Float,
    edge: Dp, reach: Dp, layer: GraphicsLayerScope.() -> Unit, signs: Backdrop? = null, surface: DrawScope.(Float) -> Unit = {}): Modifier {
    if (LocalGlassRenderer.current == GlassRenderer.LAYERED) return layeredLens(source, signs, amount, edge, reach, layer, surface)
    val tokens = LocalAppDesignTokens.current
    val failed = remember(source) { AtomicBoolean(false) }
    val onFailure = LocalGlass.current.onFailure
    return drawBackdrop(
        backdrop = source,
        shape = { shape },
        effects = {
            val raised = amount()
            if (!failed.get()) try {
                // The full margin from the start, for the same reason.
                padding = maxOf(-reach.toPx(), 0f) + tokens.lensFringe.toPx() / 2f
                if (raised > 0f) glassBend(edge.toPx() * material(raised), reach.toPx() * raised,
                    fringe = tokens.lensFringe.toPx() * material(raised), fringeDepth = tokens.lensFringeDepth.toPx())
            } catch (_: Exception) {
                renderEffect = null
                padding = 0f
                if (failed.compareAndSet(false, true)) onFailure()
            }
        },
        // Without a blur: it would need a new mask for every shape that the lens takes.
        highlight = {
            Highlight(width = tokens.glassEdgeWidth, blurRadius = 0.dp, alpha = material(amount()),
                style = HighlightStyle.Default(color = tokens.glassEdgeLight, blendMode = tokens.glassEdgeBlend,
                    falloff = tokens.glassEdgeFalloff))
        },
        shadow = {
            Shadow(radius = tokens.lensShadowRadius, offset = DpOffset(0.dp, tokens.lensShadowDrop),
                color = tokens.lensShadow, alpha = material(amount()))
        },
        innerShadow = {
            InnerShadow(radius = tokens.lensInnerShadowRadius, offset = DpOffset(0.dp, tokens.lensShadowDrop),
                color = tokens.lensInnerShadow, alpha = material(amount()))
        },
        layerBlock = layer,
        onDrawSurface = { surface(amount()) },
    )
}

/** Signs over a [glassLens] of the same size and [layer] that bend on their own. [ground] is the gray of the glass. */
@Composable internal fun Modifier.insideLens(shape: Shape, source: Backdrop, ground: Float, amount: () -> Float,
    layer: GraphicsLayerScope.() -> Unit): Modifier {
    val tokens = LocalAppDesignTokens.current
    val failed = remember(source) { AtomicBoolean(false) }
    val onFailure = LocalGlass.current.onFailure
    return drawBackdrop(source, { shape }, effects = {
        val raised = amount()
        if (!failed.get()) try {
            padding = tokens.lensFringe.toPx() / 2f
            glassBend(tokens.lensEdge.toPx() * material(raised), tokens.lensReach.toPx() * raised,
                fringe = tokens.lensFringe.toPx() * material(raised), fringeDepth = tokens.lensFringeDepth.toPx(), ground = ground)
        } catch (_: Exception) {
            renderEffect = null
            padding = 0f
            if (failed.compareAndSet(false, true)) onFailure()
        }
    }, highlight = null, shadow = null, innerShadow = null, layerBlock = layer)
}

/** Feeds [press] from the first finger without taking anything away from the buttons on the glass. */
internal fun Modifier.glassTouch(press: GlassPress): Modifier = onSizeChanged { press.pixels = it }.pointerInput(press) {
    fun at(position: Offset) = Offset(position.x.toDp().value, position.y.toDp().value)
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        press.layout(press.pixels.width.toDp().value, press.pixels.height.toDp().value)
        press.down(at(down.position))
        try {
            do {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                if (change?.pressed == true) press.move(at(change.position))
            } while (change?.pressed == true)
        } finally { press.up() }
    }
}

/**
 * Bends what lies behind a capsule of glass. Within [edge] of its outline the picture is taken from up to
 * [reach] further in, or further out if that is negative. Half of the direction is the edge normal, half points
 * to the middle, as UIKit does it. The [fringe] splits red and blue evenly along the whole outline and is gone
 * [fringeDepth] further in. A picture with gaps needs the gray of the glass behind it as its [ground].
 * The lens of the library splits colors at the corners only and as far as it bends.
 */
internal fun BackdropEffectScope.glassBend(edge: Float, reach: Float, fringe: Float = 0f, fringeDepth: Float = 1f, ground: Float = 0f) {
    if (edge <= 0f) return
    // Looking outward needs the page around the glass as well.
    padding = maxOf(padding, maxOf(-reach, 0f) + fringe / 2f)
    runtimeShaderEffect("GalaxyGlassBend", GLASS_BEND, "content") {
        setFloatUniform("size", size.width, size.height)
        setFloatUniform("offset", -padding, -padding)
        setFloatUniform("edge", edge)
        setFloatUniform("reach", reach)
        setFloatUniform("fringe", fringe)
        setFloatUniform("fringeDepth", fringeDepth.coerceAtLeast(1f))
        setFloatUniform("ground", ground)
    }
}

private const val GLASS_BEND = """
uniform shader content;
uniform float2 size;
uniform float2 offset;
uniform float edge;
uniform float reach;
uniform float fringe;
uniform float fringeDepth;
uniform float ground;

half4 seen(float2 p) {
    float2 halfSize = size * 0.5;
    float radius = min(halfSize.x, halfSize.y);
    // A capsule is a line with a thickness.
    float2 fromLine = p - clamp(p, radius - halfSize, halfSize - radius);
    float away = length(fromLine);
    float t = clamp(1.0 - max(radius - away, 0.0) / edge, 0.0, 1.0);
    float2 outward = fromLine / max(away, 0.001) + p / max(length(p), 0.001);
    outward /= max(length(outward), 0.001);
    return content.eval(p - outward * reach * (1.0 - sqrt(1.0 - t * t)) + halfSize - offset);
}

half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 p = coord + offset - halfSize;
    float radius = min(halfSize.x, halfSize.y);
    float2 fromLine = p - clamp(p, radius - halfSize, halfSize - radius);
    float away = length(fromLine);
    float depth = max(radius - away, 0.0);
    if (depth >= max(edge, fringeDepth)) return content.eval(coord);
    half4 middle = seen(p);
    float split = 0.5 * fringe * clamp(1.0 - depth / fringeDepth, 0.0, 1.0);
    if (split < 0.05) return middle;
    float2 shift = fromLine / max(away, 0.001) * split;
    half4 inner = seen(p - shift);
    half4 outer = seen(p + shift);
    // Where only some of the colors hit a sign, the glass behind it fills in the others.
    float cover = max(middle.a, max(inner.a, outer.a));
    return half4(inner.r + ground * (cover - inner.a), middle.g + ground * (cover - middle.a),
        outer.b + ground * (cover - outer.a), cover);
}
"""

/** The glass is complete long before the lens has reached its full size. */
internal fun material(raised: Float): Float = (4f * raised).coerceIn(0f, 1f)

/**
 * Light under a finger on glass: [wash] over all of it and [light] around [center]. A [spread] of 1
 * doubles its size at half the strength.
 */
internal fun DrawScope.touchGlow(amount: Float, center: Offset, radius: Float, spread: Float, light: Color, wash: Color,
    blendMode: BlendMode = BlendMode.SrcOver) {
    if (amount <= 0f) return
    drawRect(wash, alpha = amount, blendMode = BlendMode.Plus)
    val peak = 1f - spread.coerceIn(0f, 1f) / 2f
    fun at(share: Float) = light.copy(alpha = light.alpha * share * peak)
    // A bell curve out to two and a half times its width.
    drawRect(Brush.radialGradient(0f to at(1f), .2f to at(.88f), .4f to at(.61f), .6f to at(.32f), .8f to at(.13f), 1f to at(0f),
        center = center, radius = radius * (1f + spread) * 2.5f), alpha = amount, blendMode = blendMode)
}
