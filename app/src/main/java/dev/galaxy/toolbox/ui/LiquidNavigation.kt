/*
 * Adapted from Kyant's AndroidLiquidGlass catalog (Apache-2.0), tag 1.0.0:
 * commit eada9a8600142c1bd6a5c5fc143d06f599cdfaef
 * catalog/.../components/LiquidBottomTabs.kt and utils/DampedDragAnimation.kt.
 * The raised lens over a hidden accent copy of the tabs follows the same file on branch kmp.
 * Galaxy box modifications: theme, accessible single interactive row, gesture cancellation, compact five-tab
 * layout, upright bar for wide windows, capability fallback and failure handling. See THIRD_PARTY_NOTICES.md.
 */
package dev.galaxy.toolbox.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlin.math.abs
import kotlin.math.roundToInt

internal val NavigationPosition = SemanticsPropertyKey<Float>("NavigationPosition")
internal var SemanticsPropertyReceiver.navigationPosition by NavigationPosition

/** Space between the bar and its selection on every side. */
internal val NavigationInset = 4.dp

/** The bar along the lower edge of the window. */
@Composable internal fun GlassNavigation(pages: List<String>, selected: Int, onSelect: (Int) -> Unit,
    backdrop: Backdrop, blur: Boolean, motion: NavigationMotion? = null, backgroundVisible: Boolean = true) {
    val tokens = LocalAppDesignTokens.current
    // 56 dp for the selection, so 64 dp for the bar. Large text may need a little more.
    val contentHeight = maxOf(56f, 28f + 16f * LocalDensity.current.fontScale).dp
    GlassBar(pages, selected, onSelect, backdrop, blur, motion, backgroundVisible, contentHeight,
        Modifier.fillMaxWidth().testTag("navigation-optical-container")
            .navigationBarsPadding()
            .padding(start = tokens.navigationSideInset, end = tokens.navigationSideInset,
                top = tokens.navigationScrimLead, bottom = tokens.navigationGap)
            .height(contentHeight + NavigationInset * 2))
}

/** Swaps the two directions for a bar that stands [upright]: on the way to its motion, which knows a lying one only, and back. */
private fun Offset.turned(upright: Boolean) = if (upright) Offset(y, x) else this

/** One piece of glass with a slot for every page. [breadth] is the size of its inside across the slots, [names] shows more than icons. */
@Composable internal fun GlassBar(pages: List<String>, selected: Int, onSelect: (Int) -> Unit, backdrop: Backdrop, blur: Boolean,
    motion: NavigationMotion?, backgroundVisible: Boolean, breadth: Dp, modifier: Modifier, upright: Boolean = false, names: Boolean = true) {
    if (pages.isEmpty()) return
    val selection = selected.coerceIn(pages.indices)
    val navigation = motion ?: rememberNavigationMotion(selection, pages.size)
    val density = LocalDensity.current
    val rtl = !upright && LocalLayoutDirection.current == LayoutDirection.Rtl
    val tokens = LocalAppDesignTokens.current
    var lengthPx by remember { mutableIntStateOf(0) }
    val sources = remember(pages.size) { List(pages.size) { MutableInteractionSource() } }
    val latestSelection by rememberUpdatedState(selection)
    val latestOnSelect by rememberUpdatedState(onSelect)
    val capsule = RoundedCornerShape(50)
    val accent = navigationAccent(onGlass = backgroundVisible)
    DisposableEffect(lengthPx, rtl, upright, pages.size, breadth) {
        onDispose { navigation.cancelGesture() }
    }
    // Refracting glass answers a touch: the bar lights up and grows, and its selection rises into a clear lens.
    val optical = blur && LocalGlassTier.current == GlassTier.REFRACTIVE
    val lifted by remember(navigation, optical) { derivedStateOf { optical && navigation.selection.active } }
    val bar = navigation.selection
    SideEffect {
        bar.liquid = optical
        bar.layout(lengthPx / density.density, breadth.value, rtl)
    }
    val overhang by remember(bar) { derivedStateOf { bar.overhang.dp } }
    val edge by navigationEdgeColor()
    val barMotion: GraphicsLayerScope.() -> Unit = {
        val swell = Offset(bar.barScaleX, bar.barScaleY).turned(upright)
        val shift = bar.barShift.turned(upright)
        scaleX = swell.x; scaleY = swell.y
        translationX = shift.x.dp.toPx(); translationY = shift.y.dp.toPx()
    }
    val panelLayer = rememberGraphicsLayer()
    val panelCopy = rememberLayerBackdrop(panelLayer)
    Box(modifier) {
        Box(Modifier.matchParentSize().testTag("navigation-panel")
            .onSizeChanged {
                panelLayer.setRoundRectOutline(cornerRadius = minOf(it.width, it.height) / 2f)
                panelLayer.clip = true
            }
            .then(if (backgroundVisible) Modifier.glassSurface(capsule, backdrop.takeIf { blur },
                layer = barMotion.takeIf { optical }, record = panelCopy.takeIf { optical },
                glow = {
                    val light = bar.lightCenter.turned(upright)
                    touchGlow(bar.press, Offset((light.x.dp + NavigationInset).toPx(), (light.y.dp + NavigationInset).toPx()),
                        tokens.navigationGlowRadius.toPx(), bar.lightSpread, tokens.glassTouchGlow, tokens.glassPressGlow)
                })
                else Modifier))
        Box(Modifier.fillMaxSize().padding(NavigationInset)
            .onSizeChanged { lengthPx = if (upright) it.height else it.width }.testTag(if (upright) "side-navigation" else "bottom-navigation")
            .semantics { navigationPosition = navigation.position }
            .pointerInput(bar, upright) {
                fun at(position: Offset) = Offset(position.x.toDp().value, position.y.toDp().value).turned(upright)
                // Only watches the finger. Whether it taps, drags or leaves is decided below.
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    bar.down(at(down.position))
                    do {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                        if (change?.pressed == true) bar.move(at(change.position))
                    } while (change?.pressed == true)
                }
            }
            .pointerInput(pages.size, lengthPx, rtl, upright, breadth, navigation) {
                if (lengthPx <= 0) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val tracker = VelocityTracker()
                    tracker.addPosition(down.uptimeMillis, down.position)
                    navigation.hold() // Freeze the current visual position, including an interrupted spring.
                    val slot = lengthPx.toFloat() / pages.size
                    fun slots(way: Offset) = way.turned(upright).x / slot * if (rtl) -1f else 1f
                    fun speed() = tracker.calculateVelocity().let { slots(Offset(it.x, it.y)) }
                    var dragged = false
                    var completed = false
                    val begin: (PointerInputChange, Float) -> Unit = { change, _ ->
                        change.consume(); dragged = true
                        tracker.addPosition(change.uptimeMillis, change.position)
                        navigation.dragBy(slots(change.position - down.position), speed())
                    }
                    val follow: (PointerInputChange) -> Unit = { change ->
                        tracker.addPosition(change.uptimeMillis, change.position)
                        navigation.dragBy(slots(change.positionChange()), speed())
                        change.consume()
                    }
                    try {
                        val start = if (upright) awaitVerticalTouchSlopOrCancellation(down.id, begin)
                            else awaitHorizontalTouchSlopOrCancellation(down.id, begin)
                        if (start != null) completed = if (upright) verticalDrag(start.id, follow) else horizontalDrag(start.id, follow)
                    } finally {
                        val destination = navigation.release(commit = dragged && completed)
                        if (dragged && completed && destination != latestSelection) latestOnSelect(destination)
                    }
                }
            }) {
            Box(Modifier.fillMaxSize().then(if (optical) Modifier.graphicsLayer(barMotion) else Modifier)) {
                Box(Modifier.slotIndicator(pages.size, rtl, { bar.index }, { NavigationStretch.of(bar.slideSpeed) }, overhang, upright)
                    .testTag("navigation-indicator")
                    .then(if (lifted) Modifier else Modifier.background(tokens.navigationIndicator, capsule)))
                NavigationSlots(pages.size, upright, overhang, Modifier.fillMaxSize().selectableGroup()) { index, slot ->
                    // Only what lies under the lens takes the accent color, so its edge can cut through a label.
                    NavigationTab(index, pages[index], names, index == selection, sources[index], navigation,
                        if (lifted) GalaxyPalette.onSurface else accent, slot) {
                        navigation.select(index); latestOnSelect(index)
                    }
                }
                if (lifted) NavigationLens(pages, names, navigation, backdrop, panelCopy.takeIf { backgroundVisible }, accent, capsule, overhang, upright) {
                    // The page below the bar is dimmed on screen, but not in the recording. Beside an upright bar it is not dimmed.
                    val top = NavigationInset.toPx() + (breadth.toPx() - size.height) / 2f
                    if (!upright) drawRect(edgeBrush(edge, tokens.navigationEdgeLine.toPx() - top, tokens.navigationEdgeSoftness.toPx()),
                        topLeft = Offset(-size.width / 2f, -size.height / 2f), size = size * 2f)
                }
            }
        }
    }
}

/** Equal places for [count] pages, with [overhang] left free at both ends. */
@Composable private fun NavigationSlots(count: Int, upright: Boolean, overhang: Dp, modifier: Modifier, slot: @Composable (Int, Modifier) -> Unit) {
    if (upright) Column(modifier.padding(vertical = overhang)) { repeat(count) { slot(it, Modifier.weight(1f).fillMaxWidth()) } }
    else Row(modifier.padding(horizontal = overhang)) { repeat(count) { slot(it, Modifier.weight(1f).fillMaxHeight()) } }
}

/**
 * The selection while it is touched or moving: a clear lens over the bar, with an accent-colored copy of all tabs in it.
 * The tabs bend inward at its edge, the bar and the page outward. So the edge of the bar stays visible in the lens.
 */
@Composable private fun BoxScope.NavigationLens(pages: List<String>, names: Boolean, navigation: NavigationMotion, page: Backdrop,
    panel: Backdrop?, accent: Color, shape: Shape, overhang: Dp, upright: Boolean, dimPage: DrawScope.() -> Unit) {
    val tokens = LocalAppDesignTokens.current
    val base = (LocalPageTokens.current ?: tokens).background
    val bar = navigation.selection
    val glyphs = rememberLayerBackdrop()
    // The lens is laid out at its full size. These say how much of it shows at the moment.
    val rise = 2f * tokens.lensRise.value
    fun Density.shares(size: Size): Offset {
        val breadth = (if (upright) size.width else size.height).toDp().value
        return Offset((bar.itemWidth + rise * bar.growth) * bar.bodyX / (bar.itemWidth + rise),
            (breadth - rise * (1f - bar.growth)) * bar.bodyY / breadth).turned(upright)
    }
    val lensShape: GraphicsLayerScope.() -> Unit = { val shares = shares(size); scaleX = shares.x; scaleY = shares.y }
    val seenPage = rememberBackdrop(page) { drawPage ->
        drawRect(base, topLeft = Offset(-size.width / 2f, -size.height / 2f), size = size * 2f)
        drawPage()
        // The page stays in place under a lens that changes its shape, and so does its dimmed part.
        val shares = shares(size)
        scale(1f / shares.x, 1f / shares.y) { dimPage() }
    }
    NavigationSlots(pages.size, upright, overhang, Modifier.matchParentSize().clearAndSetSemantics {}.alpha(0f).layerBackdrop(glyphs)) { index, slot ->
        NavigationTabFace(index, pages[index], names, accent, slot.graphicsLayer {
            val scale = 1f + tokens.lensMagnification * bar.lift
            scaleX = scale; scaleY = scale
        })
    }
    val source = if (panel != null) rememberCombinedBackdrop(seenPage, panel) else seenPage
    val place = Modifier.matchParentSize().layout { measurable, constraints ->
        val long = (bar.itemWidth + rise).dp.roundToPx()
        val broad = (if (upright) constraints.maxWidth else constraints.maxHeight) + rise.dp.roundToPx()
        val placeable = measurable.measure(if (upright) Constraints.fixed(broad, long) else Constraints.fixed(long, broad))
        layout(constraints.maxWidth, constraints.maxHeight) {
            val along = (bar.lensCenter.dp.toPx() - long / 2f).roundToInt()
            if (upright) placeable.place((constraints.maxWidth - broad) / 2, along) else placeable.place(along, (constraints.maxHeight - broad) / 2)
        }
    }
    val layered = LocalGlassRenderer.current == GlassRenderer.LAYERED
    Box(place.glassLens(shape, source, { bar.lift }, tokens.lensBaseEdge, tokens.lensBaseReach, lensShape, signs = glyphs.takeIf { layered }) { raised ->
        drawRect(tokens.navigationIndicator, alpha = 1f - raised)
        drawRect(tokens.lensTint, alpha = raised)
    })
    if (!layered) Box(place.insideLens(shape, glyphs, glassGround(), { bar.lift }, lensShape))
}

/**
 * Places a selection over one of [count] equal slots on every frame without recomposing. The slots stand side by side
 * or, if [upright], below each other. A signed [lead] moves only the leading edge ahead; both edges stay inside the row.
 * The selection is longer than its slot by [overhang] on both sides, and the slots leave that much free at the ends.
 */
internal fun Modifier.slotIndicator(count: Int, rtl: Boolean, position: () -> Float,
    lead: () -> Float = { 0f }, overhang: Dp = 0.dp, upright: Boolean = false): Modifier = layout { measurable, constraints ->
    // Intrinsic queries are unbounded: the selection adds nothing to the size of its row.
    if (!constraints.hasBoundedWidth || !constraints.hasBoundedHeight) return@layout layout(0, 0) {}
    val length = if (upright) constraints.maxHeight else constraints.maxWidth
    val (start, end) = slotSpan(length.toFloat(), count, rtl, position(), lead(), overhang.toPx())
    val long = (end - start).roundToInt()
    val placeable = measurable.measure(if (upright) Constraints.fixed(constraints.maxWidth, long) else Constraints.fixed(long, constraints.maxHeight))
    layout(constraints.maxWidth, constraints.maxHeight) {
        if (upright) placeable.place(0, start.roundToInt()) else placeable.place(start.roundToInt(), 0)
    }
}

/** Both ends of the selection inside a row of [count] slots. */
private fun slotSpan(width: Float, count: Int, rtl: Boolean, position: Float, lead: Float, overhang: Float): Pair<Float, Float> {
    val slot = (width - 2 * overhang) / count
    val last = count - 1f
    val index = position.coerceIn(0f, last)
    val start = (if (rtl) last - index else index) * slot
    val extra = lead * slot * if (rtl) -1f else 1f
    return (start + minOf(extra, 0f)).coerceAtLeast(0f) to (start + slot + 2 * overhang + maxOf(extra, 0f)).coerceAtMost(width)
}

internal object NavigationStretch {
    private const val MAX = .15f
    /** Peak speed of a one-tab spring, in tabs per second. */
    private const val FULL_SPEED = 6.3f

    /** Signed extra length, as a share of one tab. */
    fun of(velocity: Float): Float =
        if (!velocity.isFinite()) 0f else (velocity / FULL_SPEED).coerceIn(-1f, 1f) * MAX
}

@Composable private fun NavigationTab(index: Int, name: String, named: Boolean, selected: Boolean,
    source: MutableInteractionSource, navigation: NavigationMotion, accent: Color,
    modifier: Modifier, onClick: () -> Unit) {
    val strength = navigation.emphasis(index)
    val tint = lerp(GalaxyPalette.onSurface, accent, strength)
    NavigationTabFace(index, name, named, tint, modifier
        .selectable(selected, source, indication = null, role = Role.Tab, onClick = onClick)
        .then(if (named) Modifier else Modifier.semantics { contentDescription = name })
        .testTag("navigation-page-$index"))
}

@Composable private fun NavigationTabFace(index: Int, name: String, named: Boolean, tint: Color, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)) {
        NavigationGlyph(index, tint)
        if (named) GalaxyText(name, Modifier.fitSlot(), color = tint, style = GalaxyTypography.labelSmall,
            textAlign = TextAlign.Center, maxLines = 1, softWrap = false)
    }
}

/** Large text and long names: a name becomes smaller where its slot is too narrow, but it never loses letters. */
private fun Modifier.fitSlot(): Modifier = layout { measurable, constraints ->
    val name = measurable.measure(constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity))
    val room = if (constraints.hasBoundedWidth) (constraints.maxWidth - NavigationInset.roundToPx() * 2).coerceAtLeast(1) else name.width
    val share = (room.toFloat() / name.width.coerceAtLeast(1)).coerceAtMost(1f)
    val width = minOf(name.width, room)
    layout(width, name.height) { name.placeWithLayer((width - name.width) / 2, 0) { scaleX = share; scaleY = share } }
}
