package dev.galaxy.toolbox.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorFilter
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle
import com.kyant.backdrop.shadow.Shadow
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The one floating material, shared by the navigation bar and the header buttons. Shaders draw it on Android 13
 * and newer; [layeredGlass] draws the same glass everywhere else. Without glass it is a nearly opaque surface.
 * [layer] moves or grows refracting glass while the page behind it stays in place, [record] keeps a
 * copy of the material for a lens on top of it, and [glow] is the light of a touch.
 */
@Composable internal fun Modifier.glassSurface(shape: Shape, backdrop: Backdrop?,
    layer: (GraphicsLayerScope.() -> Unit)? = null, record: LayerBackdrop? = null,
    glow: (DrawScope.() -> Unit)? = null): Modifier {
    val tier = LocalGlassTier.current
    val tokens = LocalAppDesignTokens.current
    val rim = remember(tokens.glassRimTop, tokens.glassRimBottom) {
        Brush.verticalGradient(listOf(tokens.glassRimTop, tokens.glassRimBottom))
    }
    val page = LocalPageTokens.current ?: tokens
    val appearance = LocalGlassAppearance.current
    val target = appearance?.tone ?: GlassTone.of(tokens.dark, brightnessOf(tokens.background))
    val slowly = remember { spring<Float>(dampingRatio = 1f, stiffness = 158f) }
    val offset = animateFloatAsState(target.offset, slowly, label = "glass-offset")
    val luma = animateFloatAsState(target.luma, slowly, label = "glass-luma")
    val chroma = animateFloatAsState(target.chroma, slowly, label = "glass-chroma")
    val shade = animateFloatAsState(target.shadow, slowly, label = "glass-shadow")
    val surface = when {
        tier == GlassTier.REFRACTIVE && backdrop != null && LocalGlassRenderer.current == GlassRenderer.LAYERED ->
            Modifier.layeredGlass(shape, backdrop, page.background, { glassMatrix(offset.value, luma.value, chroma.value) },
                { shade.value }, rim, layer, record, glow)
        tier == GlassTier.REFRACTIVE && backdrop != null -> {
            val failed = remember(backdrop) { AtomicBoolean(false) }
            val onFailure = LocalGlass.current.onFailure
            Modifier.drawBackdrop(
                backdrop = backdrop,
                shape = { shape },
                effects = {
                    if (!failed.get()) try {
                        colorFilter(glassFilter(offset.value, luma.value, chroma.value))
                        blur(tokens.glassLensBlur.toPx())
                        glassBend(size.minDimension * tokens.glassLensEdge, size.minDimension * tokens.glassLensReach)
                    } catch (_: Exception) {
                        renderEffect = null
                        padding = 0f
                        if (failed.compareAndSet(false, true)) onFailure()
                    }
                },
                highlight = {
                    if (failed.get()) null else Highlight(width = tokens.glassEdgeWidth, blurRadius = 0.dp,
                        style = HighlightStyle.Default(color = tokens.glassEdgeLight,
                            blendMode = tokens.glassEdgeBlend, falloff = tokens.glassEdgeFalloff))
                },
                shadow = {
                    Shadow(radius = tokens.glassShadowRadius, offset = DpOffset(0.dp, tokens.glassShadowDrop),
                        color = tokens.glassShadow.copy(alpha = 1f), alpha = shade.value)
                },
                innerShadow = null,
                layerBlock = layer,
                exportedBackdrop = record,
                // A custom image may leave parts of the screen empty. The tone needs something opaque to work on.
                onDrawBackdrop = { drawPage ->
                    drawRect(page.background)
                    drawPage()
                },
                onDrawSurface = {
                    if (failed.get()) {
                        drawRect(tokens.cardSurface)
                        // Only the inner half stays visible, because the surface is clipped to its shape.
                        drawOutline(shape.createOutline(size, layoutDirection, this), rim,
                            style = Stroke(tokens.glassHighlightWidth.toPx() * 2f))
                    }
                    glow?.invoke(this)
                },
            )
        }
        else -> Modifier.floatingShadow(shape).background(
            when (tier) {
                GlassTier.OFF -> tokens.cardSurface
                GlassTier.REDUCED -> tokens.glassReducedTint
                else -> tokens.glassStaticTint
            }, shape)
    }
    val placed = if (appearance != null) onGloballyPositioned { appearance.coordinates = it } else this
    // The refractive surface lights its own edge.
    return if (tier == GlassTier.REFRACTIVE && backdrop != null) placed.then(surface)
        else placed.then(surface).border(tokens.glassHighlightWidth, rim, shape)
}

/** The page shows through real glass, so the selected tab needs more contrast there than on a solid bar. */
@Composable internal fun navigationAccent(onGlass: Boolean): Color {
    val accent = GalaxyPalette.readableAccent(Mint)
    val seeThrough = LocalGlassTier.current == GlassTier.REFRACTIVE
    return if (onGlass && seeThrough) lerp(accent, GalaxyPalette.onSurface, LocalAppDesignTokens.current.glassAccentShift) else accent
}

/** Each channel becomes offset + luma * brightness + chroma * (channel - brightness). */
internal fun glassMatrix(offset: Float, luma: Float, chroma: Float): FloatArray {
    val rest = luma - chroma
    val r = .2126f * rest
    val g = .7152f * rest
    val b = .0722f * rest
    val add = 255f * offset
    return floatArrayOf(
        r + chroma, g, b, 0f, add,
        r, g + chroma, b, 0f, add,
        r, g, b + chroma, 0f, add,
        0f, 0f, 0f, 1f, 0f,
    )
}

private fun glassFilter(offset: Float, luma: Float, chroma: Float): ColorFilter =
    ColorFilter.colorMatrix(ColorMatrix(glassMatrix(offset, luma, chroma)))

/** Panels and dialogs: the page behind is a faint tone, never readable text. */
@Composable internal fun Modifier.glassSheet(shape: Shape, tint: Color = LocalAppDesignTokens.current.sheetTint): Modifier {
    val tier = LocalGlassTier.current
    val tokens = LocalAppDesignTokens.current
    val backdrop = LocalGlass.current.backdrop
    val surface = when {
        tier == GlassTier.REFRACTIVE && backdrop != null && LocalGlassRenderer.current == GlassRenderer.LAYERED ->
            Modifier.layeredSheet(shape, backdrop, tint)
        tier == GlassTier.REFRACTIVE && backdrop != null -> {
            val failed = remember(backdrop) { AtomicBoolean(false) }
            val onFailure = LocalGlass.current.onFailure
            Modifier.drawBackdrop(
                backdrop = backdrop,
                shape = { shape },
                effects = {
                    if (!failed.get()) try {
                        blur(tokens.sheetBlur.toPx())
                    } catch (_: Exception) {
                        renderEffect = null
                        padding = 0f
                        if (failed.compareAndSet(false, true)) onFailure()
                    }
                },
                highlight = null, shadow = null, innerShadow = null,
                onDrawSurface = {
                    drawRect(if (failed.get()) tint.copy(alpha = 1f) else tint)
                },
            )
        }
        else -> Modifier.background(tint.copy(alpha = 1f), shape)
    }
    return then(surface).topHighlight(shape)
}

/** Backdrop draws its own shadow. The simpler surfaces use the platform one. */
@Composable private fun Modifier.floatingShadow(shape: Shape): Modifier {
    val color = LocalAppDesignTokens.current.glassShadow.copy(alpha = 1f)
    return shadow(elevation = 6.dp, shape = shape, clip = false,
        ambientColor = color.copy(alpha = .5f), spotColor = color.copy(alpha = .5f))
}

/** The rim is only lit along the top edge and disappears around the corners. */
@Composable private fun Modifier.topHighlight(shape: Shape): Modifier {
    val tokens = LocalAppDesignTokens.current
    val reach = with(LocalDensity.current) { tokens.floatingRadius.toPx() }
    val rim = remember(tokens.glassRimTop, reach) {
        Brush.verticalGradient(listOf(tokens.glassRimTop, tokens.glassRimTop.copy(alpha = 0f)), startY = 0f, endY = reach)
    }
    return border(tokens.glassHighlightWidth, rim, shape)
}

/** Height of the fade under the bottom bar; zero while the bar is a side rail. */
internal val LocalNavigationScrimHeight = compositionLocalOf { 0.dp }

/** A soft step from nothing to [color]. [line] is its middle, and it is spread like a blur of [softness]. */
internal fun edgeBrush(color: Color, line: Float, softness: Float): Brush {
    fun at(share: Float) = color.copy(alpha = color.alpha * share)
    return Brush.verticalGradient(0f to at(0f), .125f to at(.067f), .25f to at(.159f), .375f to at(.309f), .5f to at(.5f),
        .625f to at(.691f), .75f to at(.841f), .875f to at(.933f), 1f to at(1f), startY = line - 2f * softness, endY = line + 2f * softness)
}

/** Drawn over the recorded page, so the bar still samples the page at full strength. */
@Composable internal fun Modifier.navigationScrim(): Modifier {
    val height = LocalNavigationScrimHeight.current
    val tokens = LocalAppDesignTokens.current
    val color by navigationEdgeColor()
    if (height <= 0.dp) return this
    return drawWithCache {
        val top = size.height - height.toPx()
        val fade = edgeBrush(color, top + (tokens.navigationScrimLead + tokens.navigationEdgeLine).toPx(), tokens.navigationEdgeSoftness.toPx())
        onDrawWithContent {
            drawContent()
            drawRect(fade, topLeft = Offset(0f, top), size = Size(size.width, height.toPx()))
        }
    }
}
