package dev.galaxy.toolbox.ui

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collect
import dev.galaxy.toolbox.ToolboxState
import dev.galaxy.toolbox.ToolboxViewModel
import dev.galaxy.toolbox.model.Reading
import dev.galaxy.toolbox.model.HardwareCategory
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import android.app.Activity
import dev.galaxy.toolbox.diagnostics.*
import dev.galaxy.toolbox.monitor.renewNotifications
import dev.galaxy.toolbox.widgets.WidgetUpdates
import dev.galaxy.toolbox.charging.ChargingNotification
import top.yukonga.miuix.kmp.preference.SwitchPreference

private val Pages = listOf("總覽", "硬體", "電池", "更新", "檢測")

/** [requestedPage]: a page to open, written as [ToolboxRoute.savedKey]; [onPageOpened] tells that this has happened. */
@Composable
fun ToolboxApp(model: ToolboxViewModel, modifier: Modifier = Modifier, requestedPage: String? = null, onPageOpened: () -> Unit = {}) {
    val state by model.state.collectAsStateWithLifecycle()
    var aboutVisible by rememberSaveable { mutableStateOf(false) }
    var settingsVisible by rememberSaveable { mutableStateOf(false) }
    var page by rememberSaveable { mutableIntStateOf(0) }
    var backHistory by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    val navigation = rememberNavigationMotion(page, Pages.size)
    val pageScrollStates = Pages.map { rememberPageScroll() }
    val hardwareTabScroll = androidx.compose.foundation.lazy.rememberLazyListState()
    var screenTool by rememberSaveable { mutableStateOf<String?>(null) }
    var hardwareCategory by rememberSaveable { mutableStateOf(HardwareCategory.CPU) }
    var testQueue by rememberSaveable { mutableStateOf(listOf<DeviceTest>()) }
    val testResults = rememberDeviceTestResults()
    var clearTestsVisible by rememberSaveable { mutableStateOf(false) }
    var sourceReading by rememberSaveable(stateSaver = ReadingSaver) { mutableStateOf(null) }
    var temperatureId by rememberSaveable { mutableStateOf<String?>(null) }
    var expandedTemperatures by rememberSaveable { mutableStateOf(listOf("cpu", "soc", "gpu", "battery")) }
    val temperatureDetailVisible = temperatureId != null && state.temperatures.any { it.sensor.id == temperatureId }
    fun navigate(nextPage: Int, nextCategory: HardwareCategory) {
        if (nextPage !in Pages.indices) return
        val current = ToolboxRoute(page, hardwareCategory)
        val target = ToolboxRoute(nextPage, nextCategory)
        backHistory = ArrayList(ToolboxNavigationHistory.visit(backHistory, current, target))
        hardwareCategory = nextCategory
        page = nextPage
    }
    // Somebody tapped a value of a widget. A test or tool that is running stays in front; its page waits behind it.
    LaunchedEffect(requestedPage) {
        if (requestedPage == null) return@LaunchedEffect
        ToolboxRoute.fromSavedKey(requestedPage)?.let { route ->
            aboutVisible = false; settingsVisible = false; clearTestsVisible = false; sourceReading = null; temperatureId = null
            navigate(route.page, if (route.page == 1) route.hardwareCategory else hardwareCategory)
            pageScrollStates[route.page].startAtTop()
        }
        onPageOpened()
    }
    val canReturnToPage = page != 0 && screenTool == null && testQueue.isEmpty() &&
        !aboutVisible && !settingsVisible && sourceReading == null && !temperatureDetailVisible && !clearTestsVisible
    fun returnToPreviousPage() {
        val (previous, remaining) = ToolboxNavigationHistory.previous(backHistory, ToolboxRoute(page, hardwareCategory))
        backHistory = ArrayList(remaining)
        hardwareCategory = previous.hardwareCategory
        page = previous.page
    }
    if (Build.VERSION.SDK_INT >= 34) {
        PredictiveBackHandler(enabled = canReturnToPage) { progress ->
            val (previous, remaining) = ToolboxNavigationHistory.previous(backHistory, ToolboxRoute(page, hardwareCategory))
            val adjacent = kotlin.math.abs(previous.page - page) == 1
            var lastProgress = 0f
            if (adjacent) navigation.hold()
            try {
                progress.collect { event ->
                    if (adjacent) {
                        val fraction = event.progress.coerceIn(0f, 1f)
                        navigation.dragBy((previous.page - page) * (fraction - lastProgress), 0f)
                        lastProgress = fraction
                    }
                }
                backHistory = ArrayList(remaining)
                hardwareCategory = previous.hardwareCategory
                page = previous.page
            } catch (cancelled: CancellationException) {
                if (adjacent) navigation.cancelGesture()
                throw cancelled
            }
        }
    } else BackHandler(enabled = canReturnToPage) { returnToPreviousPage() }
    val context = LocalContext.current
    val settingsScope = rememberCoroutineScope()
    val availableTests by produceState(initialValue = emptyList<DeviceTest>(), context) {
        value = withContext(Dispatchers.IO) {
            runCatching { TestCatalogue.available(TestCatalogue.read(context)) }.getOrDefault(emptyList())
        }
    }
    val preferences = remember(context) { context.getSharedPreferences("display", android.content.Context.MODE_PRIVATE) }
    val appearanceRepository = remember(context) { AppearanceRepository(context) }
    var appearance by remember(appearanceRepository) { mutableStateOf(appearanceRepository.legacySettings()) }
    LaunchedEffect(appearanceRepository) {
        appearanceRepository.migrateLegacy()
        appearanceRepository.settings.collect { appearance = it }
    }
    val visualStyle = appearance.style
    val glassEnabled = appearance.glassEnabled
    val glassAvailable = rememberGlassAvailable()
    var glassFailed by remember { mutableStateOf(false) }
    val glassTier = GlassInspection.tier(GlassCompatibility.tier(glassEnabled, appearance.reduceTransparency, glassAvailable))
    val glassRenderer = GlassInspection.renderer(GlassCompatibility.renderer())
    val glass = glassTier == GlassTier.REFRACTIVE
    val glassAreas = appearance.glassAreas
    // Cards have a picture of their own, and the dialogs of MIUIX are no glass. The recordings of the page are only for the glass above it.
    val floatingGlass = glass && glassAreas.any { it != GlassArea.CARDS && (it != GlassArea.DIALOGS || visualStyle != AppStyle.MIUIX) }
    var navigationBackground by rememberSaveable { mutableStateOf(preferences.getBoolean("navigation_background", true)) }
    var themeMode by rememberSaveable { mutableStateOf(AppThemeMode.stored(context)) }
    // Asked again by every new activity: without a choice of its own the app speaks the language of the system, and that may be another one now.
    var language by remember { mutableStateOf(AppDisplayPreferences.language(context)) }
    var temperatureUnit by remember { mutableStateOf(AppDisplayPreferences.temperatureUnit(context)) }
    var backgroundState by remember { mutableStateOf(BackgroundStore.load(context)) }
    val activeBackground = backgroundState.active.takeIf { backgroundState.enabled }
    val backgroundMedia by produceState<BackgroundMedia?>(null, activeBackground?.fileName) {
        value = activeBackground?.let { preset -> withContext(Dispatchers.IO) { BackgroundStore.decode(BackgroundStore.file(context, preset), preset.format) } }
    }
    val dark = AppThemeMode.isDark(themeMode, isSystemInDarkTheme())
    (context as? Activity)?.let { activity ->
        LaunchedEffect(activity, themeMode) { AppThemeMode.tellSystem(activity, themeMode) }
        LaunchedEffect(activity, dark) { AppThemeMode.paintWindow(activity.window, dark) }
    }
    val backdrops = rememberAppBackdrops()
    val backgroundBackdrop = backdrops.background
    val contentBackdrop = backdrops.content
    val navigationBackdrop = backdrops.controls
    val glassCopies = if (glass && glassRenderer == GlassRenderer.LAYERED) rememberGlassCopies() else null
    val view = LocalView.current
    SideEffect {
        (context as? Activity)?.window?.let { window ->
            window.statusBarColor = android.graphics.Color.TRANSPARENT
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark
            }
        }
    }
    val temperatureVisible = screenTool == null && testQueue.isEmpty() && (page == 0 || page == 1 && hardwareCategory in listOf(HardwareCategory.THERMAL, HardwareCategory.GPU))
    DisposableEffect(temperatureVisible) {
        model.setTemperatureVisible(temperatureVisible)
        onDispose { model.setTemperatureVisible(false) }
    }
    // Whoever has allowed the reads through ADB does not have to ask for the cycle count every time.
    val batteryInFront = page == 2 && screenTool == null && testQueue.isEmpty() && state.snapshot.sampledAtMillis != null
    LifecycleResumeEffect(batteryInFront, state.shizuku.connection, state.privilegedBusy) {
        if (batteryInFront && !state.privilegedBusy) model.readCyclesIfDue()
        onPauseOrDispose {}
    }
    GalaxyBoxTheme(dark, visualStyle, themeMode) {
      val displayedPages = remember(language) { Pages.map { AppText.translate(it, language) } }
      val barAppearance = rememberGlassAppearance(SampleArea.BAR)
      val tabsAppearance = rememberGlassAppearance(SampleArea.ELEMENT)
      val cardGlass = if (glass && GlassArea.CARDS in glassAreas) rememberCardGlass(activeBackground, backgroundMedia) else null
      CompositionLocalProvider(
          LocalBarAppearance provides barAppearance.takeIf { glass && GlassArea.NAVIGATION in glassAreas },
          LocalLiquidControls provides glass,
          LocalGlass provides GlassEnvironment(glass, navigationBackdrop) { view.post { glassFailed = true } },
          LocalGlassTier provides glassTier,
          LocalGlassAreas provides glassAreas,
          LocalGlassRenderer provides glassRenderer,
          LocalGlassCopies provides glassCopies,
          LocalPageBackdrop provides backgroundBackdrop,
          LocalWindowFold provides rememberWindowFold(),
          LocalAppLanguage provides language,
          LocalTemperatureDisplayUnit provides temperatureUnit,
      ) {
      Box(modifier.fillMaxSize().cardGlassArea(cardGlass).then(if (state.chargingTest.active) Modifier.keepScreenOn() else Modifier)) {
        val backgroundCapture = if (floatingGlass) Modifier.captureAppBackdrop(backgroundBackdrop) else Modifier
        if (GlassInspection.stripes()) GlassInspection.Stripes(backgroundCapture)
        else if (activeBackground == null) GalaxyBackdrop(backgroundCapture)
        else CustomBackgroundLayer(activeBackground, backgroundMedia, backgroundCapture)
        if (screenTool != null) {
            if (screenTool == "貼膜") FilmAssistant { screenTool = null }
            else ScreenTool(screenTool!!) { screenTool = null }
        } else {
        val pageContent: @Composable (PaddingValues) -> Unit = { inset ->
            val contentCapture = if (floatingGlass) Modifier.captureAppBackdrop(contentBackdrop) else Modifier
            CompositionLocalProvider(LocalCardGlass provides cardGlass, LocalPictureBehindPage provides (activeBackground != null)) { NavigationPages(navigation, Modifier.navigationScrim().then(contentCapture)) { displayedPage ->
            val categoryTabs = rememberPinnedRow("hardware-category-tabs", pageScrollStates[displayedPage]) {
                HardwareCategoryTabs(hardwareCategory, { navigate(1, it) }, hardwareTabScroll, tabsAppearance,
                    watch = { listOf(backgroundMedia, activeBackground, navigation.position, pageScrollStates[1].firstVisibleItemIndex, pageScrollStates[1].firstVisibleItemScrollOffset) })
            }
            AppScrollContent(inset, state = pageScrollStates[displayedPage], pinned = categoryTabs.takeIf { displayedPage == 1 }) {
                if (visualStyle == AppStyle.LIQUID_GLASS) item(key = "page-heading", contentType = "heading") {
                    AppLargeTitle(displayedPages[displayedPage], pageScrollStates[displayedPage])
                }
                when (displayedPage) {
                    0 -> {
                        dashboardItems(state, { navigate(1, it) }, { navigate(2, hardwareCategory) }, { temperatureId = it })
                        item(key = "overview-refresh", contentType = "status") { RefreshStatus() }
                    }
                    1 -> {
                        hardwareItems(state, hardwareCategory, { navigate(1, it) }, { sourceReading = it }, model::rescanTemperatureSources,
                            { temperatureId = it }, expandedTemperatures, { id -> expandedTemperatures = if (id in expandedTemperatures) expandedTemperatures - id else expandedTemperatures + id }, model::refreshCameras, model::rescanGpuSources,
                            onRefreshConnection = { model.refreshConnectionDetails(hardwareCategory) }.takeIf { hardwareCategory in listOf(HardwareCategory.NETWORK, HardwareCategory.AUDIO) },
                            categoryTabs = categoryTabs)
                        if (hardwareCategory == HardwareCategory.GPU && liveGpuSupported(state)) item(key = "hardware-gpu-shizuku", contentType = "source-card") {
                            ShizukuDiagnosticsCard(ProbeKind.GPU, state.shizuku, state.privilegedBusy,
                                state.privilegedGpu, state.privilegedError.takeIf { state.privilegedKind == ProbeKind.GPU },
                                { model.requestPrivileged(ProbeKind.GPU) }, model::cancelPrivileged, model::refreshShizuku, { sourceReading = it })
                        }
                    }
                    2 -> {
                        val batteryError = state.privilegedError.takeIf { state.privilegedKind == ProbeKind.BATTERY }
                        batteryInformation(state.snapshot.battery, { reading ->
                            BatteryCycleCard(reading, state.shizuku, state.privilegedBusy, state.privilegedBattery?.let { it.cycles == null && it.reportRead } == true, batteryError,
                                { model.requestPrivileged(ProbeKind.BATTERY) }, model::cancelPrivileged, model::refreshShizuku, { sourceReading = it })
                        }) { sourceReading = it }
                        item(key = "battery-power", contentType = "power-card") { ChargingPowerCard(state.snapshot.chargingPower, state.temperatureNowMs, state.snapshot.battery.firstOrNull { it.label == "充放電狀態" }?.value, state.monitorError != null) }
                        item(key = "battery-charging-test", contentType = "power-card") {
                            ChargingTestCard(state.chargingTest, model::startChargingTest, model::stopChargingTest, model::deleteChargingTest)
                        }
                        item(key = "battery-notification", contentType = "settings-card") { ChargingNotificationCard() }
                        item(key = "battery-shizuku", contentType = "source-card") { ShizukuDiagnosticsCard(ProbeKind.BATTERY, state.shizuku, state.privilegedBusy,
                            state.privilegedBattery, batteryError,
                            { model.requestPrivileged(ProbeKind.BATTERY) }, model::cancelPrivileged, model::refreshShizuku, { sourceReading = it }) }
                        // These switches change the values above, so they come after everything that shows them.
                        item(key = "battery-options", contentType = "settings-card") { BatteryReadOptionsCard(state.snapshot.chargingPower) }
                    }
                    3 -> {
                        item(key = "updates-android", contentType = "reading") { ReadingCard(Reading("Android / API", "${Build.VERSION.RELEASE} / ${Build.VERSION.SDK_INT}", "Build.VERSION")) { sourceReading = it } }
                        item(key = "updates-patch", contentType = "reading") { ReadingCard(Reading("安全性更新", Build.VERSION.SECURITY_PATCH, "Build.VERSION.SECURITY_PATCH")) { sourceReading = it } }
                        item(key = "updates-display", contentType = "reading") { ReadingCard(Reading("顯示版本", Build.DISPLAY, "Build.DISPLAY")) { sourceReading = it } }
                        item(key = "updates-incremental", contentType = "reading") { ReadingCard(Reading("增量版本", Build.VERSION.INCREMENTAL, "Build.VERSION.INCREMENTAL")) { sourceReading = it } }
                        item(key = "updates-firmware", contentType = "firmware-card") { FirmwareLinksCard() }
                    }
                    4 -> {
                        deviceTestGrid(availableTests, testResults.latest, testResults.unfinished) { testResults.begin(it); testQueue = it }
                        item(key = "tests-floating-monitor", contentType = "action-card") { FloatingMonitorCard() }
                        item(key = "tests-performance-notification", contentType = "action-card") { PerformanceNotificationCard() }
                        item(key = "tests-app-usage", contentType = "action-card") { AppUsageCard() }
                        if (Build.MANUFACTURER.equals("samsung", true)) item(key = "tests-samsung-apps", contentType = "action-card") { SamsungOfficialApps() }
                        if (SamsungServiceCodes.availableOn(context)) item(key = "tests-samsung-codes", contentType = "action-card") { SamsungServiceShortcuts() }
                        item(key = "tests-film", contentType = "action-card") { InfoCard("貼膜輔助") {
                            GalaxyText("全螢幕檢視、格線對位與自訂邊框。", color = Muted)
                            GalaxyPrimaryTextButton(text = "開啟貼膜輔助", onClick = { screenTool = "貼膜" })
                        } }
                        if (testResults.records.isNotEmpty()) item(key = "tests-results", contentType = "result-card") {
                            DeviceTestResultCard(testResults.records) { clearTestsVisible = true }
                        }
                    }
                }
                state.monitorError?.let { item(key = "page-monitor-error", contentType = "notice") { GalaxyText(it, color = GalaxyPalette.error, style = GalaxyTypography.bodyMedium) } }
                item(key = "page-disclaimer", contentType = "disclaimer") { GalaxyText("獨立開發工具，與 Samsung 無隸屬關係。", color = Muted, style = GalaxyTypography.bodySmall) }
            }
            } }
            if (visualStyle == AppStyle.MIUIX && aboutVisible) {
                AboutApp { aboutVisible = false }
            }
        }
        AppScaffold(displayedPages, page, { target ->
            if (target == page) settingsScope.launch { pageScrollStates[target].animateToTop() } else navigate(target, hardwareCategory)
        }, navigationBackdrop,
            navigation, navigationBackground, pageScrollStates[page], pictureKey = backgroundMedia to activeBackground,
            onSettings = { settingsVisible = true }, onAbout = { aboutVisible = true },
            modifier = Modifier.coveredBy(settingsVisible || clearTestsVisible), content = pageContent)
      }
        testQueue.firstOrNull()?.let { test ->
            DeviceTestSession(test, state.snapshot, testQueue.size, { verdict ->
                testResults.record(test, verdict); testQueue = testQueue.drop(1)
            }, { testQueue = emptyList() })
        }
        ClearDeviceTestsDialog(clearTestsVisible, { clearTestsVisible = false }) { testResults.clear(); clearTestsVisible = false }
        if (aboutVisible && visualStyle != AppStyle.MIUIX) { AboutApp { aboutVisible = false } }
        sourceReading?.let { ReadingDetailSheet(it) { sourceReading = null } }
        temperatureId?.let { id ->
            state.temperatures.firstOrNull { it.sensor.id == id }?.let { reading ->
                TemperatureDetailSheet(reading, state.temperatureHistory[id].orEmpty(), state.temperatureNowMs) { temperatureId = null }
            }
        }
        SettingsPanel(
            visible = settingsVisible, onDismiss = { settingsVisible = false },
            visualStyle = visualStyle, onVisualStyle = { choice ->
                appearance = appearance.copy(style = choice)
                settingsScope.launch { appearanceRepository.setStyle(choice) }
            },
            glassEnabled = glassEnabled,
            glassStatus = when {
                glass && (glassFailed || glassCopies?.solid == true) -> "玻璃已啟用；部分元件使用簡化效果。"
                glass -> "下面開啟的區塊使用柔和模糊及折射。"
                glassTier == GlassTier.STATIC -> "這個畫面無法顯示玻璃，改用半透明表面。"
                else -> "目前使用清晰的實色表面。"
            },
            onGlass = { choice ->
                appearance = appearance.copy(glassEnabled = choice)
                glassFailed = false
                settingsScope.launch { appearanceRepository.setGlassEnabled(choice) }
            },
            reduceTransparency = appearance.reduceTransparency,
            onReduceTransparency = { choice ->
                appearance = appearance.copy(reduceTransparency = choice)
                settingsScope.launch { appearanceRepository.setReduceTransparency(choice) }
            },
            glassAreas = glassAreas,
            onGlassArea = { area, choice ->
                appearance = appearance.copy(glassAreas = if (choice) appearance.glassAreas + area else appearance.glassAreas - area)
                settingsScope.launch { appearanceRepository.setGlassArea(area, choice) }
            },
            navigationBackground = navigationBackground,
            onNavigationBackground = { navigationBackground = it; preferences.edit { putBoolean("navigation_background", it) } },
            themeMode = themeMode,
            onThemeMode = { themeMode = it; preferences.edit { putString("theme", it) } },
            language = language,
            onLanguage = { choice ->
                preferences.edit { putString("language", choice.key) }
                settingsScope.launch {
                    // The words are read first, so that no frame has to wait for them.
                    withContext(Dispatchers.IO) { AppText.prepare(choice) }
                    // Not "choice": somebody may have chosen again meanwhile.
                    language = AppDisplayPreferences.language(context)
                    if (ChargingNotification.enabled(context)) runCatching { ChargingNotification.createChannel(context) }
                    renewNotifications(context)
                }
                val snapshot = state.snapshot
                WidgetUpdates.inBackground { WidgetUpdates.publishAll(context.applicationContext, snapshot) }
            },
            temperatureUnit = temperatureUnit,
            onTemperatureUnit = { choice ->
                temperatureUnit = choice
                preferences.edit { putString("temperature_unit", choice.key) }
                val snapshot = state.snapshot
                WidgetUpdates.inBackground { WidgetUpdates.publishAll(context.applicationContext, snapshot) }
            },
            backgroundState = backgroundState,
            onBackgroundState = { backgroundState = it; BackgroundStore.save(context, it) },
            onBackgroundPreview = { backgroundState = it },
            onBackgroundSettled = { BackgroundStore.save(context, backgroundState) },
            backgroundMedia = backgroundMedia,
        )
      }
    }
}
}

@Composable fun InfoCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    if (LocalAppStyle.current == AppStyle.MIUIX) {
        MiuixGroupedSection(title = title, modifier = Modifier.fillMaxWidth(), content = content)
    } else {
        AppCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Spacer(Modifier.size(4.dp, 18.dp).background(Mint, RoundedCornerShape(2.dp)))
                    GalaxyText(title, color = GalaxyPalette.onSurface, style = GalaxyTypography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
                content()
            }
        }
    }
}
/** With [onOpen] a tap shows the details and a long press copies. */
@Composable internal fun ReadingCard(reading: Reading, onOpen: ((Reading) -> Unit)? = null) {
    InfoCard(reading.label) { ReadingBody(reading, onOpen) }
}

@Composable internal fun ReadingBody(reading: Reading, onOpen: ((Reading) -> Unit)?) {
    Column(if (onOpen == null) Modifier.fillMaxWidth() else Modifier.fillMaxWidth().readingActions(reading, onOpen),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ReadingValue(reading, GalaxyTypography.titleLarge, GalaxyPalette.onSurface)
        if (reading.detail.isNotEmpty()) GalaxyText(reading.detail, style = GalaxyTypography.bodySmall, color = Muted)
        GalaxyText("來源：${reading.source}", style = GalaxyTypography.bodySmall, color = Muted)
    }
}

