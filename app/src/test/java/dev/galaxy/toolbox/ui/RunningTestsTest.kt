package dev.galaxy.toolbox.ui

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.location.GnssStatus
import android.location.Location
import android.location.LocationManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioRecord
import android.nfc.NfcAdapter
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.Vibrator
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import dev.galaxy.toolbox.ui.PhonePage.Companion.PHONE
import dev.galaxy.toolbox.ui.PhonePage.Companion.WIDE_FOLDABLE_INSIDE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.AudioDeviceInfoBuilder
import org.robolectric.shadows.SensorEventBuilder
import org.robolectric.shadows.ShadowAudioRecord
import org.robolectric.shadows.ShadowNfcAdapter
import org.robolectric.shadows.ShadowSensor
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration
import java.util.concurrent.atomic.AtomicInteger

/**
 * What a test measures goes on after folding, turning and resizing, also when the phone hides the app for a moment meanwhile.
 * It ends when the person goes elsewhere.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class RunningTestsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val phone by lazy { PhonePage(rule) }
    private val app: Application get() = RuntimeEnvironment.getApplication()

    private fun show(content: @Composable () -> Unit) = phone.show { Column(Modifier.verticalScroll(rememberScrollState())) { content() } }
    private fun text(text: String) = rule.onNodeWithText(text)
    private fun press(text: String) { text(text).performScrollTo().performClick(); rule.waitForIdle() }

    private fun sensor(type: Int): Sensor = ShadowSensor.newInstance(type).also { shadowOf(app.getSystemService(SensorManager::class.java)).addSensor(it) }
    private val sensorListeners get() = shadowOf(app.getSystemService(SensorManager::class.java)).listeners.size
    private fun send(sensor: Sensor, value: Float) {
        ShadowSystemClock.advanceBy(Duration.ofSeconds(1))
        rule.runOnUiThread { shadowOf(app.getSystemService(SensorManager::class.java))
            .sendSensorEventToListeners(SensorEventBuilder.newBuilder().setSensor(sensor).setValues(floatArrayOf(value)).build()) }
        rule.waitForIdle()
    }

    @Test fun airPressure() {
        val sensor = sensor(Sensor.TYPE_PRESSURE)
        show { PressureObservation() }
        press("開始")
        send(sensor, 1013.2f); send(sensor, 1012.1f)
        phone.everyWay(WIDE_FOLDABLE_INSIDE) { place ->
            assertEquals(place, 1, sensorListeners)
            text("1012.10 hPa").assertExists(place)
        }
        send(sensor, 1011f)
        text("相對基準 -2.20 hPa · 最近讀值範圍 2.20 hPa").assertExists()
        phone.leave(3)
        assertEquals("nothing is measured out of sight", 0, sensorListeners)
        phone.comeBack()
        assertEquals(1, sensorListeners)
        phone.leave()
        assertEquals(0, sensorListeners)
        phone.comeBack()
        assertEquals("only the person starts it again", 0, sensorListeners)
        text("1011.00 hPa").assertExists()
        text("繼續").assertExists()
    }

    private val locations get() = shadowOf(app.getSystemService(LocationManager::class.java))
    private val gpsListeners get() = locations.getLocationUpdateListeners(LocationManager.GPS_PROVIDER).size
    private fun allowLocation() {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        locations.setProviderEnabled(LocationManager.GPS_PROVIDER, true)
    }

    @Test fun satellites() {
        allowLocation()
        show { GnssTool() }
        press("開始 GPS 讀取")
        rule.runOnUiThread { locations.simulateGnssStatus(GnssStatus.Builder()
            .addSatellite(GnssStatus.CONSTELLATION_GPS, 7, 38.5f, 40f, 90f, true, true, true, false, 0f, false, 0f).build()) }
        rule.waitForIdle()
        phone.everyWay(WIDE_FOLDABLE_INSIDE) { place ->
            text("停止 GPS 讀取").assertExists(place)
            text("GPS · SVID 7").assertExists(place)
            assertEquals(place, 1, gpsListeners)
        }
        phone.leave(3)
        assertEquals(0, gpsListeners)
        phone.comeBack()
        assertEquals(1, gpsListeners)
        phone.leave()
        phone.comeBack()
        assertEquals(0, gpsListeners)
        text("開始 GPS 讀取").assertExists()
    }

    @Test fun positionReading() {
        allowLocation()
        show { LocationAccuracyTest() }
        press("開始定位（最多 20 秒）")
        phone.everyWay(WIDE_FOLDABLE_INSIDE) { place ->
            text("停止定位").assertExists(place)
            assertEquals(place, 1, gpsListeners)
        }
        phone.leave(3)
        assertEquals(0, gpsListeners)
        phone.comeBack()
        assertEquals(1, gpsListeners)
        rule.runOnUiThread { locations.simulateLocation(Location(LocationManager.GPS_PROVIDER).apply {
            accuracy = 4.2f; time = System.currentTimeMillis(); elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos() }) }
        rule.waitForIdle()
        phone.everyWay(PHONE) { place ->
            text("系統估計水平誤差 ± 4.2 m").assertExists(place)
            assertEquals(place, 1, gpsListeners)
        }
        phone.leave()
        phone.comeBack()
        assertEquals(0, gpsListeners)
        text("開始定位（最多 20 秒）").assertExists()
        text("系統估計水平誤差 ± 4.2 m").assertExists()
    }

    @Test fun withoutAPositionTheWayToTheSettingsIsOffered() {
        allowLocation()
        show { LocationAccuracyTest() }
        press("開始定位（最多 20 秒）")
        rule.mainClock.advanceTimeBy(21_000)
        text("時段內未取得定位，請確認定位設定或移至訊號較佳處。").assertExists()
        press("開啟定位設定")
        assertEquals(Settings.ACTION_LOCATION_SOURCE_SETTINGS, shadowOf(app).nextStartedActivity.action)
        // Left before the time was over: nothing has been missed.
        press("開始定位（最多 20 秒）")
        phone.leave()
        rule.mainClock.advanceTimeBy(21_000)
        phone.comeBack()
        text("按開始後取得定位回報；不顯示或保存座標。").assertExists()
        text("開啟定位設定").assertDoesNotExist()
    }

    @Test fun nfcNoticesTheSwitchAndKeepsWaitingAfterFolding() {
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_NFC, true)
        ShadowNfcAdapter.setNfcHardwareExists(true)
        val adapter = NfcAdapter.getDefaultAdapter(app)
        val nfc = shadowOf(adapter)
        fun switch(on: Boolean) {
            nfc.setEnabled(on)
            app.sendBroadcast(Intent(NfcAdapter.ACTION_ADAPTER_STATE_CHANGED))
            rule.waitForIdle()
        }
        nfc.setEnabled(false)
        show { NfcTest() }
        text("NFC 尚未開啟，請先到設定開啟再回來檢查。").assertExists()
        press("開啟 NFC 設定")
        assertEquals(Settings.ACTION_NFC_SETTINGS, shadowOf(app).nextStartedActivity.action)
        switch(true)
        press("開始 NFC 檢查")
        assertTrue(nfc.isInReaderMode)
        phone.everyWay(WIDE_FOLDABLE_INSIDE) { place ->
            text("等待 NFC 標籤…").assertExists(place)
            assertTrue(place, nfc.isInReaderMode)
        }
        switch(false)
        text("開啟 NFC 設定").assertExists()
        switch(true)
        assertTrue("goes on when NFC is back", nfc.isInReaderMode)
        phone.leave(3)
        assertFalse(nfc.isInReaderMode)
        phone.comeBack()
        assertTrue(nfc.isInReaderMode)
        phone.leave()
        assertFalse(nfc.isInReaderMode)
        phone.comeBack()
        text("開始 NFC 檢查").assertExists()
        assertFalse(nfc.isInReaderMode)
    }

    @Test fun microphone() {
        val reads = AtomicInteger()
        ShadowAudioRecord.setSourceProvider { object : ShadowAudioRecord.AudioRecordSource {
            override fun readInShortArray(audioData: ShortArray, offset: Int, size: Int, blocking: Boolean): Int { reads.incrementAndGet(); return size }
        } }
        fun waitForSound() {
            val before = reads.get()
            rule.waitUntil(10_000) { rule.onAllNodes(hasText("數位靜音（−∞ dBFS）")).fetchSemanticsNodes().isNotEmpty() && reads.get() > before + 1 }
        }
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        show { MicrophoneTest() }
        press("開始麥克風檢查")
        waitForSound()
        phone.everyWay(WIDE_FOLDABLE_INSIDE) { place ->
            text("停止麥克風檢查").assertExists(place)
            waitForSound()
            text("開始後對手機說話，觀察訊號幅度變化。音訊不存檔。").assertExists(place)
        }
        for (seconds in listOf(3L, 60L)) {
            phone.leave(seconds)
            Thread.sleep(300)
            val before = reads.get()
            Thread.sleep(400)
            assertEquals("nothing is recorded in the background", before, reads.get())
            phone.comeBack()
            text("開始後對手機說話，觀察訊號幅度變化。音訊不存檔。").assertExists()
            if (seconds < 10) {
                text("停止麥克風檢查").assertExists()
                waitForSound()
            } else {
                text("開始麥克風檢查").assertExists()
                assertEquals(before, reads.get())
            }
        }
    }

    @Test fun speakerSaysBeforehandWhenNothingCouldBeHeard() {
        show { SpeakerTest() }
        val audio = shadowOf(rule.activity.getSystemService(AudioManager::class.java))
        fun later() { rule.mainClock.advanceTimeBy(1000); rule.waitForIdle() }
        fun outputs(vararg types: Int) { audio.setOutputDevices(types.map { AudioDeviceInfoBuilder.newBuilder().setType(it).build() }); later() }
        val silent = "媒體音量是 0，聽不到測試音。請先調高媒體音量。"
        val headphones = "偵測到耳機或藍牙音訊裝置，請先取下或中斷連線，再測試手機喇叭。"
        audio.setStreamVolume(0); later()
        text(silent).assertExists()
        text("播放 左聲道").assertIsNotEnabled()
        audio.setStreamVolume(7); later()
        text(silent).assertDoesNotExist()
        rule.onNodeWithText("目前媒體音量 7／", substring = true).assertExists()
        text("播放 左聲道").assertIsEnabled()
        audio.setIsStreamMute(AudioManager.STREAM_MUSIC, true); later()
        text(silent).assertExists()
        audio.setIsStreamMute(AudioManager.STREAM_MUSIC, false)
        outputs(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BLUETOOTH_SCO)
        text(headphones).assertDoesNotExist()
        outputs(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_WIRED_HEADSET)
        text(headphones).assertExists()
    }

    @Test fun vibrationIsMarkedAsATestOfTheMotorAndEndsWithThePage() {
        show { HapticMotorCard() }
        val vibrator = shadowOf(app.getSystemService(Vibrator::class.java))
        press("頂滿 1 秒")
        assertEquals(VibrationAttributes.createForUsage(VibrationAttributes.USAGE_HARDWARE_FEEDBACK), vibrator.vibrationAttributesFromLastVibration)
        assertTrue(vibrator.isVibrating)
        text("已送出震動指令；實際力度可能受系統限制。").assertExists()
        phone.everyWay(WIDE_FOLDABLE_INSIDE) { place -> assertTrue("$place: folding does not end it", vibrator.isVibrating) }
        phone.leave(0)
        assertFalse(vibrator.isVibrating)
        phone.comeBack()
        press("頂滿 1 秒")
        assertTrue(vibrator.isVibrating)
        phone.show {}
        assertFalse("closed with the page", vibrator.isVibrating)
    }

    @Test @Config(sdk = [26]) fun olderPhonesVibrateToo() {
        show { HapticMotorCard() }
        press("頂滿 1 秒")
        assertTrue(shadowOf(app.getSystemService(Vibrator::class.java)).isVibrating)
        text("已送出震動指令；實際力度可能受系統限制。").assertExists()
    }
}
