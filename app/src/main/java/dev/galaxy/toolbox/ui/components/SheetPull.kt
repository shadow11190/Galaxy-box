package dev.galaxy.toolbox.ui

import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Lets a sheet at the lower edge go with the finger: pulled far enough or thrown down it closes, otherwise it goes back up. */
@Stable internal class SheetPull(private val scope: CoroutineScope, private val fast: Float, private val onClose: () -> Unit) {
    private var way by mutableFloatStateOf(0f)
    private var height = 0
    private var touched = false
    private var back: Job? = null

    internal fun move(by: Float): Float {
        back?.cancel()
        val before = way
        way = (way + by).coerceAtLeast(0f)
        return way - before
    }

    internal fun release(velocity: Float) {
        if (way == 0f) return
        if (velocity > fast || way > height / 4f && velocity > -fast) onClose() else goBack(velocity)
    }

    /** Also for a sheet that is opened again while it is still closing. */
    internal fun goBack(velocity: Float = 0f) {
        back?.cancel()
        if (way > 0f) back = scope.launch { animate(way, 0f, velocity) { value, _ -> way = value.coerceAtLeast(0f) } }
    }

    /** A list scrolls to its start first and pulls the sheet from there. A mouse wheel never lets go, so it does not pull. */
    private val content = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource) =
            if (available.y < 0f && way > 0f && touched) Offset(0f, move(available.y)) else Offset.Zero
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) =
            if (available.y > 0f && touched && source == NestedScrollSource.UserInput) Offset(0f, move(available.y)) else Offset.Zero
        override suspend fun onPreFling(available: Velocity): Velocity {
            if (way == 0f) return Velocity.Zero
            release(available.y)
            return available
        }
    }

    /** For the sheet itself. */
    val sheet = Modifier.offset { IntOffset(0, way.roundToInt()) }.onSizeChanged { height = it.height }.pointerInput(this) {
        awaitPointerEventScope { while (true) touched = awaitPointerEvent(PointerEventPass.Initial).changes.any { it.pressed } }
    }.nestedScroll(content)
}

@Composable internal fun rememberSheetPull(onClose: () -> Unit): SheetPull {
    val scope = rememberCoroutineScope()
    val close by rememberUpdatedState(onClose)
    val fast = with(LocalDensity.current) { 500.dp.toPx() }
    return remember(scope, fast) { SheetPull(scope, fast) { close() } }
}

/** For the title of the sheet, which does not scroll. */
@Composable internal fun Modifier.pulls(pull: SheetPull): Modifier =
    draggable(rememberDraggableState { pull.move(it) }, Orientation.Vertical, onDragStopped = { pull.release(it) })

/** The short bar at the top that tells that a sheet can be pulled. */
@Composable internal fun SheetGrabber(modifier: Modifier = Modifier) =
    Spacer(modifier.padding(top = 5.dp).size(36.dp, 5.dp).background(GalaxyPalette.onSurfaceVariant.copy(alpha = .4f), CircleShape))
