package dev.galaxy.toolbox.widgets

import kotlin.math.roundToInt

enum class WidgetBackground(val title: String) { GLASS("液態玻璃"), SOLID("純色背景"), TRANSPARENT("無背景") }
enum class WidgetClick(val title: String) { APP("開啟 App"), SETTINGS("小工具設定"), REFRESH("重新取樣"), NONE("無動作") }
/** Brightness of the glass. AUTO follows the wallpaper, like the names below the launcher's icons do; SYSTEM follows the dark mode of the phone. */
enum class WidgetTone(val title: String) { AUTO("自動"), SYSTEM("系統"), DARK("深色"), LIGHT("淺色") }
/** [shortTitle] is only used where the full title has no room; screen readers always get [title]. */
enum class WidgetField(val title: String, val shortTitle: String) {
    BATTERY("電量", "電池"), TEMPERATURE("電池溫度", "溫度"), MEMORY("記憶體", "記憶體"), STORAGE("儲存空間", "儲存"),
    CPU("CPU 最高頻率", "CPU"), TRAFFIC("流量 · 自開機累計", "流量"), UPTIME("已開機", "已開機")
}

data class WidgetSettings(
    val background: WidgetBackground = WidgetBackground.GLASS,
    val opacity: Int = DEFAULT_OPACITY,
    /** Tint of the glass or color of the solid background. Null is clear glass. */
    val backgroundColor: Int? = null,
    /** Null picks the text color with the better contrast. */
    val textColor: Int? = null,
    /** Null gives every value its own color on clear glass and one quiet color on tinted glass. */
    val accentColor: Int? = null,
    val showClock: Boolean = true,
    val showModel: Boolean = true,
    val fields: Set<WidgetField> = linkedSetOf(WidgetField.BATTERY, WidgetField.TEMPERATURE, WidgetField.MEMORY, WidgetField.STORAGE),
    val click: WidgetClick = WidgetClick.APP,
    val preferredRows: Int = 3,
    val preferredColumns: Int = 3,
    val tone: WidgetTone = WidgetTone.AUTO,
    /** The widget fills its own room with the most useful values; clock, model and [fields] only count when this is off. */
    val automatic: Boolean = false,
    /** Connected Bluetooth devices in a widget with chosen contents. */
    val showDevices: Boolean = false
) {
    // Transparent is a separate rendering policy, never just an alpha applied to a decorated card.
    val drawsBackground: Boolean get() = background != WidgetBackground.TRANSPARENT && opacity.coerceIn(0, 100) > 0
    val drawsDecoration: Boolean get() = drawsBackground && background == WidgetBackground.GLASS
    fun encode(): Map<String, String> = mapOf(
        "version" to VERSION, "background" to background.name, "opacity" to opacity.coerceIn(0, 100).toString(), "tone" to tone.name,
        "backgroundColor" to (backgroundColor?.toString() ?: AUTOMATIC), "textColor" to (textColor?.toString() ?: AUTOMATIC),
        "accentColor" to (accentColor?.toString() ?: AUTOMATIC),
        "content" to (if (automatic) AUTOMATIC else OWN),
        "clock" to showClock.toString(), "model" to showModel.toString(), "devices" to showDevices.toString(),
        "fields" to fields.joinToString(",") { it.name }, "click" to click.name,
        "rows" to preferredRows.coerceIn(1, 6).toString(), "columns" to preferredColumns.coerceIn(2, 5).toString()
    )
    companion object {
        /** Clear enough to see the wallpaper, strong enough for the text on it. */
        const val DEFAULT_OPACITY = 30
        private const val VERSION = "3"
        private const val AUTOMATIC = "auto"
        private const val OWN = "own"
        fun defaults(kind: WidgetKind) = when (kind) {
            WidgetKind.BATTERY -> WidgetSettings(showClock = false, showModel = false, fields = linkedSetOf(WidgetField.BATTERY, WidgetField.TEMPERATURE), automatic = true)
            WidgetKind.RESOURCES -> WidgetSettings(showClock = false, fields = linkedSetOf(WidgetField.MEMORY, WidgetField.STORAGE, WidgetField.CPU), automatic = true)
            WidgetKind.SINGLE -> WidgetSettings(showClock = false, showModel = false, fields = linkedSetOf(WidgetField.BATTERY, WidgetField.TEMPERATURE), automatic = true)
            WidgetKind.ROW -> WidgetSettings(showClock = false, showModel = false, automatic = true)
            WidgetKind.WIDE -> WidgetSettings(preferredRows = 2, automatic = true)
            WidgetKind.STRIP -> WidgetSettings(showClock = false, showModel = false,
                fields = emptySet(), preferredRows = 1, preferredColumns = 5)
            WidgetKind.OVERVIEW -> WidgetSettings(automatic = true)
        }
        fun decode(values: Map<String, String>, kind: WidgetKind): WidgetSettings {
            val stored = if (values.isEmpty() || "version" in values) values else upgraded(values)
            val d = defaults(kind)
            // Up to version 2 the widget of devices opened its settings unless somebody chose something else, because that was the way to the permission.
            val usual = kind == WidgetKind.STRIP && (stored["version"]?.toIntOrNull() ?: 1) < 3 && stored["click"] == WidgetClick.SETTINGS.name
            fun color(key: String) = stored[key]?.toIntOrNull()?.or(0xFF000000.toInt())
            val result = d.copy(
                background = WidgetBackground.entries.firstOrNull { it.name == stored["background"] } ?: d.background,
                opacity = stored["opacity"]?.toIntOrNull()?.coerceIn(0, 100) ?: d.opacity,
                tone = WidgetTone.entries.firstOrNull { it.name == stored["tone"] } ?: d.tone,
                backgroundColor = color("backgroundColor"), textColor = color("textColor"), accentColor = color("accentColor"),
                showClock = stored["clock"]?.toBooleanStrictOrNull() ?: d.showClock,
                showModel = stored["model"]?.toBooleanStrictOrNull() ?: d.showModel,
                showDevices = stored["devices"]?.toBooleanStrictOrNull() ?: d.showDevices,
                fields = if ("fields" in stored) stored.getValue("fields").split(',').mapNotNull { name -> WidgetField.entries.firstOrNull { it.name == name } }.toSet() else d.fields,
                click = WidgetClick.entries.firstOrNull { it.name == stored["click"] && !usual } ?: d.click,
                preferredRows = stored["rows"]?.toIntOrNull()?.coerceIn(1, 6) ?: d.preferredRows,
                preferredColumns = stored["columns"]?.toIntOrNull()?.coerceIn(2, 5) ?: d.preferredColumns
            )
            // Widgets stored before there was a choice: a selection nobody changed fills itself from now on, a chosen one stays.
            val untouched = result.fields == d.fields && result.showClock == d.showClock && result.showModel == d.showModel
            return result.copy(automatic = stored["content"]?.let { it != OWN } ?: (d.automatic && untouched))
        }

        /**
         * Up to 0.7.5 every widget stored fixed colors. Colors nobody changed become the new clear glass; chosen ones stay.
         * A plain background was drawn exactly in its stored color, so there only the text may choose the better contrast.
         */
        private fun upgraded(old: Map<String, String>): Map<String, String> {
            fun rgb(key: String) = old[key]?.toIntOrNull()?.and(0xFFFFFF)
            val lightPreset = rgb("backgroundColor") == 0xF8FBFD
            val untouched = mapOf("backgroundColor" to setOf(0x162237, 0x202936, 0xF8FBFD),
                "textColor" to setOf(0xEDF3FF, 0x142537), "accentColor" to setOf(0x76E1C3, 0x096B56))
            val glass = old["background"].let { it == null || it == WidgetBackground.GLASS.name }
            val solid = old["background"] == WidgetBackground.SOLID.name
            val opacity = old["opacity"]?.toIntOrNull()?.coerceIn(0, 100)
            return old + buildMap {
                for ((key, defaults) in untouched) if (rgb(key) in defaults && !(solid && key != "textColor")) put(key, AUTOMATIC)
                if (lightPreset) put("tone", WidgetTone.LIGHT.name)
                // 80 % (90 % for the battery bar) was the old default strength; keep the same relation for other values.
                if (glass && opacity != null) put("opacity", if (opacity == 80 || opacity == 90) "$DEFAULT_OPACITY"
                    else (opacity * DEFAULT_OPACITY / 80f).roundToInt().toString())
            }
        }
        fun parseColor(value: String): Int? = value.removePrefix("#").takeIf { Regex("[0-9a-fA-F]{6}").matches(it) }
            ?.toLongOrNull(16)?.toInt()?.or(0xFF000000.toInt())
    }
}

data class WidgetMetric(val label: String, val value: String, val detail: String = "", val progress: Int? = null)
