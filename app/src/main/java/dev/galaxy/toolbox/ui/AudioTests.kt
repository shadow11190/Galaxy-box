package dev.galaxy.toolbox.ui

import android.Manifest
import android.annotation.SuppressLint
import android.media.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.galaxy.toolbox.data.ConnectionDetails
import dev.galaxy.toolbox.data.Failures
import dev.galaxy.toolbox.data.LiveAudioInspector
import dev.galaxy.toolbox.diagnostics.AudioSignal
import dev.galaxy.toolbox.model.MissingValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/** What decides, before any tone is played, whether it can be heard from the phone itself. */
private data class SpeakerConditions(val volume: Int, val maximum: Int, val external: Boolean)

private fun speakerConditions(audio: AudioManager) = SpeakerConditions(
    if (audio.isStreamMute(AudioManager.STREAM_MUSIC)) 0 else audio.getStreamVolume(AudioManager.STREAM_MUSIC),
    audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),
    // A watch is often connected for calls only and does not take the sound of media.
    audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type in externalAudioOutputs && it.type != AudioDeviceInfo.TYPE_BLUETOOTH_SCO })

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun SpeakerTest() {
    val context = LocalContext.current; val owner = LocalLifecycleOwner.current; val scope = rememberCoroutineScope()
    val audio = remember(context) { context.getSystemService(AudioManager::class.java) }
    var conditions by remember { mutableStateOf(speakerConditions(audio)) }
    var track by remember { mutableStateOf<AudioTrack?>(null) }
    var message by rememberSaveable { mutableStateOf("按下後播放短音，請自行確認聲音與聲道。") }
    // The tone did not come, or not from the speaker of the phone, so nothing can be said about it.
    var problem by rememberSaveable { mutableStateOf(false) }
    fun stop() { track?.let { runCatching { it.stop() }; it.release() }; track = null }
    fun play(label: String, channel: Int) {
        stop()
        conditions = speakerConditions(audio)
        if (conditions.volume == 0) return
        runCatching {
            val pcm = AudioSignal.tone(channel)
            val next = AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(44100).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
                .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(pcm.size * 2).build()
            track = next
            val speaker = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
            val chosen = speaker != null && next.setPreferredDevice(speaker)
            check(next.write(pcm, 0, pcm.size) == pcm.size); check(next.state == AudioTrack.STATE_INITIALIZED); next.play()
            problem = !chosen
            message = if (chosen) "已送出 $label 音訊；請自行確認，不自動判定通過。" else "無法指定手機喇叭，聲音可能從其他裝置播出。"
            scope.launch {
                delay(100)
                if (track === next) next.routedDevice?.let {
                    problem = it.type != AudioDeviceInfo.TYPE_BUILTIN_SPEAKER && it.type != AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE
                    message = if (problem) "聲音不是從手機喇叭播出（${ConnectionDetails.audioType(it.type)}）。請取下耳機或中斷藍牙後再試一次。"
                        else "播放路徑：${ConnectionDetails.audioType(it.type)} · $label；請自行確認。"
                }
                delay(600); if (track === next) stop()
            }
        }.onFailure { stop(); problem = true; message = "無法播放測試音，請關閉其他正在播放聲音的 App 後再試一次。" }
    }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) stop() }
        owner.lifecycle.addObserver(observer); onDispose { stop(); owner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(owner, audio) { owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
        while (true) { conditions = speakerConditions(audio); delay(700) }
    } }
    if (conditions.external) GalaxyText("偵測到耳機或藍牙音訊裝置，請先取下或中斷連線，再測試手機喇叭。", color = GalaxyPalette.error)
    if (conditions.volume == 0) GalaxyText("媒體音量是 0，聽不到測試音。請先調高媒體音量。", color = GalaxyPalette.error)
    else GalaxyText(message, color = if (problem) GalaxyPalette.error else Color.Unspecified)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        GalaxyText("目前媒體音量 ${conditions.volume}／${conditions.maximum}")
        GalaxyTextButton("調整媒體音量", { runCatching { audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI) } })
    }
    listOf("左聲道" to 0, "右聲道" to 1, "雙聲道" to 2).forEach { (label, channel) ->
        GalaxyPrimaryTextButton("播放 $label", { play(label, channel) }, enabled = conditions.volume > 0)
    }
    GalaxyTextButton(onClick = ::stop) { GalaxyText("停止播放") }
    GalaxyText("本 App 測試音：PCM 44.1 kHz · 16-bit · 2 聲道 · 原始資料率 1411 kbit/s；非音樂 App 串流碼率。",
        color = Muted, style = GalaxyTypography.bodySmall)
}

@SuppressLint("MissingPermission") // PermissionGate requires RECORD_AUDIO before creating AudioRecord.
@Composable internal fun MicrophoneTest() {
    PermissionGate(listOf(Manifest.permission.RECORD_AUDIO), "只在手機上即時計算音量，不存檔。") {
        val owner = LocalLifecycleOwner.current
        var running by rememberSaveable { mutableStateOf(false) }
        var record by remember { mutableStateOf<AudioRecord?>(null) }
        var level by rememberSaveable { mutableStateOf<Double?>(null) }
        var activeMicrophones by remember { mutableStateOf<List<String>?>(null) }
        var route by remember { mutableStateOf<String?>(null) }
        var captureFormat by remember { mutableStateOf<String?>(null) }
        var message by rememberSaveable { mutableStateOf("開始後對手機說話，觀察訊號幅度變化。音訊不存檔。") }
        var failed by rememberSaveable { mutableStateOf(false) }
        // Goes up when the page is hidden. That ends the recording at once, and it starts anew when the page is soon back.
        var hidden by remember { mutableIntStateOf(0) }
        LeaveEffect { running = false }
        DisposableEffect(owner) {
            val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) { hidden++; runCatching { record?.stop() } } }
            owner.lifecycle.addObserver(observer); onDispose { runCatching { record?.stop() }; owner.lifecycle.removeObserver(observer) }
        }
        LaunchedEffect(running, hidden) {
            if (!running) return@LaunchedEffect
            val round = hidden
            try {
                withContext(Dispatchers.IO) {
                    val minimum = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                    check(minimum > 0)
                    val next = AudioRecord.Builder().setAudioSource(MediaRecorder.AudioSource.MIC)
                        .setAudioFormat(AudioFormat.Builder().setSampleRate(16000).setChannelMask(AudioFormat.CHANNEL_IN_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                        .setBufferSizeInBytes(maxOf(minimum, 4096)).build()
                    try {
                        check(next.state == AudioRecord.STATE_INITIALIZED)
                        withContext(Dispatchers.Main) { record = next }
                        next.startRecording(); check(next.recordingState == AudioRecord.RECORDSTATE_RECORDING)
                        val buffer = ShortArray(1600)
                        var reads = 0
                        while (isActive && running && hidden == round) {
                            val read = next.read(buffer, 0, buffer.size, AudioRecord.READ_NON_BLOCKING)
                            // Ended above because the page has been hidden, which is no failure.
                            if (next.recordingState != AudioRecord.RECORDSTATE_RECORDING) break
                            check(read >= 0)
                            if (read > 0) { val value = AudioSignal.dbfs(buffer, read); withContext(Dispatchers.Main) { level = value } }
                            if (reads++ % 5 == 0) {
                                val mics = if (android.os.Build.VERSION.SDK_INT >= 28)
                                    runCatching { next.activeMicrophones.map { mic ->
                                        val channels = mic.channelMapping.joinToString("、") {
                                            "聲道${it.first} ${if (it.second == MicrophoneInfo.CHANNEL_MAPPING_DIRECT) "直接" else "處理後"}"
                                        }
                                        "${mic.description} · 群組 ${mic.group}／${mic.indexInTheGroup} · $channels"
                                    } }.getOrNull() else null
                                val input = runCatching { next.routedDevice?.let {
                                    ConnectionDetails.audioType(it.type) + " · " + it.productName
                                } }.getOrNull()
                                val actual = if (android.os.Build.VERSION.SDK_INT >= 29)
                                    runCatching {
                                        val deviceFormat = next.activeRecordingConfiguration?.format
                                        LiveAudioInspector.format(deviceFormat) +
                                            (LiveAudioInspector.pcmDataRate(deviceFormat)?.let { " · PCM 原始資料率 " + it } ?: "")
                                    }.getOrNull()
                                else null
                                withContext(Dispatchers.Main) {
                                    activeMicrophones = mics
                                    route = input
                                    captureFormat = actual
                                }
                            }
                            delay(100)
                        }
                    } finally { runCatching { next.stop() }; next.release() }
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { Failures.log(e); failed = true; message = "無法取得麥克風訊號，請關閉其他正在使用麥克風的 App 後再試一次。"; running = false }
            finally { record = null; activeMicrophones = null; route = null; captureFormat = null }
        }
        GalaxyText(message, color = if (failed) GalaxyPalette.error else Color.Unspecified)
        level?.let { GalaxyText(if (it == Double.NEGATIVE_INFINITY) "數位靜音（−∞ dBFS）" else String.format(Locale.ROOT, "訊號 %.1f dBFS", it), color = Mint) }
        if (running) {
            val missing = if (level == null) MissingValue.READING else MissingValue.NOT_OFFERED
            GalaxyText("實際輸入端點：" + (route ?: missing), color = Muted)
            GalaxyText("裝置錄音格式：" + (captureFormat ?: if (android.os.Build.VERSION.SDK_INT < 29) MissingValue.needsAndroid(10) else missing) +
                "；來源位元率：PCM 錄音不適用壓縮碼率", color = Muted)
            GalaxyText("作用中麥克風：" + when {
                android.os.Build.VERSION.SDK_INT < 28 -> MissingValue.needsAndroid(9)
                activeMicrophones.isNullOrEmpty() -> missing
                else -> activeMicrophones!!.joinToString("；")
            }, color = Muted)
        }
        GalaxyText("這是數位訊號幅度，並非經校正的環境分貝值，也不自動判定麥克風正常。", color = Muted, style = GalaxyTypography.bodySmall)
        GalaxyPrimaryButton(onClick = { level = null; failed = false; message = "開始後對手機說話，觀察訊號幅度變化。音訊不存檔。"; running = !running }) { GalaxyText(if (running) "停止麥克風檢查" else "開始麥克風檢查") }
    }
}
