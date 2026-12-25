package dev.galaxy.toolbox.ui

import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import com.kyant.backdrop.Backdrop
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.darkColorScheme as miuixDarkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme as miuixLightColorScheme

internal val Mint: Color @Composable get() = GalaxyPalette.primary
internal val Navy: Color @Composable get() = GalaxyPalette.background
internal val Panel: Color @Composable get() = GalaxyPalette.surface
internal val Muted: Color @Composable get() = GalaxyPalette.onSurfaceVariant

internal data class GlassEnvironment(val enabled: Boolean = false, val backdrop: Backdrop? = null, val onFailure: () -> Unit = {})
internal val LocalGlass = staticCompositionLocalOf { GlassEnvironment() }
internal val LocalGlassTier = staticCompositionLocalOf { GlassTier.STATIC }

/** Opaque at rest and during scrolling, including inside sheets, unless the person has chosen glass for the cards of the pages. */
@Composable internal fun AppCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val tokens = LocalAppDesignTokens.current
    if (LocalAppStyle.current == AppStyle.MIUIX) {
        MiuixGroupedCard(modifier = modifier, cornerRadius = tokens.cardRadius,
            insidePadding = PaddingValues(0.dp), verticalSpacing = 0.dp, onClick = onClick, content = content)
    } else {
        val glass = LocalCardGlass.current
        Surface(modifier, shape = GalaxySquircleShape(tokens.cardRadius), color = if (glass != null) Color.Transparent else tokens.cardSurface,
            contentColor = GalaxyPalette.onSurface) {
            Box(propagateMinConstraints = true) {
                // Behind the content, not around it: only this has to be drawn anew while the page scrolls.
                if (glass != null) Spacer(Modifier.matchParentSize().cardGlass(glass, tokens.cardRadius))
                CardContent(glass) {
                    Column(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier,
                        content = content)
                }
            }
        }
    }
}

/** The parent owns the only glass layer. Descendant controls use their solid fallback. */
@Composable internal fun SolidPanelContent(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalGlassTier provides GlassTier.OFF, LocalGlass provides GlassEnvironment(),
        LocalCardGlass provides null, content = content)
}

/** A separate sibling capture: cards can never record themselves into their own backdrop. */
@Composable internal fun GalaxyBackdrop(modifier: Modifier = Modifier) {
    val page = LocalAppDesignTokens.current.background
    Canvas(modifier.fillMaxSize()) { drawRect(page) }
}

@Composable internal fun GalaxyBoxTheme(dark: Boolean = isSystemInDarkTheme(),
    style: AppStyle = AppStyle.LIQUID_GLASS,
    themeMode: String = "system", content: @Composable () -> Unit) {
    if (style == AppStyle.MIUIX) {
        // MIUIX paints pages with surface; its dialogs and sheets use background.
        val lightColors = remember { with(ThemeNeutrals.light) { miuixLightColorScheme(
            background = page, surface = page, surfaceVariant = page,
            surfaceContainer = card, surfaceContainerHigh = inset, surfaceContainerHighest = inset,
        ) } }
        val darkColors = remember { with(ThemeNeutrals.dark) { miuixDarkColorScheme(
            background = card, surface = page, surfaceVariant = page,
            surfaceContainer = card, surfaceContainerHigh = inset, surfaceContainerHighest = inset,
        ) } }
        val mode = when (themeMode) {
            "light" -> ColorSchemeMode.Light
            "dark" -> ColorSchemeMode.Dark
            "monet" -> if (Build.VERSION.SDK_INT >= 31) ColorSchemeMode.MonetSystem else ColorSchemeMode.System
            else -> ColorSchemeMode.System
        }
        val controller = remember(mode, dark) { ThemeController(
            colorSchemeMode = mode, lightColors = lightColors, darkColors = darkColors,
            isDark = dark,
        ) }
        MiuixTheme(controller = controller) {
            CompositionLocalProvider(LocalAppStyle provides style, LocalThemeMode provides themeMode,
                LocalAppDesignTokens provides appDesignTokens(style),
                LocalContentColor provides MiuixTheme.colorScheme.onBackground, content = content)
        }
        return
    }
    val context = LocalContext.current
    val colors = if (themeMode == "monet" && Build.VERSION.SDK_INT >= 31) {
        // Dynamic surface and background share one tone; cards need the next container role.
        if (dark) dynamicDarkColorScheme(context).let { it.copy(surface = it.surfaceContainer) }
        else dynamicLightColorScheme(context).let {
            it.copy(background = it.surfaceContainer, surface = it.surfaceContainerLowest)
        }
    } else if (dark) with(ThemeNeutrals.dark) { darkColorScheme(
        primary = Color(0xFF80C8FF), onPrimary = Color(0xFF092D4A),
        background = page, onBackground = Color(0xFFF1F5FA),
        surface = card, onSurface = Color(0xFFF1F5FA),
        surfaceContainerLow = card, surfaceContainer = card,
        surfaceContainerHigh = inset, surfaceContainerHighest = inset,
        onSurfaceVariant = Color(0xFFC0CEDA), secondary = Color(0xFF86DECB),
        secondaryContainer = Color(0xFF1D4A70), onSecondaryContainer = Color(0xFFD6EBFF)
    ) } else with(ThemeNeutrals.light) { lightColorScheme(
        primary = Color(0xFF0067C8), onPrimary = Color.White,
        background = page, onBackground = Color(0xFF1B2936),
        surface = card, onSurface = Color(0xFF1B2936),
        surfaceContainerLow = card, surfaceContainer = card,
        surfaceContainerHigh = inset, surfaceContainerHighest = inset,
        onSurfaceVariant = Color(0xFF4C6072), secondary = Color(0xFF0C7767),
        secondaryContainer = Color(0xFFD2E6FB), onSecondaryContainer = Color(0xFF0A3B6B)
    ) }
    val shapes = Shapes(small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(18.dp),
        large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(28.dp))
    val typography = Typography(
        headlineLarge = TextStyle(fontSize = 34.sp, lineHeight = 41.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.5).sp),
        headlineMedium = TextStyle(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold),
        headlineSmall = TextStyle(fontSize = 23.sp, lineHeight = 29.sp, fontWeight = FontWeight.SemiBold),
        titleLarge = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
        titleMedium = TextStyle(fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold),
        bodyMedium = TextStyle(fontSize = 15.sp, lineHeight = 21.sp),
        bodyLarge = TextStyle(fontSize = 17.sp, lineHeight = 23.sp),
        labelSmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
        labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium),
    )
    MaterialTheme(colorScheme = colors, shapes = shapes, typography = typography) {
        CompositionLocalProvider(LocalAppStyle provides style, LocalThemeMode provides themeMode,
            LocalAppDesignTokens provides appDesignTokens(style),
            LocalContentColor provides colors.onBackground, content = content)
    }
}
