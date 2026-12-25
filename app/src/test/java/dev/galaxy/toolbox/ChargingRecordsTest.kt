package dev.galaxy.toolbox

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import dev.galaxy.toolbox.data.ChargingTestHistory
import dev.galaxy.toolbox.model.ChargingPoint
import dev.galaxy.toolbox.model.ChargingTestResult
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The records of charging tests, from the storage to the screen and back. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ChargingRecordsTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val store = ViewModelStore()
    private val model by lazy { ViewModelProvider(store, ViewModelProvider.AndroidViewModelFactory(app))[ToolboxViewModel::class.java] }
    private fun test() = model.state.value.chargingTest
    private fun stored() = ChargingTestHistory(app).read()

    @After fun end() = store.clear()

    @Test fun aDeletedRecordIsGoneForGood() {
        val records = List(3) { ChargingTestResult(startedAt = 1_000L + it, durationMs = 4_000, samples = 3,
            points = List(3) { index -> ChargingPoint(index * 2_000L, 10.0 + index) }) }
        ChargingTestHistory(app).save(records)
        waitOnMainThread("the records are read") { test().history.isNotEmpty() }
        assertEquals(records, test().history)
        model.deleteChargingTest(1_001)
        assertEquals(listOf(records[0], records[2]), test().history)
        assertEquals(listOf(records[0], records[2]), stored())
        model.deleteChargingTest(77)
        assertEquals(2, stored().size)
    }

    @Test fun aTestIsStoredWithItsCurveAndLeavesTheScreenWhenItIsDeleted() {
        app.connectCharger()
        app.phone(screenOn = true)
        model.startMonitoring()
        waitOnMainThread("the first battery reading") { model.state.value.snapshot.chargingPower.connected == true }
        model.startChargingTest()
        waitOnMainThread("some samples", 500) { test().result!!.samples >= 4 }
        model.stopChargingTest()
        val result = test().result!!
        assertEquals(test().points, result.points)
        assertTrue(result.points.count { it.value == 8.0 } >= 4)
        assertEquals(result.points.map { it.value }, stored().single().points.map { it.value })
        model.deleteChargingTest(result.startedAt)
        assertNull("what is deleted does not stay on the screen", test().result)
        assertTrue(test().points.isEmpty() && test().history.isEmpty() && stored().isEmpty())
    }
}
