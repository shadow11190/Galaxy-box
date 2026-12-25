package dev.galaxy.toolbox

import android.app.Application
import android.content.Context
import android.os.Looper
import dev.galaxy.toolbox.model.HardwareCategory
import dev.galaxy.toolbox.model.Reading
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import java.time.Duration

/** A phone whose services answer with an exception from time to time. */
class UnreliablePhone : Application() {
    override fun getSystemService(name: String): Any? {
        if (name in failing) throw SecurityException("uid 10123 does not have android.permission.X")
        return super.getSystemService(name)
    }
    companion object { val failing: MutableSet<String> = java.util.Collections.synchronizedSet(mutableSetOf()) }
}

/** What was read before stays on the page when a new read fails, and nobody has to read an exception. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = UnreliablePhone::class)
class FailedReadsTest {
    private val model by lazy { ToolboxViewModel(RuntimeEnvironment.getApplication()) }
    private val state get() = model.state.value
    private fun rows(category: HardwareCategory): List<Reading> = state.hardware.filter { HardwareCategory.of(it) == category }

    private fun await(what: String, condition: () -> Boolean) {
        val end = System.nanoTime() + 30_000_000_000L
        while (!condition()) {
            if (System.nanoTime() > end) throw AssertionError("timed out: $what; the system log has " +
                ShadowLog.getLogsForTag("GalaxyBox").mapNotNull { it.throwable?.stackTraceToString()?.lines()?.take(6) })
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
            Thread.sleep(10)
        }
    }

    @After fun repair() { UnreliablePhone.failing.clear(); model.onAppHidden() }

    @Test fun rowsStayWhenTheNextReadFails() {
        await("the first read") { state.hardwareLoadedAtMs != null }
        for ((category, service) in listOf(HardwareCategory.NETWORK to Context.CONNECTIVITY_SERVICE, HardwareCategory.AUDIO to Context.AUDIO_SERVICE)) {
            val before = rows(category)
            assertTrue("$category has rows", before.isNotEmpty())
            UnreliablePhone.failing += service
            model.refreshConnectionDetails(category)
            await("$category fails") { category in state.outdated }
            assertEquals(before, rows(category))
            UnreliablePhone.failing.clear()
            model.refreshConnectionDetails(category)
            await("$category works again") { category !in state.outdated }
            assertTrue(rows(category).isNotEmpty())
        }
        UnreliablePhone.failing += Context.CAMERA_SERVICE
        model.refreshCameras()
        await("the cameras fail") { HardwareCategory.CAMERA in state.outdated && !state.cameraBusy }
        assertFalse(state.hardware.any { "Exception" in it.detail || "permission" in it.detail })
    }

    @Test fun aFailedSampleSaysWhatHappensNextAndTheAppTriesAgain() {
        await("the first read") { state.hardwareLoadedAtMs != null }
        UnreliablePhone.failing += Context.ACTIVITY_SERVICE
        model.startMonitoring()
        await("the first sample fails") { state.monitorError != null }
        assertEquals("即時數值讀取失敗，稍後會自動重試。", state.monitorError)
        assertNull(state.snapshot.sampledAtMillis)
        UnreliablePhone.failing.clear()
        await("the app keeps its promise") { state.monitorError == null }
        assertNotNull(state.snapshot.sampledAtMillis)
        UnreliablePhone.failing += Context.ACTIVITY_SERVICE
        val last = state.snapshot
        await("a later sample fails") { state.monitorError != null }
        assertEquals("the last values stay", last, state.snapshot)
    }
}
