package dev.galaxy.toolbox.ui

import android.content.Context
import androidx.core.text.util.LocalePreferences
import androidx.compose.runtime.staticCompositionLocalOf
import dev.galaxy.toolbox.model.TemperatureKind
import dev.galaxy.toolbox.model.TemperatureReadStatus
import org.json.JSONObject
import java.io.FileNotFoundException
import java.io.InputStream
import java.util.Locale

internal enum class AppLanguage(val key: String, val title: String) {
    ZH_TW("zh-TW", "繁體中文"), ZH_CN("zh-CN", "简体中文"), EN("en", "English");

    companion object {
        fun from(key: String?) = entries.firstOrNull { it.key == key } ?: when {
            Locale.getDefault().language == "zh" && (Locale.getDefault().script.equals("Hans", true) ||
                Locale.getDefault().country.uppercase(Locale.ROOT) in setOf("CN", "SG", "MY")) -> ZH_CN
            Locale.getDefault().language == "zh" -> ZH_TW
            else -> EN
        }
    }
}

internal enum class TemperatureDisplayUnit(val key: String, val title: String) {
    CELSIUS("c", "攝氏 °C"), FAHRENHEIT("f", "華氏 °F");
    companion object {
        fun from(key: String?) = entries.firstOrNull { it.key == key } ?: regional()

        /** Asking Android takes a while, and the monitor needs the unit every second. */
        @Volatile private var known: Pair<Locale, TemperatureDisplayUnit>? = null

        /** What people are used to where they live, or what they chose for all apps in the regional preferences of Android. */
        private fun regional(): TemperatureDisplayUnit {
            val locale = Locale.getDefault(Locale.Category.FORMAT)
            known?.let { (region, unit) -> if (region == locale) return unit }
            val fahrenheit = runCatching { LocalePreferences.getTemperatureUnit(locale) }.getOrNull() == LocalePreferences.TemperatureUnit.FAHRENHEIT
            return (if (fahrenheit) FAHRENHEIT else CELSIUS).also { known = locale to it }
        }
    }
}

internal val LocalAppLanguage = staticCompositionLocalOf { AppLanguage.ZH_TW }
internal val LocalTemperatureDisplayUnit = staticCompositionLocalOf { TemperatureDisplayUnit.CELSIUS }

internal object AppDisplayPreferences {
    private const val STORE = "display"
    fun language(context: Context) = AppLanguage.from(context.getSharedPreferences(STORE, 0).getString("language", null))
    fun temperatureUnit(context: Context) = TemperatureDisplayUnit.from(context.getSharedPreferences(STORE, 0).getString("temperature_unit", null))
}

/** Translation is applied at the shared text boundary; diagnostic raw values stay untouched. */
internal object AppText {
    /**
     * The files of the languages. A language is read when its first text is needed, by whichever thread comes first. The
     * others wait for it, so nobody ever gets a text that is not translated yet. Traditional Chinese needs no file.
     */
    private class Dictionaries(private val open: (String) -> InputStream) {
        private fun read(name: String): Map<String, String> = runCatching {
            val json = JSONObject(open(name).bufferedReader().use { it.readText() })
            json.keys().asSequence().associateWith { json.getString(it) }
        }.getOrDefault(emptyMap())
        val english by lazy { read("en-generated") + read("en") }
        val simplified by lazy { read("zh-CN-generated") + read("zh-CN") }
        val simplifiedCharacters by lazy { read("zh-CN-chars") }
        val recentEnglish = RecentTexts()
        val recentSimplified = RecentTexts()
    }

    /** A few values change all the time. All other texts on a screen are the same as a moment ago. */
    private class RecentTexts {
        private val texts = object : LinkedHashMap<String, String>(256, .75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?) = size > 512
        }
        fun get(text: String, translate: () -> String): String = synchronized(texts) { texts[text] }
            ?: translate().also { synchronized(texts) { texts[text] = it } }
    }

    @Volatile private var dictionaries = Dictionaries { throw FileNotFoundException(it) }

    /** Call once before the first text is needed. Nothing is read here; the files contain only presentation text. */
    fun install(context: Context) {
        val assets = context.assets
        install { name -> assets.open("i18n/$name.json") }
    }
    internal fun install(open: (name: String) -> InputStream) { dictionaries = Dictionaries(open) }

    /**
     * Reads what [language] needs before a screen has to wait for it. Takes a moment, so it is not for the main thread.
     * False if something is missing.
     */
    fun prepare(language: AppLanguage): Boolean {
        val files = dictionaries
        return when (language) {
            AppLanguage.ZH_TW -> true
            AppLanguage.ZH_CN -> files.simplified.isNotEmpty() && files.simplifiedCharacters.isNotEmpty()
            AppLanguage.EN -> files.english.isNotEmpty() && sentences.isNotEmpty()
        }
    }

    private val simplifiedPhrases = mapOf(
        "設定" to "设置", "自訂背景" to "自定义背景", "背景組合" to "背景预设",
        "簡約風格" to "简约风格",
        "儲存目前組合" to "保存当前预设", "套用" to "应用", "匯入" to "导入",
        "選擇圖片" to "选择图片", "跳過裁切" to "使用原图", "電池溫度" to "电池温度",
    )
    /** Words that differ in mainland China, applied one after the other: a longer word stands before the shorter one it contains. */
    private val mainlandWords = listOf(
        "识别字串" to "标识字符串", "中断连线" to "断开连接", "中断蓝牙" to "断开蓝牙", "中继资料" to "元数据", "数据机" to "调制解调器", "使用情况存取" to "使用情况访问权限", "快闪记忆体" to "闪存",
        "快闪" to "闪存", "记忆体" to "内存", "资料夹" to "文件夹", "资料分割区" to "数据分区", "资料遗失" to "数据丢失", "资料" to "数据", "韧体" to "固件", "全萤幕" to "全屏", "萤幕" to "屏幕",
        "桌面小工具" to "桌面小组件", "小工具" to "小组件", "储存空间" to "存储空间", "实体储存" to "物理存储", "与储存" to "与存储", "储存" to "保存", "使用者介面" to "用户界面", "介面风格" to "界面风格",
        "介面设计" to "界面设计", "介面可选" to "界面可选", "核心介面" to "内核接口", "核心版本" to "内核版本", "核心公开" to "内核公开", "核心计数器" to "内核计数器", "介面" to "接口", "预设背景" to "默认背景",
        "预设网路" to "默认网络", "预设关闭" to "默认关闭", "预设值" to "默认值", "硬体" to "硬件", "软体" to "软件", "程式码" to "代码", "程式" to "程序", "网际网路" to "互联网",
        "行动网路" to "移动网络", "行动数据" to "移动数据", "行动通讯" to "移动通信", "网路" to "网络", "通讯" to "通信", "资讯" to "信息", "数位讯号" to "数字信号", "讯号" to "信号", "讯息" to "消息",
        "数位变焦" to "数码变焦", "数位静音" to "数字静音", "数位输出" to "数字输出", "浮动视窗" to "悬浮窗", "浮动监控" to "悬浮监控", "视窗" to "窗口", "支援" to "支持", "连线" to "连接",
        "解析度" to "分辨率", "更新率" to "刷新率", "电信商" to "运营商", "音讯" to "音频", "视讯" to "视频", "影片" to "视频", "相容" to "兼容", "晶片" to "芯片", "位元组" to "字节",
        "位元深度" to "位深度", "位元率" to "码率", "位元数" to "位数", "执行位元" to "运行位数", "位元" to "位", "频宽" to "带宽", "选单" to "菜单", "栏位" to "字段", "侦测" to "检测",
        "侦错" to "调试", "档案" to "文件", "汇出" to "导出", "汇入" to "导入", "重新整理" to "刷新", "触控笔" to "手写笔", "透过" to "通过", "图示" to "图标", "桌布" to "壁纸",
        "时脉" to "频率", "快取" to "缓存", "效能" to "性能", "使用者" to "用户", "帐号" to "账号", "伴侣装置" to "配套设备", "装置" to "设备", "原厂设定" to "出厂设置", "设定" to "设置",
        "自订" to "自定义", "感测" to "传感", "喇叭" to "扬声器", "状态列" to "状态栏", "导览列" to "导航栏", "导览" to "导航", "收合" to "收起", "纪录" to "记录", "拖曳" to "拖动",
        "裁切" to "裁剪", "重设" to "重置", "唯读" to "只读", "逾时" to "超时", "取样" to "采样", "套用" to "应用", "载入" to "加载", "辨识" to "识别", "检视" to "查看", "套件名称" to "包名",
        "签章" to "签名", "序号" to "序列号", "取得" to "获取", "作用中麦克风" to "使用中的麦克风", "作用中 CSC" to "当前 CSC", "主机板" to "主板", "飞航模式" to "飞行模式", "座标" to "坐标",
        "即时" to "实时", "前景" to "前台", "宣告" to "声明", "帐单" to "账单", "原始码" to "原始代码", "回传" to "返回", "串流" to "流媒体", "录影" to "录像", "防手震" to "防抖",
        "旗标" to "标志", "模组" to "模块", "位址" to "地址", "量测" to "测量", "扩充" to "扩展", "身分" to "身份", "分割画面" to "分屏", "内建" to "内置", "存取" to "访问", "读值" to "读数",
        "字串" to "字符串", "语意" to "语义", "系统排程" to "系统调度", "识别字" to "标识符", "图样" to "图案",
    )
    private fun mainlandTerms(text: String): String = mainlandWords.fold(text) { done, (word, mainland) -> done.replace(word, mainland) }
    private val english = mapOf(
        "總覽" to "Overview", "硬體" to "Hardware", "電池" to "Battery", "更新" to "Updates", "檢測" to "Tests",
        "設定" to "Settings", "關於" to "About", "關於本應用" to "About this app", "關閉" to "Close", "取消" to "Cancel", "確認" to "Confirm",
        "外觀" to "Appearance", "背景" to "Background", "語言" to "Language", "單位" to "Units",
        "介面風格" to "Interface style", "原有風格" to "Original style", "簡約風格" to "Clean style", "Miuix 風格" to "Miuix style",
        "液態玻璃" to "Liquid glass", "導覽列背景" to "Navigation background",
        "主題" to "Theme", "選擇或拖曳圖片" to "Choose or drop an image",
        "可選 JPG、PNG、WebP、AVIF、BMP、SVG、HEIC、GIF；檔案上限 20 MB。" to "JPG, PNG, WebP, AVIF, BMP, SVG, HEIC and GIF. Maximum file size: 20 MB.",
        "跟隨系統" to "Follow system", "淺色" to "Light", "深色" to "Dark", "動態取色" to "Dynamic color",
        "繁體中文" to "Traditional Chinese", "简体中文" to "Simplified Chinese", "攝氏 °C" to "Celsius °C", "華氏 °F" to "Fahrenheit °F",
        "自訂背景" to "Custom background", "選擇圖片" to "Choose image", "裁切圖片" to "Crop image",
        "跳過裁切" to "Use original", "填滿方式" to "Fill mode", "覆蓋" to "Cover", "適應" to "Contain",
        "拉伸" to "Stretch", "置中" to "Center", "平鋪" to "Tile", "模糊度" to "Blur",
        "亮度" to "Brightness", "遮罩不透明度" to "Overlay opacity", "背景組合" to "Background presets",
        "儲存目前組合" to "Save current preset", "重新命名" to "Rename", "刪除" to "Delete", "套用" to "Apply",
        "恢復預設背景" to "Restore default background", "無自訂背景" to "No custom background",
        "圖片太大，請選擇較小的檔案。" to "Image is too large. Choose a smaller file.",
        "不支援此圖片格式或無法解碼。" to "This image format is unsupported or could not be decoded.",
        "無法讀取圖片。" to "Could not read image.", "尚未儲存背景組合" to "No saved background presets",
        "GIF 尺寸過大，請縮小後再匯入。" to "GIF dimensions are too large. Resize it before importing.",
        "無法儲存背景組合。" to "Could not save background preset.",
        "背景名稱" to "Background name", "使用原圖" to "Use original image",
        "調整裁切" to "Adjust crop",
        "圖片載入中…" to "Loading image…",
        "Galaxy Box · 即時預覽" to "Galaxy Box · Live preview",
        "恢復預設背景？" to "Restore the default background?", "已儲存的背景組合會保留。" to "Saved background presets will be kept.",
        "刪除背景組合？" to "Delete this background preset?", "此操作會移除圖片檔案。" to "This will delete the image file.",
        "已啟用 · 透底模糊、折射與柔和亮邊。" to "On · background blur, refraction and soft highlights.",
        "玻璃已啟用；部分元件使用簡化效果。" to "Glass is on; some elements use a simpler effect.",
        "此裝置目前無法啟用，使用一般卡片。" to "Unavailable on this device; standard cards are shown.",
        "預設關閉，開啟後套用至資訊卡片與導覽列。" to "Off by default; applies to cards and navigation when enabled.",
        "自由比例" to "Free", "16:9" to "16:9", "16:10" to "16:10", "4:3" to "4:3", "1:1" to "1:1",
        "符合螢幕" to "Match screen", "縮放" to "Zoom", "旋轉" to "Rotate",
    )
    /**
     * A text with changing parts. Every such text contains [fixed]. Looking for that takes far less time than the pattern
     * does, and hardly any text gets past it that does not fit the pattern as well.
     */
    internal class Sentence(val fixed: String, pattern: Lazy<Regex>, private val english: (MatchResult) -> String) {
        val pattern by pattern
        fun translate(text: String): String? = if (fixed in text) pattern.matchEntire(text)?.let(english) else null
    }
    /** Only English needs them. The first one that fits counts. */
    internal val sentences by lazy {
        dynamicEnglish.map { (pattern, english) -> Sentence(fixedPart(pattern.pattern), lazyOf(pattern)) { it.wordsIn(english(it)) } } +
            reviewedTemplates.map { (pattern, template) -> Sentence(fixedPart(pattern), lazy { Regex(pattern) }) { match ->
                templateSlot.replace(template) { token -> translate(match.groupValues[token.groupValues[1].toInt()], AppLanguage.EN) }
            } }
    }

    /** Most rules take over what they have found as it stands. That may be a Chinese word again, such as a missing value. */
    private fun MatchResult.wordsIn(sentence: String): String =
        if (sentence.none(::isHan)) sentence else groupValues.drop(1).filter { it.any(::isHan) }.distinct()
            .fold(sentence) { done, part -> done.replace(part, translate(part, AppLanguage.EN)) }

    /** The longest piece of plain text in everything that fits [pattern]. Empty if there is none, or in case of doubt. */
    internal fun fixedPart(pattern: String): String {
        var longest = ""
        var piece = ""
        fun end() { if (piece.length > longest.length) longest = piece; piece = "" }
        var groups = 0
        var i = 0
        while (i < pattern.length) {
            val c = pattern[i++]
            when (c) {
                '\\' -> {
                    val escaped = pattern[i++]
                    if (escaped in "dDsSwWbB") end() else if (escaped.isLetterOrDigit()) return "" else if (groups == 0) piece += escaped
                }
                '[' -> { end(); while (pattern[i] != ']') if (pattern[i] == '[') return "" else i += if (pattern[i] == '\\') 2 else 1; i++ }
                '(' -> { if (pattern.startsWith("(?", i - 1) && !pattern.startsWith("(?:", i - 1)) return ""; end(); groups++ }
                ')' -> groups--
                // What stands before may be missing.
                '?', '*', '{' -> { piece = piece.dropLast(1); end(); if (c == '{') i = pattern.indexOf('}', i) + 1 }
                '+', '.', '^', '$' -> end()
                '|' -> if (groups == 0) return ""
                else -> if (groups == 0) piece += c
            }
        }
        end()
        return longest
    }

    private val dynamicEnglish: List<Pair<Regex, (MatchResult) -> String>> get() = listOf(
        Regex("^最早可讀紀錄：(.+)$") to { "Earliest available record: ${it.groupValues[1]}" },
        Regex("^(\\d+) 次（來源回報）$") to { "Reported cycles: ${it.groupValues[1]}" },
        Regex("^(\\d+)%（驅動回報）$") to { "${it.groupValues[1]}% (driver reported)" },
        Regex("^原始值 (.+)$") to { "Raw value ${it.groupValues[1]}" },
        Regex("^(.+) · 系統熱壓力等級（不是 °C）$") to { "${translate(it.groupValues[1], AppLanguage.EN)} · System thermal status" },
        Regex("^(.+)，來源 cpuinfo_max_freq。頻率比例不是 CPU 使用率；休眠核心或系統限制時未知。$") to {
            "${it.groupValues[1]}, from cpuinfo_max_freq. The frequency ratio is unavailable if the core sleeps or Android restricts access."
        },
        Regex("^若為兩芯串聯，每芯約 (.+)；接線未確認。$") to { m: MatchResult ->
            "Approx. ${m.groupValues[1]} per cell if wired in series. Wiring unverified."
        },
        Regex("^(.+)：電流方向與系統充放電狀態不一致，可嘗試開啟反轉並比對原始值。不同機型／韌體不一定相同。$") to { m: MatchResult ->
            "${m.groupValues[1]}: Current polarity disagrees with the system charging status. Try reversing polarity and compare readings. This varies by model and firmware."
        },
        Regex("^(v[^\\s]+) · 技術預覽版$") to { m: MatchResult -> "${m.groupValues[1]} · Technical preview" },
        Regex("^電池溫度 (.+)$") to { m: MatchResult -> "Battery temperature ${m.groupValues[1]}" },
        Regex("^(.+) / (.+) GiB 已用$") to { m: MatchResult -> "${m.groupValues[1]} / ${m.groupValues[2]} GiB used" },
        Regex("^可用 (.+) GiB$") to { m: MatchResult -> "${m.groupValues[1]} GiB available" },
        Regex("^(\\d+) / (\\d+) 個核心可讀$") to { m: MatchResult -> "${m.groupValues[1]} / ${m.groupValues[2]} cores readable" },
        Regex("^(.+) · 前景每 2 秒取樣$") to { m: MatchResult -> "${m.groupValues[1]} · Samples every 2 s in foreground" },
        Regex("^(.+) 副本$") to { m: MatchResult -> "${m.groupValues[1]} copy" },
        Regex("^已讀 (\\d+) MiB(.*)$") to { m: MatchResult -> "Read ${m.groupValues[1]} MiB${m.groupValues[2]}" },
        Regex("^已取得 (\\d+) 項電池資料$") to { m: MatchResult -> "Battery readings found: ${m.groupValues[1]}" },
        Regex("^匯入時間 (.+)$") to { m: MatchResult -> "Imported ${m.groupValues[1]}" },
        Regex("^已辨識 SoC 來源 · (\\d+)$") to { m: MatchResult -> "Identified SoC sources · ${m.groupValues[1]}" },
        Regex("^其他來源 · 未確認為 SoC · (\\d+)$") to { m: MatchResult -> "Other sources · Not confirmed as SoC · ${m.groupValues[1]}" },
        Regex("^Android 熱狀態 API · 更新 (.+)$") to { m: MatchResult -> "Android thermal status API · Updated ${m.groupValues[1]}" },
        Regex("^更新 (.+) · 每 15 秒讀取$") to { m: MatchResult -> "Updated ${m.groupValues[1]} · Reads every 15 s" },
        Regex("^更新 (.+)$") to { m: MatchResult -> "Updated ${m.groupValues[1]}" },
        Regex("^收合 (.+) 原始依據$") to { m: MatchResult -> "Hide raw evidence for ${m.groupValues[1]}" },
        Regex("^查看 (.+) 原始依據$") to { m: MatchResult -> "View raw evidence for ${m.groupValues[1]}" },
        Regex("^切換(.+) 趨勢$") to { m: MatchResult -> "Show trend for ${translate(m.groupValues[1], AppLanguage.EN)}" },
        Regex("^查看 CPU (\\d+) 資料$") to { m: MatchResult -> "View CPU ${m.groupValues[1]} details" },
        Regex("^查看(.+)詳細資訊$") to { m: MatchResult -> "View details for ${translate(m.groupValues[1], AppLanguage.EN)}" },
        Regex("^背景不透明度 (\\d+)%$") to { m: MatchResult -> "Background opacity ${m.groupValues[1]}%" },
        Regex("^(充電中|已充滿|暫停充電|放電中|未接電源|已接電源|充電狀態) · (.+)$") to { m: MatchResult ->
            val status = mapOf("充電中" to "Charging", "已充滿" to "Full", "暫停充電" to "Charging paused",
                "放電中" to "Discharging", "未接電源" to "Unplugged", "已接電源" to "Plugged in", "充電狀態" to "Charging status")
            "${status[m.groupValues[1]]} · ${m.groupValues[2]}"
        },
        Regex("^電池淨功率 (.+)$") to { m: MatchResult -> "Battery net power ${translate(m.groupValues[1], AppLanguage.EN)}" },
        Regex("^快照 (.+)$") to { m: MatchResult -> "Snapshot ${m.groupValues[1]}" },
        Regex("^系統目前仍使用 (.+)$") to { m: MatchResult -> "System is still using ${m.groupValues[1]}" },
        Regex("^編碼已選用；部分選項未套用。目前：(.+)$") to { m: MatchResult -> "Codec selected; some options were not applied. Current: ${m.groupValues[1]}" },
        Regex("^已讀回目前設定：(.+)$") to { m: MatchResult -> "Current settings read back: ${m.groupValues[1]}" },
        Regex("^Android A2DP 回報 · (\\d+) 秒前$") to { m: MatchResult -> "Android A2DP report · ${m.groupValues[1]} s ago" },
        Regex("^系統媒體音量 (.+)$") to { m: MatchResult -> "System media volume ${m.groupValues[1]}" },
        Regex("^耳機電量（系統回報）(.+)$") to { m: MatchResult -> "Headset battery (system reported) ${m.groupValues[1]}" },
        Regex("^目前實際設定：(.+)$") to { m: MatchResult -> "Current effective settings: ${m.groupValues[1]}" },
        Regex("^已送出 (.+) 音訊；請自行確認，不自動判定通過。$") to { m: MatchResult -> "Test sound sent: ${translate(m.groupValues[1], AppLanguage.EN)}. Check it yourself; the result is not judged automatically." },
        Regex("^播放路徑：(.+) · (.+)；請自行確認。$") to { m: MatchResult -> "Playback route: ${translate(m.groupValues[1], AppLanguage.EN)} · ${translate(m.groupValues[2], AppLanguage.EN)}. Check it yourself." },
        Regex("^聲音不是從手機喇叭播出（(.+)）。請取下耳機或中斷藍牙後再試一次。$") to { m: MatchResult -> "The sound did not come from the phone speaker (${translate(m.groupValues[1], AppLanguage.EN)}). Unplug headphones or disconnect Bluetooth, then try again." },
        Regex("^目前媒體音量 (\\d+)／(\\d+)$") to { m: MatchResult -> "Media volume ${m.groupValues[1]} / ${m.groupValues[2]}" },
        Regex("^播放 (.+)$") to { m: MatchResult -> "Play ${translate(m.groupValues[1], AppLanguage.EN)}" },
        Regex("^取樣率：(.+) · 聲道：(.+)$") to { m: MatchResult -> "Sample rates: ${m.groupValues[1]} · Channels: ${m.groupValues[2]}" },
        Regex("^端點接受格式：(.+)$") to { m: MatchResult -> "Endpoint formats: ${m.groupValues[1]}" },
        Regex("^(.+) 品牌標誌$") to { m: MatchResult -> "${m.groupValues[1]} brand logo" },
        Regex("^已讀取 (\\d+) 份文字報告 · 辨識 (\\d+) 個電池區段$") to { m: MatchResult -> "Text reports read: ${m.groupValues[1]} · Battery sections identified: ${m.groupValues[2]}" },
        Regex("^已略過 (\\d+) 條電池區段以外的超長行；這不等於電池欄位讀取失敗。$") to { m: MatchResult -> "Skipped ${m.groupValues[1]} long lines outside battery sections; this does not mean battery fields failed to load." },
        Regex("^另有 (\\d+) 行電池欄位位於未辨識或其他服務區段，未採用其值。$") to { m: MatchResult -> "${m.groupValues[1]} battery field lines were outside recognized sections; their values were not used." },
        Regex("^原始依據僅保留每欄前 16 行；另有 (\\d+) 行未列出，衝突判定仍涵蓋完整掃描。$") to { m: MatchResult -> "Showing only the first 16 evidence lines per field; ${m.groupValues[1]} more lines are omitted. Conflict checks use the full scan." },
        Regex("^匯入時間 (.+)；來源裝置未驗證$") to { m: MatchResult -> "Imported ${m.groupValues[1]}; source device not verified" },
        Regex("^逐項檢查全部 (\\d+) 項$") to { m: MatchResult -> "Check all ${m.groupValues[1]} items" },
        Regex("^繼續未完成的 (\\d+) 項$") to { m: MatchResult -> "Continue · ${m.groupValues[1]} left" },
        Regex("^已記錄 (\\d+) 項手動判讀結果$") to { m: MatchResult -> "Results you have recorded: ${m.groupValues[1]}" },
        Regex("^略過 (\\d+) 項$") to { m: MatchResult -> "Skipped ${m.groupValues[1]}" },
        Regex("^結果由你手動判讀 · 剩餘 (\\d+) 項$") to { m: MatchResult -> "You judge the results yourself · Items left: ${m.groupValues[1]}" },
        Regex("^安全性更新 (.+)$") to { m: MatchResult -> "Security patch ${m.groupValues[1]}" },
        Regex("^狀態碼 (.+)$") to { m: MatchResult -> "Status code ${m.groupValues[1]}" },
        Regex("^觸控 (\\d+) 指 · 本次最多 (\\d+) 指$") to { m: MatchResult -> "Touches: ${m.groupValues[1]} · Most at once: ${m.groupValues[2]}" },
        Regex("^已儲存 (.+) PNG$") to { m: MatchResult -> "Saved ${m.groupValues[1]} PNG" },
        Regex("^邊框寬度 (.+)$") to { m: MatchResult -> "Border width ${m.groupValues[1]}" },
        Regex("^系統 R 角：上 (.+)／下 (.+)$") to { m: MatchResult -> "System corner radius: top ${m.groupValues[1]} / bottom ${m.groupValues[2]}" },
        Regex("^此畫面亮度 (.+)$") to { m: MatchResult -> "Screen brightness ${m.groupValues[1]}" },
        Regex("^本機型號 · (.+)$") to { m: MatchResult -> "Device model · ${m.groupValues[1]}" },
        Regex("^已取得 (\\d+) 類即時數據$") to { m: MatchResult -> "Live data types found: ${m.groupValues[1]}" },
        Regex("^取樣 (.+)$") to { m: MatchResult -> "Sampled ${m.groupValues[1]}" },
        Regex("^(.+) · 前景每 2 秒取樣$") to { m: MatchResult -> "${m.groupValues[1]} · Samples every 2 s in foreground" },
        Regex("^CPU (\\d+) 核心頻率$") to { m: MatchResult -> "CPU ${m.groupValues[1]} core frequency" },
        Regex("^收合 (.+)$") to { m: MatchResult -> "Collapse ${translate(m.groupValues[1], AppLanguage.EN)}" },
        Regex("^展開 (.+)（共 (\\d+) 項）$") to { m: MatchResult -> "Expand ${translate(m.groupValues[1], AppLanguage.EN)} (${m.groupValues[2]} items)" },
        Regex("^(.+) 筆結果（最多顯示 (\\d+) 筆，請縮小搜尋範圍）$") to { m: MatchResult -> "${m.groupValues[1]} results (showing up to ${m.groupValues[2]}; narrow your search)" },
        Regex("^讀取(.+)原始資料$") to { m: MatchResult -> "Read raw ${translate(m.groupValues[1], AppLanguage.EN)} data" },
        Regex("^上次讀取 · (.+)$") to { m: MatchResult -> "Last read · ${m.groupValues[1]}" },
        Regex("^已取得 (\\d+) 項；各來源分列。$") to { m: MatchResult -> "Items found: ${m.groupValues[1]}. Each source is listed separately." },
        Regex("^已匯出 (\\d+) 個來源；僅儲存至你選取的位置。$") to { m: MatchResult -> "Sources exported: ${m.groupValues[1]}. They are only in the place you chose." },
        Regex("^匯出失敗：(.+)$") to { m: MatchResult -> "Export failed: ${m.groupValues[1]}" },
        Regex("^(.+) · 溫度趨勢$") to { m: MatchResult -> "${translate(m.groupValues[1], AppLanguage.EN)} · Temperature trend" },
        Regex("^縱軸：(°C|°F) · 橫軸：距今時間。失敗或停止輪詢的時段留空，不補 0。$") to { m: MatchResult -> "Y-axis: ${m.groupValues[1]} · X-axis: time ago. Failed or paused sampling stays blank, not zero." },
        Regex("^(\\d+)dp 高$") to { m: MatchResult -> "${m.groupValues[1]} dp high" },
    )

    /** Taken from the code, so that a renamed state cannot lose its rule. */
    private val temperatureStates = (TemperatureReadStatus.entries.map { it.title } + TemperatureKind.UNKNOWN.title).distinct()
        .joinToString("|")
    private val temperatureKinds = TemperatureKind.entries.joinToString("|") { it.title }
    private val reviewedTemplates = listOf(
        "($temperatureKinds) / (.+)" to "{1} / {2}",
        """Android (.+?)\s+·\s+(\d+) 個邏輯核心""" to "Android {1} · {2} logical cores",
        """CPU (\d+) 當前頻率""" to "CPU {1} current frequency",
        """CPU (\d+) 標示頻率範圍""" to "CPU {1} reported frequency range",
        """CPU (\d+) 調頻策略""" to "CPU {1} scaling governor",
        """CPU (\d+) 共享調頻核心""" to "CPU {1} related cores",
        """CPU (\d+) 調頻驅動""" to "CPU {1} frequency scaling driver",
        """CPU (\d+) 可用頻率""" to "CPU {1} available frequencies",
        """CPU (\d+) · 調頻能力""" to "CPU {1} · Frequency scaling",
        """(\d+)  (展開|收起)""" to "{1}  {2}",
        """(處理器|圖形|溫度|記憶體|螢幕|相機|網路|音訊|感測器|編解碼|裝置)資料""" to "{1} information",
        """(\d+) 分鐘""" to "{1} min",
        """(\d+) 小時""" to "{1} h",
        """(\d+) 天""" to "{1} d",
        """(\d+) 天 (\d+) 小時""" to "{1} d {2} h",
        """(.+) · 此手機不提供""" to "{1} · Not available on this phone",
        """(\d+) 天 (\d+) 小時 (\d+) 分鐘""" to "{1} d {2} h {3} min",
        """(\d+) 小時 (\d+) 分鐘""" to "{1} h {2} min",
        """(\d+) 分""" to "{1} min",
        """([\d /]+) 次""" to "{1}",
        """透過 (ADB|Root) 讀取 · (.+)""" to "Read through {1} · {2}",
        """三星累計用量 ([\d /]+) ÷ 100，捨去小數。""" to "Samsung's total usage {1} ÷ 100, rounded down.",
        """第 (\d+) 個""" to "No. {1}",
        """上層邏輯 ID：(.+)""" to "Parent logical IDs: {1}",
        """相機 · ID (.+)""" to "Camera · ID {1}",
        """實體相機 · ID (.+)""" to "Physical camera · ID {1}",
        """代碼 (.+)""" to "Code {1}",
        """原始代碼 (.+)""" to "Raw code {1}",
        """格式代碼 (.+)""" to "Format code {1}",
        """(.+) 步""" to "{1} steps",
        """(.+) EV / 步""" to "{1} EV per step",
        """1 聲道""" to "1 channel",
        """([\d, ]+) 聲道""" to "{1} channels",
        """無法取得麥克風清單（(.+)）""" to "Microphone list unavailable ({1})",
        """系統訊息：(.+)""" to "Android message: {1}",
        """音量＋：(\d+) 次　音量－：(\d+) 次""" to "Volume up: {1} · Volume down: {2}",
        """(.+) · (紅|綠|藍|白|黑|灰)色""" to "{1} · {2}",
        """筆輸入 · 壓力 (.+?) · 傾角 (.+?) rad · 按鈕 (.+)""" to "Pen input · Pressure {1} · Tilt {2} rad · Buttons {3}",
        """目前畫面 (.+) px""" to "Current picture {1} px",
        """長寬比 (.+)：1""" to "Aspect ratio {1}:1",
        """(上方 R 角|下方 R 角|水平內縮|垂直內縮) (.+ px)""" to "{1} {2}",
        """系統 R 角：左上 (.+)／右上 (.+)／右下 (.+)／左下 (.+)""" to "System corner radius: top left {1} / top right {2} / bottom right {3} / bottom left {4}",
        """藍牙 (.+?) · 已配對 (\d+) 個裝置""" to "Bluetooth: {1} · {2} paired devices",
        """系統估計水平誤差 ± (.+)""" to "Horizontal error estimated by Android ± {1}",
        """訊號 (.+ dBFS)""" to "Signal {1}",
        """相對基準 (.+?) · 最近讀值範圍 (.+)""" to "Change from the reference {1} · Recent range {2}",
        """最低 (.+?) · 最高 (.+ hPa)""" to "Lowest {1} · Highest {2}",
        """錄音 (\d+)""" to "Recording {1}",
        """App 請求：(.+)""" to "Requested by the app: {1}",
        """裝置格式：(.+)""" to "Format of the device: {1}",
        """電流：(.+)""" to "Current: {1}",
        """電壓：(.+)""" to "Voltage: {1}",
        """PCM 原始資料率 (.*)""" to "Raw PCM data rate {1}",
        """取樣率 (.+)""" to "Sample rates {1}",
        """位元率範圍 (.*)""" to "Bit rates {1}",
        """輸入聲道上限 (.*)""" to "Input channels up to {1}",
        """(.+? · 群組 .+?)；(.+)""" to "{1}; {2}",
        """群組 (-?\d+)／(-?\d+)""" to "Group {1}/{2}",
        """聲道(\d+) (.+)""" to "Channel {1} {2}",
        """已讀到 NFC 標籤 · (.+)""" to "NFC tag detected · {1}",
        """來源 (.+?) · (\d+) 秒前""" to "Source: {1} · {2} s ago",
        """(\d+) 秒前""" to "{1} s ago",
        """螢幕更新率 · (.+)""" to "Display refresh rate · {1}",
        """前景請求 · (.+)""" to "Foreground request · {1}",
        """讀取時間 (.+?) · Linux kB 依 KiB 解讀""" to "Read at {1} · Linux kB interpreted as KiB",
        """加入(.+)""" to "Add {1}",
        """(收合|展開)([^ ].*)""" to "{1} {2}",
        """規則：(.+)""" to "Rule: {1}",
        """排除；(.+)""" to "Excluded. {1}",
        """本次允許；(.+) 依摘要優先規則選取""" to "Included. {1} is selected by the summary priority rules.",
        """已辨識 (\d+) 個 SoC 來源，目前無有效摘要。 (.+)""" to "SoC sources identified: {1}. None has a valid reading: {2}",
        """找到 (\d+) 個 (.+) 測點，目前都沒有有效讀值：(.+)""" to "{2} sensors found: {1}. None has a valid reading: {3}",
        """($temperatureStates) (\d+)""" to "{1} ({2})",
        """這支手機沒有公開可辨識的 (.+) 溫度""" to "This phone does not offer an identifiable {1} temperature",
        """約 (.+ W)（估算）""" to "≈ {1} (estimated)",
        """讀取時間 (.+)""" to "Read at {1}",
        """來源：(.+)""" to "Source: {1}",
        """需要 Android (\d+) 以上""" to "Requires Android {1} or later",
        """最低 (\d+ MHz)""" to "Lowest {1}",
        """最高 (\d+ MHz)""" to "Highest {1}",
        """標示上限 (\d+ MHz)""" to "Rated limit {1}",
        """沒有讀值的核心：(.+)""" to "Cores without a reading: {1}",
        """實際輸入端點：(.+)""" to "Active input: {1}",
        """裝置錄音格式：(.+)；來源位元率：PCM 錄音不適用壓縮碼率""" to "Recording format: {1}. PCM has no compressed bit rate.",
        """作用中麥克風：(.+)""" to "Active microphones: {1}",
        """最後嘗試 (.+)""" to "Last attempt: {1}",
        """單位 (.+)""" to "Unit: {1}",
        """原始單位 (.+)""" to "Raw unit: {1}",
        """GPU 溫度 (.+)""" to "GPU temperature {1}",
        """編碼代號 (.+)""" to "Codec ID {1}",
        """所選(.+)不在耳機可選清單中""" to "The headset does not offer the selected {1}",
        """(.+) 模式""" to "{1} mode",
        """完整型號 (.+)""" to "Exact model {1}",
        """(.+)（共用型號）""" to "{1} (shared model number)",
        """(.+)（版本待確認）""" to "{1} (variant unverified)",
        """([0-9]+) 年 Android 手機（已核對）""" to "{1} Android phone (verified)",
        """([0-9]+) 年 Android 平板（已核對）""" to "{1} Android tablet (verified)",
        """([0-9]+) 年手機（2018 年以前）""" to "{1} phone (before 2018)",
        """([0-9]+) 年平板（2018 年以前）""" to "{1} tablet (before 2018)",
        """([0-9]+) 年(.+)（非手機）""" to "{1} {2} (non-phone)",
        """模式 (\d+)""" to "Mode {1}",
        """Profile / Level（原始碼）：(.*)""" to "Profile / level (raw codes): {1}",
        """色彩格式（原始碼）：(.*)""" to "Color formats (raw codes): {1}",
        """收錄 (\d+) 個代碼。功能依型號、地區與韌體而異；部分代碼可能在三星撥號器輸入後立即執行。""" to "{1} codes. What they do depends on the model, region and firmware. Some may run as soon as they are entered in the Samsung dialer.",
        """(.+?)：(.+?)。在撥號器輸入後可能立即執行並造成資料遺失。請先備份；此處只顯示代碼，不會開啟撥號器。""" to "{1}: {2}. Entering it in the dialer may run it immediately and erase data. Back up first. This dialog only shows the code and does not open the dialer.",
        """(.+)（驅動名稱未取得）""" to "{1} (driver name unavailable)",
        """目前讀的是 (.+)；hw-trip 名稱不足以判定量測或門檻。核對同區 trip_point 與驅動設定前不轉作即時溫度。""" to "Read from {1}. The name hw-trip does not tell a measurement from a threshold, so it is not used as a live temperature until it has been compared with the trip_point and driver settings of the same zone.",
        """驅動名稱含 (.+)，僅表示相關測點；未確認相機表面、記憶體顆粒或其他實體位置。""" to "The driver name contains {1}, which only points to a related sensor. Its place, such as the camera surface or a memory chip, is not confirmed.",
        """寬 (.+?) · 高 (.+)""" to "Width {1} · Height {2}",
        """幀率 (.+?) · 位元率 (.+)""" to "Frame rate {1} · Bit rate {2}",
        """聲道上限 (.+?) · 取樣率 (.+?) · (.+)""" to "Maximum channels {1} · Sample rates {2} · {3}",
        """旗標限制：(.+)；熱敏電阻可能回報電壓，不猜換算。""" to "Flag restriction: {1}. The thermistor may report a voltage.",
        """使用者已反轉正負；原始值 (.+) µA，僅更改顯示與功率方向。""" to "Displayed current and power polarity is reversed. Raw value: {1} µA.",
        """正值代表流入，負值代表流出；原始值 (.+) µA。""" to "Positive indicates charging and negative indicates discharging. Raw value: {1} µA.",
        """目前剩餘電荷，不是滿充容量；數值疑似百分比或單位異常時隱藏。原始值 (.+)""" to "Remaining charge. Suspect units or percentage readings are hidden. Raw value: {1}",
        """Samsung 來源回覆 HTTP (\d+)。可能未公開、限制存取或型號／CSC 不符；無法判定更新。""" to "Samsung returned HTTP {1}. The source may be restricted or the model/CSC may not match. Update status is unavailable.",
        """XML：(.+)""" to "XML: {1}",
        """官方紀錄：(.+)""" to "Official history: {1}",
        """XML 來源未取得：(.+)。以下為更新紀錄，不能等同 OTA 推送狀態。""" to "XML unavailable: {1}. The entries below are release history. OTA eligibility is determined by Android.",
        """已核對用於 (\d+) 年起的 Android 手機或平板""" to "Verified on an Android phone or tablet from {1} onward",
        """(.+?)；以系統列出的唯一麥克風特徵計數，韌體可能未公開全部硬體，不代表拆機清點。""" to "{1}. Counts distinct microphones listed by Android. Firmware may omit some hardware.",
        """(.+?) 此欄位列於需相機權限清單；允許後仍可能受韌體限制。""" to "{1} This field requires camera permission and may still be restricted by firmware.",
        """\[系統電池報告:(\d+) · (.+?)\] (.*)""" to "[Battery report, line {1} · {2}] {3}",
        """依據：(.+)""" to "Reference: {1}",
        """−([\d.]+) 分""" to "−{1} min",
        """−(\d+) 秒""" to "−{1} s",
        """最近 (\d+) 分鐘""" to "Last {1} minutes",
        """最低 ([+-]?[\d.]+ ?(?:%|W|°C))""" to "Lowest {1}",
        """最高 ([+-]?[\d.]+ ?(?:%|W|°C))""" to "Highest {1}",
        """平均 ([+-]?[\d.]+ ?(?:%|W|°C))""" to "Average {1}",
        """目前 ([+-]?[\d.]+ ?(?:%|W|°C))""" to "Now {1}",
        """檢測時間 ([\d:]+)""" to "Test duration {1}",
        """開始後 ([\d:]+)""" to "{1} after the start",
    )
    // Android's ICU regex engine requires both literal braces to be escaped.
    private val templateSlot = Regex("""\{(\d+)\}""")

    private fun isHan(c: Char) = c in '\u3400'..'\u4DBF' || c in '\u4E00'..'\u9FFF' || c in '\uF900'..'\uFAFF'

    /** Safe on every thread. The first text of a language waits until its files are read; see [prepare]. */
    fun translate(text: String, language: AppLanguage): String {
        if (language == AppLanguage.ZH_TW) return text
        val files = dictionaries
        if (language == AppLanguage.ZH_CN) return simplifiedPhrases[text] ?: files.recentSimplified.get(text) {
            mainlandTerms(buildString(text.length) {
                (files.simplified[text] ?: text).forEach { append(files.simplifiedCharacters[it.toString()] ?: it.toString()) }
            })
        }
        return english[text] ?: files.english[text] ?: if (text.none(::isHan)) text else files.recentEnglish.get(text) {
            sentences.firstNotNullOfOrNull { it.translate(text) } ?: when {
                '\n' in text -> text.split('\n').joinToString("\n") { translate(it, language) }
                " · " in text -> text.split(" · ").joinToString(" · ") { translate(it, language) }
                '、' in text -> {
                    val parts = text.split('、')
                    val translated = parts.map { translate(it, language) }
                    if (parts == translated) text else translated.joinToString(", ")
                }
                else -> text.trim().takeIf { it != text }?.let { translate(it, language) } ?: text
            }
        }
    }
    fun forContext(context: Context, text: String): String = translate(text, AppDisplayPreferences.language(context))
}

/** Catalog prose is app-authored. Keep device names, paths, and vendor readings outside this conversion. */
internal fun catalogReadingValue(reading: dev.galaxy.toolbox.model.Reading, language: AppLanguage): String {
    val value = reading.shown
    if (reading.missing) return value
    if (language != AppLanguage.EN || (reading.group != "CPU 公開規格" &&
        reading.label !in setOf("CPU 品牌／架構（規格）", "CPU 製程（規格）"))) return value
    return cpuSpecEnglish.fold(value) { text, (source, translated) -> text.replace(source, translated) }
}

private val cpuSpecEnglish = listOf(
    "（依效能／效率分組）" to " (performance and efficiency groups)",
    "（依平台版本）" to " (varies by platform)",
    "64 位元規格" to "64-bit specification", "32 位元規格" to "32-bit specification",
    "64 位元" to "64-bit", "32 位元" to "32-bit",
    "官方規格" to "official specification",
    "第二代" to "2nd generation ", "第三代" to "3rd generation ",
    "第四代" to "4th generation ", "第五代" to "5th generation ",
    "效能／效率核心" to "performance and efficiency cores",
    "效率核心" to "efficiency cores", "效能核心" to "performance cores",
    "大核心" to "prime cores", "中核心" to "mid-tier cores", "小核心" to "efficiency cores",
    "核心群組" to "core groups", "自訂" to "custom", "最高 " to "up to ",
    " 群組 " to " cluster ", " 版本" to " variant",
    "系統級" to "system-level", "另有 " to "also available at ", "含 " to "including ",
    "：" to ": ", "；" to "; ",
    "（" to " (", "）" to ")", "｜" to " · ", "／" to " / ", "＋" to " + ",
)

internal object TemperatureText {
    private val reading = Regex("(-?\\d+(?:\\.\\d+)?)\\s*°C")
    fun display(text: String, unit: TemperatureDisplayUnit): String {
        if (unit == TemperatureDisplayUnit.CELSIUS || "°C" !in text) return text
        if (text.trim() == "0.1 °C" || text.trim() == "0.001 °C") return text // Raw sensor unit scales, not readings.
        return reading.replace(text) { match ->
            val c = match.groupValues[1].toDoubleOrNull() ?: return@replace match.value
            String.format(Locale.ROOT, "%.1f °F", c * 9.0 / 5.0 + 32.0)
        }
    }
    fun displayNumber(celsius: Double, unit: TemperatureDisplayUnit): Double =
        if (unit == TemperatureDisplayUnit.CELSIUS) celsius else celsius * 9.0 / 5.0 + 32.0
}
