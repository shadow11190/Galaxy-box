package dev.galaxy.toolbox.widgets

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.res.Configuration
import android.util.SizeF
import android.view.MotionEvent
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.galaxy.toolbox.R
import dev.galaxy.toolbox.ui.GalaxyText
import dev.galaxy.toolbox.ui.GalaxyTypography
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.withContext
import kotlin.math.min

/** Room the preview can show: the one the launcher really gave this widget, or a typical one for some home screen cells. */
internal data class PreviewSize(val title: String, val width: Float, val height: Float, val columns: Int = 0, val rows: Int = 0) {
    companion object {
        const val REAL = "目前大小"

        fun all(context: Context, id: Int, kind: WidgetKind): List<PreviewSize> {
            val configuration = context.resources.configuration
            val screen = min(configuration.screenWidthDp, 480).toFloat()
            return listOfNotNull(real(context, id)) + cells(kind).map { (columns, rows) -> typical(columns, rows, if (kind.fiveColumns) 5 else 4, screen) }
        }

        fun real(context: Context, id: Int): PreviewSize? {
            val configuration = context.resources.configuration
            val upright = configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
            val options = AppWidgetManager.getInstance(context).getAppWidgetOptions(id) ?: return null
            fun limit(key: String) = options.getInt(key, 0).toFloat()
            val size = WidgetSizes.onThisScreen(WidgetSizes.listed(options), upright, large = configuration.smallestScreenWidthDp >= 600)
                ?: if (upright) SizeF(limit(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH), limit(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT))
                else SizeF(limit(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH), limit(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT))
            return if (size.width >= 40f && size.height >= 30f) PreviewSize(REAL, size.width, size.height) else null
        }

        /** The cells a widget takes when it is added. */
        fun usual(context: Context, kind: WidgetKind): PreviewSize {
            val (columns, rows) = kind.cells
            return typical(columns, rows, if (kind.fiveColumns) 5 else 4, min(context.resources.configuration.screenWidthDp, 480).toFloat())
        }

        private fun cells(kind: WidgetKind) = when (kind) {
            WidgetKind.WIDE -> (2..6).map { 5 to it }
            WidgetKind.STRIP -> (2..5).map { it to 1 }
            else -> listOf(1 to 1, 2 to 1, 2 to 2, 4 to 1, 4 to 2, 4 to 3, 4 to 4)
        }

        /** Launchers differ a lot. This is about what a phone with six rows of icons gives. */
        private fun typical(columns: Int, rows: Int, grid: Int, screen: Float) =
            PreviewSize("$columns × $rows", columns * (screen - 59f) / grid - 17f, rows * 102f - 17f, columns, rows)

        private val WidgetKind.fiveColumns get() = this == WidgetKind.WIDE || this == WidgetKind.STRIP
    }
}

/** What lies behind the preview: the real wallpaper, or a plain dark or light one to check whether everything stays readable. */
internal enum class PreviewGround(val title: String, private val colors: List<Int>?) {
    WALLPAPER("桌布", null), DARK("深色", WidgetGlassTokens.PREVIEW_DARK), LIGHT("淺色", WidgetGlassTokens.PREVIEW_LIGHT);

    val brush: Brush? = colors?.let { Brush.linearGradient(it.map(::Color)) }
    fun wallpaper(real: WidgetWallpaper?) = if (colors == null) real else WidgetWallpaper(colors, prefersDarkText = this == LIGHT)
}

/** One reading of the phone together with the wallpaper it was taken in front of. */
internal class PreviewData(val values: WidgetPresentation, val wallpaper: WidgetWallpaper?) {
    companion object {
        /** The last reading: shown at once after a rotation or when the next widget is opened, until there is a new one. */
        @Volatile var last: PreviewData? = null
            private set

        /** For the widget of devices Bluetooth is asked again; the others may use its answer of the last two minutes. */
        suspend fun read(context: Context, kind: WidgetKind = WidgetKind.OVERVIEW): PreviewData = withContext(Dispatchers.IO) {
            PreviewData(WidgetDataReader.read(context.applicationContext, kind, before = last?.values), WidgetWallpaper.read(context)).also { last = it }
        }
    }
}

private data class PreviewRequest(val values: WidgetPresentation, val settings: WidgetSettings, val width: Float, val height: Float, val wallpaper: WidgetWallpaper?)
private class DrawnWidget(val views: RemoteViews, val width: Float, val height: Float)

/**
 * The widget exactly as the launcher gets it, in its real size or shrunk to fit. It is prepared in the background and always
 * jumps to the newest settings, so a slider never has to wait for it.
 */
@Composable internal fun WidgetPreview(kind: WidgetKind, id: Int, values: WidgetPresentation?, settings: WidgetSettings, size: PreviewSize,
    wallpaper: WidgetWallpaper?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val request = rememberUpdatedState(values?.let { PreviewRequest(it, settings, size.width, size.height, wallpaper) })
    var drawn by remember(kind, id) { mutableStateOf<DrawnWidget?>(null) }
    LaunchedEffect(kind, id) {
        snapshotFlow { request.value }.filterNotNull().conflate().collect { wanted ->
            val next = withContext(Dispatchers.Default) {
                runCatching {
                    DrawnWidget(WidgetComposer(context, kind, id, wanted.values, wanted.settings, preview = true, wallpaper = wanted.wallpaper)
                        .views(wanted.width, wanted.height), wanted.width, wanted.height)
                }.getOrNull()
            }
            if (next != null) drawn = next
        }
    }
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val shown = drawn
        if (shown == null) {
            // The first reading takes a moment; the place is kept so nothing jumps.
            val fit = minOf(1f, maxWidth.value / size.width, maxHeight.value / size.height)
            Box(Modifier.size((size.width * fit).dp, (size.height * fit).dp)
                .background(colorResource(R.color.widget_loading_film), RoundedCornerShape(24.dp)), contentAlignment = Alignment.Center) {
                GalaxyText("載入中…", color = colorResource(if (wallpaper?.prefersDarkText == true) R.color.widget_on_light else R.color.widget_on_dark), style = GalaxyTypography.bodySmall)
            }
            return@BoxWithConstraints
        }
        val fit = minOf(1f, maxWidth.value / shown.width, maxHeight.value / shown.height)
        Box(Modifier.size((shown.width * fit).dp, (shown.height * fit).dp), contentAlignment = Alignment.Center) {
            AndroidView(factory = { PictureLayout(it) }, update = { it.show(shown.views) },
                modifier = Modifier.requiredSize(shown.width.dp, shown.height.dp).graphicsLayer { scaleX = fit; scaleY = fit })
        }
    }
}

/** Only a picture of the widget: touches go to what lies behind it, and screen readers skip the values. */
internal class PictureLayout(context: Context) : FrameLayout(context) {
    private var shown: RemoteViews? = null
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS }
    override fun dispatchTouchEvent(event: MotionEvent?) = false

    /** Launchers update the views they already have as long as the layout is the same, so the preview does it too. */
    fun show(views: RemoteViews) {
        if (shown === views) return
        // Views of another layout would take the changes without complaint, but show only some of them.
        val same = shown?.layoutId == views.layoutId
        shown = views
        val current = getChildAt(0)
        if (same && current != null && runCatching { views.reapply(context, current) }.isSuccess) return
        removeAllViews()
        addView(views.apply(context, this), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }
}
