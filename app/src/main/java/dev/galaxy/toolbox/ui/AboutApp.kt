package dev.galaxy.toolbox.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** The same address is linked from README.md and entered in Play Console. */
internal const val PrivacyPolicyUrl = "https://shadow11190.github.io/Galaxy-box/privacy.html"

/** Work of others inside the app. [file] in assets/licenses holds the licence as its owner wrote it. */
internal class OpenSourcePart(val name: String, val terms: String, val file: String)

/** AboutSheetTest compares this list with the libraries in build.gradle.kts and with the files in assets/licenses. */
internal val OpenSourceParts = listOf(
    OpenSourcePart("Miuix", "compose-miuix-ui · Apache License 2.0", "Miuix-Apache-2.0.txt"),
    OpenSourcePart("AndroidLiquidGlass / Backdrop", "Kyant · Apache License 2.0", "Backdrop-Apache-2.0.txt"),
    OpenSourcePart("液態導覽修改聲明", "Kyant · Apache License 2.0", "Backdrop-Catalog-NOTICE.txt"),
    OpenSourcePart("Liquidum", "Mohammed AL-Samarraie · MIT License", "Liquidum-MIT.txt"),
    OpenSourcePart("AndroidX · Kotlin", "Google · JetBrains · Apache License 2.0", "AndroidX-Kotlin-Apache-2.0.txt"),
    OpenSourcePart("Material Color Utilities", "Google · Jordon de Hoog · Apache License 2.0 · MIT License", "MaterialKolor-MIT.txt"),
    OpenSourcePart("Protocol Buffers", "Google · BSD 3-Clause License", "Protobuf-BSD-3-Clause.txt"),
    OpenSourcePart("AndroidSVG", "Paul LeBeau · Apache License 2.0", "AndroidSVG-Apache-2.0.txt"),
    OpenSourcePart("Shizuku API", "RikkaW · MIT License", "Shizuku-API-MIT.txt"),
    OpenSourcePart("OpenCC4J", "houbb · Apache License 2.0", "OpenCC4J-Apache-2.0.txt"),
    OpenSourcePart("LineageOS Wiki", "Tom Johnson · MIT License", "LineageOS-wiki-MIT.txt"),
)

@Composable
internal fun AboutApp(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val version = remember(context) {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
            .getOrNull() ?: "—"
    }
    // Kept out here and not in the sheet: the page has to look the same again after folding or rotating.
    var openLicense by rememberSaveable { mutableStateOf<String?>(null) }
    var failedLink by rememberSaveable { mutableStateOf<String?>(null) }
    val scrolling = rememberReadingPosition()

    /** Returns whether an app has opened the address. */
    fun open(url: String): Boolean {
        val opened = runCatching { uriHandler.openUri(url) }.isSuccess
        failedLink = if (opened) null else url
        return opened
    }

    AboutSheetShell(onDismiss) {
        // The MIUIX sheet has a side margin of its own; with a second one a small window loses a quarter of its width.
        val margin = if (LocalAppStyle.current == AppStyle.MIUIX) 0.dp else 24.dp
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(.9f)
                .then(scrolling)
                .padding(horizontal = margin, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            GalaxyText("Galaxy Box", style = GalaxyTypography.headlineMedium, fontWeight = FontWeight.Bold)
            GalaxyText("v$version · 技術預覽版", color = Mint)
            GalaxyText("主要為 Samsung Galaxy 製作，也歡迎其他 Android 裝置使用可支援的功能。由個人獨立開發；正式版本將從 1.0.0 開始。")

            AboutSection("可以做什麼") {
                GalaxyText("查看處理器、裝置、記憶體與感測器資訊，以及可取得的即時溫度與電池資料。")
                GalaxyText("提供充電檢測、無線 ADB 電池讀取、系統版本與公開韌體目錄連結、硬體檢測、貼膜輔助和桌面小工具。")
                GalaxyText("介面可選經典或 Miuix 風格，液態玻璃可獨立開關。")
            }

            AboutSection("作者與專案") {
                AboutLink("GitHub 專案與使用說明", "https://github.com/shadow11190/Galaxy-box", failedLink, ::open)
                AboutLink("公開版本與更新內容", "https://github.com/shadow11190/Galaxy-box/releases", failedLink, ::open)
                AboutLink("作者的酷安頁面", "https://www.coolapk.com/u/39601996", failedLink, ::open)
            }

            AboutSection("資料與已知限制") {
                GalaxyText("即時數值以本機可讀來源為準；公開規格只用於辨識與參考。讀不到時寫出原因，不以推測值補上。")
                GalaxyText("溫度測點、電池循環及健康資料會受機型、韌體和權限限制。機型資料庫仍在補齊。")
                GalaxyText("電池健康資料取決於裝置與韌體支援。桌面小工具更新受系統背景限制。公開韌體目錄不等於本機 OTA 更新檢查。")
                AboutLink("查看硬體資料收錄與來源", "https://github.com/shadow11190/Galaxy-box/blob/main/HARDWARE-CATALOG.md", failedLink, ::open)
            }

            AboutSection("隱私與免責") {
                GalaxyText("Galaxy Box 沒有帳號、廣告或使用行為追蹤，也沒有網路權限，無法自行上傳資料。")
                GalaxyText("讀到的資料只在手機上處理。只有你自己匯出、分享或複製時，內容才會離開 Galaxy Box。")
                GalaxyText("相機、麥克風、定位和使用情況存取都要你同意後才會使用，也能隨時在系統設定關閉。")
                GalaxyText("相機只讀取規格，不拍照；麥克風只量測音量，聲音不存檔；定位座標不顯示也不保存。藍牙用來讀取裝置名稱、電量與音訊格式。")
                GalaxyText("設定、背景圖片和測試紀錄存在手機上，解除安裝就會一併刪除。手機開啟系統備份時，外觀、語言、單位與小工具的設定也會存進備份；圖片和測試紀錄不會。")
                GalaxyText("開啟第三方韌體目錄時，裝置型號會傳送給該網站。")
                AboutLink("隱私權政策", PrivacyPolicyUrl, failedLink, ::open)
                GalaxyText("本應用與 Samsung／三星官方無關，也沒有官方認證。感測器名稱不代表已確認實體位置；檢測結果與電池估算不能代替原廠檢測。商品名稱和商標屬各權利人。")
            }

            AboutSection("開源致謝與授權") {
                GalaxyText("感謝 compose-miuix-ui 社群的 Miuix、Kyant 的 AndroidLiquidGlass／Backdrop、Mohammed AL-Samarraie 的 Liquidum、RikkaApps 的 Shizuku API、AndroidSVG、Google 的 Material Color Utilities、用來製作簡體對照表的 OpenCC4J、提供部分機型資料的 LineageOS Wiki，以及 Android 與 Kotlin 開源社群。")
                GalaxyText("早期介面設計參考 Miuix Skill。部分功能項目參考同類工具，這些功能的程式由本專案獨立實作。桌面小工具使用自行繪製的靜態玻璃風格。")
                AboutLink("Miuix 元件原始專案", "https://github.com/compose-miuix-ui/miuix/tree/v0.9.4", failedLink, ::open)
                AboutLink("AndroidLiquidGlass 原始專案", "https://github.com/Kyant0/AndroidLiquidGlass/tree/2.0.1", failedLink, ::open)
                AboutLink("Miuix Skill 設計參考", "https://github.com/limczhh/miuix-skill", failedLink, ::open)
                AboutLink("第三方元件與品牌圖示來源", "https://github.com/shadow11190/Galaxy-box/blob/main/THIRD_PARTY_NOTICES.md", failedLink, ::open)
                AboutLink("本專案授權", "https://github.com/shadow11190/Galaxy-box/blob/main/LICENSE", failedLink, ::open)
            }

            AboutSection("授權原文") {
                GalaxyText("點選項目可在下方查看完整授權內容。", color = Muted)
                OpenSourceParts.forEach { part ->
                    LicenseItem(part, open = openLicense == part.file) {
                        openLicense = if (openLicense == part.file) null else part.file
                    }
                }
            }

            GalaxyTextButton(onClick = onDismiss) { GalaxyText("關閉") }
            Spacer(Modifier.height(20.dp))
        }
    }
}

/** A link. If nothing can open it, the reason and the address appear right below the button. */
@Composable
private fun AboutLink(label: String, url: String, failedLink: String?, open: (String) -> Boolean) {
    val place = remember { BringIntoViewRequester() }
    val reveal = rememberReveal(place)
    Column(Modifier.bringIntoViewRequester(place), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        GalaxyTextButton(onClick = { if (!open(url)) reveal() }) { GalaxyText(label) }
        if (failedLink == url) {
            GalaxyText("無法開啟連結。請確認手機有可用的瀏覽器，或自行輸入下方網址。",
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = GalaxyPalette.error)
            SelectionContainer { GalaxyText(url, style = GalaxyTypography.bodySmall) }
        }
    }
}

/** One licence; its text opens right below the button. */
@Composable
private fun LicenseItem(part: OpenSourcePart, open: Boolean, onToggle: () -> Unit) {
    val context = LocalContext.current
    val state = AppText.translate(if (open) "已展開" else "已收合", LocalAppLanguage.current)
    val place = remember { BringIntoViewRequester() }
    val reveal = rememberReveal(place)
    Column(Modifier.fillMaxWidth().bringIntoViewRequester(place), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        GalaxyTextButton(onClick = { onToggle(); reveal() },
            modifier = Modifier.fillMaxWidth().semantics { stateDescription = state }) {
            Column(Modifier.weight(1f)) {
                GalaxyText(part.name)
                GalaxyText(part.terms, color = Muted, style = GalaxyTypography.bodySmall)
            }
        }
        if (open) {
            // At most 12 kB, so it is read right here: the page has its full length at once and keeps its place after folding.
            val text = remember(part) {
                runCatching { context.assets.open("licenses/${part.file}").bufferedReader().use { it.readText() } }
                    .getOrNull()?.let(::joinWrappedLines) ?: "無法載入授權文字。"
            }
            SelectionContainer { GalaxyText(text, style = GalaxyTypography.bodySmall) }
            GalaxyTextButton(onClick = { onToggle(); reveal() }) { GalaxyText("收合") }
        }
    }
}

/** Scrolls a tapped button and what has opened below it into view. At the lower edge the tap would seem to do nothing. */
@Composable
private fun rememberReveal(place: BringIntoViewRequester): () -> Unit {
    val scope = rememberCoroutineScope()
    val area = Rect(0f, 0f, 1f, with(LocalDensity.current) { 240.dp.toPx() })
    return {
        scope.launch {
            repeat(2) { withFrameNanos { } } // Everything has its new place after the next layout.
            place.bringIntoView(area)
        }
    }
}

/**
 * Scrolling that keeps the place as a share of the page: on a folded and an unfolded screen the same text has a different height.
 * Another width means that the text is laid out anew, whether or not the activity has been created again for it.
 */
@Composable
private fun rememberReadingPosition(): Modifier {
    var share by rememberSaveable { mutableFloatStateOf(0f) }
    var width by remember { mutableIntStateOf(0) }
    val scroll = remember { ScrollState(0) }
    LaunchedEffect(scroll) {
        var knownWidth = 0
        snapshotFlow { Triple(width, scroll.value, scroll.maxValue) }.collect { (newWidth, value, length) ->
            when {
                newWidth == 0 || length == Int.MAX_VALUE -> Unit // Known after the first layout.
                newWidth != knownWidth -> { knownWidth = newWidth; scroll.scrollTo((share * length).roundToInt()) }
                else -> share = if (length > 0) value / length.toFloat() else 0f
            }
        }
    }
    return Modifier.onSizeChanged { width = it.width }.verticalScroll(scroll)
}

/** Starts of lines that stay on their own: list items, names with a colon, copyright lines, addresses and rules. */
private val OwnLine = Regex("""[*-] .*|\(?[A-Za-z0-9]{1,2}[.)] .*|[A-Z][A-Za-z ]{0,14}: .*|Copyright .*|https?://.*|-{5,}""")

/** Licence files break their lines after some 75 characters, which looks torn on a phone. Only white space changes here. */
internal fun joinWrappedLines(text: String): String {
    val lines = mutableListOf<String>()
    var full = false
    text.lineSequence().map(String::trim).forEach { line ->
        if (full && line.isNotEmpty() && !OwnLine.matches(line)) lines[lines.lastIndex] += " $line" else lines += line
        full = line.length >= 45
    }
    return lines.joinToString("\n").replace(Regex("\n{3,}"), "\n\n").trim()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AboutSheetShell(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    GalaxyBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Panel,
        hostedByMiuixScaffold = LocalAppStyle.current == AppStyle.MIUIX,
    ) { content() }
}

@Composable
private fun AboutSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    if (LocalAppStyle.current == AppStyle.MIUIX) {
        MiuixGroupedSection(title, content = content)
    } else {
        GalaxyDivider()
        GalaxyText(title, style = GalaxyTypography.titleLarge, fontWeight = FontWeight.SemiBold)
        Column(verticalArrangement = Arrangement.spacedBy(5.dp), content = content)
    }
}
