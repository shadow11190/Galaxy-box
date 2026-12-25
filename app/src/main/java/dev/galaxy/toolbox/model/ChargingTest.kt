package dev.galaxy.toolbox.model

/** The time counts from the start of the test, the value is the net battery power in watts. */
typealias ChargingPoint = TimePoint

data class ChargingTestResult(
    val startedAt: Long,
    val durationMs: Long = 0,
    val samples: Int = 0,
    val peak: Double? = null,
    val integratedWattMs: Double = 0.0,
    val measuredMs: Long = 0,
    val startPercent: Int? = null,
    val endPercent: Int? = null,
    val estimatedVoltage: Boolean = false,
    /** Empty in records of versions that did not keep the curve. */
    val points: List<ChargingPoint> = emptyList(),
) {
    val average: Double? get() = if (measuredMs > 0) integratedWattMs / measuredMs else null
    val energyWh: Double? get() = if (measuredMs > 0) integratedWattMs / 3_600_000 else null
}

data class ChargingTestState(
    val active: Boolean = false,
    val result: ChargingTestResult? = null,
    /** The curve of the whole test: the longer it takes, the more readings share a point. The last one is always a single reading. */
    val points: List<ChargingPoint> = emptyList(),
    val message: String? = null,
    val history: List<ChargingTestResult> = emptyList(),
) {
    companion object { const val CURVE_POINTS = 180 }
}

/** Accumulates net battery power only across consecutive, timestamped readings. */
internal fun ChargingTestState.addReading(reading: ChargingPowerReading?, elapsedMs: Long): ChargingTestState {
    val result = result ?: return this
    val last = points.lastOrNull()
    if (last != null && elapsedMs <= last.atMs) return this
    val watts = reading?.watts?.takeIf { it.isFinite() }
    val interval = last?.let { elapsedMs - it.atMs } ?: 0
    val covered = if (last?.value != null && watts != null && interval in 1..TimePoint.CONNECTED_MS) interval else 0
    val area = if (covered > 0 && last?.value != null && watts != null) (last.value + watts) * .5 * covered else 0.0
    return copy(
        points = (points + ChargingPoint(elapsedMs, watts)).within(ChargingTestState.CURVE_POINTS),
        result = result.copy(
            durationMs = elapsedMs,
            samples = result.samples + if (watts == null) 0 else 1,
            peak = listOfNotNull(result.peak, watts).maxOrNull(),
            integratedWattMs = result.integratedWattMs + area,
            measuredMs = result.measuredMs + covered,
            endPercent = reading?.batteryPercent ?: result.endPercent,
            estimatedVoltage = result.estimatedVoltage || (watts != null && reading?.voltageEstimated == true),
        ),
    )
}
