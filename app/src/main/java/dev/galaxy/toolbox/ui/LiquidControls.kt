/*
 * Sizes and motion of the switch, the slider thumb and the segments follow Liquidum (MIT, Copyright (c) 2026
 * Mohammed AL-Samarraie), lib/src/controls/, measured on iOS 26.5. Galaxy box modifications: Compose
 * semantics and gestures, theme tokens, 48 dp touch targets, the Material slider underneath, flat fallback.
 * See THIRD_PARTY_NOTICES.md.
 */
package dev.galaxy.toolbox.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider as MaterialSlider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCanvasBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** Controls refract only their own track, so they may do it inside a solid panel too. */
internal val LocalLiquidControls = staticCompositionLocalOf { false }

private val Capsule = RoundedCornerShape(50)
private val ThumbSize = DpSize(37.dp, 24.dp)

/**
 * One finger on a thumb. A drag starts after the usual slop, so a scrolling page can still take over.
 * [onDrag] gets the whole distance in px, [onEnd] whether a drag was completed.
 */
internal suspend fun PointerInputScope.thumbGestures(onDown: (Offset) -> Unit, onDrag: (distance: Float, at: Offset) -> Unit,
    onEnd: (dragged: Boolean) -> Unit) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false)
    var dragged = false
    var completed = false
    onDown(down.position)
    try {
        val start = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ ->
            change.consume(); dragged = true
            onDrag(change.position.x - down.position.x, change.position)
        }
        if (start != null) completed = horizontalDrag(start.id) { change ->
            onDrag(change.position.x - down.position.x, change.position)
            change.consume()
        }
    } finally { onEnd(dragged && completed) }
}

/**
 * The part of a control under the finger: a flat capsule at rest, clear glass over [track] while it is held.
 * [center] is its middle in dp from the left edge of the surrounding box.
 */
@Composable internal fun BoxScope.LiquidThumb(motion: ThumbMotion, rest: () -> DpSize, raised: () -> DpSize, center: () -> Float,
    track: LayerBackdrop, color: Color, modifier: Modifier = Modifier, edge: Dp, reach: Dp, elevation: Dp = 0.dp) {
    val behind = LocalAppDesignTokens.current.cardSurface
    val glass = LocalCardGlass.current.takeIf { LocalCardGround.current != null }
    var place by remember { mutableStateOf(Offset.Zero) }
    val latestRest by rememberUpdatedState(rest)
    val latestRaised by rememberUpdatedState(raised)
    Box(modifier.matchParentSize().layout { measurable, constraints ->
        val size = if (motion.raised) raised() else rest()
        val placeable = measurable.measure(Constraints.fixed(size.width.roundToPx().coerceAtLeast(1), size.height.roundToPx().coerceAtLeast(1)))
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeable.place(((center() + motion.drift).dp.toPx() - placeable.width / 2f).roundToInt(),
                ((constraints.maxHeight - placeable.height) / 2f).roundToInt())
        }
    }.then(if (motion.raised) {
        val card = rememberCanvasBackdrop { if (glass != null) drawCard(glass, place) else drawRect(behind) }
        (if (glass != null) Modifier.onGloballyPositioned { place = glass.placeOf(it) } else Modifier).glassLens(Capsule, rememberCombinedBackdrop(card, track), { motion.lift }, edge, reach, {
            val full = latestRaised()
            val now = lerp(latestRest(), full, motion.growth)
            scaleX = now.width / full.width * motion.bodyX
            scaleY = now.height / full.height * motion.bodyY
        }) { raised ->
            drawRect(color, alpha = 1f - raised)
        }
    } else (if (elevation > 0.dp) Modifier.shadow(elevation, Capsule) else Modifier).background(color, Capsule)))
}

/** Track 63 x 28 dp. The thumb can be tapped or dragged and takes the side it is let go on. */
@Composable internal fun LiquidSwitch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier, enabled: Boolean) {
    val tokens = LocalAppDesignTokens.current
    val liquid = LocalLiquidControls.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val scope = rememberCoroutineScope()
    val motion = remember { ThumbMotion(scope, if (checked) 1f else 0f, ThumbMotion.SwitchTravel, down = ThumbMotion.SwitchDown, minimum = .15f) }
    val latest by rememberUpdatedState(checked)
    val report by rememberUpdatedState(onCheckedChange)
    fun centerAt(place: Float): Float = (2f + 18.5f + place.coerceIn(0f, 1f) * 22f).let { if (rtl) 63f - it else it } + motion.pull
    SideEffect { motion.liquid = liquid; motion.where = { centerAt(motion.place) } }
    LaunchedEffect(checked) { if (!motion.dragging) motion.slideTo(if (checked) 1f else 0f) }
    val track = rememberLayerBackdrop()
    val source = remember { MutableInteractionSource() }
    val touch = if (onCheckedChange == null) Modifier else Modifier
        .toggleable(checked, source, indication = null, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
        .then(if (!enabled) Modifier else Modifier.pointerInput(motion, rtl) {
            var from = 0f
            thumbGestures(onDown = { motion.press(); from = motion.place }, onDrag = { distance, _ ->
                val raw = from + distance.toDp().value / 22f * if (rtl) -1f else 1f
                // Past the end the lens still follows the finger a little.
                motion.dragTo(raw.coerceIn(0f, 1f), pull = .31f * (raw - raw.coerceIn(0f, 1f)) * 22f * if (rtl) -1f else 1f)
                motion.sweepTo(if (raw > .5f) 1f else 0f)
            }, onEnd = { dragged ->
                val on = if (dragged) motion.place > .5f else latest
                motion.release(); motion.slideTo(if (on) 1f else 0f)
                if (on != latest) {
                    report?.invoke(on)
                    // The owner may refuse the change. Then the thumb goes back.
                    scope.launch { repeat(2) { withFrameNanos {} }; if (!motion.dragging) motion.slideTo(if (latest) 1f else 0f) }
                }
            })
        })
    Box(modifier.then(touch).size(63.dp, 48.dp).alpha(if (enabled) 1f else .5f), contentAlignment = Alignment.Center) {
        Spacer(Modifier.size(63.dp, 28.dp).then(if (motion.raised) Modifier.layerBackdrop(track) else Modifier).drawBehind {
            drawRoundRect(lerp(tokens.switchTrackOff, tokens.accent, motion.sweep), cornerRadius = CornerRadius(size.height / 2f))
        })
        LiquidThumb(motion, { ThumbSize }, { DpSize(58.dp, 38.33.dp) }, { centerAt(motion.place) }, track, tokens.switchThumb,
            edge = 6.9.dp, reach = 19.dp)
    }
}

/** The Material slider keeps its behavior and semantics. Only its track and thumb are drawn here. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun LiquidSlider(value: Float, onValueChange: (Float) -> Unit, modifier: Modifier, enabled: Boolean,
    valueRange: ClosedFloatingPointRange<Float>, steps: Int, onValueChangeFinished: (() -> Unit)?) {
    val tokens = LocalAppDesignTokens.current
    val liquid = LocalLiquidControls.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val motion = remember { ThumbMotion(scope, 0f, ThumbMotion.SwitchTravel) }
    var width by remember { mutableIntStateOf(0) }
    var finger by remember { mutableStateOf(false) }
    val range = valueRange.endInclusive - valueRange.start
    val fraction = if (range > 0f) ((value - valueRange.start) / range).coerceIn(0f, 1f) else 0f
    val travel = (width / density.density - ThumbSize.width.value).coerceAtLeast(0f)
    val center by rememberUpdatedState(ThumbSize.width.value / 2f + travel * if (rtl) 1f - fraction else fraction)
    SideEffect { motion.liquid = liquid; motion.where = { center } }
    // A touch beside the thumb raises it as soon as it starts to follow the finger.
    LaunchedEffect(value) { if (finger) motion.press() }
    val track = rememberLayerBackdrop()
    MaterialSlider(
        value = value, onValueChange = onValueChange, enabled = enabled, valueRange = valueRange, steps = steps,
        onValueChangeFinished = onValueChangeFinished,
        modifier = modifier.alpha(if (enabled) 1f else .5f).onSizeChanged { width = it.width }.then(if (!enabled) Modifier else
            Modifier.pointerInput(motion) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    finger = true
                    if (abs(down.position.x.toDp().value - center) <= ThumbSize.width.value / 2f + 8f) motion.press()
                    try {
                        do {
                            val change = awaitPointerEvent(PointerEventPass.Initial)
                                .changes.firstOrNull { it.id == down.id }
                        } while (change?.pressed == true)
                    } finally { finger = false; motion.release() }
                }
            }),
        thumb = {
            Box(Modifier.size(ThumbSize)) {
                LiquidThumb(motion, { ThumbSize }, { DpSize(57.33.dp, 37.dp) }, { ThumbSize.width.value / 2f }, track, tokens.switchThumb,
                    edge = 6.7.dp, reach = 18.5.dp, elevation = 2.dp)
            }
        },
        track = { state ->
            val span = state.valueRange.endInclusive - state.valueRange.start
            val share = if (span > 0f) ((state.value - state.valueRange.start) / span).coerceIn(0f, 1f) else 0f
            // Material ends the track at the middle of the thumb. This one runs under the whole thumb.
            Spacer(Modifier.fillMaxWidth().layout { measurable, constraints ->
                val more = ThumbSize.width.roundToPx()
                val placeable = measurable.measure(constraints.copy(minWidth = constraints.maxWidth + more, maxWidth = constraints.maxWidth + more))
                layout(constraints.maxWidth, placeable.height) { placeable.place(-more / 2, 0) }
            }.height(6.dp).then(if (motion.raised) Modifier.layerBackdrop(track) else Modifier).drawBehind {
                val round = CornerRadius(size.height / 2f)
                drawRoundRect(tokens.sliderTrack, cornerRadius = round)
                val inset = ThumbSize.width.toPx() / 2f
                val end = inset + (size.width - 2f * inset) * share
                drawRoundRect(tokens.accent, topLeft = Offset(if (rtl) size.width - end else 0f, 0f), size = Size(end, size.height), cornerRadius = round)
            })
        },
    )
}
