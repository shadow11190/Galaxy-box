package dev.galaxy.toolbox.model

/** One set of words for every value that is not there, so that all pages say the same thing. */
object MissingValue {
    const val READING = "讀取中…"
    const val NOT_PERMITTED = "系統不允許讀取"
    const val NOT_OFFERED = "此裝置未提供"
    const val FAILED = "讀取失敗"
    const val NOT_LISTED = "資料庫尚未收錄"
    fun needsAndroid(version: Int) = "需要 Android $version 以上"

    /** No status means that the read itself worked and the system had nothing to say. */
    fun reason(status: TemperatureReadStatus?, neededAndroid: Int? = null): String = when (status) {
        null, TemperatureReadStatus.OK -> NOT_OFFERED
        TemperatureReadStatus.NEEDS_NEWER_ANDROID -> neededAndroid?.let(::needsAndroid) ?: status.title
        else -> status.title
    }
}

/** How far a value can be trusted; shown next to it in the details. */
enum class ReadingReliability(val title: String) {
    SYSTEM("系統回報"), DRIVER("驅動回報"), ESTIMATE("估算"), SPECIFICATION("公開規格");

    companion object {
        /** Names and specifications from the built-in catalogue carry the address of the page they were taken from. */
        fun of(label: String, source: String, group: String?): ReadingReliability = when {
            "估算" in label || "估計" in label || "每芯" in label -> ESTIMATE
            "規格" in label || group == "CPU 公開規格" || "https://" in source -> SPECIFICATION
            "/sys/" in source || "/proc/" in source || "GLES20" in source -> DRIVER
            else -> SYSTEM
        }
    }
}
