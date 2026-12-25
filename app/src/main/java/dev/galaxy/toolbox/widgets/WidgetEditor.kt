package dev.galaxy.toolbox.widgets

import android.Manifest
import android.app.Activity
import android.content.Context
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import dev.galaxy.toolbox.ui.AppAppearance
import dev.galaxy.toolbox.ui.AppCard
import dev.galaxy.toolbox.ui.AppDialog
import dev.galaxy.toolbox.ui.AppDisplayPreferences
import dev.galaxy.toolbox.ui.AppSegmentedControl
import dev.galaxy.toolbox.ui.AppText
import dev.galaxy.toolbox.ui.AppearanceRepository
import dev.galaxy.toolbox.ui.GalaxyBoxTheme
import dev.galaxy.toolbox.ui.GalaxyChoiceChip
import dev.galaxy.toolbox.ui.GalaxyOutlinedButton
import dev.galaxy.toolbox.ui.GalaxyPalette
import dev.galaxy.toolbox.ui.GalaxyPrimaryTextButton
import dev.galaxy.toolbox.ui.GalaxySlider
import dev.galaxy.toolbox.ui.GalaxyText
import dev.galaxy.toolbox.ui.GalaxyTextButton
import dev.galaxy.toolbox.ui.GalaxyTypography
import dev.galaxy.toolbox.ui.GlassCompatibility
import dev.galaxy.toolbox.ui.GlassTier
import dev.galaxy.toolbox.ui.HeaderIcon
import dev.galaxy.toolbox.ui.HeaderIconButton
import dev.galaxy.toolbox.ui.LocalAppDesignTokens
import dev.galaxy.toolbox.ui.LocalAppLanguage
import dev.galaxy.toolbox.ui.LocalGlassTier
import dev.galaxy.toolbox.ui.LocalLiquidControls
import dev.galaxy.toolbox.ui.LocalTemperatureDisplayUnit
import dev.galaxy.toolbox.ui.Muted
import dev.galaxy.toolbox.ui.PermissionSettings
import dev.galaxy.toolbox.ui.SettingsSection
import dev.galaxy.toolbox.ui.SheetSurfaceTokens
import dev.galaxy.toolbox.ui.WidgetSleepHint
import dev.galaxy.toolbox.ui.fadeUnderHeader
import dev.galaxy.toolbox.ui.glassSheet
import dev.galaxy.toolbox.ui.rememberGlassAvailable
import dev.galaxy.toolbox.ui.rememberPermissionRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Interface style, theme, language and unit chosen in the app also apply to the widget settings. */
@Composable internal fun WidgetEditorTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    // Nothing is drawn before the style is known, otherwise the other style would flash up.
    val appearance = produceState<AppAppearance?>(null, context) {
        val repository = AppearanceRepository(context)
        repository.settings.catch { emit(repository.legacySettings()) }.collect { value = it }
    }.value ?: return
    val themeMode = remember(context) { context.getSharedPreferences("display", Context.MODE_PRIVATE).getString("theme", null) ?: "system" }
    val dark = when (themeMode) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
    val tier = GlassCompatibility.tier(appearance.glassEnabled, appearance.reduceTransparency, rememberGlassAvailable())
    GalaxyBoxTheme(dark, appearance.style, themeMode) {
        CompositionLocalProvider(LocalLiquidControls provides (tier == GlassTier.REFRACTIVE), LocalGlassTier provides GlassTier.OFF,
            LocalAppLanguage provides AppDisplayPreferences.language(context),
            LocalTemperatureDisplayUnit provides AppDisplayPreferences.temperatureUnit(context), content = content)
    }
}

/**
 * The widget on the real wallpaper, the settings below it (beside it on wide screens). Every change shows at once. [devicesAllowed]: the app may
 * read connected devices.
 */
@Composable internal fun WidgetEditor(id: Int, kind: WidgetKind, devicesAllowed: Boolean = true, onSave: () -> Unit, onCancel: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { WidgetSettingsStore(context) }
    val saver = remember(kind) { mapSaver(save = { it: WidgetSettings -> it.encode() },
        restore = { WidgetSettings.decode(it.mapValues { entry -> entry.value as String }, kind) }) }
    val stored = remember(id) { store.load(id, kind) }
    var settings by rememberSaveable(id, stateSaver = saver) { mutableStateOf(stored) }
    var data by remember { mutableStateOf(PreviewData.last) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    fun sample() { scope.launch { data = PreviewData.read(context, kind) } }
    LaunchedEffect(id, devicesAllowed) { data = PreviewData.read(context, kind) }
    // What is missing comes first, and stays there while the screen is open so that nothing jumps.
    val permissionFirst = rememberSaveable(id) { kind == WidgetKind.STRIP && !devicesAllowed }
    // The preview already shows every change, so nobody expects to lose them. Its own size is nothing to save.
    val changed = settings.copy(preferredRows = stored.preferredRows, preferredColumns = stored.preferredColumns) != stored
    var leaving by rememberSaveable(id) { mutableStateOf(false) }
    fun save() {
        leaving = false
        saving = true
        scope.launch {
            val outcome = withContext(Dispatchers.IO) { runCatching { store.save(id, settings); WidgetUpdates.refresh(context.applicationContext, kind) } }
            saving = false
            outcome.fold(onSuccess = { onSave() }, onFailure = { error = "更新失敗，請重試。" })
        }
    }
    // What is being stored can no longer be cancelled.
    fun leave() { if (!saving) { if (changed) leaving = true else onCancel() } }
    BackHandler(enabled = saving || changed, onBack = ::leave)

    val configuration = LocalConfiguration.current
    val sizes = remember(id, kind, configuration) { PreviewSize.all(context, id, kind) }
    var chosen by rememberSaveable(id) { mutableIntStateOf(sizes.preferred(kind, settings)) }
    val size = sizes[chosen.coerceIn(sizes.indices)]
    var ground by rememberSaveable { mutableStateOf(if ((context as? Activity)?.isInMultiWindowMode == true) PreviewGround.DARK else PreviewGround.WALLPAPER) }
    val behind = ground.wallpaper(data?.wallpaper)
    val density = LocalDensity.current
    val sheet: @Composable (Modifier, Shape, Boolean) -> Unit = { modifier, shape, low ->
        EditorSheet("小工具設定", modifier, shape, onClose = ::leave, subtitle = kind.title(), low = low, fixed = {
            val row = rememberScrollState()
            // All are about equally wide, so the chosen one is in sight at its share of the way.
            LaunchedEffect(sizes, density.fontScale) {
                val most = snapshotFlow { row.maxValue }.first { it != Int.MAX_VALUE }
                row.scrollTo(most * chosen / sizes.lastIndex.coerceAtLeast(1))
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(row).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                sizes.forEachIndexed { index, option ->
                    GalaxyChoiceChip(index == chosen, {
                        chosen = index
                        if (kind == WidgetKind.WIDE && option.rows > 0) settings = settings.copy(preferredRows = option.rows)
                        if (kind == WidgetKind.STRIP && option.columns > 0) settings = settings.copy(preferredColumns = option.columns)
                    }, option.title)
                }
            }
        }, actions = {
            error?.let { GalaxyText(it, color = GalaxyPalette.error, style = GalaxyTypography.bodySmall) }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                GalaxyTextButton(text = "取消", onClick = onCancel, modifier = Modifier.weight(1f), enabled = !saving)
                GalaxyPrimaryTextButton(if (saving) "套用中…" else "儲存並套用", modifier = Modifier.weight(2f), enabled = !saving, onClick = ::save)
            }
        }) {
            // The button for the permission looks again when the answer came from somewhere else.
            val accessories = @Composable { key(devicesAllowed) { AccessorySettings(onGranted = ::sample) } }
            if (permissionFirst) accessories()
            LookSettings(settings) { settings = it }
            ColorSettings(settings) { settings = it }
            if (kind == WidgetKind.STRIP) { if (!permissionFirst) accessories() } else key(devicesAllowed) { ContentSettings(settings, data?.values, onGranted = ::sample, onOwn = {
                // An own selection starts with what the widget shows at the moment, unless there already is one.
                val values = data?.values.takeUnless { settings.hasOwnContent(kind) }
                settings = if (values == null) settings.copy(automatic = false)
                    else WidgetComposer(context, kind, id, values, settings, preview = true, wallpaper = behind).chosen(size.width, size.height)
            }) { settings = it } }
            ClickSettings(settings) { settings = it }
            SettingsSection("預覽") {
                AppSegmentedControl(PreviewGround.entries, ground, { it.title }, { ground = it })
                Note("只影響這裡的預覽，不會寫入小工具。幾乘幾是桌面格數，每格多大由桌面決定，小工具會依實際空間重新排版。")
                GalaxyOutlinedButton("重新取樣預覽資料", ::sample, Modifier.fillMaxWidth(), enabled = !saving)
                Note("數據是有時間標記的快照。系統背景約每 30 分鐘更新，可能延後；時鐘由桌面更新，不持續喚醒 App。")
                WidgetSleepHint(placed = true)
            }
        }
    }
    val radius = LocalAppDesignTokens.current.floatingRadius
    val safe = WindowInsets.safeDrawing
    BoxWithConstraints(Modifier.fillMaxSize().then(ground.brush?.let { Modifier.background(it) } ?: Modifier)) {
        val beside = maxWidth >= 600.dp
        // Half of the width each, so that the fold of a foldable phone lies between them.
        val panel = (maxWidth / 2 - 24.dp).coerceIn(340.dp, 460.dp)
        val most = maxHeight * (.3f + .12f * ((maxHeight.value - 420f) / 380f).coerceIn(0f, 1f))
        // Title and sizes scroll with the settings where these would only have a few lines left: in low windows and with large texts.
        val low = maxHeight - (if (beside) 24.dp else most) < (440 + 100 * (density.fontScale - 1)).dp
        val keyboard = with(density) { WindowInsets.ime.getBottom(this).toDp() }
        val room by animateDpAsState(if (isTyping()) (maxHeight - keyboard - 200.dp).coerceIn(0.dp, 120.dp)
            else (size.height.dp + 28.dp).coerceIn(maxHeight * .22f, most), label = "preview-room")
        SystemBars(darkIcons = behind?.prefersDarkText == true, overSheet = !beside)
        // Both keep their place in the composition when the phone is folded or turned, and with it everything that was opened, typed or scrolled.
        Box(Modifier.fillMaxSize().windowInsetsPadding(if (beside) safe else safe.only(WindowInsetsSides.Top))) {
            WidgetPreview(kind, id, data?.values, settings, size, behind, (if (beside) Modifier.fillMaxSize().padding(end = panel + 24.dp)
                else Modifier.fillMaxWidth().windowInsetsPadding(safe.only(WindowInsetsSides.Horizontal)).height(room)).padding(horizontal = 16.dp, vertical = 14.dp))
            sheet(if (beside) Modifier.align(Alignment.CenterEnd).padding(12.dp).width(panel).fillMaxHeight() else Modifier.fillMaxSize().padding(top = room),
                if (beside) RoundedCornerShape(radius) else RoundedCornerShape(topStart = radius, topEnd = radius), low)
        }
        AppDialog(leaving, "要儲存變更嗎？", { leaving = false }) {
            GalaxyText("這些變更還沒有套用到小工具。", color = Muted)
            GalaxyPrimaryTextButton("儲存並套用", ::save, Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GalaxyTextButton("不儲存", { leaving = false; onCancel() }, Modifier.weight(1f))
                GalaxyTextButton("繼續編輯", { leaving = false }, Modifier.weight(1f))
            }
        }
    }
}

/** The room from the launcher, or without one the cells this widget usually takes. */
private fun List<PreviewSize>.preferred(kind: WidgetKind, settings: WidgetSettings): Int {
    if (first().columns == 0) return 0
    val (columns, rows) = when (kind) {
        WidgetKind.WIDE -> 5 to settings.preferredRows
        WidgetKind.STRIP -> settings.preferredColumns to 1
        else -> kind.cells
    }
    return indexOfFirst { it.columns == columns && it.rows == rows }.coerceAtLeast(0)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun isTyping() = WindowInsets.isImeVisible

/** The status bar lies on the wallpaper; the navigation bar only does beside the sheet. */
@Composable private fun SystemBars(darkIcons: Boolean, overSheet: Boolean) {
    val view = LocalView.current
    val window = LocalActivity.current?.window
    val light = if (overSheet) !LocalAppDesignTokens.current.dark else darkIcons
    SideEffect {
        if (window != null) WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = darkIcons; isAppearanceLightNavigationBars = light
        }
    }
}

/** The app's settings sheet with buttons that stay in reach of the thumb. [low]: title and [fixed] do not stay in sight, because the rest needs the room. */
@OptIn(ExperimentalLayoutApi::class)
@Composable private fun EditorSheet(title: String, modifier: Modifier, shape: Shape, onClose: () -> Unit, subtitle: String = "", low: Boolean = false, fixed: @Composable () -> Unit = {},
    actions: (@Composable ColumnScope.() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val typing = isTyping()
    val head = @Composable {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 10.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            // A long widget name or a large font puts the name below the title.
            FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GalaxyText(title, Modifier.alignByBaseline(), style = GalaxyTypography.headlineSmall, fontWeight = FontWeight.Bold, color = GalaxyPalette.onSurface)
                if (subtitle.isNotEmpty()) GalaxyText(subtitle, Modifier.alignByBaseline(), style = GalaxyTypography.bodyMedium, color = Muted)
            }
            HeaderIconButton(HeaderIcon.CLOSE, "關閉", onClick = onClose)
        }
        fixed()
    }
    Surface(modifier.glassSheet(shape), shape = shape, color = Color.Transparent, contentColor = GalaxyPalette.onSurface) {
        SheetSurfaceTokens {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
                if (!low && !typing) head()
                val scroll = rememberScrollState()
                val end = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)
                // The list ends above the keyboard, so the field that is being filled in always stays in sight.
                Column(Modifier.weight(1f).then(if (typing) Modifier.windowInsetsPadding(end) else Modifier)
                    .fadeUnderHeader(scroll).verticalScroll(scroll).then(if (actions == null && !typing) Modifier.windowInsetsPadding(end) else Modifier)) {
                    if (low) head()
                    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
                }
                if (actions != null && !typing) Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).windowInsetsPadding(end),
                    verticalArrangement = Arrangement.spacedBy(6.dp), content = actions)
            }
        }
    }
}

@Composable private fun Note(text: String) = GalaxyText(text, color = Muted, style = GalaxyTypography.bodySmall)
@Composable private fun Caption(text: String) = GalaxyText(text, color = GalaxyPalette.onSurface, style = GalaxyTypography.titleSmall)

@Composable private fun LookSettings(settings: WidgetSettings, onChange: (WidgetSettings) -> Unit) = SettingsSection("外觀") {
    AppSegmentedControl(WidgetBackground.entries, settings.background, { it.title }, { onChange(settings.copy(background = it)) })
    Note(when (settings.background) {
        WidgetBackground.GLASS -> "透明玻璃，看得到桌布。桌面小工具無法即時模糊桌布，App 內才有模糊與折射。"
        WidgetBackground.SOLID -> "單一底色，可調背景不透明度。"
        WidgetBackground.TRANSPARENT -> "只留文字、數值和圖示，沒有底色和邊框。桌布太花或深淺交錯時，字可能看不清，建議改用玻璃。"
    })
    if (settings.background != WidgetBackground.TRANSPARENT) {
        val label = AppText.translate("背景不透明度 ${settings.opacity}%", LocalAppLanguage.current)
        Caption("背景不透明度 ${settings.opacity}%")
        GalaxySlider(settings.opacity.toFloat(), { onChange(settings.copy(opacity = it.toInt())) },
            Modifier.fillMaxWidth().semantics { contentDescription = label }, valueRange = 0f..100f)
    }
    Caption("深淺")
    AppSegmentedControl(WidgetTone.entries, settings.tone, { it.title }, { onChange(settings.copy(tone = it)) })
    Note(if (settings.tone == WidgetTone.SYSTEM) "手機開啟深色模式時用深底白字，關閉時用淺底深字。剛切換時，點小工具上的 ↻ 可以立刻套用。"
        else "自動會依桌布選擇看得清楚的文字顏色。剛換桌布時，點小工具上的 ↻ 可以立刻套用。")
}

private enum class ColorTarget(val title: String) { BACKGROUND("背景"), TEXT("文字"), ACCENT("強調色") }

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun ColorSettings(settings: WidgetSettings, onChange: (WidgetSettings) -> Unit) = SettingsSection("顏色") {
    var target by rememberSaveable { mutableStateOf(ColorTarget.BACKGROUND) }
    val targets = if (settings.background == WidgetBackground.TRANSPARENT) ColorTarget.entries - ColorTarget.BACKGROUND else ColorTarget.entries.toList()
    val current = target.takeIf { it in targets } ?: targets.first()
    AppSegmentedControl(targets, current, { it.title }, { target = it })
    key(current) {
        ColorChoice(if (current == ColorTarget.BACKGROUND && settings.background == WidgetBackground.GLASS) "透明" else "自動", when (current) {
            ColorTarget.BACKGROUND -> settings.backgroundColor
            ColorTarget.TEXT -> settings.textColor
            ColorTarget.ACCENT -> settings.accentColor
        }) { color ->
            onChange(when (current) {
                ColorTarget.BACKGROUND -> settings.copy(backgroundColor = color)
                ColorTarget.TEXT -> settings.copy(textColor = color)
                ColorTarget.ACCENT -> settings.copy(accentColor = color)
            })
        }
    }
    Note(when (current) {
        ColorTarget.BACKGROUND -> if (settings.background == WidgetBackground.GLASS) "第一格是透明；選了顏色也保持半透明。" else "第一格是自動，依深淺選底色。"
        ColorTarget.TEXT -> "第一格是自動，依桌布選深色或淺色文字。"
        ColorTarget.ACCENT -> "圓環和圖示的顏色。第一格是自動，每個項目各有自己的顏色。"
    })
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        GalaxyOutlinedButton("深底配色", { onChange(settings.copy(backgroundColor = WidgetGlassTokens.DARK_PRESET[0], textColor = WidgetGlassTokens.DARK_PRESET[1], accentColor = WidgetGlassTokens.DARK_PRESET[2])) })
        GalaxyOutlinedButton("淺底配色", { onChange(settings.copy(backgroundColor = WidgetGlassTokens.LIGHT_PRESET[0], textColor = WidgetGlassTokens.LIGHT_PRESET[1], accentColor = WidgetGlassTokens.LIGHT_PRESET[2])) })
        GalaxyOutlinedButton("全部自動", { onChange(settings.copy(backgroundColor = null, textColor = null, accentColor = null, tone = WidgetTone.AUTO)) })
    }
}

private fun WidgetSettings.hasOwnContent(kind: WidgetKind) = WidgetSettings.defaults(kind).let {
    fields != it.fields || showClock != it.showClock || showModel != it.showModel || showDevices != it.showDevices }

/** What a complete reading of this phone does not contain. Before the first one, or after a failed one, every dash may still get a value. */
internal fun WidgetPresentation?.missing(): Set<WidgetField> =
    if (this?.sampledAtMillis == null || failed) emptySet() else WidgetField.entries.filterTo(HashSet()) { metric(it).value == "—" }

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun ContentSettings(settings: WidgetSettings, values: WidgetPresentation?, onGranted: () -> Unit, onOwn: () -> Unit, onChange: (WidgetSettings) -> Unit) = SettingsSection("顯示內容") {
    val missing = remember(values) { values.missing() }
    fun title(field: WidgetField) = if (field in missing) "${field.title} · 此手機不提供" else field.title
    AppSegmentedControl(listOf(true, false), settings.automatic, { if (it) "自動" else "自選" },
        { automatic -> if (automatic) onChange(settings.copy(automatic = true)) else if (settings.automatic) onOwn() })
    if (settings.automatic) Note("依小工具大小自動放滿，越大顯示越多項。")
    else {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WidgetField.entries.forEach { field ->
                val on = field in settings.fields
                GalaxyChoiceChip(on, { onChange(settings.copy(fields = if (on) settings.fields - field else settings.fields + field)) }, title(field))
            }
            GalaxyChoiceChip(settings.showClock, { onChange(settings.copy(showClock = !settings.showClock)) }, "日期與時鐘")
            GalaxyChoiceChip(settings.showModel, { onChange(settings.copy(showModel = !settings.showModel)) }, "機型")
            GalaxyChoiceChip(settings.showDevices, { onChange(settings.copy(showDevices = !settings.showDevices)) }, "已連線裝置")
        }
        Caption("單項小工具")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(WidgetField.CPU, WidgetField.MEMORY, WidgetField.STORAGE, WidgetField.TEMPERATURE, WidgetField.UPTIME).forEach { field ->
                GalaxyChoiceChip(settings.fields == setOf(field) && !settings.showClock && !settings.showModel && !settings.showDevices,
                    { onChange(settings.copy(fields = setOf(field), showClock = false, showModel = false, showDevices = false)) }, title(field))
            }
        }
        if (settings.fields.any { it in missing }) Note("這支手機沒有把標示的項目開放給 App，小工具上會顯示 —。")
    }
    if (settings.automatic || settings.showDevices) DevicePermission(onGranted) { ask ->
        Note("允許後，已連線的藍牙耳機和手錶電量也會一起顯示。")
        GalaxyOutlinedButton("允許讀取藍牙裝置", ask, Modifier.fillMaxWidth())
    }
    if (settings.automatic || WidgetField.TRAFFIC in settings.fields)
        Note("流量為 TrafficStats 可讀網路介面的收送合計，自開機累計，非每月帳單。受系統支援與存取限制影響，無資料顯示 —。")
}

@Composable private fun AccessorySettings(onGranted: () -> Unit) = SettingsSection("已連線裝置") {
    Note("顯示手機電量，以及 Android 可辨識的已連線藍牙耳機與手錶。部分裝置不提供電量或僅由其專屬 App 掌握，會顯示 —。")
    DevicePermission(onGranted) { ask -> GalaxyPrimaryTextButton("允許讀取藍牙裝置", ask, Modifier.fillMaxWidth()) }
}

/** Android 12 and later only tell connected devices after a permission. [request] is shown until there is one; its button asks for it. */
@Composable private fun DevicePermission(onGranted: () -> Unit, request: @Composable (ask: () -> Unit) -> Unit) {
    if (Build.VERSION.SDK_INT < 31) return
    val permission = rememberPermissionRequest(listOf(Manifest.permission.BLUETOOTH_CONNECT), onChange = { if (it) onGranted() })
    if (permission.granted) return
    request(permission.ask)
    if (permission.blocked) PermissionSettings(permission)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun ClickSettings(settings: WidgetSettings, onChange: (WidgetSettings) -> Unit) = SettingsSection("點擊動作") {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        WidgetClick.entries.forEach { click -> GalaxyChoiceChip(settings.click == click, { onChange(settings.copy(click = click)) }, click.title) }
    }
    Note("點 ↻ 可以隨時手動取樣；小工具小到放不下 ↻ 時，可以改成點擊就重新取樣。在桌面長按小工具，或從 App 總覽，都能再次開啟設定。")
}

/** Shown when the settings are opened without a certain widget: every placed widget with its own preview. */
@Composable internal fun WidgetChooser(onSelect: (Int) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val widgets = remember { WidgetUpdates.installed(context) }
    val data by produceState(PreviewData.last, context) { value = PreviewData.read(context) }
    val radius = LocalAppDesignTokens.current.floatingRadius
    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
        contentAlignment = Alignment.BottomCenter) {
        val wide = maxWidth >= 600.dp
        SystemBars(darkIcons = data?.wallpaper?.prefersDarkText == true, overSheet = true)
        EditorSheet("小工具設定", Modifier.widthIn(max = 560.dp).fillMaxWidth().fillMaxHeight(if (wide) 1f else .92f),
            RoundedCornerShape(topStart = radius, topEnd = radius), onClose) {
            Note(if (widgets.isEmpty()) "請先長按桌面 → 小工具 → Galaxy Box，選擇需要的版型。" else "選擇要調整的桌面小工具。每個小工具分別保存設定。")
            widgets.groupBy({ it.second }, { it.first }).forEach { (kind, same) -> same.forEachIndexed { index, id ->
                WidgetEntry(id, kind, (index + 1).takeIf { same.size > 1 }, data?.values) { onSelect(id) }
            } }
        }
    }
}

/** What tells a widget from another one of its [kind]: its [number], what it shows and what lies behind it. */
private fun WidgetSettings.summary(kind: WidgetKind, number: Int?): String {
    val content = when {
        // The name of this one already says that it shows devices.
        kind == WidgetKind.STRIP -> ""
        automatic -> "自動"
        else -> (WidgetField.entries.filter { it in fields }.map { it.title.substringBefore(" · ") } + listOfNotNull("日期與時鐘".takeIf { showClock },
            "機型".takeIf { showModel }, "已連線裝置".takeIf { showDevices })).joinToString("、")
    }
    return listOfNotNull(number?.let { "第 $it 個" }, content.ifEmpty { null }, background.title).joinToString(" · ")
}

@Composable private fun WidgetEntry(id: Int, kind: WidgetKind, number: Int?, values: WidgetPresentation?, onClick: () -> Unit) {
    val context = LocalContext.current
    val settings = remember(id) { WidgetSettingsStore(context).load(id, kind) }
    val size = remember(id) { PreviewSize.all(context, id, kind).let { it[it.preferred(kind, settings)] } }
    AppCard(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(132.dp, 100.dp).clip(RoundedCornerShape(16.dp)).background(PreviewGround.DARK.brush!!)) {
                WidgetPreview(kind, id, values, settings, size, PreviewGround.DARK.wallpaper(null), Modifier.fillMaxSize().padding(8.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                GalaxyText(kind.title(), color = GalaxyPalette.onSurface, style = GalaxyTypography.bodyLarge, fontWeight = FontWeight.SemiBold)
                Note(settings.summary(kind, number))
            }
        }
    }
}
