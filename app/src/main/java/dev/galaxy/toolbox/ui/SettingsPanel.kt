package dev.galaxy.toolbox.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.mimeTypes
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Full-screen in-app overlay so Backdrop can sample the same Compose background layer. */
@Composable
internal fun SettingsPanel(
    visible: Boolean,
    onDismiss: () -> Unit,
    visualStyle: AppStyle,
    onVisualStyle: (AppStyle) -> Unit,
    glassEnabled: Boolean,
    glassStatus: String,
    onGlass: (Boolean) -> Unit,
    reduceTransparency: Boolean,
    onReduceTransparency: (Boolean) -> Unit,
    navigationBackground: Boolean,
    onNavigationBackground: (Boolean) -> Unit,
    themeMode: String,
    onThemeMode: (String) -> Unit,
    language: AppLanguage,
    onLanguage: (AppLanguage) -> Unit,
    temperatureUnit: TemperatureDisplayUnit,
    onTemperatureUnit: (TemperatureDisplayUnit) -> Unit,
    backgroundState: CustomBackgroundState,
    onBackgroundState: (CustomBackgroundState) -> Unit,
    /** A slider is still moving: shows its effect without storing it. [onBackgroundSettled] stores the last one. */
    onBackgroundPreview: (CustomBackgroundState) -> Unit,
    onBackgroundSettled: () -> Unit,
    backgroundMedia: BackgroundMedia?,
    glassAreas: Set<GlassArea> = GlassArea.initial,
    onGlassArea: (GlassArea, Boolean) -> Unit = { _, _ -> },
) {
    val context = LocalContext.current
    val displayLanguage = LocalAppLanguage.current
    val activity = context as? Activity
    // What is open, typed or being cropped here is still there after the phone was turned or folded.
    val editor = viewModel { BackgroundEditor(context.applicationContext, createSavedStateHandle()) }
    var renameId by rememberSaveable { mutableStateOf<String?>(null) }
    var editName by rememberSaveable { mutableStateOf("") }
    var restoring by rememberSaveable { mutableStateOf(false) }
    var deletingId by rememberSaveable { mutableStateOf<String?>(null) }
    var replacedId by rememberSaveable { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && visible) editor.import(uri, backgroundState.presets.firstOrNull { it.id == replacedId })
    }
    fun pick(replaced: String? = null) {
        replacedId = replaced
        runCatching { picker.launch(arrayOf("image/*", "application/octet-stream")) }.onFailure { editor.cannotChoose() }
    }
    val dropTarget = remember(activity, editor) { object : DragAndDropTarget {
        override fun onDrop(event: DragAndDropEvent): Boolean {
            val androidEvent = event.toAndroidDragEvent()
            val uri = androidEvent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri ?: return false
            val grant = activity?.requestDragAndDropPermissions(androidEvent)
            editor.import(uri) { grant?.release() }
            return true
        }
    } }
    if (editor.copies.isNotEmpty()) LaunchedEffect(editor.copies) {
        onBackgroundState(backgroundState.copy(presets = backgroundState.presets + editor.copies))
        editor.copiesAdded()
    }
    val unsaved = remember { mutableStateOf(false) }
    val settle by rememberUpdatedState { if (unsaved.value) { unsaved.value = false; onBackgroundSettled() } }
    fun dismissTop() {
        when {
            editor.pending != null -> editor.crop(null)
            restoring -> restoring = false
            deletingId != null -> deletingId = null
            renameId != null -> renameId = null
            else -> onDismiss()
        }
    }
    LaunchedEffect(visible) {
        if (!visible) {
            settle()
            editor.close()
            restoring = false
            deletingId = null
            renameId = null
        }
    }
    DisposableEffect(activity, editor) {
        onDispose {
            settle()
            if (activity?.isFinishing == true) editor.close()
        }
    }
    BackHandler(enabled = visible) { dismissTop() }
    AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut()) {
        val covered = editor.pending != null || restoring || deletingId != null || renameId != null
        BoxWithConstraints(Modifier.fillMaxSize().keepsKeyboard(visible, inFront = !covered).onPreviewKeyEvent {
            if (it.key == Key.Escape) { if (it.type == KeyEventType.KeyUp) dismissTop(); true } else false
        }) {
            val classic = visualStyle != AppStyle.MIUIX
            val cardsAreGlass = GlassArea.CARDS in glassAreas && LocalGlassTier.current == GlassTier.REFRACTIVE
            DismissScrim(if (classic) .44f else .60f, ::dismissTop, covered)
            // The keyboard belongs to a dialog on top. The panel behind it stays where it is.
            val edges = WindowInsets.systemBars.union(WindowInsets.displayCutout)
            val title = AppText.translate("設定", displayLanguage)
            val wide = maxWidth >= 600.dp
            val radius = LocalAppDesignTokens.current.floatingRadius
            val shape = remember(wide, radius) {
                if (wide) RoundedCornerShape(radius) else RoundedCornerShape(topStart = radius, topEnd = radius)
            }
            AnimatedVisibility(visible, modifier = Modifier.align(if (wide) Alignment.CenterEnd else Alignment.BottomCenter).coveredBy(covered),
                enter = fadeIn() + slideInVertically { it / 4 }, exit = fadeOut() + slideOutVertically { it / 4 }) {
                val settingsScroll = rememberScrollState()
                val pull = rememberSheetPull(onDismiss)
                LaunchedEffect(visible) { if (visible) pull.goBack() }
                // The surface of MIUIX reaches the edge of the window; its content keeps clear of what covers that edge.
                val beyond = if (wide && !classic) edges.asPaddingValues().calculateEndPadding(LocalLayoutDirection.current) else 0.dp
                GlassAreaContent(GlassArea.SETTINGS) { Surface(
                    modifier = Modifier.then(
                        if (wide) (if (LocalWindowFold.current?.vertical == true) Modifier.besideFold() else Modifier)
                            .then(if (classic) Modifier.windowInsetsPadding(edges).padding(12.dp) else Modifier)
                            .widthIn(max = 500.dp + beyond).fillMaxHeight()
                        else Modifier.fillMaxWidth().fillMaxHeight(.88f).then(pull.sheet),
                    ).glassSheet(shape).semantics { paneTitle = title },
                    shape = shape, color = Color.Transparent, contentColor = GalaxyPalette.onSurface,
                ) {
                  SheetSurfaceTokens { SolidPanelContent {
                    // A bottom sheet never reaches the status bar; only the tall side panel does. Buttons of the system or
                    // a camera at the side take no room from the panel's surface, only from what is on it.
                    Column(Modifier.fillMaxSize().windowInsetsPadding(edges.only(
                        if (wide) WindowInsetsSides.Top + WindowInsetsSides.End else WindowInsetsSides.Horizontal))) {
                        Box(if (wide) Modifier else Modifier.pulls(pull)) {
                            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 10.dp, bottom = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                GalaxyText("設定", style = GalaxyTypography.headlineMedium, fontWeight = FontWeight.Bold)
                                HeaderIconButton(HeaderIcon.CLOSE, "關閉") { dismissTop() }
                            }
                            if (!wide) SheetGrabber(Modifier.align(Alignment.TopCenter))
                        }
                        // The list runs under the system bar; its own end padding keeps the last group reachable.
                        Column(Modifier.weight(1f).fadeUnderHeader(settingsScroll).verticalScroll(settingsScroll)
                            .padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 16.dp)
                            .windowInsetsPadding(edges.only(WindowInsetsSides.Bottom)),
                            verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SettingsSection("外觀") {
                            GalaxyText("介面風格", style = GalaxyTypography.titleSmall)
                            AppSegmentedControl(AppStyle.entries, visualStyle, { it.label }, onVisualStyle)
                            AppSwitchRow("液態玻璃", glassEnabled, onGlass)
                            GalaxyText(glassStatus, color = Muted, style = GalaxyTypography.bodySmall)
                            AppSwitchRow("降低透明度", reduceTransparency, onReduceTransparency)
                            AppSwitchRow("導覽列背景", navigationBackground, onNavigationBackground)
                            GalaxyText("主題", style = GalaxyTypography.titleSmall)
                            val modes = mapOf("system" to "跟隨系統", "light" to "淺色", "dark" to "深色") +
                                if (android.os.Build.VERSION.SDK_INT >= 31) mapOf("monet" to "動態取色") else emptyMap()
                            AppSegmentedControl(modes.keys.toList(), themeMode, modes::getValue, onThemeMode)
                            if (backgroundState.enabled && backgroundState.active != null) GalaxyText(
                                "背景圖片與主題的明暗相差較大時會自動淡化，文字才看得清楚。", color = Muted, style = GalaxyTypography.bodySmall)
                        }
                        if (glassEnabled) SettingsSection("液態玻璃區塊") {
                            // The dialogs of MIUIX are windows of their own and cannot be glass.
                            GlassArea.entries.filter { classic || it != GlassArea.DIALOGS }.forEach { area ->
                                AppSwitchRow(area.label, area in glassAreas) { onGlassArea(area, it) }
                                if (area == GlassArea.CARDS) GalaxyText("卡片會透出自訂背景；沒有背景圖片時是素色玻璃。", color = Muted, style = GalaxyTypography.bodySmall)
                            }
                        }
                        SettingsSection("背景") {
                            AppSwitchRow("自訂背景", backgroundState.enabled && backgroundState.active != null,
                                { onBackgroundState(backgroundState.copy(enabled = it && backgroundState.active != null)) })
                            val active = backgroundState.active
                            if (active != null) {
                                Box(Modifier.fillMaxWidth().height(140.dp).clip(RoundedCornerShape(18.dp)).then(if (visualStyle == AppStyle.MIUIX)
                                    Modifier.miuixGroupedSurface() else Modifier.background(Panel, RoundedCornerShape(18.dp)))) {
                                    val cards = if (cardsAreGlass) rememberCardGlass(active, backgroundMedia) else null
                                    CustomBackgroundLayer(active, backgroundMedia, Modifier.cardGlassArea(cards))
                                    Box(Modifier.align(Alignment.Center).padding(10.dp)) {
                                        CompositionLocalProvider(LocalCardGlass provides cards) {
                                            AppCard { GalaxyText("Galaxy Box · 即時預覽", Modifier.padding(12.dp)) }
                                        }
                                    }
                                }
                                GalaxyText(active.name, style = GalaxyTypography.bodyMedium)
                                GalaxyTextButton(text = "調整裁切", onClick = { editor.crop(active) })
                            } else GalaxyText("無自訂背景", color = Muted)
                            GalaxyTextButton(text = "選擇圖片", onClick = { pick() }, enabled = !editor.busy,
                                modifier = Modifier.fillMaxWidth().dragAndDropTarget(
                                    shouldStartDragAndDrop = { true },
                                    target = dropTarget).semantics { contentDescription = AppText.translate("選擇或拖曳圖片", displayLanguage) })
                            GalaxyText("可選 JPG、PNG、WebP、AVIF、BMP、SVG、HEIC、GIF；檔案上限 20 MB。", color = Muted, style = GalaxyTypography.bodySmall)
                            if (editor.busy) GalaxyText("圖片載入中…", color = Muted)
                            editor.problem?.let { GalaxyText(it, color = GalaxyPalette.error) }
                            if (active != null) {
                                GalaxyText("填滿方式", style = GalaxyTypography.titleSmall)
                                AppFlowRow {
                                    BackgroundFill.entries.forEach { mode -> GalaxyChoiceChip(active.fill == mode, { onBackgroundState(backgroundState.replace(active.copy(fill = mode))) }, mode.label) }
                                }
                                fun preview(preset: BackgroundPreset) { unsaved.value = true; onBackgroundPreview(backgroundState.replace(preset)) }
                                SettingSlider("模糊度", active.blur, 0f..24f, "dp", settle) { preview(active.copy(blur = it)) }
                                SettingSlider("亮度", active.brightness, .25f..1.5f, onSettled = settle) { preview(active.copy(brightness = it)) }
                                SettingSlider("遮罩不透明度", active.overlay, 0f..0.8f, onSettled = settle) { preview(active.copy(overlay = it)) }
                                GalaxyTextButton(text = "儲存目前組合", onClick = { renameId = "new"; editName = "${active.name} 副本" })
                            }
                            GalaxyText("背景組合", style = GalaxyTypography.titleSmall)
                            if (backgroundState.presets.isEmpty()) GalaxyText("尚未儲存背景組合", color = Muted)
                            backgroundState.presets.forEach { preset ->
                                val thumbnail by produceState<BackgroundMedia?>(null, preset.fileName) {
                                    value = withContext(Dispatchers.IO) { BackgroundStore.thumbnail(context, preset) }
                                }
                                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Box(Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)).background(LocalAppDesignTokens.current.segmentTrack)) {
                                            thumbnail?.let { CustomBackgroundLayer(preset, it) }
                                        }
                                        GalaxyText(preset.name, Modifier.weight(1f), maxLines = 1)
                                    }
                                    if (preset.missing) GalaxyText("備份不包含圖片，請重新選擇。", color = Muted, style = GalaxyTypography.bodySmall)
                                    AppFlowRow {
                                        if (preset.missing) GalaxyTextButton(text = "選擇圖片", onClick = { pick(preset.id) }, enabled = !editor.busy)
                                        else GalaxyTextButton(text = "套用", onClick = { onBackgroundState(backgroundState.copy(activeId = preset.id, enabled = true)) })
                                        GalaxyTextButton(text = "重新命名", onClick = { renameId = preset.id; editName = preset.name })
                                        GalaxyTextButton(text = "刪除", onClick = { deletingId = preset.id })
                                    }
                                }
                            }
                            GalaxyTextButton(text = "恢復預設背景", onClick = { restoring = true })
                        }
                        SettingsSection("語言") {
                            AppSegmentedControl(AppLanguage.entries, language, { it.title }, onLanguage)
                        }
                        SettingsSection("單位") {
                            AppSegmentedControl(TemperatureDisplayUnit.entries, temperatureUnit, { it.title }, onTemperatureUnit)
                        }
                        }
                    }
                  } }
                } }
            }
            editor.pending?.let { pending -> CropBackgroundPanel(pending, onChange = editor::crop, onCancel = { editor.crop(null) }, onApply = { chosen ->
                val known = backgroundState.presets.any { it.id == chosen.id }
                onBackgroundState((if (known) backgroundState.replace(chosen) else backgroundState.copy(presets = backgroundState.presets + chosen))
                    .copy(enabled = true, activeId = chosen.id))
                editor.crop(null)
            }) }
            if (restoring) ConfirmationPanel("恢復預設背景？", "已儲存的背景組合會保留。", onCancel = { restoring = false }) {
                onBackgroundState(backgroundState.copy(enabled = false, activeId = null)); restoring = false
            }
            deletingId?.let { id -> ConfirmationPanel("刪除背景組合？", "此操作會移除圖片檔案。", onCancel = { deletingId = null }) {
                onBackgroundState(BackgroundStore.delete(context, backgroundState, id)); deletingId = null
            } }
            renameId?.let { id -> NamePanel(editName, { editName = it }, { renameId = null }) {
                val name = editName.trim().take(40).ifBlank { "背景組合" }
                if (id == "new") backgroundState.active?.let { editor.duplicate(it, name) }
                else backgroundState.presets.firstOrNull { it.id == id }?.let { onBackgroundState(backgroundState.replace(it.copy(name = name))) }
                renameId = null
            } }
        }
    }
}

/** Groups fade out below the fixed title instead of ending on a straight cut. */
internal fun Modifier.fadeUnderHeader(scroll: ScrollState): Modifier = graphicsLayer {
    compositingStrategy = if (scroll.value > 0) CompositingStrategy.Offscreen else CompositingStrategy.Auto
}.drawWithContent {
    drawContent()
    val height = 16.dp.toPx()
    val hidden = (scroll.value / height).coerceIn(0f, 1f)
    if (hidden > 0f) {
        drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 1f - hidden), Color.Black), endY = height),
            size = Size(size.width, height), blendMode = BlendMode.DstIn)
    }
}

@Composable
internal fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    if (LocalAppStyle.current == AppStyle.MIUIX) {
        InfoCard(title, content)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        GalaxyText(title, modifier = Modifier.padding(start = 16.dp), color = Muted,
            style = GalaxyTypography.labelMedium, fontWeight = FontWeight.SemiBold)
        AppCard(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
        }
    }
}

/** [unit] "%" stands for a share of one. [onSettled] is called when the finger lets go. */
@Composable internal fun SettingSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, unit: String = "%",
    onSettled: (() -> Unit)? = null, onChange: (Float) -> Unit) {
    val name = AppText.translate(label, LocalAppLanguage.current)
    val shown = "${(if (unit == "%") value * 100 else value).roundToInt()}$unit"
    GalaxyText("$name · $shown")
    GalaxySlider(value, onChange, Modifier.fillMaxWidth().semantics { contentDescription = name; stateDescription = shown },
        valueRange = range, onValueChangeFinished = onSettled)
}

@Composable private fun ConfirmationPanel(title: String, message: String, onCancel: () -> Unit, onConfirm: () -> Unit) {
    AppDialog(show = true, title = title, onDismiss = onCancel, actions = {
        GalaxyTextButton(text = "取消", onClick = onCancel)
        AppButton(text = "確認", onClick = onConfirm)
    }) { GalaxyText(message) }
}

@Composable private fun NamePanel(name: String, onName: (String) -> Unit, onCancel: () -> Unit, onConfirm: () -> Unit) {
    AppDialog(show = true, title = "背景名稱", onDismiss = onCancel, actions = {
        GalaxyTextButton(text = "取消", onClick = onCancel)
        AppButton(text = "確認", onClick = onConfirm)
    }) { GalaxyTextField(name, onName, "背景名稱", Modifier.fillMaxWidth(), singleLine = true) }
}
