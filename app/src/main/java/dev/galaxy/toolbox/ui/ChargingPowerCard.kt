package dev.galaxy.toolbox.ui

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import dev.galaxy.toolbox.model.ChargingPowerReading
import dev.galaxy.toolbox.model.DisplayFormat
import dev.galaxy.toolbox.model.MissingValue

/** A recent sample without a value means that the phone does not offer it. Without such a sample it is still being read, or that has [failed]. */
@Composable internal fun ChargingPowerCard(reading: ChargingPowerReading, nowMs: Long, status: String? = null, failed: Boolean = false) {
    val fresh = reading.fresh(nowMs)
    InfoCard("充電狀態") {
        if (!fresh && failed) GalaxyText(MissingValue.FAILED, color = GalaxyPalette.error)
        else if (!fresh || status == null) GalaxyText(if (fresh) MissingValue.NOT_OFFERED else MissingValue.READING, color = Muted)
        else GalaxyText(status, color = Mint)
        GalaxyText(reading.powerText(nowMs), style = GalaxyTypography.headlineLarge)
        GalaxyText("電池淨功率", color = Muted)
        if (fresh) GalaxyText("${reading.adjustedCurrentMicroAmps?.let(DisplayFormat::current) ?: "電流：${MissingValue.NOT_OFFERED}"} · ${reading.voltageMilliVolts?.let(DisplayFormat::voltage) ?: "電壓：${MissingValue.NOT_OFFERED}"}", color = Muted)
        if (reading.invertCurrent) GalaxyText("電流正負已反轉", color = Muted, style = GalaxyTypography.bodySmall)
        if (reading.voltageEstimated) GalaxyText("電壓來自剩餘能量／電荷比，非瞬時量測。", color = Muted)
        reading.possiblePerCellMilliVolts?.let { GalaxyText("若為兩芯串聯，每芯約 ${DisplayFormat.voltage(it)}；接線未確認。", color = Muted) }
    }
}
