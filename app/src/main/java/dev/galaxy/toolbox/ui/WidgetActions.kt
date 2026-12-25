package dev.galaxy.toolbox.ui

import android.app.ActivityManager
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.galaxy.toolbox.widgets.PreviewData
import dev.galaxy.toolbox.widgets.PreviewGround
import dev.galaxy.toolbox.widgets.PreviewSize
import dev.galaxy.toolbox.widgets.WidgetConfigurationActivity
import dev.galaxy.toolbox.widgets.WidgetKind
import dev.galaxy.toolbox.widgets.WidgetPresentation
import dev.galaxy.toolbox.widgets.WidgetPreview
import dev.galaxy.toolbox.widgets.WidgetRenderer
import dev.galaxy.toolbox.widgets.WidgetSettings
import dev.galaxy.toolbox.widgets.WidgetUpdates
import dev.galaxy.toolbox.widgets.title
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Every widget as it really looks with the values of this phone; a tap puts it on the home screen. */
@Composable internal fun WidgetActionsCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    fun count() = WidgetUpdates.installed(context).size
    var placed by remember { mutableIntStateOf(count()) }
    var result by rememberSaveable { mutableStateOf<String?>(null) }
    // How many widgets there were when somebody asked for another one; -1 when nobody waits for an answer.
    var before by rememberSaveable { mutableIntStateOf(-1) }
    var visits by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { visits++ }
    LaunchedEffect(visits) {
        if (visits == 0) return@LaunchedEffect
        placed = count()
        if (before < 0) { result = null; return@LaunchedEffect }
        // The home screen may need a moment until the widget is in its place.
        repeat(10) { if (placed <= before) { delay(200); placed = count() } }
        if (placed > before) { result = if (Build.VERSION.SDK_INT >= 31) "已加入。長按小工具可以調整設定。" else "已加入。"; before = -1 }
        else if (result == CONFIRM) { result = null; before = -1 }
    }
    val values = produceState(PreviewData.last, context) { value = PreviewData.read(context) }.value?.values
    InfoCard("桌面小工具") {
        GalaxyText("點選小工具即可加入桌面。加入後可以拉動邊框改變大小，內容會自動重新排版。", color = Muted)
        Column {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(WidgetKind.bySize, key = WidgetKind::name) { kind -> WidgetTile(kind, values) { scope.launch { before = count(); result = pin(context, kind, values, it) } } }
            }
            // Its place is always there: screen readers only notice what changes in something they already know.
            Box(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) { result?.let { GalaxyText(it, Modifier.padding(top = 12.dp), color = Mint) } }
        }
        if (placed > 0) GalaxyPrimaryButton(onClick = { context.startActivity(Intent(context, WidgetConfigurationActivity::class.java)) }) { GalaxyText("設定已加入的小工具") }
        GalaxyText("格數是加入時的大小，之後可自由調整長寬；每格多大由手機的桌面決定。", color = Muted, style = GalaxyTypography.bodySmall)
        GalaxyText("小工具顯示快照，系統約每 30 分鐘更新一次，可能延後。打開或離開 App 時也會更新。", color = Muted, style = GalaxyTypography.bodySmall)
        WidgetSleepHint(placed > 0)
    }
}

@Composable private fun WidgetTile(kind: WidgetKind, values: WidgetPresentation?, onAdd: (PreviewSize) -> Unit) {
    val context = LocalContext.current
    val size = remember(kind, LocalConfiguration.current) { PreviewSize.usual(context, kind) }
    val ground = if (LocalAppDesignTokens.current.dark) PreviewGround.DARK else PreviewGround.LIGHT
    val width = (size.width * minOf(1f, PICTURE / size.height)).coerceIn(PICTURE, 2 * PICTURE).dp + 20.dp
    Column(Modifier.width(width).clip(RoundedCornerShape(24.dp))
        .clickable(onClickLabel = AppText.translate("加入桌面", LocalAppLanguage.current), role = Role.Button) { onAdd(size) },
        verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Box(Modifier.fillMaxWidth().height(PICTURE.dp + 20.dp).clip(RoundedCornerShape(24.dp)).background(ground.brush!!)) {
            WidgetPreview(kind, 0, values, WidgetSettings.defaults(kind), size, ground.wallpaper(null), Modifier.fillMaxSize().padding(10.dp))
        }
        GalaxyText(kind.title(), Modifier.padding(start = 8.dp, top = 4.dp), color = GalaxyPalette.onSurface, style = GalaxyTypography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
        GalaxyText(size.title, Modifier.padding(start = 8.dp, bottom = 8.dp), color = Muted, style = GalaxyTypography.bodySmall, maxLines = 1)
    }
}
private const val PICTURE = 116f
private const val CONFIRM = "請在桌面啟動器的視窗中確認新增。"

/** Why widgets may stand still: somebody or the phone itself forbids the app to work in the background, or a Samsung phone will put it to sleep. */
@Composable internal fun WidgetSleepHint(placed: Boolean) {
    val context = LocalContext.current
    var restricted by remember { mutableStateOf(isBackgroundRestricted(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { restricted = isBackgroundRestricted(context) }
    if (restricted) {
        GalaxyText("背景使用已被限制，小工具不會自動更新。可在 App 設定的「電池」中解除。", color = GalaxyPalette.error, style = GalaxyTypography.bodySmall)
        GalaxyOutlinedButton("開啟 App 設定", { openAppDetails(context) })
    } else if (placed && Build.MANUFACTURER.equals("samsung", ignoreCase = true)) {
        GalaxyText("三星手機會讓久未開啟的 App 休眠，小工具就會停止更新。把 Galaxy Box 加入「永不休眠」清單即可避免。", color = Muted, style = GalaxyTypography.bodySmall)
        GalaxyOutlinedButton("開啟永不休眠清單", { openNeverSleepingApps(context) })
    }
}
private fun isBackgroundRestricted(context: Context) = Build.VERSION.SDK_INT >= 28 && context.getSystemService(ActivityManager::class.java)?.isBackgroundRestricted == true
private fun openAppDetails(context: Context) {
    runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())) }
}
/** As Samsung describes it for apps (developer.samsung.com, "App management"). Phones without this list open the page of the app instead. */
private fun openNeverSleepingApps(context: Context) {
    runCatching { context.startActivity(Intent("com.samsung.android.sm.ACTION_OPEN_CHECKABLE_LISTACTIVITY").setPackage("com.samsung.android.lool").putExtra("activity_type", 2)) }
        .onFailure { openAppDetails(context) }
}

/** The launcher asks before it adds anything. It gets the picture shown here for its question. */
private suspend fun pin(context: Context, kind: WidgetKind, values: WidgetPresentation?, size: PreviewSize): String {
    val manager = AppWidgetManager.getInstance(context)
    return runCatching {
        val picture = values?.let { withContext(Dispatchers.Default) { Bundle().apply {
            putParcelable(AppWidgetManager.EXTRA_APPWIDGET_PREVIEW, WidgetRenderer.create(context, kind, 0, it, size.width.toInt(), size.height.toInt(), preview = true)) } } }
        if (manager.isRequestPinAppWidgetSupported && manager.requestPinAppWidget(WidgetUpdates.component(context, kind), picture, null))
            CONFIRM
        else "請長按桌面空白處 → 小工具 → Galaxy Box，再選擇樣式。"
    }.getOrElse { "請長按桌面空白處 → 小工具 → Galaxy Box。" }
}