package dev.galaxy.toolbox.ui

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.galaxy.toolbox.model.MissingValue
import java.util.Locale

private const val STARTED_ANEW = "螢幕大小改變了，這一面重新開始。換回原來的大小，先前的軌跡還在。"

/** The traces with those of one screen replaced. Only the latest screens and points are kept, because all of them are saved with the page. */
private fun Map<String, List<Offset>>.replaced(panel: String, points: List<Offset>): Map<String, List<Offset>> =
    (this - panel + (panel to points.takeLast(1500))).toList().takeLast(4).toMap()

/** Finger traces of every screen the phone has, in the natural orientation of that screen. */
private val traceSaver = listSaver<Map<String, List<Offset>>, Any>(
    save = { traces -> traces.flatMap { (panel, points) ->
        listOf(panel, FloatArray(points.size * 2) { if (it % 2 == 0) points[it / 2].x else points[it / 2].y })
    } },
    restore = { saved -> saved.chunked(2).associate { (panel, values) ->
        values as FloatArray
        panel as String to List(values.size / 2) { Offset(values[it * 2], values[it * 2 + 1]) }
    } })

/** Pure colours or a drawing area over the whole screen. The panel is always the dark one, because the picture below has any colour. */
@Composable
fun ScreenTool(tool: String, onClose: () -> Unit) {
    KeepOrientationEffect()
    ScreenWindowEffect()
    BackHandler(onBack = onClose)
    GalaxyBoxTheme(dark = true, style = LocalAppStyle.current, themeMode = "dark") { ScreenToolContent(tool == "觸控", onClose) }
}

@Composable
internal fun ScreenToolContent(touch: Boolean, onClose: () -> Unit) {
    var mode by rememberSaveable { mutableIntStateOf(0) }
    var grid by rememberSaveable { mutableStateOf(false) }
    var maxTouches by rememberSaveable { mutableIntStateOf(0) }
    var open by rememberSaveable { mutableStateOf(true) }
    var bottom by rememberSaveable { mutableStateOf(false) }
    var traces by rememberSaveable(stateSaver = traceSaver) { mutableStateOf(emptyMap()) }
    var touches by remember { mutableStateOf(emptyList<Offset>()) }
    var area by remember { mutableStateOf(IntSize.Zero) }
    val panel = rememberPanelGeometry(area)
    val currentPanel by rememberUpdatedState(panel)
    val colors = listOf(Color.White, Color.Black, Color.Red, Color.Green, Color.Blue, Color(0xFF808080))
    val names = listOf("白色", "黑色", "紅色", "綠色", "藍色", "灰色")
    val ink = GalaxyPalette.telemetry.battery
    // Every screen of a foldable is tried for itself. An empty one that says nothing would look as if the traces had been lost.
    val startedAnew = area != IntSize.Zero && traces[panel.key] == null && traces.values.any { it.isNotEmpty() }
    BoxWithConstraints(Modifier.fillMaxSize().background(if (touch) Navy else colors[mode])) {
        // A finger that was on the other screen is not on this one.
        Canvas(Modifier.fillMaxSize().onSizeChanged { area = it; touches = emptyList() }.then(if (touch) Modifier.pointerInput(Unit) {
            fun draw(points: List<Offset>) {
                touches = points
                maxTouches = maxOf(maxTouches, points.size)
                // Folding ends a touch without points; that does not count as a trace on the other screen.
                if (points.isNotEmpty()) currentPanel.let { traces = traces.replaced(it.key, traces[it.key].orEmpty() + points.map(it::toPanel)) }
            }
            awaitEachGesture {
                draw(listOf(awaitFirstDown(requireUnconsumed = false).position))
                do {
                    val event = awaitPointerEvent()
                    draw(event.changes.filter { it.pressed }.map { it.position })
                    event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
            }
        } else Modifier.pointerInput(Unit) { detectTapGestures { open = !open } })) {
            if (grid) {
                val line = if (mode == 1) Color.White.copy(alpha = .45f) else Color.Black.copy(alpha = .35f)
                (1..5).forEach { i ->
                    drawLine(line, Offset(size.width * i / 6, 0f), Offset(size.width * i / 6, size.height), 1.dp.toPx())
                    drawLine(line, Offset(0f, size.height * i / 6), Offset(size.width, size.height * i / 6), 1.dp.toPx())
                }
                drawCircle(line, 16.dp.toPx(), center, style = Stroke(2.dp.toPx()))
            }
            traces[panel.key]?.forEach { drawCircle(ink.copy(alpha = .5f), 3.dp.toPx(), panel.fromPanel(it)) }
            touches.forEach { drawCircle(ink, 25.dp.toPx(), it, style = Stroke(3.dp.toPx())) }
        }
        if (startedAnew && !open) ToolPanel(Modifier.align(Alignment.Center).safeDrawingPadding().padding(16.dp).widthIn(max = 480.dp), touchable = false) {
            StartedAnew(Modifier.padding(12.dp))
        }
        // Folded up, the panel leaves only the two buttons in a corner, and it can lie above or below: every part of the glass can be seen.
        val spot = if (open) (if (bottom) Alignment.BottomCenter else Alignment.TopCenter) else if (bottom) Alignment.BottomEnd else Alignment.TopEnd
        val highest = maxHeight * .75f
        Box(Modifier.align(spot).safeDrawingPadding().padding(12.dp)) {
            if (open) ScreenToolPanel(if (touch) "觸控 ${touches.size} 指 · 本次最多 $maxTouches 指" else "螢幕 · ${names[mode]}",
                (if (touch) "" else "點一下畫面可收起或叫回面板 · ") + "返回鍵可離開 · 手勢導覽請從邊緣滑兩次 · 畫面使用目前系統亮度",
                startedAnew, Modifier.heightIn(max = highest), onClose) {
                if (touch) GalaxyTextButton("清除軌跡", { traces = traces.replaced(panel.key, emptyList()); maxTouches = 0 })
                else {
                    GalaxyTextButton("切換顏色", { mode = (mode + 1) % colors.size })
                    GalaxyTextButton(if (grid) "隱藏格線" else "顯示格線", { grid = !grid })
                }
                GalaxyTextButton(if (bottom) "面板移到上方" else "面板移到下方", { bottom = !bottom })
                GalaxyTextButton("收起面板", { open = false })
            } else ToolPanel { Row {
                HeaderIconButton(HeaderIcon.SETTINGS, "顯示面板") { open = true }
                HeaderIconButton(HeaderIcon.CLOSE, "結束", onClick = onClose)
            } }
        }
    }
}

/**
 * The surface of everything that lies over a full screen picture: no glass, so that the picture keeps its true colours.
 * What only tells something is not [touchable]: a finger reaches the picture through it.
 */
@Composable internal fun ToolPanel(modifier: Modifier = Modifier, touchable: Boolean = true, content: @Composable () -> Unit) {
    val tokens = LocalAppDesignTokens.current
    // The empty pointer input keeps touches beside a button from reaching the picture below.
    Box(modifier.background(tokens.glassStaticTint, GalaxyShapes.medium).border(1.dp, tokens.border, GalaxyShapes.medium)
        .then(if (touchable) Modifier.pointerInput(Unit) {} else Modifier)) { content() }
}

@Composable private fun StartedAnew(modifier: Modifier) =
    GalaxyText(STARTED_ANEW, modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = Mint, style = GalaxyTypography.bodySmall)

/** Title and exit always stay in view; with large letters in a low window the rest scrolls. */
@OptIn(ExperimentalLayoutApi::class)
@Composable private fun ScreenToolPanel(title: String, hint: String, startedAnew: Boolean, modifier: Modifier, onClose: () -> Unit, actions: @Composable () -> Unit) {
    ToolPanel(modifier.widthIn(max = 480.dp)) {
        Column(Modifier.padding(start = 16.dp, top = 8.dp, end = 8.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GalaxyText(title, Modifier.weight(1f), style = GalaxyTypography.titleMedium)
                GalaxyPrimaryTextButton("結束", onClose)
            }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(end = 8.dp)) {
                if (startedAnew) StartedAnew(Modifier.padding(vertical = 4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { actions() }
                GalaxyText(hint, Modifier.padding(top = 4.dp), color = Muted, style = GalaxyTypography.labelSmall)
            }
        }
    }
}

@Composable fun VibrationCard() = HapticMotorCard()

@Composable fun SensorCard() {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val manager = remember { context.getSystemService(SensorManager::class.java) }
    val supported = listOf(Sensor.TYPE_ACCELEROMETER to "加速度 · m/s²", Sensor.TYPE_GYROSCOPE to "陀螺儀 · rad/s",
        Sensor.TYPE_LIGHT to "環境光 · lx", Sensor.TYPE_PROXIMITY to "距離 · cm").filter { manager.getDefaultSensor(it.first) != null }
    val types = supported.map { it.first }
    val readings = remember { mutableStateMapOf<Int, String>() }
    DisposableEffect(manager, lifecycle) {
        val listener = object : SensorEventListener {
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            override fun onSensorChanged(event: SensorEvent) {
                readings[event.sensor.type] = event.values.take(3).joinToString(" / ") { String.format(Locale.ROOT, "%.2f", it) }
            }
        }
        fun register() {
            types.forEach { type ->
                val sensor = manager.getDefaultSensor(type)
                readings[type] = if (sensor == null) MissingValue.NOT_OFFERED else MissingValue.READING
                if (sensor != null && !manager.registerListener(listener, sensor, 200000)) readings[type] = MissingValue.FAILED
            }
        }
        // An observer added to a started page is told about the start at once, so nothing else has to register.
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) register()
            if (event == Lifecycle.Event.ON_STOP) manager.unregisterListener(listener)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); manager.unregisterListener(listener) }
    }
    InfoCard("即時感測器") {
        supported.forEachIndexed { i, (_, title) ->
            GalaxyText(title, color = GalaxyPalette.primary)
            GalaxyText(readings[types[i]] ?: MissingValue.READING)
        }
        GalaxyText("每秒約更新 5 次，只在這一頁開啟時讀取。距離感測器可能只回報遠或近。", style = GalaxyTypography.bodySmall)
    }
}
