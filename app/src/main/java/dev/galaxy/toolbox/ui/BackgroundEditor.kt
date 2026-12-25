package dev.galaxy.toolbox.ui

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The picture that is being chosen and cropped. It outlives the activity, which Android builds again when the phone is
 * turned or folded, and it comes back even when Android had to end the app in between.
 */
internal class BackgroundEditor(private val context: Context, saved: SavedStateHandle) : ViewModel() {
    /** What the crop page shows. */
    var pending by mutableStateOf(saved.get<Bundle>(KEY)?.getString(KEY)?.let { text ->
        runCatching { BackgroundStore.preset(context, JSONObject(text)) }.getOrNull()?.takeUnless { it.missing }
    })
        private set
    private var work by mutableStateOf<Job?>(null)
    /** A chosen picture is still being copied into the app. */
    val busy: Boolean get() = work != null
    /** Why the last picture or copy did not work, in the words of the app. */
    var problem by mutableStateOf<String?>(null)
        private set
    /** Finished copies that the list of saved backgrounds does not contain yet. */
    var copies by mutableStateOf(emptyList<BackgroundPreset>())
        private set
    private val cleaning: Job?

    init {
        saved.setSavedStateProvider(KEY) {
            Bundle().apply { pending?.let { putString(KEY, BackgroundStore.json(it).toString()) } }
        }
        val inUse = pending?.fileName
        cleaning = if (cleaned.getAndSet(true)) null else viewModelScope.launch(Dispatchers.IO) { BackgroundStore.deleteUnused(context, inUse) }
    }

    /**
     * Shows [preset] on the crop page, or closes the page with null. A picture that leaves the page is deleted, unless a
     * saved background uses it by then.
     */
    fun crop(preset: BackgroundPreset?) {
        val old = pending
        pending = preset
        if (old != null && old.fileName != preset?.fileName) BackgroundStore.discard(context, old)
    }

    /** The phone has no page to choose a file on. */
    fun cannotChoose() { problem = "這台手機沒有可以選擇檔案的 App，無法加入圖片。" }

    /** [lost] is a saved background without its picture. It keeps its name and its adjustments. */
    fun import(uri: Uri, lost: BackgroundPreset? = null, finished: () -> Unit = {}) {
        problem = null
        work?.cancel()
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                cleaning?.join()
                val new = BackgroundStore.import(context, uri)
                crop(lost?.copy(fileName = new.fileName, format = new.format, luminance = new.luminance, missing = false) ?: new)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                problem = (error as? PictureProblem)?.message ?: "無法讀取圖片。"
            }
        }
        work = job
        job.invokeOnCompletion { if (work === job) work = null; finished() }
        job.start()
    }

    /** Copies the picture as well, so that both backgrounds can be deleted on their own. */
    fun duplicate(source: BackgroundPreset, name: String) {
        problem = null
        viewModelScope.launch {
            try {
                cleaning?.join()
                val copy = BackgroundStore.duplicate(context, source, name)
                copies += copy
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                problem = "無法儲存背景組合。"
            }
        }
    }

    fun copiesAdded() { copies = emptyList() }

    /** The settings were closed. Nothing stays half done, only a copy that was asked for is still finished. */
    fun close() {
        work?.cancel()
        crop(null)
        problem = null
    }

    companion object {
        private const val KEY = "background_editor"
        /** Pictures that nobody uses are looked for once per start of the app. */
        val cleaned = AtomicBoolean()
    }
}

/**
 * Covers the settings. A wide window shows the picture beside its controls, any other one above them. The buttons stay
 * in reach while the rest scrolls.
 */
@Composable internal fun CropBackgroundPanel(preset: BackgroundPreset, onChange: (BackgroundPreset) -> Unit,
    onCancel: () -> Unit, onApply: (BackgroundPreset) -> Unit) {
    val context = LocalContext.current
    val title = AppText.translate("裁切圖片", LocalAppLanguage.current)
    val media by produceState<BackgroundMedia?>(null, preset.fileName) {
        value = withContext(Dispatchers.IO) { BackgroundStore.decode(BackgroundStore.file(context, preset), preset.format, 1024) }
    }
    BoxWithConstraints(Modifier.fillMaxSize().keepsKeyboard(true).background(MaterialTheme.colorScheme.scrim.copy(alpha = .76f))
        .pointerInput(Unit) { } // Touches must not reach the settings below.
        .semantics { paneTitle = title }.windowInsetsPadding(WindowInsets.safeDrawing), contentAlignment = Alignment.Center) {
        val low = maxHeight < 480.dp
        val wide = maxWidth >= 600.dp
        val pictureHeight = (maxHeight * .42f).coerceIn(120.dp, 360.dp)
        val controls: @Composable () -> Unit = {
            SettingSlider("縮放", preset.zoom, 1f..4f) { onChange(preset.copy(zoom = it)) }
            SettingSlider("旋轉", preset.rotation, -180f..180f, "°") { onChange(preset.copy(rotation = it)) }
        }
        val shapes: @Composable () -> Unit = {
            AppFlowRow {
                BackgroundAspect.entries.forEach { aspect ->
                    GalaxyChoiceChip(preset.aspect == aspect, { onChange(preset.copy(aspect = aspect)) }, aspect.label)
                }
            }
        }
        AppCard(Modifier.padding(if (low) 8.dp else 16.dp).widthIn(max = if (wide) 900.dp else 620.dp).fillMaxWidth()) {
            Column(Modifier.padding(if (low) 12.dp else 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (wide) Row(Modifier.weight(1f, fill = false), horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    CropPreview(preset, media, Dp.Infinity, onChange, Modifier.weight(1f))
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        GalaxyText(title, style = GalaxyTypography.titleLarge)
                        shapes()
                        controls()
                    }
                } else Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    GalaxyText(title, style = GalaxyTypography.titleLarge)
                    shapes()
                    CropPreview(preset, media, pictureHeight, onChange, Modifier.fillMaxWidth())
                    controls()
                }
                AppFlowRow(spacing = 8.dp, alignment = Alignment.End) {
                    GalaxyTextButton(text = "取消", onClick = onCancel)
                    GalaxyTextButton(text = "跳過裁切", onClick = {
                        onApply(preset.copy(aspect = BackgroundAspect.FREE, zoom = 1f, panX = 0f, panY = 0f, rotation = 0f))
                    })
                    GalaxyPrimaryTextButton(text = "確認", onClick = { onApply(preset) })
                }
            }
        }
    }
}

/** Has the proportions of the window, so it shows what will be seen behind the app. A finger moves the picture. */
@Composable private fun CropPreview(preset: BackgroundPreset, media: BackgroundMedia?, height: Dp,
    onChange: (BackgroundPreset) -> Unit, modifier: Modifier) {
    val window = LocalWindowInfo.current.containerSize
    val current by rememberUpdatedState(preset)
    val report by rememberUpdatedState(onChange)
    val ratio = when (preset.aspect) {
        BackgroundAspect.FREE -> media?.let { it.width.toFloat() / it.height.coerceAtLeast(1) } ?: 1f
        BackgroundAspect.SCREEN -> window.width.toFloat() / window.height.coerceAtLeast(1)
        else -> preset.aspect.ratio ?: 1f
    }.coerceIn(.4f, 2.6f)
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val width = minOf(maxWidth, minOf(maxHeight, height) * ratio)
        Box(Modifier.size(width, width / ratio).clip(RoundedCornerShape(12.dp)).pointerInput(preset.id) {
            detectDragGestures { change, drag ->
                change.consume()
                report(current.copy(panX = (current.panX - drag.x / size.width * 2).coerceIn(-1f, 1f),
                    panY = (current.panY - drag.y / size.height * 2).coerceIn(-1f, 1f)))
            }
        }) {
            CustomBackgroundLayer(preset, media)
            if (media == null) GalaxyText("圖片載入中…", Modifier.align(Alignment.Center), color = Muted)
            else if (width >= 200.dp) Box(Modifier.align(Alignment.Center).padding(14.dp)) {
                AppCard { GalaxyText("Galaxy Box · 即時預覽", Modifier.padding(14.dp)) }
            }
        }
    }
}
