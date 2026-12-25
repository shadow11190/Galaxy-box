package dev.galaxy.toolbox.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop

/** Inside of the bar at its usual size: round selections, as wide as they are high. */
private val RailBreadth = 64.dp
private val RailSlot = 58.dp
private val RailBefore = 12.dp
private val RailAfter = 8.dp

/** Not the keyboard: a bar that shrinks above it would move every button away from the finger. */
private val RailInsets: WindowInsets
    @Composable get() = WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Vertical + WindowInsetsSides.Start)

/** Names in large text need more room, but never more than the pages can spare. */
@Composable private fun railScale() = LocalDensity.current.fontScale.coerceIn(1f, 1.3f)

/** What the pages leave free for the bar, together with a camera or a system bar beside it. */
@Composable internal fun navigationRailWidth(): Dp = RailBefore + RailBreadth * railScale() + NavigationInset * 2 + RailAfter +
    RailInsets.asPaddingValues().calculateStartPadding(LocalLayoutDirection.current)

/** The bar of a wide window: the same glass as at the lower edge of a narrow one, but standing at the side. */
@Composable internal fun AdaptiveNavigationRail(
    pages: List<String>, selected: Int, onSelect: (Int) -> Unit,
    backdrop: Backdrop, backgroundVisible: Boolean, motion: NavigationMotion, watch: () -> Any?, modifier: Modifier = Modifier,
) {
    if (pages.isEmpty()) return
    val tier = glassTier(GlassArea.NAVIGATION)
    val scale = railScale()
    BoxWithConstraints(modifier.fillMaxHeight().width(navigationRailWidth()).windowInsetsPadding(RailInsets)
        .padding(start = RailBefore, end = RailAfter, top = 8.dp, bottom = 8.dp)
        .semantics { isTraversalGroup = true }, contentAlignment = Alignment.Center) {
        // Half a window can be very low. The slots shrink with it, and the last thing to go are the names.
        val slot = ((maxHeight - NavigationInset * 2) / pages.size).coerceAtMost(RailSlot * scale)
        val names = slot >= (30f + 16f * LocalDensity.current.fontScale).dp
        val breadth = (RailBreadth * scale).coerceAtMost(if (names) maxWidth - NavigationInset * 2 else slot.coerceAtLeast(40.dp))
        val bar = @Composable {
            GlassBar(pages, selected, onSelect, backdrop, tier == GlassTier.REFRACTIVE, motion, backgroundVisible, breadth,
                Modifier.size(breadth + NavigationInset * 2, slot * pages.size + NavigationInset * 2).testTag("navigation-optical-container"),
                upright = true, names = names)
        }
        GlassAreaContent(GlassArea.NAVIGATION) {
            if (backgroundVisible) AdaptiveGlass(rememberGlassAppearance(SampleArea.ELEMENT), watch, bar) else bar()
        }
    }
}
