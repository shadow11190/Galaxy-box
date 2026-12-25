package dev.galaxy.toolbox.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.rememberBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import dev.galaxy.toolbox.model.HardwareCategory
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filter
import kotlin.math.roundToInt

/** Where the row is wider than its tabs, they share the room and the row ends with the cards below it. */
private object SpreadTabs : Arrangement.Horizontal {
    override val spacing = 2.dp
    override fun Density.arrange(totalSize: Int, sizes: IntArray, layoutDirection: LayoutDirection, outPositions: IntArray) =
        with(Arrangement.SpaceBetween) { arrange(totalSize, sizes, layoutDirection, outPositions) }
}

/**
 * State belongs to ToolboxApp, outside category-dependent LazyColumn items and page layers. So does the [appearance]: the row
 * exists anew whenever it begins or ends to stay in sight, and must not start from the side of the theme each time.
 * [watch] changes whenever the page behind the row may have.
 */
@Composable internal fun HardwareCategoryTabs(category: HardwareCategory, onCategory: (HardwareCategory) -> Unit, state: LazyListState,
    appearance: GlassAppearance = rememberGlassAppearance(SampleArea.ELEMENT), watch: () -> Any? = { null }) {
    LaunchedEffect(category) {
        snapshotFlow { state.layoutInfo.viewportEndOffset }.filter { it > 0 }.collectLatest {
            val layout = state.layoutInfo
            val selected = layout.visibleItemsInfo.firstOrNull { it.key == category.name }
            if (selected == null) state.animateScrollToItem(category.ordinal)
            else {
                // Keep the user's offset when the selection is already visible; only reveal a clipped tab.
                val delta = when {
                    selected.offset < layout.viewportStartOffset -> selected.offset - layout.viewportStartOffset
                    selected.offset + selected.size > layout.viewportEndOffset -> selected.offset + selected.size - layout.viewportEndOffset
                    else -> 0
                }
                if (delta != 0) state.animateScrollBy(delta.toFloat())
            }
        }
    }
    GlassAreaContent(GlassArea.TABS) { AdaptiveGlass(appearance, watch) { CategoryRow(category, onCategory, state) } }
}

private val Capsule = RoundedCornerShape(50)
/** A tap keeps the lens up for this many seconds, like the one of the navigation bar. */
private const val LensHang = .22f

/** The same glass as the navigation bar; without glass a flat track. */
@Composable private fun CategoryRow(category: HardwareCategory, onCategory: (HardwareCategory) -> Unit, state: LazyListState) {
    val tokens = LocalAppDesignTokens.current
    val tier = LocalGlassTier.current
    val backdrop = LocalGlass.current.backdrop
    val flat = tier == GlassTier.OFF
    // Refracting glass swells under a finger and lights up, and its selection travels as a clear lens.
    val optical = tier == GlassTier.REFRACTIVE && backdrop != null
    val press = rememberGlassPress()
    val swell: GraphicsLayerScope.() -> Unit = {
        scaleX = press.scaleX; scaleY = press.scaleY
        translationX = press.shift.x.dp.toPx(); translationY = press.shift.y.dp.toPx()
    }
    val scope = rememberCoroutineScope()
    val selection = remember { ThumbMotion(scope, category.ordinal.toFloat(), ThumbMotion.SegmentTap,
        up = ThumbMotion.Large, down = ThumbMotion.Large, minimum = LensHang, width = 80f) }
    val density = LocalDensity.current.density
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    SideEffect {
        selection.liquid = optical
        // From the left edge, because the lens leans against its way on the screen.
        selection.where = { (state.middleOf(selection.place)?.let { if (rtl) state.layoutInfo.viewportSize.width - it else it } ?: 0f) / density }
    }
    LaunchedEffect(category) { selection.slideTo(category.ordinal.toFloat()) }
    val panelLayer = rememberGraphicsLayer()
    val panelCopy = rememberLayerBackdrop(panelLayer)
    Box(if (optical) Modifier.glassTouch(press) else Modifier) {
        if (!flat) Box(Modifier.matchParentSize().testTag("hardware-category-glass")
            .onSizeChanged {
                panelLayer.setRoundRectOutline(cornerRadius = minOf(it.width, it.height) / 2f)
                panelLayer.clip = true
            }
            .glassSurface(Capsule, backdrop, layer = swell.takeIf { optical }, record = panelCopy.takeIf { optical }, glow = {
                val light = press.lightCenter
                touchGlow(press.press, Offset(light.x.dp.toPx(), light.y.dp.toPx()), tokens.navigationGlowRadius.toPx(),
                    press.lightSpread, tokens.glassTouchGlow, tokens.glassPressGlow)
            }))
        Box((if (optical) Modifier.graphicsLayer(swell) else Modifier)
            // The track is only a shade of the page. With the page color below it, the names can be read on a picture as well.
            .then(if (flat) Modifier.clip(Capsule).background((LocalPageTokens.current ?: tokens).background.copy(alpha = 1f)).background(tokens.segmentTrack) else Modifier).padding(NavigationInset)) {
            // Overlay stays independent of the list so the selection can cross the gaps between tabs.
            CategorySelection(category, state, selection, backdrop.takeIf { optical }, panelCopy.takeIf { optical })
            val accent = navigationAccent(onGlass = true)
            LazyRow(
                modifier = (if (flat) Modifier else Modifier.clip(Capsule)).fillMaxWidth().selectableGroup().testTag("hardware-category-tabs"),
                state = state,
                horizontalArrangement = SpreadTabs,
            ) {
                items(HardwareCategory.entries, key = { it.name }, contentType = { "hardware-category" }) { item ->
                    val selected = item == category
                    val interaction = remember { MutableInteractionSource() }
                    val pressed by interaction.collectIsPressedAsState()
                    val scale = animateFloatAsState(if (pressed) .96f else 1f,
                        spring(dampingRatio = .8f, stiffness = 420f), label = "hardware-tab-press")
                    val ink by animateColorAsState(if (selected && !flat) accent else GalaxyPalette.onSurface, label = "hardware-tab-ink")
                    Box(
                        Modifier.heightIn(min = 48.dp)
                            .selectable(selected = selected, interactionSource = interaction, indication = null,
                                role = Role.Tab, onClick = {
                                    // A tap shorter than the way to the next frame raises the lens as well.
                                    selection.press(); selection.release()
                                    onCategory(item)
                                })
                            .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        GalaxyText(item.title, color = ink, style = GalaxyTypography.labelLarge)
                    }
                }
            }
        }
    }
}

/** Middle of the selection at [place], a fractional tab number, in px from the start of the row; null while that part of the row is out of sight. */
private fun LazyListState.middleOf(place: Float): Float? {
    val position = place.coerceIn(0f, HardwareCategory.entries.lastIndex.toFloat())
    val leftIndex = position.toInt()
    val fraction = position - leftIndex
    val items = layoutInfo.visibleItemsInfo
    val left = items.firstOrNull { it.index == leftIndex }
    val right = if (fraction > .001f) items.firstOrNull { it.index == leftIndex + 1 } else null
    val anchor = left ?: right ?: return null
    val firstCenter = anchor.offset + anchor.size / 2f
    return if (left != null && right != null) lerp(firstCenter, right.offset + right.size / 2f, fraction) else firstCenter
}

/** The capsule behind the selected tab. On its way to another one it is a clear lens over the [page] and the [panel] of glass. */
@Composable private fun BoxScope.CategorySelection(category: HardwareCategory, state: LazyListState, motion: ThumbMotion, page: Backdrop?, panel: Backdrop?) {
    val tokens = LocalAppDesignTokens.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val density = LocalDensity.current
    val targetWidth by remember(state, category) {
        derivedStateOf { state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == category.ordinal }?.size }
    }
    // Retain the last measured width while scrolling the selection offscreen.
    var lastWidth by remember { mutableIntStateOf(1) }
    SideEffect { targetWidth?.let { lastWidth = it } }
    val fullWidth = targetWidth ?: lastWidth
    val width = animateIntAsState(fullWidth, spring(tokens.springDamping, tokens.springStiffness), label = "hardware-lens-width")
    if (motion.raised && page != null && panel != null) {
        val base = (LocalPageTokens.current ?: tokens).background
        val seenPage = rememberBackdrop(page) { drawPage ->
            drawRect(base, topLeft = Offset(-size.width / 2f, -size.height / 2f), size = size * 2f)
            drawPage()
        }
        // It may stand out above and below, but at the ends of the row only as far as the glass reaches.
        Box(Modifier.matchParentSize().drawWithContent {
            val beyond = NavigationInset.toPx()
            clipRect(left = -beyond, top = -size.height, right = size.width + beyond, bottom = size.height * 2f) { this@drawWithContent.drawContent() }
        }) {
            val rise = 2f * tokens.lensRise.value * density.density
            Box(Modifier.matchParentSize().layout { measurable, constraints ->
                val long = fullWidth + rise.roundToInt()
                val broad = constraints.maxHeight + rise.roundToInt()
                val placeable = measurable.measure(Constraints.fixed(long, broad))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    val middle = state.middleOf(motion.place)
                    if (middle != null) placeable.place(
                        ((if (rtl) constraints.maxWidth - middle else middle) + motion.drift.dp.toPx() - long / 2f).roundToInt(), (constraints.maxHeight - broad) / 2)
                }
            }.glassLens(Capsule, rememberCombinedBackdrop(seenPage, panel), { motion.lift }, tokens.lensBaseEdge, tokens.lensBaseReach, layer = {
                scaleX = (width.value + rise * motion.growth) / (fullWidth + rise) * motion.bodyX
                scaleY = (size.height - rise * (1f - motion.growth)) / size.height * motion.bodyY
            }) { raised ->
                drawRect(tokens.navigationIndicator, alpha = 1f - raised)
                drawRect(tokens.lensTint, alpha = raised)
            })
        }
        return
    }
    Box(Modifier.matchParentSize().then(if (panel != null) Modifier.clip(Capsule) else Modifier)) {
        Box(Modifier.align(Alignment.CenterStart)
            .width(with(density) { width.value.coerceAtLeast(1).toDp() })
            .fillMaxHeight()
            .graphicsLayer {
                val middle = state.middleOf(motion.place)
                if (middle == null) {
                    alpha = 0f
                } else {
                    alpha = 1f
                    translationX = (middle - size.width / 2f) * if (rtl) -1 else 1
                }
            }
            .background(if (LocalGlassTier.current == GlassTier.OFF) tokens.segmentSelected else tokens.navigationIndicator, Capsule)
            .testTag("hardware-category-lens"))
    }
}
