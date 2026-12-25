package dev.galaxy.toolbox.ui

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.hardware.Sensor
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.SystemClock
import android.view.View
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityOptionsCompat
import dev.galaxy.toolbox.ToolboxState
import dev.galaxy.toolbox.data.DeviceTestRecord
import dev.galaxy.toolbox.data.TemperatureClassifier
import dev.galaxy.toolbox.data.TemperatureConversion
import dev.galaxy.toolbox.data.TemperatureFileResult
import dev.galaxy.toolbox.data.TestVerdict
import dev.galaxy.toolbox.diagnostics.DeviceTest
import dev.galaxy.toolbox.model.*
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import org.robolectric.shadows.ShadowSensor

/** A failure looks like one, says what to do next, and never quotes the system. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FailureNoticesTest {
    @get:Rule val rule = createComposeRule()
    private val app = RuntimeEnvironment.getApplication()
    private val now = 1_798_000_000_000L
    private var error = Color.Unspecified
    private var view: View? = null

    private fun show(dark: Boolean = false, content: @Composable () -> Unit) = rule.setContent {
        GalaxyBoxTheme(dark) {
            val current = LocalView.current; val color = GalaxyPalette.error
            SideEffect { view = current; error = color }
            Box(Modifier.fillMaxSize()) { GalaxyBackdrop(); content() }
        }
    }
    private fun showItems(dark: Boolean = false, items: LazyListScope.() -> Unit) = show(dark) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = items)
    }
    private fun color(text: String): Color {
        val layouts = mutableListOf<TextLayoutResult>()
        rule.onNodeWithText(text).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.single().layoutInput.style.color
    }
    private fun picture(name: String, from: View? = null) {
        val bitmap = rule.runOnIdle { val v = from ?: view!!; Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) } }
        val file = File("build/reports/visual-checks/$name.png")
        file.parentFile?.mkdirs(); file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun sensor(name: String, raw: String?, status: TemperatureReadStatus = TemperatureReadStatus.OK, metadata: Map<String, String> = emptyMap()): TemperatureReading {
        val path = "/sys/class/thermal/thermal_zone${name.length}/temp"
        val result = TemperatureClassifier().classify(name, path, TemperatureSource.THERMAL, TemperatureUnit.MILLI_C,
            mapOf("SoC manufacturer" to "Qualcomm"), "SM-S9480")
        return TemperatureConversion.observation(TemperatureDescriptor(name, name, path, TemperatureSource.THERMAL, result.unit, result.classification, metadata),
            TemperatureFileResult(raw, status, if (status == TemperatureReadStatus.OK) "" else "errno=13"), now)
    }

    @Test fun aPageSaysThatItsRowsAreNotTheLatest() {
        val row = Reading("目前網路", "Wi-Fi", "ConnectivityManager", "", HardwareCategory.NETWORK, "目前連線")
        var state by mutableStateOf(ToolboxState(hardware = listOf(row), hardwareLoadedAtMs = now, outdated = setOf(HardwareCategory.NETWORK)))
        var category by mutableStateOf(HardwareCategory.NETWORK)
        showItems { hardwareItems(state, category, {}, {}, categoryTabs = PinnedRow("tabs", PageScroll()) {}) }
        rule.onNodeWithText("更新失敗，顯示的是上次資料。").assertIsDisplayed()
        assertEquals(error, color("更新失敗，顯示的是上次資料。"))
        rule.onNodeWithText("Wi-Fi", substring = true).assertIsDisplayed()
        picture("hw-page-outdated")

        rule.runOnIdle { category = HardwareCategory.DEVICE }
        rule.onNodeWithText("更新失敗，顯示的是上次資料。").assertDoesNotExist()

        rule.runOnIdle { category = HardwareCategory.NETWORK; state = state.copy(hardware = emptyList()) }
        rule.onNodeWithText("讀取失敗，請重試。").assertIsDisplayed()
        rule.onNodeWithText("此分類目前沒有系統可讀的資料。").assertDoesNotExist()
        rule.runOnIdle { state = state.copy(outdated = emptySet()) }
        rule.onNodeWithText("讀取失敗，請重試。").assertDoesNotExist()
        rule.onNodeWithText("此分類目前沒有系統可讀的資料。").assertIsDisplayed()
    }

    @Test fun aTemperatureThatIsOnlyAClueSaysSo() {
        val clue = sensor("video", "41000")
        var readings by mutableStateOf(listOf(clue))
        showItems { item { TemperatureSummaryCard(ToolboxState(temperatures = readings, temperatureNowMs = now)) } }
        rule.onNodeWithText("推測 · 低可信度").assertIsDisplayed()
        picture("hw-soc-clue")
        rule.runOnIdle { readings = listOf(clue, sensor("soc-therm", "38000")) }
        rule.onNodeWithText("推測 · 低可信度").assertDoesNotExist()
        rule.onNodeWithText("38.0 °C").assertIsDisplayed()
        rule.onNodeWithText("41.0 °C").assertDoesNotExist()
    }

    @Test fun theDetailsOfASensorHaveDatesInsteadOfNumbersAndNoErrorCodes() {
        val denied = sensor("cpu-therm", null, TemperatureReadStatus.PERMISSION_DENIED, mapOf(TemperatureDescriptor.DISCOVERED_AT to "$now", "type" to "cpu-therm"))
        show { TemperatureDetailSheet(denied, emptyList(), now) {} }
        rule.onNodeWithText("探索時間").performScrollTo().assertIsDisplayed()
        rule.onAllNodesWithText(temperatureDate(now, AppLanguage.ZH_TW)).onFirst().assertExists()
        rule.onAllNodesWithText("系統不允許讀取").assertCountEquals(2) // In place of the value, and as the status without an addition.
        for (internal in listOf("epoch", "$now", "errno")) rule.onAllNodesWithText(internal, substring = true).assertCountEquals(0)
        picture("hw-sensor-details", ShadowDialog.getLatestDialog()?.window?.decorView)
    }

    private fun press(text: String) { rule.onNodeWithText(text).performClick(); rule.waitForIdle() }

    @Test fun notificationSettingsThatDoNotOpenAreAFailureAndARefusalIsNot() {
        val refusing = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                    dispatchResult(requestCode, Activity.RESULT_CANCELED, null)
                }
            }
        }
        show {
            val activity = LocalContext.current
            val closed = object : ContextWrapper(activity) { override fun startActivity(intent: Intent?) = throw ActivityNotFoundException() }
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides refusing, LocalContext provides closed) { ChargingNotificationCard() }
        }
        press("開啟充電通知")
        assertNotEquals(error, color("通知未允許，可到通知設定開啟。"))
        press("開啟通知設定")
        assertEquals(error, color("無法開啟通知設定"))
        press("開啟充電通知")
        assertNotEquals("the refusal took the place of the failure", error, color("通知未允許，可到通知設定開啟。"))
    }

    @Test fun aSensorThatRefusesIsAFailure() {
        val sensors = shadowOf(app.getSystemService(SensorManager::class.java))
        sensors.addSensor(ShadowSensor.newInstance(Sensor.TYPE_PRESSURE)); sensors.setForceListenersToFail(true)
        show { Column { PressureObservation() } }
        assertNotEquals(error, color("按開始後觀察氣壓讀值。"))
        press("開始")
        assertEquals(error, color("感測器暫時無法提供讀值"))
        sensors.setForceListenersToFail(false)
        press("暫停")
        assertNotEquals(error, color("已暫停讀取"))
        press("開始")
        assertNotEquals(error, color("等待感測器回報…"))
    }

    private val locations get() = shadowOf(app.getSystemService(LocationManager::class.java))
    private fun allowLocation(gps: Boolean) {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        locations.setProviderEnabled(LocationManager.NETWORK_PROVIDER, false)
        locations.setProviderEnabled(LocationManager.GPS_PROVIDER, gps)
    }

    @Test fun gpsThatDoesNotStartIsAFailureAndWaitingIsNot() {
        allowLocation(gps = false)
        show { Column { GnssTool() } }
        press("開始 GPS 讀取")
        assertEquals(error, color("無法啟動 GPS，請確認系統定位已開啟。"))
        locations.setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        press("開始 GPS 讀取")
        assertNotEquals(error, color("等待衛星回報，可移至開闊處。"))
    }

    @Test fun aPositionThatIsNotFoundIsAFailureAndWaitingIsNot() {
        allowLocation(gps = false)
        show { Column { LocationAccuracyTest() } }
        assertNotEquals(error, color("按開始後取得定位回報；不顯示或保存座標。"))
        press("開始定位（最多 20 秒）")
        assertEquals(error, color("沒有可用的定位來源；可檢查定位開關與精確定位授權。"))
        locations.setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        press("開始定位（最多 20 秒）")
        assertNotEquals(error, color("等待系統定位…"))
        rule.mainClock.advanceTimeBy(21_000)
        assertEquals(error, color("時段內未取得定位，請確認定位設定或移至訊號較佳處。"))
        press("開始定位（最多 20 秒）")
        rule.runOnUiThread { locations.simulateLocation(Location(LocationManager.GPS_PROVIDER).apply {
            accuracy = 4.2f; time = System.currentTimeMillis(); elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos() }) }
        assertNotEquals(error, color("已取得系統定位回報"))
    }

    @Test fun aRefusedWifiScanIsAFailureAndAnAcceptedOneIsNot() {
        allowLocation(gps = true)
        val wifi = shadowOf(app.getSystemService(WifiManager::class.java)); wifi.setStartScanSucceeds(false)
        show { Column { WifiScanTool() } }
        press("掃描附近 Wi-Fi")
        assertEquals(error, color("系統未接受掃描，顯示上次可用結果。"))
        assertNotEquals("the list below is only empty", error, color("沒有可顯示的掃描結果。"))
        wifi.setStartScanSucceeds(true)
        fun finish(updated: Boolean) {
            rule.mainClock.autoAdvance = false
            rule.onNodeWithText("掃描附近 Wi-Fi").performClick()
            app.sendBroadcast(Intent(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION).putExtra(WifiManager.EXTRA_RESULTS_UPDATED, updated))
            rule.mainClock.autoAdvance = true
            rule.waitForIdle()
        }
        finish(updated = true)
        assertNotEquals(error, color("已收到系統掃描結果。"))
        finish(updated = false)
        assertEquals("nothing new came of it", error, color("掃描未更新，顯示上次可用結果。"))
    }

    /** A phone whose page for choosing a place is missing or has been switched off. */
    private val noFiles = object : ActivityResultRegistryOwner {
        override val activityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                throw ActivityNotFoundException()
            }
        }
    }

    @Test fun everyExportSaysInRedThatNoAppCanSaveFiles() {
        val record = DeviceTestRecord(DeviceTest.KEYS, TestVerdict.NORMAL, now, "SM-S948B", "0.7.7")
        fun export(button: String, page: @Composable () -> Unit) = button to page
        val exports = listOf(
            export("匯出成文字檔") { DeviceTestResultCard(listOf(record)) {} },
            export("匯出裝置報告") { DeviceReportExport(ToolboxState(hardwareLoadedAtMs = now)) },
            export("匯出溫度診斷") { InfoCard("匯出") { TemperatureExport(ToolboxState(temperatures = listOf(sensor("cpu-therm", "41000")), temperatureNowMs = now)) } },
            export("儲存測試圖 PNG") { FilmAssistant {} })
        var page by mutableStateOf(exports.first().second)
        show { CompositionLocalProvider(LocalActivityResultRegistryOwner provides noFiles) { key(page) { Box(Modifier.padding(16.dp)) { page() } } } }
        for ((button, export) in exports) {
            rule.runOnIdle { page = export }
            rule.onNodeWithText(button).run { if (button == "儲存測試圖 PNG") performScrollTo() else this }.performClick()
            rule.onNodeWithText("這台手機沒有可以儲存檔案的 App。").assertExists(button)
            assertEquals(button, error, color("這台手機沒有可以儲存檔案的 App。"))
        }
    }

    @Test fun aFailedExportOfTheTestRecordIsRed() {
        val uri = Uri.parse("content://documents/tests.txt")
        val files = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                    dispatchResult(requestCode, Activity.RESULT_OK, Intent().setData(uri))
                }
            }
        }
        shadowOf(app.contentResolver).registerOutputStream(uri, object : OutputStream() { override fun write(b: Int) = throw IOException("EACCES") })
        show { CompositionLocalProvider(LocalActivityResultRegistryOwner provides files) {
            DeviceTestResultCard(listOf(DeviceTestRecord(DeviceTest.KEYS, TestVerdict.NORMAL, now, "SM-S948B", "0.7.7"))) {}
        } }
        fun await(text: String) = rule.waitUntil(20_000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("匯出成文字檔").performClick()
        await("匯出失敗；請選擇另一個儲存位置後重試。")
        assertEquals(error, color("匯出失敗；請選擇另一個儲存位置後重試。"))
        shadowOf(app.contentResolver).registerOutputStream(uri, ByteArrayOutputStream())
        rule.onNodeWithText("匯出成文字檔").performClick()
        await("已儲存至你選取的位置。")
        assertNotEquals(error, color("已儲存至你選取的位置。"))
    }

    @Test fun anOpenGroupWithoutSensorsSaysWhetherTheyWereRead() {
        var state by mutableStateOf(ToolboxState(temperatureNowMs = now))
        val group = TemperatureSections.build(emptyList(), now).first()
        showItems { temperatureItems(state, listOf(group.id), {}, {}, {}) }
        fun shows(text: String) {
            rule.onNode(hasScrollToKeyAction()).performScrollToKey("temperature-empty-${group.id}")
            rule.onAllNodesWithText(text).onLast().assertIsDisplayed()
        }
        shows("讀取中…")
        rule.runOnIdle { state = state.copy(temperatureSourcesRead = true) }
        shows("這一類目前沒有測點")
    }

    @Test fun aFailedExportIsRedAndTheNextOneReplacesIt() {
        val uri = Uri.parse("content://documents/temperature.json")
        val files = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                    dispatchResult(requestCode, Activity.RESULT_OK, Intent().setData(uri))
                }
            }
        }
        val denied = sensor("cpu-therm", null, TemperatureReadStatus.PERMISSION_DENIED)
        shadowOf(app.contentResolver).registerOutputStream(uri, object : OutputStream() {
            override fun write(b: Int) = throw IOException("write failed: EACCES (Permission denied)")
        })
        show { CompositionLocalProvider(LocalActivityResultRegistryOwner provides files) {
            Box(Modifier.padding(16.dp)) { InfoCard("匯出") { TemperatureExport(ToolboxState(temperatures = listOf(denied), temperatureNowMs = now)) } }
        } }
        fun await(text: String) = rule.waitUntil(20_000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("匯出溫度診斷").performClick()
        await("匯出失敗；請選擇另一個儲存位置後重試。")
        assertEquals(error, color("匯出失敗；請選擇另一個儲存位置後重試。"))
        rule.onAllNodesWithText("EACCES", substring = true).assertCountEquals(0)
        picture("hw-export-failed")

        val written = ByteArrayOutputStream()
        shadowOf(app.contentResolver).registerOutputStream(uri, written)
        rule.onNodeWithText("匯出溫度診斷").performClick()
        await("已匯出 1 個來源；僅儲存至你選取的位置。")
        assertNotEquals(error, color("已匯出 1 個來源；僅儲存至你選取的位置。"))
        rule.onNodeWithText("匯出失敗；請選擇另一個儲存位置後重試。").assertDoesNotExist()
        val sensor = JSONObject(written.toString("UTF-8")).getJSONArray("sensors").getJSONObject(0)
        assertEquals("the report keeps what the system called it", "errno=13", sensor.getString("statusDetail"))
    }
}
