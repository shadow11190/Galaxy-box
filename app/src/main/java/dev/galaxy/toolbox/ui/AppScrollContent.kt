package dev.galaxy.toolbox.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.LocalPinnableContainer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridScope
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop

/** Cards keep about the width they have on a phone; a wider window shows more of them side by side. */
internal object PageColumns {
    private val Narrowest = 320.dp
    private val Widest = 480.dp
    private const val MOST = 3

    /** Larger text needs wider cards, so it gets fewer columns. */
    fun count(room: Dp, gap: Dp, fontScale: Float): Int =
        ((room + gap) / (Narrowest * fontScale.coerceIn(1f, 1.5f) + gap)).toInt().coerceIn(1, MOST)

    /** One list may use the room up to the next column; columns stop growing where lines get too long to read. */
    fun width(room: Dp, gap: Dp, columns: Int): Dp =
        if (columns == 1) room.coerceAtMost(840.dp) else room.coerceAtMost(Widest * columns + gap * (columns - 1))

    /** Small tiles, such as those of the device tests: at least [least], more where they fit. */
    fun tiles(room: Dp, gap: Dp, fontScale: Float, least: Int): Int =
        ((room + gap) / (104.dp * fontScale.coerceIn(1f, 1.5f) + gap)).toInt().coerceIn(least, 8)
}

/**
 * Reading position of one page. The cards stand in one column in a narrow window and in several in a wide one; their
 * number is the same, so the position survives folding, rotating and resizing.
 */
@Stable internal class PageScroll(index: Int = 0, offset: Int = 0) {
    val grid = LazyStaggeredGridState(index, offset)
    private var columns = 0
    private var kept: Pair<Int, Int>? = null
    val firstVisibleItemIndex get() = grid.firstVisibleItemIndex
    val firstVisibleItemScrollOffset get() = grid.firstVisibleItemScrollOffset

    /** 0 at the start of the page, 1 once the large title has gone: moves the title into the bar. */
    val titleFraction get() = if (firstVisibleItemIndex > 0) 1f else (firstVisibleItemScrollOffset / 90f).coerceIn(0f, 1f)

    /** Takes the position along when the window gets another number of columns. */
    fun show(next: Int) {
        if (next == columns) return
        if (columns > 0) kept = beginning(columns > 1).also { (index, offset) -> grid.requestScrollToItem(index, offset) }
        columns = next
    }

    /** Card and offset the page begins with. [beside]: with cards side by side, one of which only the lower edge is left does not count. */
    private fun beginning(beside: Boolean): Pair<Int, Int> {
        val edge = grid.layoutInfo.viewportSize.height / 10
        val card = if (beside) grid.layoutInfo.visibleItemsInfo.filter { it.offset.y + it.size.height > edge }.minByOrNull { it.index } else null
        return if (card == null) firstVisibleItemIndex to firstVisibleItemScrollOffset else card.index to (-card.offset.y).coerceAtLeast(0)
    }

    /**
     * The first layout in the new form still begins with the card that stood in the first of the old columns, which may
     * lie further up. Only now, with the new columns counted, does the page get exactly the card it began with.
     */
    suspend fun settle() {
        if (kept == null) return
        withFrameNanos { }
        kept?.let { (index, offset) -> grid.requestScrollToItem(index, offset) }
        kept = null
    }

    /** The row of this page that stays in sight while the page scrolls, if it has one. */
    var row: PinnedRow? by mutableStateOf(null)

    /** Distance of the item with [key] from the start of the page in pixels; null once it has left the page at the top. */
    fun place(key: Any): Int? {
        val items = grid.layoutInfo.visibleItemsInfo
        return items.firstOrNull { it.key == key }?.offset?.y ?: FAR_BELOW.takeIf { items.isEmpty() || firstVisibleItemIndex == 0 }
    }

    /** The page starts at its beginning the next time it is laid out, also while it is not on the screen. */
    fun startAtTop() { kept = null; grid.requestScrollToItem(0) }

    suspend fun animateToTop() = grid.animateScrollToItem(0)

    companion object {
        private const val FAR_BELOW = 1_000_000
        val Saver: Saver<PageScroll, *> = listSaver(
            save = { scroll -> scroll.kept?.toList() ?: listOf(scroll.firstVisibleItemIndex, scroll.firstVisibleItemScrollOffset) },
            restore = { PageScroll(it[0], it[1]) })
    }
}

@Composable internal fun rememberPageScroll(): PageScroll = rememberSaveable(saver = PageScroll.Saver) { PageScroll() }

/**
 * A row of a page that stays in sight while everything else scrolls on. On a phone it stops below the title; where the
 * title stands beside the buttons it moves into the title's place. [key] is the key of its item.
 */
@Stable internal class PinnedRow(key: String, scroll: PageScroll, private val content: @Composable () -> Unit) {
    private var place by mutableStateOf(RowPlace())
    private var height by mutableIntStateOf(0)
    /** Way from the upper edge of the title bar to the row, as far as the page still moves it. */
    private val way by derivedStateOf { val gone = -height - 1; scroll.place(key)?.let { maxOf(gone, it + place.start) } ?: gone }
    /** True where the bar with the title takes the row in. */
    val inBar get() = place.bar > 0
    val pinned by derivedStateOf { way < place.bar }
    /** 0 where the row begins to enter the bar, 1 once it stands in it. */
    private val arrived get() = (1f - way.toFloat() / place.bar.coerceAtLeast(1)).coerceIn(0f, 1f)

    fun stand(at: RowPlace) { place = at }

    /** Follows the page until the row has reached the middle of the bar, and gives way to the [buttons] at its end. */
    @Composable fun InBar(buttons: Dp) {
        val edge = GalaxyPalette.background
        val clear = rowIsClear()
        val above = WindowInsets.safeDrawing.getTop(LocalDensity.current).toFloat()
        Row(Modifier.drawBehind {
            if (clear) fadePage(edge, -above, (place.bar - height) / 2f, (place.bar + height) / 2f, arrived)
            else coverPage(edge, -above, (place.bar + height) / 2f, arrived)
        }.layout { measurable, constraints ->
            val covered = (buttons.toPx() - (constraints.maxWidth - place.side - place.width)).coerceAtLeast(0f)
            val width = (place.width - covered * (arrived * 2f).coerceAtMost(1f)).toInt().coerceAtLeast(0)
            val row = measurable.measure(Constraints.fixedWidth(width))
            // As high as the bar: a drawing area without height would leave the page color without its gradient, which paints black.
            layout(constraints.maxWidth, constraints.constrainHeight(place.bar)) { row.placeRelative(place.side, maxOf(way, (place.bar - row.height) / 2)) }
        })
    }

    /** The place of the row in the page; empty while the row itself stands above the page. */
    @Composable fun InPage() {
        if (pinned) Spacer(Modifier.fillMaxWidth().height(with(LocalDensity.current) { height.toDp() }))
        // From inside the page its glass can only see what lies behind the page: a recording of the page would contain the glass itself.
        else SeeingOnly(LocalPageBackdrop.current) { Row() }
    }
    @Composable internal fun Row(modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().onSizeChanged { height = it.height }) { content() }
}

/** Page color between [top] and [bottom] with a short fade below: nothing of the page shows through a row that stays in sight. */
private fun DrawScope.coverPage(color: Color, top: Float, bottom: Float, strength: Float = 1f) {
    val end = bottom + RowFade.toPx()
    drawRect(Brush.verticalGradient(0f to color, (bottom - top) / (end - top) to color, 1f to color.copy(alpha = 0f), startY = top, endY = end),
        Offset(0f, top), Size(size.width, end - top), alpha = strength)
}
/** Behind a row of glass: the page color ends at [start], the upper edge of the row, and the page comes through more and more on the way to its [bottom]. */
private fun DrawScope.fadePage(color: Color, top: Float, start: Float, bottom: Float, strength: Float = 1f) {
    val end = bottom + RowFade.toPx()
    fun at(share: Float) = ((start + (end - start) * share - top) / (end - top)).coerceIn(0f, 1f)
    fun shade(share: Float) = color.copy(alpha = color.alpha * share)
    drawRect(Brush.verticalGradient(0f to color, at(0f) to color, at(.25f) to shade(.84f), at(.5f) to shade(.5f), at(.75f) to shade(.16f), 1f to shade(0f),
        startY = top, endY = end), Offset(0f, top), Size(size.width, end - top), alpha = strength)
}
private val RowFade = 12.dp

/** True where the page can be seen through the row that stays in sight. */
@Composable private fun rowIsClear() = LocalGlass.current.backdrop != null && glassTier(GlassArea.TABS) == GlassTier.REFRACTIVE

/** What lies behind the pages, for glass within a page. */
internal val LocalPageBackdrop = staticCompositionLocalOf<Backdrop?> { null }

@Composable private fun SeeingOnly(backdrop: Backdrop?, content: @Composable () -> Unit) {
    val glass = LocalGlass.current
    CompositionLocalProvider(LocalGlass provides remember(glass, backdrop) { glass.copy(backdrop = backdrop) }, content = content)
}

/** Pixels: [start] from the upper edge of the title bar to the first card, [bar] height of a bar that takes the row in, [side] and [width] of the row. */
@Immutable internal data class RowPlace(val start: Int = 0, val bar: Int = 0, val side: Int = 0, val width: Int = 0)

@Composable internal fun rememberPinnedRow(key: String, scroll: PageScroll, content: @Composable () -> Unit): PinnedRow {
    val latest by rememberUpdatedState(content)
    return remember(key, scroll) { PinnedRow(key, scroll) { latest() } }
}

/** Items that stay as wide as the page when its cards stand in columns. */
private val FullWidth = setOf("heading", "category-tabs", "introduction", "test-grid", "temperature-section",
    "status", "notice", "action", "disclaimer", "empty")
/** Of these, on a half open device: what is tall enough for a side of its own, and what may cross the fold because it scrolls sideways. */
private val OwnSide = setOf("introduction", "test-grid")
private const val CROSSES = "category-tabs"

/** Draw behind the transparent navigation; end padding keeps the final action reachable. */
@Composable internal fun AppScrollContent(insets: PaddingValues, modifier: Modifier = Modifier, state: PageScroll = rememberPageScroll(),
    pinned: PinnedRow? = null, content: LazyListScope.() -> Unit) {
    val tokens = LocalAppDesignTokens.current
    val side = tokens.sideInset
    val gap = tokens.sectionGap
    val scrollConnection = LocalAppNestedScrollConnection.current
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val fold = LocalWindowFold.current.takeIf { direction == LayoutDirection.Ltr }
    // A bar at the side stands beside the cards, although the page itself reaches below it.
    val beside = PaddingValues(start = insets.calculateStartPadding(direction))
    val left = with(density) { maxOf(beside.calculateLeftPadding(direction).roundToPx(), WindowInsets.safeDrawing.getLeft(this, direction)) }
    val safeTop = WindowInsets.safeDrawing.getTop(density)
    val bar = if (LocalTitleInBar.current) titleBarHeight() else 0.dp
    DisposableEffect(state, pinned) {
        state.row = pinned
        onDispose { if (state.row === pinned) state.row = null }
    }
    BoxWithConstraints(Modifier.fillMaxSize().padding(beside).consumeWindowInsets(beside)
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).imePadding()) {
        val room = maxWidth - side * 2
        // A device that stands half open like a book has one column on each side of the fold.
        val folded = with(density) { FoldedColumns.measure(fold, left, constraints.maxWidth, side.roundToPx(), gap.roundToPx(), NarrowestFoldedColumn.roundToPx()) }
        val columns = if (folded != null) 2 else PageColumns.count(room, gap, density.fontScale)
        val width = if (folded != null) maxWidth else PageColumns.width(room, gap, columns) + side * 2
        val top = insets.calculateTopPadding() + 12.dp
        val row = with(density) {
            if (bar == 0.dp) RowPlace() else RowPlace(top.roundToPx() - safeTop, bar.roundToPx(), ((maxWidth - width) / 2 + side).roundToPx(), (width - side * 2).roundToPx())
        }
        // Runs before the page is measured, so its first frame in the new form already stands at the old place.
        SideEffect { state.show(columns); pinned?.stand(row) }
        LaunchedEffect(state, columns) { state.settle() }
        // The row of glass above the cards shows how they slide past below it.
        val above = pinned?.pinned == true && !pinned.inBar
        val clear = above && rowIsClear()
        val cards = rememberLayerBackdrop()
        val area = Modifier.width(width).fillMaxHeight()
            .align(Alignment.TopCenter).then(if (clear) Modifier.captureAppBackdrop(cards) else Modifier).clipToBounds().then(if (scrollConnection != null)
                Modifier.nestedScroll(scrollConnection) else Modifier).then(modifier).testTag("app-scroll-content")
        val padding = PaddingValues(start = side, end = side, top = top, bottom = 16.dp + insets.calculateBottomPadding())
        // Also for a single column: what is open or chosen in a card is lost if the page changes to a container of another kind.
        LazyVerticalStaggeredGrid(folded ?: StaggeredGridCells.Fixed(columns), area,
            state = state.grid, contentPadding = padding, verticalItemSpacing = gap,
            horizontalArrangement = Arrangement.spacedBy(if (folded != null) with(density) { folded.spacing.toDp() } else gap)) {
            ColumnItems(this, folded?.let { with(density) { it.firstColumn.toDp() } }).content()
        }
        if (above) {
            val edge = GalaxyPalette.background
            val behind = LocalPageBackdrop.current
            Box(Modifier.width(width).align(Alignment.TopCenter).drawBehind {
                if (clear) fadePage(edge, 0f, top.toPx(), size.height - RowFade.toPx()) else coverPage(edge, 0f, size.height - RowFade.toPx())
            }.padding(start = side, end = side, top = top, bottom = RowFade)) {
                SeeingOnly(if (behind == null) cards else rememberCombinedBackdrop(behind, cards)) { pinned?.Row() }
            }
        }
    }
}

/** An open sheet or dialog keeps the card it was opened from, also when a smaller window has no more room for that card. */
@Composable internal fun KeepCard() {
    val card = LocalPinnableContainer.current
    DisposableEffect(card) {
        val hold = card?.pin()
        onDispose { hold?.release() }
    }
}

/** Lets a page that is written as a list stand in columns. [beforeFold] is the width up to the fold of a half open device. */
private class ColumnItems(private val grid: LazyStaggeredGridScope, private val beforeFold: Dp?) : LazyListScope {
    private fun wide(contentType: Any?) = contentType in FullWidth && !(beforeFold != null && contentType in OwnSide)
    private fun span(contentType: Any?) = if (wide(contentType)) StaggeredGridItemSpan.FullLine else StaggeredGridItemSpan.SingleLane
    private fun room(contentType: Any?) =
        if (beforeFold != null && wide(contentType) && contentType != CROSSES) Modifier.width(beforeFold) else Modifier.fillMaxWidth()
    override fun item(key: Any?, contentType: Any?, content: @Composable LazyItemScope.() -> Unit) =
        grid.item(key, contentType, span(contentType)) { Parts(room(contentType)) { content() } }
    override fun items(count: Int, key: ((index: Int) -> Any)?, contentType: (index: Int) -> Any?,
        itemContent: @Composable LazyItemScope.(index: Int) -> Unit) =
        grid.items(count, key, contentType, { span(contentType(it)) }) { index -> Parts(room(contentType(index))) { itemContent(index) } }
    override fun stickyHeader(key: Any?, contentType: Any?, content: @Composable LazyItemScope.(Int) -> Unit) =
        grid.item(key, contentType, StaggeredGridItemSpan.FullLine) { Parts(room(contentType)) { content(0) } }
}

/** A list puts the parts of one item below each other; a grid would draw them on top of each other. */
@Composable private inline fun Parts(modifier: Modifier, content: @Composable LazyItemScope.() -> Unit) = Column(modifier) { ColumnItem.content() }

private object ColumnItem : LazyItemScope {
    override fun Modifier.fillParentMaxSize(fraction: Float) = fillMaxWidth(fraction)
    override fun Modifier.fillParentMaxWidth(fraction: Float) = fillMaxWidth(fraction)
    override fun Modifier.fillParentMaxHeight(fraction: Float) = this
    /** Not for parts of an item; no page of this app moves its cards. */
    override fun Modifier.animateItem(fadeInSpec: FiniteAnimationSpec<Float>?, placementSpec: FiniteAnimationSpec<IntOffset>?,
        fadeOutSpec: FiniteAnimationSpec<Float>?) = this
}
