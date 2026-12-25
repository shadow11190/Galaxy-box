package dev.galaxy.toolbox.monitor

import android.util.Size
import kotlin.math.roundToInt

/**
 * Where the floating panel lies, as a share of the room it can move in: 0 is the left or upper edge, 1 the right or lower one.
 * A place in pixels would be off the screen after folding, rotating or a lower resolution; a share always fits and keeps its side.
 */
internal data class PanelSpot(val across: Float = 0f, val down: Float = 0f) {
    fun x(area: Size, panel: Size) = (across * (area.width - panel.width).coerceAtLeast(0)).roundToInt()
    fun y(area: Size, panel: Size) = (down * (area.height - panel.height).coerceAtLeast(0)).roundToInt()

    /** The spot for this offset, kept on the screen. Where the panel has no room to move, its side is remembered. */
    fun moved(x: Int, y: Int, area: Size, panel: Size) = PanelSpot(
        share(x, area.width - panel.width) ?: across, share(y, area.height - panel.height) ?: down)

    private fun share(offset: Int, room: Int) = if (room <= 0) null else (offset.toFloat() / room).coerceIn(0f, 1f)
}
