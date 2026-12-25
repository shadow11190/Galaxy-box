package dev.galaxy.toolbox.data

import android.content.Context
import dev.galaxy.toolbox.model.ChargingPoint
import dev.galaxy.toolbox.model.ChargingTestResult
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ChargingTestHistoryTest {
    private val app = RuntimeEnvironment.getApplication()
    private val history = ChargingTestHistory(app)
    private val stored = app.getSharedPreferences("charging_tests", Context.MODE_PRIVATE)

    @Test fun aRecordComesBackWithItsCurve() {
        val curve = listOf(ChargingPoint(0, 18.25), ChargingPoint(2_000, -1.5), ChargingPoint(4_000, null),
            ChargingPoint(8_000, null, 30_000), ChargingPoint(32_000, 12.5, 62_000, 11.75, 13.0))
        val record = ChargingTestResult(1_795_179_600_000, 62_500, 18, 18.25, 640_000.0, 58_000, 41, 43, true, curve)
        val short = ChargingTestResult(startedAt = 5, samples = 1)
        history.save(listOf(record, short))
        assertEquals(listOf(record, short), history.read())
        assertFalse(JSONArray(stored.getString("history", "")).getJSONObject(1).has("curve"))
    }

    @Test fun recordsOfOlderVersionsAndBrokenCurvesKeepTheirFigures() {
        fun record(start: Long, curve: String?) = JSONObject("""{"start":$start,"duration":62500,"samples":18,"peak":18.25,
            "area":640000,"measured":58000,"from":41,"to":43,"estimated":false}""").put("curve", curve)
        val records = JSONArray(listOf(record(1, null), record(2, "0,1825;x"), record(3, "0,1825;2000,1800,4000"), record(4, "").put("duration", null)))
        stored.edit().putString("history", records.toString()).commit()
        val read = history.read()
        assertEquals("the last one has no duration and is skipped", listOf(1L, 2L, 3L), read.map { it.startedAt })
        read.forEach { assertEquals(18.25, it.peak!!, 0.0); assertEquals(43, it.endPercent); assertTrue(it.points.isEmpty()) }
    }
}
