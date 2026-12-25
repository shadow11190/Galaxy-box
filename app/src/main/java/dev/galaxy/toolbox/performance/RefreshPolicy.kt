package dev.galaxy.toolbox.performance

import kotlin.math.abs

data class RefreshMode(val id: Int, val width: Int, val height: Int, val hz: Float)
data class RefreshDecision(val hz: Float?, val modeId: Int?, val reason: String)

/** Hardware candidates only: Android still owns user settings, thermal and power limits. */
object RefreshPolicy {
    fun decide(current: RefreshMode?, modes: List<RefreshMode>, foreground: Boolean,
        powerSave: Boolean, thermalSevere: Boolean, preferredModeId: Int? = null): RefreshDecision {
        if (!foreground) return RefreshDecision(null, null, "背景中 · 已釋放高刷新率請求")
        if (powerSave) return RefreshDecision(null, null, "省電模式 · 由系統調整")
        if (thermalSevere) return RefreshDecision(null, null, "系統熱壓力較高 · 由系統調整")
        if (current == null) return RefreshDecision(null, null, "未取得螢幕模式")
        if (preferredModeId != null) modes.firstOrNull { it.id == preferredModeId && it.width > 0 && it.height > 0 && it.hz.isFinite() && it.hz > 0f }?.let {
            return RefreshDecision(it.hz, it.id, "已請求選定的 App 顯示模式；實際是否切換由系統決定")
        }
        val best = modes.filter { it.width == current.width && it.height == current.height && it.hz.isFinite() && it.hz > 0f }
            .maxByOrNull { it.hz } ?: current.takeIf { it.hz.isFinite() && it.hz > 0f }
        return RefreshDecision(best?.hz, best?.id, if (best == null) "無可用刷新率" else "已請求同解析度最高候選；實際由系統與你的設定決定")
    }
}

/**
 * What a person has chosen for one screen. The system hands out the numbers of the modes anew after a restart, an update
 * or on another screen, so only size and rate identify a mode.
 */
data class PreferredMode(val width: Int, val height: Int, val hz: Float) {
    fun find(modes: List<RefreshMode>): RefreshMode? = modes
        .filter { it.width == width && it.height == height && abs(it.hz - hz) <= HZ_TOLERANCE }.minByOrNull { abs(it.hz - hz) }
    override fun toString() = "${width}x${height}x$hz"
    companion object {
        private const val HZ_TOLERANCE = .01f
        fun parse(text: String?): PreferredMode? {
            val parts = text?.split('x')?.takeIf { it.size == 3 } ?: return null
            return PreferredMode(parts[0].toIntOrNull() ?: return null, parts[1].toIntOrNull() ?: return null,
                parts[2].toFloatOrNull()?.takeIf { it.isFinite() } ?: return null)
        }
    }
}

/** The two screens of a foldable share one display number. Their largest size tells them apart and does not change. */
internal val List<RefreshMode>.largest: RefreshMode? get() = maxByOrNull { it.width.toLong() * it.height }

data class RefreshSnapshot(val requestedHz: Float? = null, val reportedHz: Float? = null,
    val width: Int? = null, val height: Int? = null, val reason: String = "等待前景螢幕資訊",
    val preferredModeId: Int? = null, val modes: List<RefreshMode> = emptyList(),
    /** Name of a connected monitor; null while the window is on a screen of the device itself. */
    val monitorName: String? = null)
