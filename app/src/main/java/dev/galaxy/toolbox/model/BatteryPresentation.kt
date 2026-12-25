package dev.galaxy.toolbox.model

object BatteryPresentation {
    /** People look for these, so they stay on the page and say why there is no value. */
    private val important = listOf("循環次數", "剩餘電荷", "瞬時電流", "電壓")

    fun visible(readings: List<Reading>): List<Reading> = readings.filter { reading ->
        !reading.missing || important.any { reading.label.startsWith(it) }
    }

    fun cycleCount(raw: Int?, sdk: Int): Reading {
        val value = raw?.takeIf { sdk >= 34 && it >= 0 }?.let { if (it == 0) "系統回報 0" else "$it 次" }
        return Reading("循環次數", value, "ACTION_BATTERY_CHANGED · CYCLE_COUNT · Android 14+",
            if (value != null) "保留系統原始回報；0 未經其他來源交叉驗證，不代表已確認電池從未循環。"
            else "可到「電池」頁的「電池健康度 · 無線 ADB」卡片再試一次。",
            status = if (sdk < 34) TemperatureReadStatus.NEEDS_NEWER_ANDROID else null, neededAndroid = 14)
    }
}
