package dev.galaxy.toolbox

import android.content.Intent
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.Parcel
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelProvider
import dev.galaxy.toolbox.diagnostics.IReadOnlyDiagnostics
import dev.galaxy.toolbox.diagnostics.ShizukuConnection
import dev.galaxy.toolbox.model.BatteryPresentation
import dev.galaxy.toolbox.model.HardwareCategory
import dev.galaxy.toolbox.model.Reading
import dev.galaxy.toolbox.ui.ToolboxRoute
import moe.shizuku.server.IShizukuApplication
import moe.shizuku.server.IShizukuServiceConnection
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import rikka.shizuku.Shizuku

/**
 * The app on a Samsung phone, from the button to the count, with the real Shizuku library in between. Only the service behind the library is
 * a stand-in: it answers the calls of version 13 that the app needs, and its user service hands over a prepared report.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class ShizukuCycleFlowTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val app get() = RuntimeEnvironment.getApplication()
    private val maker = Build.MANUFACTURER
    private lateinit var model: ToolboxViewModel
    private lateinit var activity: ActivityController<MainActivity>
    private var service = Service()

    private inner class Service(var granted: Boolean = false, val version: Int = 13, val uid: Int = 2000) : android.os.Binder() {
        var reads = 0
        var asked = 0
        /** What dumpsys answers; null: it does not answer at all. */
        var dump: String? = "mSavedBatteryUsage: [41548]\n"
        /** The process of the last read has been told to end, but it is still there when the next read starts. */
        var slowToEnd = false
        private var watcher: IBinder.DeathRecipient? = null
        private var ending: IBinder.DeathRecipient? = null
        private var client: IShizukuApplication? = null
        init { attachInterface(null, NAME) }

        private val reader = object : IReadOnlyDiagnostics.Stub() {
            override fun destroy() = Unit
            override fun linkToDeath(recipient: IBinder.DeathRecipient, flags: Int) { watcher = recipient }
            override fun collectGpu() = error("not asked for")
            override fun collectBattery(): String {
                reads++
                return JSONObject().put("schema", 1).put("kind", "BATTERY").put("uid", uid).put("at", System.currentTimeMillis()).put("manufacturer", "samsung")
                    .put("files", JSONArray()).put("dump", dump?.let { JSONObject().put("status", "OK").put("text", it) } ?: JSONObject().put("status", "TIMEOUT")).toString()
            }
        }

        /** The numbers are those of IShizukuService.aidl. */
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code == IBinder.INTERFACE_TRANSACTION) return super.onTransact(code, data, reply, flags)
            data.enforceInterface(NAME)
            fun answer(write: Parcel.() -> Unit = {}): Boolean { reply?.apply { writeNoException(); write() }; return true }
            return when (code) {
                18 -> {
                    client = IShizukuApplication.Stub.asInterface(data.readStrongBinder())
                    client!!.bindApplication(Bundle().apply {
                        putInt("shizuku:attach-reply-uid", uid); putInt("shizuku:attach-reply-version", version)
                        putBoolean("shizuku:attach-reply-permission-granted", granted)
                    })
                    answer()
                }
                12 -> {
                    val connection = IShizukuServiceConnection.Stub.asInterface(data.readStrongBinder())
                    ending?.binderDied(); ending = null
                    connection.connected(reader)
                    answer { writeInt(0) }
                }
                13 -> { if (slowToEnd) ending = watcher; answer { writeInt(0) } }
                15 -> { val request = data.readInt(); asked = request; answer() }
                16 -> answer { writeInt(if (granted) 1 else 0) }
                17 -> answer { writeInt(0) }
                else -> error("call $code is not expected")
            }
        }

        fun allow() {
            granted = true
            client!!.dispatchRequestPermissionResult(asked, Bundle().apply { putBoolean("shizuku:request-permission-reply-allowed", true) })
        }
    }

    @Before fun samsungPhone() {
        ReflectionHelpers.setStaticField(Build::class.java, "MANUFACTURER", "samsung")
        app.getSharedPreferences("display", 0).edit().putString("language", "zh-TW").commit()
        forgetEarlierApplication()
        @Suppress("DEPRECATION")
        app.sendStickyBroadcast(Intent(Intent.ACTION_BATTERY_CHANGED).putExtra(BatteryManager.EXTRA_LEVEL, 76).putExtra(BatteryManager.EXTRA_SCALE, 100)
            .putExtra(BatteryManager.EXTRA_VOLTAGE, 4_000).putExtra("android.os.extra.CYCLE_COUNT", 0))
        app.phone(screenOn = true)
    }
    @After fun end() {
        if (::activity.isInitialized) activity.pause().stop().destroy()
        Shizuku.onBinderReceived(null, app.packageName)
        ReflectionHelpers.setStaticField(Build::class.java, "MANUFACTURER", maker)
    }

    private fun startShizuku(service: Service) { this.service = service; Shizuku.onBinderReceived(service, app.packageName) }
    private fun open(page: Int = 2) {
        activity = Robolectric.buildActivity(MainActivity::class.java, Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_PAGE, ToolboxRoute(page, HardwareCategory.CPU).savedKey())).setup()
        model = ViewModelProvider(activity.get())[ToolboxViewModel::class.java]
        waitFor("the first sample") { model.state.value.snapshot.sampledAtMillis != null }
    }
    private fun waitFor(what: String, condition: () -> Boolean) = waitOnMainThread(what, details = { model.state.value.let { "${it.shizuku} ${it.privilegedError} ${row()}" } }) {
        compose.waitForIdle(); condition()
    }
    private fun row(): Reading? = model.state.value.snapshot.battery.firstOrNull { it.label == BatteryPresentation.CYCLES }
    private fun shown(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    private fun quiet() { repeat(20) { waitOnMainThread("some time", 200) { true }; compose.waitForIdle() } }
    private fun later(hours: Double) = app.getSharedPreferences("battery_cycles", 0).let { kept ->
        kept.edit().putLong("at", kept.getLong("at", 0) - (hours * 3_600_000).toLong()).putLong("tried", kept.getLong("tried", 0) - (hours * 3_600_000).toLong()).commit()
    }
    private fun comeBack() { activity.pause().stop(); activity.restart().start().resume(); quiet() }

    @Test fun fromThePermissionToTheCountAndOnceAnHourFromThen() {
        startShizuku(Service())
        open()
        waitFor("Shizuku is there") { model.state.value.shizuku.connection == ShizukuConnection.NEED_PERMISSION }
        quiet()
        assertEquals("nothing is read without permission", 0, service.reads)
        assertEquals("需要用 ADB 讀取", row()!!.shown)
        compose.onAllNodesWithText("授權並讀取").onFirst().performScrollTo().performClick()
        waitFor("the app asks for permission") { service.asked != 0 }
        service.allow()
        waitFor("the count") { row()?.value == "415 次" && !model.state.value.privilegedBusy }
        assertTrue("on the page as well", shown("415 次") && shown("透過 ADB 讀取 · "))
        assertEquals(1, service.reads)
        assertNull(model.state.value.privilegedError)

        comeBack()
        assertEquals("not again so soon", 1, service.reads)
        later(1.1); service.dump = "mSavedBatteryUsage: [41600]\n"
        comeBack()
        waitFor("read by itself after coming back") { row()?.value == "416 次" }
        quiet()
        assertEquals("and only once", 2, service.reads)
        assertNotNull(row()!!.readAtMs)
    }

    @Test fun aReportThatDoesNotComeIsNotTakenForAnAnswer() {
        startShizuku(Service(granted = true).apply { dump = null })
        open()
        waitFor("the failed read") { service.reads == 1 && model.state.value.privilegedError != null && !model.state.value.privilegedBusy }
        assertEquals("系統沒有交出完整的電池報告，請再試一次。", model.state.value.privilegedError)
        assertTrue(shown("系統沒有交出完整的電池報告，請再試一次。") && shown("需要用 ADB 讀取"))
        quiet(); comeBack()
        assertEquals("the page does not keep trying", 1, service.reads)
        activity.pause().stop().destroy()
        open(); quiet()
        assertEquals("nor does the app when it is opened again", 1, service.reads)
        service.dump = "level: 50\n"
        compose.onAllNodesWithText("用 ADB 讀取循環次數").onFirst().performScrollTo().performClick()
        waitFor("the answer") { service.reads == 2 && !model.state.value.privilegedBusy }
        assertNull(model.state.value.privilegedError)
        assertTrue("a whole report without the number is an answer", shown("已用 ADB 讀取，系統沒有提供循環次數。"))
    }

    @Test fun theEndOfTheLastReadDoesNotEndTheNextOne() {
        startShizuku(Service(granted = true).apply { slowToEnd = true })
        open()
        waitFor("the first read") { row()?.value == "415 次" && !model.state.value.privilegedBusy }
        service.dump = "mSavedBatteryUsage: [41600]\n"
        compose.onAllNodesWithText("重新用 ADB 讀取").onFirst().performScrollTo().performClick()
        waitFor("the second read") { !model.state.value.privilegedBusy && (row()?.value == "416 次" || model.state.value.privilegedError != null) }
        assertNull(model.state.value.privilegedError)
        assertEquals("416 次", row()?.value)
    }

    @Test fun theCountStaysWhenShizukuIsGoneAndOtherPagesReadNothing() {
        startShizuku(Service(granted = true, uid = 0))
        open(page = 0); quiet()
        assertEquals("only the battery page reads", 0, service.reads)
        activity.newIntent(Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_PAGE, ToolboxRoute(2, HardwareCategory.CPU).savedKey()))
        waitFor("read by itself") { row()?.value == "415 次" }
        assertTrue(row()!!.detail, row()!!.detail.startsWith("透過 Root 讀取 · "))
        Shizuku.onBinderReceived(null, app.packageName)
        waitFor("Shizuku is gone") { model.state.value.shizuku.connection == ShizukuConnection.NOT_RUNNING }
        quiet()
        assertEquals("415 次", row()!!.value)
    }

    private companion object { const val NAME = "moe.shizuku.server.IShizukuService" }
}
