package dev.galaxy.toolbox.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.spring
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable internal fun AppButton(text: String, onClick: () -> Unit,
    modifier: Modifier = Modifier, enabled: Boolean = true) {
    GalaxyPrimaryTextButton(text, onClick, modifier, enabled)
}

@Composable internal fun AppSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier, enabled: Boolean = true) {
    GalaxySwitch(checked, onCheckedChange, modifier, enabled)
}

/** Passes a change on and lets the phone answer with the light tick of a switch. */
@Composable internal fun rememberSwitchFeedback(onCheckedChange: (Boolean) -> Unit): (Boolean) -> Unit {
    val haptics = LocalHapticFeedback.current
    val latest by rememberUpdatedState(onCheckedChange)
    return remember(haptics) {
        { on -> haptics.performHapticFeedback(if (on) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff); latest(on) }
    }
}

/** For library controls whose changes are already answered by [rememberSwitchFeedback]. */
private object NoHaptics : HapticFeedback { override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) = Unit }

/**
 * A tap anywhere on a row works its switch, and screen readers find one element that is called like the texts in the
 * row. The switch inside still takes taps and drags; [silentSwitch] keeps it from being found a second time.
 */
@Composable internal fun Modifier.switchRow(checked: Boolean, onCheckedChange: (Boolean) -> Unit): Modifier =
    toggleable(checked, interactionSource = null, indication = null, role = Role.Switch,
        onValueChange = rememberSwitchFeedback(onCheckedChange))
internal fun Modifier.silentSwitch(): Modifier = focusProperties { canFocus = false }.clearAndSetSemantics { }

/**
 * Equal segments on one track. A tap slides the selection; a finger on the selected segment raises it into a
 * lens that can be dragged. Long labels wrap; the row scrolls only when a single word cannot fit.
 */
@Composable internal fun <T> AppSegmentedControl(options: List<T>, selected: T, label: (T) -> String,
    onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    val tokens = LocalAppDesignTokens.current
    val liquid = LocalLiquidControls.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val density = LocalDensity.current.density
    val capsule = RoundedCornerShape(50)
    val index = options.indexOf(selected).coerceAtLeast(0)
    val scope = rememberCoroutineScope()
    val motion = remember(options.size) {
        ThumbMotion(scope, index.toFloat(), ThumbMotion.SegmentTap, up = ThumbMotion.Large, down = ThumbMotion.Large, width = 100f)
    }
    val scroll = rememberScrollState()
    var row by remember { mutableStateOf(IntSize.Zero) }
    var view by remember { mutableStateOf(IntSize.Zero) }
    val inset = 3f
    fun slot() = ((row.width / density - 2 * inset) / options.size).coerceAtLeast(1f)
    fun rowStart() = (if (rtl) view.width - row.width + scroll.value else -scroll.value) / density
    fun centerAt(place: Float) = rowStart() + inset + ((if (rtl) options.lastIndex - place else place) + .5f) * slot()
    fun slotAt(px: Float): Int = ((px / density - rowStart() - inset) / slot()).toInt().coerceIn(options.indices)
        .let { if (rtl) options.lastIndex - it else it }
    val latestIndex by rememberUpdatedState(index)
    val latestSelect by rememberUpdatedState(onSelect)
    val haptics = LocalHapticFeedback.current
    SideEffect { motion.liquid = liquid; motion.where = { centerAt(motion.place) } }
    LaunchedEffect(index) { if (!motion.dragging) motion.slideTo(index.toFloat()) }
    val track = rememberLayerBackdrop()
    val scrolls = scroll.maxValue in 1 until Int.MAX_VALUE
    BoxWithConstraints(modifier.fillMaxWidth().onSizeChanged { view = it }
        // A row that scrolls keeps its own drag.
        .then(if (scrolls) Modifier else Modifier.pointerInput(motion, rtl) {
            var held = false
            var from = 0f
            var at = 0f
            var over = 0
            thumbGestures(onDown = {
                at = it.x; from = motion.place; over = slotAt(it.x); held = over == latestIndex
                if (held) motion.press()
            }, onDrag = { distance, position ->
                at = position.x
                if (held) {
                    motion.dragTo((from + distance / density / slot() * if (rtl) -1f else 1f).coerceIn(0f, options.lastIndex.toFloat()))
                    // The finger covers the segment. A light tick tells that letting go here would select another one.
                    if (slotAt(at) != over) { over = slotAt(at); haptics.performHapticFeedback(HapticFeedbackType.SegmentTick) }
                }
            }, onEnd = { dragged ->
                val to = if (dragged) slotAt(at) else latestIndex
                motion.release()
                motion.slideTo(to.toFloat(), if (held && dragged) ThumbMotion.SegmentSnap else ThumbMotion.SegmentTap)
                if (dragged && to != latestIndex) latestSelect(options[to])
            })
        })) {
        val available = maxWidth
        Box(Modifier.matchParentSize().then(if (motion.raised) Modifier.layerBackdrop(track) else Modifier)
            .background(tokens.segmentTrack, capsule))
        Box(Modifier.matchParentSize().then(if (scrolls) Modifier.clip(capsule) else Modifier)) {
            LiquidThumb(motion, { DpSize(slot().dp, (view.height / density - 2 * inset).dp) },
                { DpSize((slot() + 24f).dp, (view.height / density - 2 * inset + 16f).dp) }, { centerAt(motion.place) },
                track, tokens.segmentSelected, Modifier.testTag("segment-selection"), edge = tokens.lensEdge, reach = tokens.lensReach)
        }
        Box(Modifier.clip(capsule).horizontalScroll(scroll, enabled = scrolls)) {
            Row(Modifier.widthIn(min = available).width(IntrinsicSize.Min).onSizeChanged { row = it }
                .padding(horizontal = inset.dp).selectableGroup()) {
                options.forEach { option ->
                    Box(Modifier.weight(1f).heightIn(min = 48.dp)
                        .selectable(selected = option == selected, interactionSource = remember { MutableInteractionSource() },
                            indication = null, role = Role.Tab, onClick = { onSelect(option) })
                        .padding(horizontal = 6.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
                        GalaxyText(label(option), color = tokens.foreground, style = GalaxyTypography.labelLarge,
                            fontWeight = if (option == selected) FontWeight.Medium else FontWeight.Normal,
                            textAlign = TextAlign.Center, maxLines = 2)
                    }
                }
            }
        }
    }
}
/** A compact information or settings row without a second card around it. */
@Composable internal fun AppListItem(title: String, modifier: Modifier = Modifier,
    supporting: String? = null, onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null) {
    val ink = GalaxyPalette.onSurface
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp)
        .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
        .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            GalaxyText(title, color = ink, style = GalaxyTypography.bodyLarge)
            supporting?.let { GalaxyText(it, color = Muted, style = GalaxyTypography.bodySmall) }
        }
        trailing?.invoke()
    }
}

@Composable internal fun AppSwitchRow(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    if (LocalAppStyle.current == AppStyle.MIUIX) {
        // By itself MIUIX answers a tap on the switch, but not one on the row beside it.
        val change = rememberSwitchFeedback(onCheckedChange)
        CompositionLocalProvider(LocalHapticFeedback provides NoHaptics) {
            SwitchPreference(checked = checked, onCheckedChange = change,
                title = AppText.translate(title, LocalAppLanguage.current),
                switchColors = miuixSwitchColors(), insideMargin = PaddingValues(0.dp))
        }
    } else {
        AppListItem(title, Modifier.switchRow(checked, onCheckedChange)) { AppSwitch(checked, onCheckedChange, Modifier.silentSwitch()) }
    }
}

/** Choices or buttons in as many rows as they need. In a row that scrolls sideways some of them would stay hidden. */
@Composable internal fun AppFlowRow(modifier: Modifier = Modifier, spacing: Dp = 6.dp,
    alignment: Alignment.Horizontal = Alignment.Start, content: @Composable () -> Unit) {
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing, alignment),
        verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) { content() }
}

/** The dimmed page behind a panel in the same window. A tap closes the panel; screen readers reach it after the panel, unless that is [covered] too. */
@Composable internal fun BoxScope.DismissScrim(opacity: Float, onDismiss: () -> Unit, covered: Boolean = false) {
    val close = AppText.translate("關閉", LocalAppLanguage.current)
    val latest by rememberUpdatedState(onDismiss)
    Box(Modifier.matchParentSize().coveredBy(covered).background(MaterialTheme.colorScheme.scrim.copy(alpha = opacity))
        .pointerInput(Unit) { detectTapGestures { latest() } }
        .semantics(mergeDescendants = true) {
            traversalIndex = 1f
            contentDescription = close
            onClick { latest(); true }
        })
}

/** Something in the same window lies over this part: screen readers must not wander into what nobody can see or press. */
internal fun Modifier.coveredBy(panel: Boolean): Modifier = if (panel) clearAndSetSemantics { } else this

/**
 * A panel in the same window keeps the keyboard to itself while it is [open], as a window of its own would. With a keyboard
 * in use its first control is selected as soon as nothing lies over the panel; a finger on the screen selects nothing.
 */
@Composable internal fun Modifier.keepsKeyboard(open: Boolean, inFront: Boolean = true): Modifier {
    val entrance = remember { FocusRequester() }
    val input = LocalInputModeManager.current
    LaunchedEffect(open && inFront) {
        if (open && inFront && input.inputMode == InputMode.Keyboard) runCatching { entrance.requestFocus() }
    }
    return focusRequester(entrance).focusProperties { onExit = { if (open) cancelFocusChange() } }.focusGroup()
}

/**
 * Same-root dialog so it can sample the page; MIUIX owns its native window dialog. Both stay clear of the keyboard, the
 * system bars and the camera. What does not fit scrolls, while [actions] stay in reach below it.
 */
@Composable internal fun AppDialog(show: Boolean, title: String, onDismiss: () -> Unit,
    modifier: Modifier = Modifier, actions: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) = GlassAreaContent(GlassArea.DIALOGS) { PlainCards {
    val heading = AppText.translate(title, LocalAppLanguage.current)
    if (LocalAppStyle.current == AppStyle.MIUIX) {
        // MIUIX keeps its title in place. In a low window it has to make room for a text field above the keyboard.
        val low = LocalWindowInfo.current.containerDpSize.height < 480.dp
        MiuixContentDialog(show = show, title = heading.takeUnless { low }, onDismissRequest = onDismiss) {
            DialogBody(modifier, actions) {
                if (low) GalaxyText(heading, Modifier.fillMaxWidth(), style = MiuixTheme.textStyles.title4,
                    fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
                content()
            }
        }
        return@PlainCards
    }
    BackHandler(enabled = show, onBack = onDismiss)
    AnimatedVisibility(show,
        enter = fadeIn() + scaleIn(initialScale = .92f, transformOrigin = TransformOrigin(1f, 0f),
            animationSpec = spring(dampingRatio = .84f, stiffness = 440f)),
        exit = fadeOut() + scaleOut(targetScale = .96f, transformOrigin = TransformOrigin(1f, 0f))) {
        Box(Modifier.fillMaxSize().keepsKeyboard(show)) {
            DismissScrim(.38f, onDismiss)
            val shape = GalaxySquircleShape(LocalAppDesignTokens.current.floatingRadius)
            BoxWithConstraints(Modifier.fillMaxSize().besideFold().windowInsetsPadding(WindowInsets.safeDrawing).padding(vertical = 8.dp),
                contentAlignment = Alignment.Center) {
                val low = maxHeight < 280.dp // Between the keyboard and the upper edge of a phone on its side.
                Surface(modifier.widthIn(max = 420.dp).fillMaxWidth()
                    .padding(horizontal = 18.dp).glassSheet(shape, LocalAppDesignTokens.current.dialogTint)
                    .semantics { paneTitle = heading },
                    shape = shape, color = Color.Transparent, contentColor = GalaxyPalette.onSurface) {
                    SheetSurfaceTokens { SolidPanelContent {
                        DialogBody(Modifier.padding(horizontal = 20.dp, vertical = if (low) 12.dp else 20.dp), actions) {
                            GalaxyText(heading, style = GalaxyTypography.titleLarge, fontWeight = FontWeight.SemiBold)
                            content()
                        }
                    } }
                }
            }
        }
    }
} }

/** The title is part of what scrolls, so that a text field finds room above the keyboard in a low window too. */
@Composable private fun DialogBody(modifier: Modifier, actions: (@Composable () -> Unit)?, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
        if (actions != null) AppFlowRow(spacing = 12.dp, alignment = Alignment.End, content = actions)
    }
}
