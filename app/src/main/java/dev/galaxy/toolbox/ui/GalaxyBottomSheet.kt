package dev.galaxy.toolbox.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset

/** Keeps MIUIX's close animation mounted until the parent dismisses the detail page. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GalaxyBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState? = null,
    containerColor: Color = Panel,
    hostedByMiuixScaffold: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) = PlainCards {
    KeepCard()
    if (LocalAppStyle.current == AppStyle.MIUIX) {
        var shown by remember { mutableStateOf(true) }
        MiuixContentSheet(show = shown, modifier = modifier,
            onDismissRequest = { shown = false }, onDismissFinished = onDismissRequest,
            hostedByMiuixScaffold = hostedByMiuixScaffold) {
            SheetSurfaceTokens { Column(Modifier.fillMaxWidth(), content = content) }
        }
    } else {
        // Half of a low window, such as a phone on its side, shows hardly more than the title. There the sheet opens fully.
        val low = LocalWindowInfo.current.containerDpSize.height < 640.dp
        // The key keeps a sheet that was half open before the phone was turned from being restored to a height it no longer has.
        val state = sheetState ?: key(low) { rememberModalBottomSheetState(skipPartiallyExpanded = low) }
        ModalBottomSheet(onDismissRequest = onDismissRequest, modifier = modifier, sheetState = state,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), containerColor = containerColor) {
            Column(Modifier.clearOfSides(), content = content)
        }
    }
}

/**
 * Keeps the content of a sheet in the middle of the window clear of a camera or a bar at the side. It gives way only as
 * far as the sheet reaches below them: in a wide window it ends before that. [margin] is for content that has none itself.
 */
@Composable internal fun Modifier.clearOfSides(margin: Dp = 0.dp): Modifier {
    val sides = WindowInsets.safeDrawing
    val window = LocalWindowInfo.current.containerSize.width
    return layout { measurable, constraints ->
        val beside = ((window - constraints.maxWidth) / 2).coerceAtLeast(0)
        val left = (sides.getLeft(this, layoutDirection) + margin.roundToPx() - beside).coerceAtLeast(0)
        val right = (sides.getRight(this, layoutDirection) + margin.roundToPx() - beside).coerceAtLeast(0)
        val content = measurable.measure(constraints.offset(horizontal = -left - right))
        layout(constraints.constrainWidth(content.width + left + right), content.height) { content.place(left, 0) }
    }
}
