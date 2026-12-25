package dev.galaxy.toolbox.ui

import android.hardware.display.DisplayManager
import android.view.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntSize

/**
 * Where something lies on the glass itself, however the phone is held: positions in the natural orientation of the screen.
 * [width] and [height] are the size of the picture as it is shown now, [rotation] is the one of the display. A foldable has
 * two screens; [key] stays the same when the phone is turned and differs between the outer and the inner screen.
 */
internal data class PanelGeometry(val width: Int, val height: Int, val rotation: Int) {
    /** Width and height have changed places. */
    val turned: Boolean get() = rotation == Surface.ROTATION_90 || rotation == Surface.ROTATION_270
    /** Without the rotation, because the phone may report it a moment before or after the size. */
    val key: String get() = "${minOf(width, height)}x${maxOf(width, height)}"

    fun toPanel(shown: Offset): Offset = when (rotation) {
        Surface.ROTATION_90 -> Offset(height - shown.y, shown.x)
        Surface.ROTATION_180 -> Offset(width - shown.x, height - shown.y)
        Surface.ROTATION_270 -> Offset(shown.y, width - shown.x)
        else -> shown
    }

    fun fromPanel(point: Offset): Offset = when (rotation) {
        Surface.ROTATION_90 -> Offset(point.y, height - point.x)
        Surface.ROTATION_180 -> Offset(width - point.x, height - point.y)
        Surface.ROTATION_270 -> Offset(width - point.y, point.x)
        else -> point
    }

    /** The four corners clockwise from the top left one, as they are shown now, for values of the natural orientation. */
    fun <T> cornersFromPanel(corners: List<T>): List<T> = List(4) { corners[(it + rotation) % 4] }

    /** The other way round: corners as they are shown now, put into the natural orientation. */
    fun <T> cornersToPanel(corners: List<T>): List<T> = List(4) { corners[(it + 4 - rotation) % 4] }
}

/**
 * The geometry of a picture of [size] over the whole screen. The rotation is asked for anew with every size, and the display
 * tells the rest: turning by half a circle changes neither the size nor the configuration.
 */
@Composable internal fun rememberPanelGeometry(size: IntSize): PanelGeometry {
    val view = LocalView.current
    fun now() = view.display?.rotation ?: Surface.ROTATION_0
    var rotation by remember(view, size) { mutableIntStateOf(now()) }
    DisposableEffect(view, size) {
        val displays = view.context.getSystemService(DisplayManager::class.java)
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(id: Int) = Unit
            override fun onDisplayRemoved(id: Int) = Unit
            override fun onDisplayChanged(id: Int) { rotation = now() }
        }
        displays.registerDisplayListener(listener, null)
        rotation = now()
        onDispose { displays.unregisterDisplayListener(listener) }
    }
    return PanelGeometry(size.width, size.height, rotation)
}
