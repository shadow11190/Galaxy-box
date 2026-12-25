package dev.galaxy.toolbox.ui

import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Paint
import android.os.Build
import android.view.RoundedCorner
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private val FilmBackgrounds = listOf("白" to Color.White, "黑" to Color.Black, "灰" to Color(0xFF808080), "深藍" to Color(0xFF0C1424))
private val FilmInks = listOf("黑" to Color.Black, "白" to Color.White, "薄荷" to Color(0xFF76E1C3), "藍" to Color(0xFF4C90FF))

/**
 * What the phone said about the area the picture covers while it had this [geometry].
 * [corners] are the radii as shown then, clockwise from the top left, or null if unknown.
 */
internal data class FilmScreen(val geometry: PanelGeometry, val corners: List<Float>?, val wholeScreen: Boolean)

private fun readFilmScreen(activity: Activity?, view: View, geometry: PanelGeometry): FilmScreen {
    val insets = view.rootWindowInsets
    val corners = if (Build.VERSION.SDK_INT < 31) null else listOf(RoundedCorner.POSITION_TOP_LEFT, RoundedCorner.POSITION_TOP_RIGHT,
        RoundedCorner.POSITION_BOTTOM_RIGHT, RoundedCorner.POSITION_BOTTOM_LEFT).map { insets?.getRoundedCorner(it)?.radius?.toFloat() ?: 0f }
    val whole = if (activity == null) true else if (Build.VERSION.SDK_INT >= 30) runCatching {
        activity.windowManager.maximumWindowMetrics.bounds.let { it.width() == geometry.width && it.height() == geometry.height }
    }.getOrDefault(true) else !activity.isInMultiWindowMode
    return FilmScreen(geometry, corners?.takeIf { radii -> radii.any { it > 0 } }, whole)
}

@Composable
internal fun FilmAssistant(onClose: () -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val language = LocalAppLanguage.current
    val view = LocalView.current
    val store = remember { FilmSettingsStore(context) }
    var settings by remember { mutableStateOf(store.read()) }
    fun change(next: FilmSettings) { settings = next; store.save(next) }
    var controls by rememberSaveable { mutableStateOf(true) }
    var useSystemBrightness by rememberSaveable { mutableStateOf(true) }
    var brightness by rememberSaveable { mutableFloatStateOf(.7f) }
    var tip by remember { mutableStateOf(false) }
    var tapped by remember { mutableIntStateOf(0) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var screen by remember { mutableStateOf<FilmScreen?>(null) }
    var exporting by remember { mutableStateOf(false) }
    var exportMessage by rememberSaveable { mutableStateOf<String?>(null) }
    var exportFailed by rememberSaveable { mutableStateOf(false) }

    val geometry = rememberPanelGeometry(size)
    LaunchedEffect(view, geometry) {
        if (size == IntSize.Zero) return@LaunchedEffect
        withFrameNanos { }
        screen = readFilmScreen(activity, view, geometry)
        // When a foldable changes to its other screen, the corners of that one can come a moment after its size.
        delay(500)
        screen = readFilmScreen(activity, view, geometry)
    }
    val fit = settings.fits[geometry.key] ?: FilmFit()
    val reported = screen?.takeIf { it.geometry == geometry }?.corners
    val corners = if (fit.manual || reported == null) geometry.cornersFromPanel(fit.corners) else reported
    val pattern = FilmPattern(FilmBackgrounds[settings.background.coerceIn(FilmBackgrounds.indices)].second.toArgb(),
        FilmInks[settings.ink.coerceIn(FilmInks.indices)].second.toArgb(), settings.border.toInt(), settings.cross, settings.grid,
        if (settings.showLabel) settings.label else "", if (geometry.turned) fit.insetY else fit.insetX,
        if (geometry.turned) fit.insetX else fit.insetY, cornersPx = corners)

    val scope = rememberCoroutineScope()
    val latestPattern by rememberUpdatedState(pattern)
    val latestGeometry by rememberUpdatedState(geometry)
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        if (uri != null) scope.launch {
            exporting = true
            // The phone may have been folded or turned while the place was chosen. The window then gets its new size with the
            // next frames, and the corners of that screen have to be known as well.
            repeat(2) { withFrameNanos { } }
            snapshotFlow { screen?.geometry == latestGeometry }.first { it }
            // Take a snapshot; subsequent edits cannot alter an export in progress.
            val config = latestPattern
            val dimensions = latestGeometry
            try {
                require(dimensions.width > 0 && dimensions.height > 0 && dimensions.width.toLong() * dimensions.height <= 24_000_000)
                withContext(Dispatchers.IO) {
                    val bitmap = createBitmap(dimensions.width, dimensions.height, Bitmap.Config.ARGB_8888)
                    try {
                        config.draw(android.graphics.Canvas(bitmap), bitmap.width.toFloat(), bitmap.height.toFloat())
                        checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { stream ->
                            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream))
                        }
                    } finally { bitmap.recycle() }
                }
                exportFailed = false
                exportMessage = "已儲存 ${dimensions.width} × ${dimensions.height} PNG"
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { exportFailed = true; exportMessage = "無法儲存圖片，請換一個位置再試一次。" }
            finally { exporting = false }
        }
    }

    KeepOrientationEffect()
    ScreenWindowEffect(if (useSystemBrightness) null else brightness)
    BackHandler { if (!controls) controls = true else onClose() }
    LaunchedEffect(controls, tapped) { if (!controls) { tip = true; delay(3000); tip = false } }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color(pattern.background))) {
        Canvas(Modifier.fillMaxSize().onSizeChanged { size = it }.testTag("film-preview")
            .semantics {
                contentDescription = AppText.translate("貼膜測試圖。雙擊開啟設定，也可按返回鍵。", language)
                customActions = listOf(CustomAccessibilityAction(AppText.translate("開啟貼膜設定", language)) { controls = true; true })
            }
            // No long press: a finger or a cloth that smooths the film would open the panel. A single tap only tells the way back.
            .pointerInput(Unit) { detectTapGestures(onDoubleTap = { controls = true }, onTap = { tapped++ }) }) {
            pattern.draw(drawContext.canvas.nativeCanvas, this.size.width, this.size.height)
        }
        if (!controls && tip) ToolPanel(Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(16.dp).widthIn(max = 480.dp), touchable = false) {
            GalaxyText("雙擊開啟設定 · 返回鍵也可開啟 · 手勢導覽請從邊緣滑兩次", Modifier.padding(12.dp), color = GalaxyPalette.onSurface,
                style = GalaxyTypography.bodySmall)
        }
        if (controls) {
            // Beside the picture where the window is wide and low; a panel from below would hide nearly all of it there.
            val beside = maxWidth >= 600.dp && maxWidth > maxHeight
            // Above a keyboard, or where large letters meet a low window, the start scrolls with the rest; the exit always stays.
            val free = WindowInsets.safeDrawing.asPaddingValues().let { maxHeight - it.calculateTopPadding() - it.calculateBottomPadding() }
            val low = free < (240 + 160 * LocalDensity.current.fontScale).dp
            val sidePadding = maxOf(20f, corners.max() * .3f / LocalDensity.current.density).dp
            val place = if (beside) Modifier.align(Alignment.CenterEnd).safeDrawingPadding().padding(horizontal = sidePadding, vertical = 12.dp).width(400.dp).fillMaxHeight()
                else Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(horizontal = sidePadding, vertical = 12.dp).widthIn(max = 640.dp).fillMaxWidth()
                    .fillMaxHeight(if (low) .92f else .83f)
            // The edge keeps a white panel apart from a white picture.
            GalaxySurface(place.border(1.dp, LocalAppDesignTokens.current.border, GalaxyShapes.extraLarge), shape = GalaxyShapes.extraLarge, color = Panel) {
                Column(Modifier.padding(horizontal = 20.dp, vertical = if (low) 8.dp else 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val start = @Composable { GalaxyPrimaryTextButton("全螢幕開始", { controls = false }, Modifier.fillMaxWidth()) }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        GalaxyText("貼膜輔助", Modifier.weight(1f), style = GalaxyTypography.titleLarge, fontWeight = FontWeight.Bold)
                        GalaxyTextButton("結束", onClose)
                    }
                    if (!low) start()
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (low) start()
                        GalaxyText("先選圖樣，再隱藏面板；檢視灰塵、黑邊遮擋與視覺對位。", color = Muted)
                        FilmPresets(settings, fit, ::change) { change(settings.copy(border = 4f, fits = settings.fits - geometry.key + (geometry.key to it))) }
                        FilmColorChoice("背景", FilmBackgrounds, settings.background) { change(settings.copy(background = it)) }
                        FilmColorChoice("邊框與文字", FilmInks, settings.ink) { change(settings.copy(ink = it)) }
                        GalaxyText("邊框寬度 ${settings.border.toInt()} px", color = Mint)
                        GalaxySlider(settings.border, { change(settings.copy(border = it)) }, valueRange = 0f..24f, steps = 23,
                            modifier = Modifier.semantics { contentDescription = AppText.translate("邊框寬度", language) })
                        FilmFitControls(geometry, fit, screen) { change(settings.copy(fits = settings.fits - geometry.key + (geometry.key to it))) }
                        FilmToggle("中央十字", settings.cross) { change(settings.copy(cross = it)) }
                        FilmToggle("對位格線", settings.grid) { change(settings.copy(grid = it)) }
                        FilmToggle("中央文字", settings.showLabel) { change(settings.copy(showLabel = it)) }
                        if (settings.showLabel) GalaxyTextField(settings.label, { change(settings.copy(label = it.take(120))) }, label = "自訂中央文字",
                            maxLines = 3, modifier = Modifier.fillMaxWidth())
                        FilmToggle("跟隨系統亮度", useSystemBrightness) { useSystemBrightness = it }
                        if (!useSystemBrightness) {
                            GalaxyText("此畫面亮度 ${(brightness * 100).toInt()}%", color = Mint)
                            GalaxySlider(brightness, { brightness = it }, valueRange = .05f..1f,
                                modifier = Modifier.semantics { contentDescription = AppText.translate("此畫面亮度", language) })
                        }
                        GalaxyText("px 是目前畫面的繪圖像素，非毫米或面板原生像素；圖樣不代表保護貼裁切尺寸。離開或切到背景會還原亮度。", color = Muted, style = GalaxyTypography.bodySmall)
                        GalaxyOutlinedButton(if (exporting) "儲存中…" else "儲存測試圖 PNG", {
                            runCatching { export.launch("Galaxy-box-film.png") }.onFailure { exportFailed = true; exportMessage = "這台手機沒有可以儲存檔案的 App。" }
                        }, Modifier.fillMaxWidth(), enabled = !exporting)
                        exportMessage?.let { GalaxyText(it, color = if (exportFailed) GalaxyPalette.error else Color.Unspecified, style = GalaxyTypography.bodySmall) }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun FilmPresets(settings: FilmSettings, fit: FilmFit, onChange: (FilmSettings) -> Unit, onFit: (FilmFit) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val plain = settings.copy(background = 0, ink = 0, border = 4f, cross = false, grid = false, showLabel = false)
        GalaxyOutlinedButton("除塵白底", { onChange(plain.copy(border = 0f)) })
        GalaxyOutlinedButton("邊緣檢視", { onChange(plain.copy(showLabel = true)) })
        GalaxyOutlinedButton("格線對位", { onChange(plain.copy(cross = true, grid = true)) })
        GalaxyOutlinedButton("圓角邊框", { onFit(fit.copy(manual = true, corners = List(4) { 80f }, insetX = 12f, insetY = 12f)) })
    }
}

/** Says which screen the picture belongs to and what it does not show, then lets the person fit it to that screen. */
@Composable private fun FilmFitControls(geometry: PanelGeometry, fit: FilmFit, screen: FilmScreen?, onFit: (FilmFit) -> Unit) {
    val packages = LocalContext.current.packageManager
    val foldable = remember(packages) { Build.VERSION.SDK_INT >= 30 && packages.hasSystemFeature(PackageManager.FEATURE_SENSOR_HINGE_ANGLE) }
    if (geometry.width > 0 && geometry.height > 0) {
        val ratio = String.format(Locale.ROOT, "%.2f", maxOf(geometry.width, geometry.height).toFloat() / minOf(geometry.width, geometry.height))
        GalaxyText("目前畫面 ${geometry.width} × ${geometry.height} px · 長寬比 $ratio：1", color = Mint)
    }
    if (screen?.wholeScreen == false) GalaxyText("App 視窗沒有占滿螢幕，圖樣只到視窗邊緣。請改成全螢幕再對位。", color = GalaxyPalette.error)
    if (foldable) GalaxyText("摺疊手機的外螢幕和內螢幕大小、圓角都不同。這張圖只適合現在使用的這一面，兩面的圓角與內縮會分開保存。", color = Muted, style = GalaxyTypography.bodySmall)
    GalaxyText("鏡頭開孔、摺痕和曲面邊緣不會標在圖上，請以實際螢幕為準。", color = Muted, style = GalaxyTypography.bodySmall)
    FilmToggle("使用系統回報 R 角", !fit.manual) { onFit(fit.copy(manual = !it)) }
    val reported = screen?.corners?.map { it.toInt() }
    GalaxyText(when {
        reported == null -> "系統未提供 R 角，可手動調整。"
        reported[0] == reported[1] && reported[2] == reported[3] -> "系統 R 角：上 ${reported[0]}／下 ${reported[2]} px"
        else -> "系統 R 角：左上 ${reported[0]}／右上 ${reported[1]}／右下 ${reported[2]}／左下 ${reported[3]} px"
    }, color = Muted, style = GalaxyTypography.bodySmall)
    if (fit.manual || reported == null) {
        val shown = geometry.cornersFromPanel(fit.corners)
        FilmDimensionSlider("上方 R 角", maxOf(shown[0], shown[1]), 300f) { onFit(fit.copy(corners = geometry.cornersToPanel(listOf(it, it, shown[2], shown[3])))) }
        FilmDimensionSlider("下方 R 角", maxOf(shown[2], shown[3]), 300f) { onFit(fit.copy(corners = geometry.cornersToPanel(listOf(shown[0], shown[1], it, it)))) }
    }
    FilmDimensionSlider("水平內縮", if (geometry.turned) fit.insetY else fit.insetX, 120f) { onFit(if (geometry.turned) fit.copy(insetY = it) else fit.copy(insetX = it)) }
    FilmDimensionSlider("垂直內縮", if (geometry.turned) fit.insetX else fit.insetY, 160f) { onFit(if (geometry.turned) fit.copy(insetX = it) else fit.copy(insetY = it)) }
    GalaxyTextButton("重設圓角與內縮", { onFit(FilmFit()) })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun FilmColorChoice(title: String, colors: List<Pair<String, Color>>, selected: Int, onSelect: (Int) -> Unit) {
    GalaxyText(title, color = Mint)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        colors.forEachIndexed { index, choice ->
            GalaxyFilterChip(selected == index, { onSelect(index) }, label = { GalaxyText(choice.first) },
                leadingIcon = { Box(Modifier.size(14.dp).background(choice.second, GalaxyShapes.small).border(1.dp, LocalAppDesignTokens.current.border, GalaxyShapes.small)) })
        }
    }
}
@Composable private fun FilmToggle(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val description = AppText.translate(title, LocalAppLanguage.current)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        GalaxyText(title, Modifier.weight(1f))
        GalaxySwitch(checked, onChange, modifier = Modifier.semantics { contentDescription = description })
    }
}

@Composable private fun FilmDimensionSlider(title: String, value: Float, maximum: Float, change: (Float) -> Unit) {
    val description = AppText.translate(title, LocalAppLanguage.current)
    GalaxyText("$title ${value.toInt()} px", color = Mint)
    GalaxySlider(value.coerceIn(0f, maximum), change, valueRange = 0f..maximum, modifier = Modifier.semantics { contentDescription = description })
}

/** Original renderer shared by the preview and PNG export; no Xiaomi code or assets. */
internal data class FilmPattern(val background: Int, val ink: Int, val borderPx: Int, val cross: Boolean, val grid: Boolean, val text: String,
    val insetXPx: Float = 0f, val insetYPx: Float = 0f, val topRadiusPx: Float = 0f, val bottomRadiusPx: Float = 0f,
    /** Clockwise from the top left one; only a screen in its natural orientation has them in equal pairs. */
    val cornersPx: List<Float> = listOf(topRadiusPx, topRadiusPx, bottomRadiusPx, bottomRadiusPx)) {
    fun draw(canvas: android.graphics.Canvas, width: Float, height: Float) {
        canvas.drawColor(background)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink }
        fun safe(value: Float, maximum: Float) = (value.takeIf { it.isFinite() } ?: 0f).coerceIn(0f, maximum.coerceAtLeast(0f))
        val x = safe(insetXPx, width / 2 - 1f); val y = safe(insetYPx, height / 2 - 1f)
        val frame = android.graphics.RectF(x, y, width - x, height - y)
        val limit = minOf(frame.width(), frame.height()) / 2
        val corners = cornersPx.map { safe(it, limit) }
        fun path(rect: android.graphics.RectF, inset: Float = 0f) = android.graphics.Path().apply {
            addRoundRect(rect, FloatArray(8) { (corners[it / 2] - inset).coerceAtLeast(0f) }, android.graphics.Path.Direction.CW)
        }
        val outline = path(frame)
        val border = borderPx.toFloat().coerceIn(0f, limit)
        if (border > 0) {
            val ring = android.graphics.Path(outline).apply {
                fillType = android.graphics.Path.FillType.EVEN_ODD
                val inner = android.graphics.RectF(frame).apply { inset(border, border) }
                if (inner.width() > 0 && inner.height() > 0) addPath(path(inner, border))
            }
            canvas.drawPath(ring, paint)
        }
        val clipped = canvas.save()
        canvas.clipPath(outline)
        paint.strokeWidth = 1f
        if (grid) {
            paint.alpha = 100
            (1..5).forEach { i ->
                canvas.drawLine(frame.left + frame.width() * i / 6, frame.top, frame.left + frame.width() * i / 6, frame.bottom, paint)
                canvas.drawLine(frame.left, frame.top + frame.height() * i / 6, frame.right, frame.top + frame.height() * i / 6, paint)
            }
        }
        paint.alpha = 220
        if (cross) {
            val arm = minOf(width, height) * .045f
            canvas.drawLine(width / 2 - arm, height / 2, width / 2 + arm, height / 2, paint)
            canvas.drawLine(width / 2, height / 2 - arm, width / 2, height / 2 + arm, paint)
        }
        if (text.isNotBlank()) {
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = minOf(width, height) * .045f
            val lines = text.take(120).lines().take(3)
            val longest = lines.maxOf { paint.measureText(it) }.coerceAtLeast(1f)
            if (longest > width * .8f) paint.textSize *= width * .8f / longest
            val lineHeight = paint.fontSpacing
            val start = height / 2 - (paint.ascent() + paint.descent()) / 2 - (lines.size - 1) * lineHeight / 2 + if (cross) minOf(width, height) * .10f else 0f
            lines.forEachIndexed { i, line -> canvas.drawText(line, width / 2, start + i * lineHeight, paint) }
        }
        canvas.restoreToCount(clipped)
    }
}
