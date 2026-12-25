package dev.galaxy.toolbox.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import top.yukonga.miuix.kmp.basic.Scaffold as MiuixScaffold
import top.yukonga.miuix.kmp.basic.SmallTopAppBar as MiuixSmallTopAppBar
import top.yukonga.miuix.kmp.basic.TopAppBar as MiuixTopAppBar
import top.yukonga.miuix.kmp.basic.TopAppBarState
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal data class AppBackdropSources(val background: LayerBackdrop, val content: LayerBackdrop, val controls: Backdrop)

@Composable internal fun rememberAppBackdrops(): AppBackdropSources {
    val background = rememberLayerBackdrop()
    val content = rememberLayerBackdrop()
    val controls = rememberCombinedBackdrop(background, content)
    return remember(background, content, controls) { AppBackdropSources(background, content, controls) }
}

internal fun Modifier.captureAppBackdrop(backdrop: LayerBackdrop): Modifier = this.layerBackdrop(backdrop)

internal val LocalAppNestedScrollConnection = staticCompositionLocalOf<NestedScrollConnection?> { null }

/** One page host for both visual systems; page state and navigation motion stay with the caller. */
@Composable internal fun AppScaffold(
    pages: List<String>, selectedPage: Int, onSelect: (Int) -> Unit,
    backdrop: Backdrop, motion: NavigationMotion, navigationBackground: Boolean,
    scrollState: PageScroll, onSettings: () -> Unit, onAbout: () -> Unit, modifier: Modifier = Modifier, pictureKey: Any? = null,
    content: @Composable (PaddingValues) -> Unit,
) {
    // Whatever can change the page behind the floating glass.
    val latestScroll by rememberUpdatedState(scrollState)
    val latestPicture by rememberUpdatedState(pictureKey)
    val watch = remember(motion) { { listOf(latestPicture, motion.position, latestScroll.firstVisibleItemIndex, latestScroll.firstVisibleItemScrollOffset) } }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val wideNavigation = maxWidth >= 600.dp
        // The outer screen of a wide foldable, a turned phone and a split window have little height to give away.
        val low = maxHeight < 700.dp
        val titleInBar = wideNavigation || low
        val side = if (wideNavigation) navigationRailWidth() else 0.dp
        val beside = Modifier.padding(start = side).consumeWindowInsets(PaddingValues(start = side))
        // Pages reach below the bar at the side, so its glass shows how they slide past.
        val page: @Composable (PaddingValues) -> Unit = { inset ->
            CompositionLocalProvider(LocalNavigationScrimHeight provides
                if (wideNavigation) 0.dp else inset.calculateBottomPadding(), LocalTitleInBar provides titleInBar) {
                content(PaddingValues(start = side, top = inset.calculateTopPadding(), bottom = inset.calculateBottomPadding()))
            }
        }
        // First for the keyboard and screen readers, but above the page.
        val rail: @Composable BoxScope.() -> Unit = {
            if (wideNavigation) AdaptiveNavigationRail(pages, selectedPage, onSelect, backdrop, navigationBackground, motion, watch,
                Modifier.align(Alignment.CenterStart).zIndex(1f))
        }
        if (LocalAppStyle.current == AppStyle.MIUIX) {
            val rowInBar = scrollState.row?.let { it.inBar && it.pinned } == true
            val title = MiuixTheme.colorScheme.onSurface
            val titleColor by animateColorAsState(if (rowInBar) title.copy(alpha = 0f) else title, label = "title")
            val behavior = top.yukonga.miuix.kmp.basic.MiuixScrollBehavior()
            FollowPage(behavior.state, selectedPage, scrollState)
            CompositionLocalProvider(LocalAppNestedScrollConnection provides behavior.nestedScrollConnection) {
                MiuixScaffold(containerColor = Color.Transparent,
                    topBar = {
                        Box(beside) {
                            if (low) MiuixSmallTopAppBar(title = pages[selectedPage],
                                modifier = Modifier.topEdgeFade { scrollState.titleFraction },
                                color = Color.Transparent, titleColor = titleColor, scrollBehavior = behavior,
                                actions = { Spacer(Modifier.size(HeaderActionsWidth, HeaderActionsHeight)) })
                            else MiuixTopAppBar(title = pages[selectedPage], largeTitle = pages[selectedPage],
                                modifier = Modifier.topEdgeFade { behavior.state.collapsedFraction },
                                color = Color.Transparent, titleColor = titleColor, scrollBehavior = behavior,
                                actions = { Spacer(Modifier.size(HeaderActionsWidth, HeaderActionsHeight)) })
                            Box(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                                .fillMaxWidth().height(titleBarHeight())) { RowInBar(scrollState) }
                            // The MIUIX bar clips its content and would cut the shadow of the buttons,
                            // so they sit on top of it, over the space reserved above.
                            Box(Modifier.align(Alignment.TopEnd)
                                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.End))
                                .padding(end = 16.dp).height(52.dp), contentAlignment = Alignment.Center) {
                                HeaderActions(onSettings, onAbout, watch)
                            }
                        }
                    },
                    bottomBar = { if (!wideNavigation) AppBottomBar(pages, selectedPage, onSelect,
                        backdrop, motion, navigationBackground, watch) },
                    // Inside, so that the sheets of the scaffold cover the bar at the side as well.
                    content = { inset -> Box(Modifier.fillMaxSize()) { rail(); page(inset) } })
            }
        } else {
            var navigationHeightPx by remember { mutableIntStateOf(0) }
            val density = LocalDensity.current
            Box(Modifier.fillMaxSize()) {
                rail()
                page(PaddingValues(
                    top = WindowInsets.safeDrawing.only(WindowInsetsSides.Top).asPaddingValues().calculateTopPadding() + if (titleInBar) 0.dp else titleBarHeight(),
                    bottom = if (wideNavigation) WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)
                        .asPaddingValues().calculateBottomPadding()
                        else with(density) { navigationHeightPx.toDp() },
                ))
                AppTopBar(pages[selectedPage], scrollState, onSettings, onAbout, watch,
                    modifier = Modifier.align(Alignment.TopCenter), beside = beside)
                if (!wideNavigation) Box(Modifier.align(Alignment.BottomCenter)
                    .onSizeChanged { navigationHeightPx = it.height }) {
                    AppBottomBar(pages, selectedPage, onSelect, backdrop, motion, navigationBackground, watch)
                }
            }
        }
    }
}

/** Height of the bar with the title and the two buttons, without the status bar. */
@Composable internal fun titleBarHeight() = if (LocalAppStyle.current == AppStyle.MIUIX) 52.dp else 54.dp

/** Stands in for the title once the row of the page has reached it. */
@Composable private fun RowInBar(scrollState: PageScroll) {
    scrollState.row?.takeIf { it.inBar && it.pinned }?.InBar(HeaderActionsWidth + LocalAppDesignTokens.current.sideInset + 12.dp)
}

/** True where the large title of a page stands beside the two buttons instead of below them. */
internal val LocalTitleInBar = staticCompositionLocalOf { false }

/**
 * The large MIUIX title gives way to a finger that scrolls. A page that is shown at a later place without one, because
 * it was left there or the window has changed, would otherwise stand behind the title.
 */
@Composable private fun FollowPage(title: TopAppBarState, selectedPage: Int, scrollState: PageScroll) {
    val latestScroll by rememberUpdatedState(scrollState)
    LaunchedEffect(title, selectedPage) {
        if (latestScroll.titleFraction == 0f) title.heightOffset = 0f
        snapshotFlow { latestScroll.titleFraction == 1f && title.heightOffsetLimit > -MeasuredLater }.collect { scrolled ->
            if (scrolled) title.heightOffset = title.heightOffsetLimit
        }
    }
}
/** The bar reports a far larger range until it has been measured. */
private const val MeasuredLater = 100_000f

@Composable internal fun AppTopBar(
    title: String, scrollState: PageScroll, onSettings: () -> Unit, onAbout: () -> Unit, watch: () -> Any?,
    modifier: Modifier = Modifier, beside: Modifier = Modifier,
) {
    Box(modifier.fillMaxWidth().topEdgeFade { scrollState.titleFraction }) {
        Box(beside.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).height(titleBarHeight())) {
        GalaxyText(title, modifier = Modifier.align(Alignment.Center).graphicsLayer {
            alpha = if (scrollState.row?.inBar == true) 0f else ((scrollState.titleFraction - .40f) / .60f).coerceIn(0f, 1f)
        }, style = GalaxyTypography.titleMedium, fontWeight = FontWeight.SemiBold)
        RowInBar(scrollState)
        HeaderActions(onSettings, onAbout, watch, Modifier.align(Alignment.CenterEnd)
            .padding(end = LocalAppDesignTokens.current.sideInset))
        }
    }
}

/**
 * Page color behind the title and the status bar, visible once content scrolls under them. It covers the page down to the
 * lower edge of the title, so that no other text shows between its letters, and ends just above a row that stays in sight.
 */
@Composable private fun Modifier.topEdgeFade(amount: () -> Float): Modifier {
    val edgeColor = GalaxyPalette.background
    val bar = titleBarHeight()
    return drawWithCache {
        val letters = (size.height - bar.toPx() / 2 + 12.sp.toPx()).coerceAtMost(size.height)
        val end = size.height + 12.dp.toPx()
        val gradient = Brush.verticalGradient(
            0f to edgeColor, letters / end to edgeColor.copy(alpha = .94f), 1f to edgeColor.copy(alpha = 0f), endY = end,
        )
        onDrawBehind {
            val alpha = amount()
            if (alpha > 0f) drawRect(gradient, size = Size(size.width, end), alpha = alpha)
        }
    }
}

/** Two buttons of 48 dp. */
private val HeaderActionsWidth = 96.dp
private val HeaderActionsHeight = 48.dp

@Composable private fun HeaderActions(
    onSettings: () -> Unit, onAbout: () -> Unit, watch: () -> Any?, modifier: Modifier = Modifier,
) = GlassAreaContent(GlassArea.HEADER) {
    val shape = RoundedCornerShape(50)
    val glass = LocalGlass.current.backdrop
    // Refracting glass swells, leans after the finger and lights up. The simpler surfaces keep the ripple.
    val optical = glass != null && LocalGlassTier.current == GlassTier.REFRACTIVE
    val press = rememberGlassPress()
    val motion: GraphicsLayerScope.() -> Unit = {
        scaleX = press.scaleX; scaleY = press.scaleY
        translationX = press.shift.x.dp.toPx(); translationY = press.shift.y.dp.toPx()
    }
    AdaptiveGlass(rememberGlassAppearance(SampleArea.ELEMENT), watch) {
        val tokens = LocalAppDesignTokens.current
        Box(modifier.then(if (optical) Modifier.glassTouch(press) else Modifier)) {
            Box(Modifier.matchParentSize().glassSurface(shape, glass, layer = motion.takeIf { optical }, glow = {
                val light = press.lightCenter
                touchGlow(press.press, Offset(light.x.dp.toPx(), light.y.dp.toPx()), tokens.buttonGlowRadius.toPx(),
                    press.lightSpread, tokens.glassTouchGlow, tokens.glassPressGlow)
            }))
            Row(if (optical) Modifier.graphicsLayer(motion) else Modifier.clip(shape)) {
                var touched by remember { mutableStateOf<HeaderIcon?>(null) }
                @Composable fun action(icon: HeaderIcon, label: String, onClick: () -> Unit) =
                    HeaderIconButton(icon, label, liquid = optical, neighborTouched = touched != null && touched != icon,
                        onTouched = { down -> if (down) touched = icon else if (touched == icon) touched = null }, onClick = onClick)
                action(HeaderIcon.SETTINGS, "設定", onSettings)
                action(HeaderIcon.ABOUT, "關於本應用", onAbout)
            }
        }
    }
}

@Composable internal fun AppLargeTitle(title: String, scrollState: PageScroll) {
    GalaxyText(title, modifier = Modifier.fillMaxWidth().padding(end = if (LocalTitleInBar.current) HeaderActionsWidth else 0.dp).graphicsLayer {
        val offset = scrollState.titleFraction
        alpha = 1f - offset
        scaleX = 1f - .07f * offset
        scaleY = 1f - .07f * offset
    }, style = GalaxyTypography.headlineLarge, fontWeight = FontWeight.Bold)
}

@Composable internal fun AppBottomBar(pages: List<String>, selected: Int, onSelect: (Int) -> Unit,
    backdrop: Backdrop, motion: NavigationMotion, backgroundVisible: Boolean, watch: () -> Any?) = GlassAreaContent(GlassArea.NAVIGATION) {
    val tier = LocalGlassTier.current
    val appearance = LocalBarAppearance.current
    val bar = @Composable {
        GlassNavigation(pages, selected, onSelect, backdrop, tier == GlassTier.REFRACTIVE, motion, backgroundVisible)
    }
    if (appearance != null && backgroundVisible) AdaptiveGlass(appearance, watch, bar) else bar()
}
