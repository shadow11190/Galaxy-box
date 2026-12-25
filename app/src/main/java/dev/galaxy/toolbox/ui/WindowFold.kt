package dev.galaxy.toolbox.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntRect
import androidx.window.layout.DisplayFeature
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker

/** The line that divides the window while a foldable stands half open, in pixels of the window. */
@Immutable internal data class WindowFold(val bounds: IntRect, val vertical: Boolean)

/** Null on ordinary phones and on a foldable that lies flat: a flat screen is one surface. */
internal val LocalWindowFold = compositionLocalOf<WindowFold?> { null }

internal fun List<DisplayFeature>.separatingFold(): WindowFold? = filterIsInstance<FoldingFeature>().firstOrNull { it.isSeparating }?.let { fold ->
    WindowFold(IntRect(fold.bounds.left, fold.bounds.top, fold.bounds.right, fold.bounds.bottom), fold.orientation == FoldingFeature.Orientation.VERTICAL)
}

@Composable internal fun rememberWindowFold(): WindowFold? {
    val activity = LocalActivity.current ?: return null
    val fold = produceState<WindowFold?>(null, activity) {
        // Phones without the window extensions simply never report a fold.
        runCatching { WindowInfoTracker.getOrCreate(activity).windowLayoutInfo(activity).collect { value = it.displayFeatures.separatingFold() } }
    }
    return fold.value
}

/** Keeps a floating element on one side of a half open device: right of an upright fold, above a lying one, where no keyboard covers it. */
@Composable internal fun Modifier.besideFold(): Modifier {
    val fold = LocalWindowFold.current ?: return this
    val window = LocalWindowInfo.current.containerSize
    val room = with(LocalDensity.current) {
        if (fold.vertical) PaddingValues.Absolute(left = fold.bounds.right.toDp())
        else PaddingValues.Absolute(bottom = (window.height - fold.bounds.top).coerceAtLeast(0).toDp())
    }
    return padding(room).consumeWindowInsets(room)
}

/** Two columns whose gap lies on the fold, so that no card runs across it. */
internal class FoldedColumns(val firstColumn: Int, private val gap: Int) : StaggeredGridCells {
    override fun Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int): IntArray {
        val first = firstColumn.coerceIn(0, availableSize)
        return intArrayOf(first, (availableSize - first - spacing).coerceAtLeast(0))
    }
    override fun equals(other: Any?) = other is FoldedColumns && other.firstColumn == firstColumn && other.gap == gap
    override fun hashCode() = 31 * firstColumn + gap

    companion object {
        /** Width of the first column and the gap for a page area of [width] that starts at [left]; null if a side gets too narrow. */
        fun measure(fold: WindowFold?, left: Int, width: Int, side: Int, gap: Int, narrowest: Int): FoldedColumns? {
            if (fold == null || !fold.vertical) return null
            val middle = (fold.bounds.left + fold.bounds.right) / 2
            val space = maxOf(gap, fold.bounds.width)
            val first = middle - space / 2 - left - side
            val second = left + width - side - (middle + space / 2)
            return if (first >= narrowest && second >= narrowest) FoldedColumns(first, space) else null
        }
    }
    val spacing: Int get() = gap
}

internal val NarrowestFoldedColumn: Dp = Dp(240f)
