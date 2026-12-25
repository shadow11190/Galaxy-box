package dev.galaxy.toolbox.ui

import android.content.Context
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.galaxy.toolbox.diagnostics.HapticPattern
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HapticMotorCard() {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val vibrator = remember(context) {
        if (Build.VERSION.SDK_INT >= 31) context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        else @Suppress("DEPRECATION") (context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)
    }
    val available = vibrator?.hasVibrator() == true
    val amplitudeControl = available && vibrator.hasAmplitudeControl()
    var intensity by rememberSaveable { mutableIntStateOf(60) }
    var duration by rememberSaveable { mutableIntStateOf(500) }
    var damping by rememberSaveable { mutableIntStateOf(24) }
    var interval by rememberSaveable { mutableIntStateOf(70) }
    var result by rememberSaveable { mutableStateOf("按播放後確認實際震感；離開此頁會停止。") }
    var failed by rememberSaveable { mutableStateOf(false) }
    val baselineColor = Muted
    val waveColor = Mint

    // Nobody expects the phone to go on vibrating elsewhere. Folding and turning alone do not end it, also when they build the page anew.
    DisposableEffect(vibrator, activity, lifecycle) {
        fun end() { if (activity?.isChangingConfigurations != true) vibrator?.cancel() }
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) end() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); end() }
    }

    fun play(effect: VibrationEffect) {
        val motor = vibrator ?: return
        result = runCatching {
            motor.cancel()
            // Without a purpose Android takes up to one second of vibration for touch feedback and leaves it out when that is off.
            if (Build.VERSION.SDK_INT >= 33) motor.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_HARDWARE_FEEDBACK))
            else motor.vibrate(effect)
        }.also { failed = it.isFailure }.fold({ "已送出震動指令；實際力度可能受系統限制。" }, { "無法啟動震動，請稍後再試一次。" })
    }
    fun stop() {
        vibrator?.cancel()
        failed = false
        result = "已停止震動。"
    }

    InfoCard("震動馬達 · 波形測試") {
        GalaxyText(result, color = if (failed) GalaxyPalette.error else Muted, style = GalaxyTypography.bodySmall)
        GalaxyText("沒有震動時，請先檢查系統的震動強度、觸控回饋和省電模式，再判斷馬達。", color = Muted, style = GalaxyTypography.bodySmall)
        GalaxyText(if (amplitudeControl) "裝置回報支援幅度控制" else "裝置未回報幅度控制；僅能測試開／關與最大指令幅度",
            color = Muted, style = GalaxyTypography.bodySmall)
        Canvas(Modifier.fillMaxWidth().height(110.dp).background(Navy.copy(alpha = .5f), GalaxyShapes.medium)) {
            val mid = size.height / 2f
            drawLine(baselineColor.copy(alpha = .35f), Offset(0f, mid), Offset(size.width, mid), 1.dp.toPx())
            val line = Path()
            val strength = if (amplitudeControl) intensity / 100f else 1f
            for (point in 0..240) {
                val position = point / 240f
                val cycle = position * 10f
                val envelope = (1f - damping / 100f).toDouble().pow(cycle.toDouble()).toFloat()
                val wave = sin(position * 20f * PI).toFloat()
                val y = mid - wave * envelope * strength * size.height * .43f
                val x = position * size.width
                if (point == 0) line.moveTo(x, y) else line.lineTo(x, y)
            }
            drawPath(line, waveColor, style = Stroke(2.dp.toPx()))
        }
        GalaxyText("力度 · " + if (amplitudeControl) intensity.toString() + "%" else "裝置不支援調節")
        GalaxySlider(value = intensity.toFloat(), onValueChange = { intensity = it.roundToInt() }, modifier = named("力度"),
            valueRange = 1f..100f, enabled = amplitudeControl)
        GalaxyText("持續測試時間（最長 3 秒） · $duration ms")
        GalaxySlider(value = duration.toFloat(), onValueChange = { duration = it.roundToInt() }, modifier = named("持續測試時間"),
            valueRange = 100f..3000f)
        GalaxyText("「頂滿 1 秒」會以最大力度震動，請握穩手機或放在軟墊上；隨時可按停止。", style = GalaxyTypography.bodySmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            GalaxyPrimaryTextButton("持續測試", {
                play(VibrationEffect.createOneShot(duration.toLong(), if (amplitudeControl) HapticPattern.amplitude(intensity) else VibrationEffect.DEFAULT_AMPLITUDE))
            }, enabled = available)
            GalaxyOutlinedButton("頂滿 1 秒", { play(VibrationEffect.createOneShot(1000, 255)) }, enabled = available)
            GalaxyTextButton("停止", ::stop, enabled = available)
        }
        GalaxyText("回彈波形：以下參數控制 App 送出的脈衝節奏與衰減，不會改變馬達硬體剛度。",
            color = Muted, style = GalaxyTypography.bodySmall)
        GalaxyText("阻尼 · " + damping + "%")
        GalaxySlider(value = damping.toFloat(), onValueChange = { damping = it.roundToInt() }, modifier = named("阻尼"),
            valueRange = 0f..80f, enabled = amplitudeControl)
        GalaxyText("脈衝間隔 · " + interval + " ms")
        GalaxySlider(value = interval.toFloat(), onValueChange = { interval = it.roundToInt() }, modifier = named("脈衝間隔"),
            valueRange = 30f..140f, enabled = amplitudeControl)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            GalaxyPrimaryTextButton("播放回彈", {
                play(if (amplitudeControl) {
                    val pattern = HapticPattern.elastic(intensity, damping, interval)
                    VibrationEffect.createWaveform(pattern.timings, pattern.amplitudes, -1)
                } else VibrationEffect.createWaveform(longArrayOf(0, 70, 55, 45, 80, 25), -1))
            }, enabled = available)
            GalaxyTextButton("停止", ::stop, enabled = available)
        }
    }
}

/** What a screen reader calls a slider. */
@Composable private fun named(title: String): Modifier {
    val name = AppText.translate(title, LocalAppLanguage.current)
    return Modifier.semantics { contentDescription = name }
}
