package dev.galaxy.toolbox.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Neutral colors of the default light and dark themes. Dynamic color replaces the first three. */
internal data class NeutralColors(
    val page: Color,
    val card: Color,
    val inset: Color,
    val switchTrackOff: Color,
    val segmentSelected: Color,
)

internal object ThemeNeutrals {
    val dark = NeutralColors(
        page = Color(0xFF000000), card = Color(0xFF1C1C1E), inset = Color(0xFF2C2C2E),
        switchTrackOff = Color(0xFFEBEBF5).copy(alpha = .30f), segmentSelected = Color(0xFF636366),
    )
    val light = NeutralColors(
        page = Color(0xFFF2F2F7), card = Color(0xFFFFFFFF), inset = Color(0xFFF2F2F7),
        switchTrackOff = Color(0xFF3C3C43).copy(alpha = .30f), segmentSelected = Color(0xFFFFFFFF),
    )
    val segmentTrack = Color(0xFF767680).copy(alpha = .24f)

    fun of(dark: Boolean) = if (dark) this.dark else light
}

internal data class AppDesignTokens(
    val dark: Boolean,
    val background: Color,
    val surface: Color,
    val foreground: Color,
    val secondaryText: Color,
    val accent: Color,
    val border: Color,
    /** The opaque card. Cards of glass, if the person wants them, start from this color as well. */
    val cardSurface: Color,
    val insetSurface: Color,
    val glassStaticTint: Color,
    val glassReducedTint: Color,
    val glassRimTop: Color,
    val glassRimBottom: Color,
    /** Brightest where the edge faces the light and on the opposite corner. */
    val glassEdgeLight: Color,
    /** Added light would saturate all around a white surface and turn into an outline, so light glass covers instead. */
    val glassEdgeBlend: BlendMode,
    /** How far the accent moves toward the text color when it sits on see-through glass. */
    val glassAccentShift: Float,
    /** Shadow of the simple surfaces. Real glass takes its strength from the page behind it, see [GlassTone]. */
    val glassShadow: Color,
    /** Touched glass lights up as a whole, and more strongly around the finger. */
    val glassPressGlow: Color,
    val glassTouchGlow: Color,
    /** A raised selection is clear glass: only a trace of shade, and depth along its inner edge. */
    val lensTint: Color,
    val lensInnerShadow: Color,
    val lensShadow: Color,
    val navigationIndicator: Color,
    /** The page fades to this under the bar, or takes [navigationShade] over dark pictures in the light theme. */
    val navigationScrim: Color,
    val navigationShade: Color,
    val sheetTint: Color,
    val sheetCard: Color,
    /** A dialog can cover a sheet, so it is one step lighter in the dark theme. */
    val dialogTint: Color,
    /** Cards of glass: the light on their rim, surfaces within them, and the gray that no part behind text may get past. */
    val cardGlassLight: Color,
    val cardGlassInset: Color,
    val cardGlassShade: Float,
    val switchThumb: Color,
    val switchTrackOff: Color,
    val sliderTrack: Color,
    val segmentTrack: Color,
    val segmentSelected: Color,
    val cardRadius: Dp = 24.dp,
    val floatingRadius: Dp = 32.dp,
    val sideInset: Dp = 16.dp,
    val sectionGap: Dp = 12.dp,
    val largeTitle: TextUnit = 34.sp,
    val title: TextUnit = 22.sp,
    val body: TextUnit = 17.sp,
    val caption: TextUnit = 12.sp,
    val springDamping: Float = .78f,
    val springStiffness: Float = 410f,
    /** The bent edge hides text by itself, so the glass can stay fairly clear. */
    val glassLensBlur: Dp = 5.dp,
    val sheetBlur: Dp = 24.dp,
    /** Width of the bent edge and how far it reaches inward, as shares of the shorter side. */
    val glassLensEdge: Float = .25f,
    val glassLensReach: Float = .80f,
    val glassHighlightWidth: Dp = 1.dp,
    val glassEdgeWidth: Dp = 1.dp,
    /** Higher values gather the light at two opposite corners instead of drawing an outline. */
    val glassEdgeFalloff: Float = 2f,
    /** At most this much of the background gets through a card. Text stands on it, so it is softer than the glass of the bars. */
    val cardGlassClear: Float = .55f,
    val cardGlassBlur: Dp = 9.dp,
    val cardGlassEdge: Dp = 14.dp,
    val cardGlassReach: Dp = 18.dp,
    val cardGlassStep: Dp = 1.5.dp,
    val glassShadowRadius: Dp = 32.dp,
    val glassShadowDrop: Dp = 8.dp,
    /** Bent edge of a raised lens and how far it reaches inward. */
    val lensEdge: Dp = 11.2.dp,
    val lensReach: Dp = 17.5.dp,
    val lensInnerShadowRadius: Dp = 8.dp,
    /** The bar and the page under the lens bend the other way, softly and from further in. */
    val lensBaseEdge: Dp = 36.dp,
    val lensBaseReach: Dp = (-9).dp,
    /** Red and blue lie this far apart at the edge of a lens. */
    val lensFringe: Dp = 2.7.dp,
    val lensFringeDepth: Dp = 14.dp,
    val lensShadowRadius: Dp = 11.dp,
    val lensShadowDrop: Dp = 7.dp,
    /** A raised selection grows by this much on every side, past the edges of its bar, and magnifies its content. */
    val lensRise: Dp = 8.dp,
    val lensMagnification: Float = .16f,
    /** The light around a finger fades out over about twice this distance. */
    val navigationGlowRadius: Dp = 52.dp,
    val buttonGlowRadius: Dp = 40.dp,
    /** The page fades out along a soft edge: its middle lies this far below the top of the bar. */
    val navigationEdgeLine: Dp = 10.dp,
    val navigationEdgeSoftness: Dp = 18.dp,
    val navigationSideInset: Dp = 20.dp,
    val navigationGap: Dp = 8.dp,
    val navigationScrimLead: Dp = 24.dp,
)

/** Every surface color is derived from the page, card and inset colors of the active theme. */
private fun designTokens(page: Color, card: Color, inset: Color, foreground: Color,
    secondaryText: Color, accent: Color, border: Color): AppDesignTokens {
    val dark = page.luminance() < .35f
    val neutrals = ThemeNeutrals.of(dark)
    val opaqueCard = card.copy(alpha = 1f)
    return AppDesignTokens(
        dark = dark, background = page, surface = card, foreground = foreground,
        secondaryText = secondaryText, accent = accent, border = border,
        cardSurface = opaqueCard, insetSurface = inset.copy(alpha = 1f),
        glassAccentShift = if (dark) .5f else .4f,
        glassStaticTint = opaqueCard.copy(alpha = .92f),
        glassReducedTint = opaqueCard.copy(alpha = .96f),
        glassRimTop = Color.White.copy(alpha = .35f),
        glassRimBottom = Color.White.copy(alpha = .05f),
        glassEdgeLight = Color.White.copy(alpha = if (dark) .7f else .95f),
        glassEdgeBlend = if (dark) BlendMode.Plus else BlendMode.SrcOver,
        glassShadow = Color.Black.copy(alpha = if (dark) .24f else .16f),
        glassPressGlow = Color.White.copy(alpha = .042f), glassTouchGlow = Color.White.copy(alpha = .112f),
        lensTint = Color.Black.copy(alpha = .03f), lensInnerShadow = Color.Black.copy(alpha = .10f),
        lensShadow = Color.Black.copy(alpha = .11f),
        navigationIndicator = if (dark) Color.White.copy(alpha = .12f) else Color.Black.copy(alpha = .08f),
        navigationScrim = page.copy(alpha = .80f), navigationShade = Color.Black.copy(alpha = .25f),
        sheetTint = if (dark) opaqueCard.copy(alpha = .92f) else page.copy(alpha = .94f),
        sheetCard = if (dark) inset.copy(alpha = 1f) else opaqueCard,
        dialogTint = if (dark) inset.copy(alpha = .92f) else page.copy(alpha = .94f),
        cardGlassLight = Color.White.copy(alpha = if (dark) .42f else .95f),
        cardGlassInset = Color.White.copy(alpha = if (dark) .07f else .42f), cardGlassShade = if (dark) .34f else .80f,
        switchThumb = Color.White, switchTrackOff = neutrals.switchTrackOff,
        sliderTrack = if (dark) Color.White.copy(alpha = .10f) else Color.Black.copy(alpha = .10f),
        segmentTrack = ThemeNeutrals.segmentTrack, segmentSelected = neutrals.segmentSelected,
    )
}

internal val LocalAppDesignTokens = staticCompositionLocalOf {
    val neutrals = ThemeNeutrals.light
    designTokens(page = neutrals.page, card = neutrals.card, inset = neutrals.inset,
        foreground = Color(0xFF1B2936), secondaryText = Color(0xFF4C6072),
        accent = Color(0xFF0067C8), border = Color(0xFFCCD6DF))
}

@Composable internal fun appDesignTokens(style: AppStyle): AppDesignTokens =
    if (style == AppStyle.MIUIX) {
        val colors = MiuixTheme.colorScheme
        designTokens(page = colors.surface, card = colors.surfaceContainer, inset = colors.surfaceContainerHigh,
            foreground = colors.onSurface, secondaryText = colors.onSecondaryVariant,
            accent = colors.primary, border = colors.dividerLine,
        ).copy(floatingRadius = 30.dp, springDamping = .82f, springStiffness = 440f)
    } else {
        val colors = MaterialTheme.colorScheme
        designTokens(page = colors.background, card = colors.surface, inset = colors.surfaceContainerHigh,
            foreground = colors.onSurface, secondaryText = colors.onSurfaceVariant,
            accent = colors.primary, border = colors.outlineVariant)
    }

/** A group card stays one step apart from the sheet that carries it. */
@Composable internal fun SheetSurfaceTokens(content: @Composable () -> Unit) {
    val tokens = LocalAppDesignTokens.current
    CompositionLocalProvider(LocalAppDesignTokens provides tokens.copy(cardSurface = tokens.sheetCard), content = content)
}
