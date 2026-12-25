package dev.galaxy.toolbox.data

import android.bluetooth.BluetoothCodecConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.lang.reflect.InvocationTargetException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class A2dpCodecAccessTest {
    @Test
    fun selectableCapabilityExposesOnlyAdvertisedAudioParameters() {
        val capability = BluetoothCodecConfig.Builder()
            .setCodecType(BluetoothCodecConfig.SOURCE_CODEC_TYPE_SBC)
            .setSampleRate(
                BluetoothCodecConfig.SAMPLE_RATE_44100 or BluetoothCodecConfig.SAMPLE_RATE_48000,
            )
            .setBitsPerSample(BluetoothCodecConfig.BITS_PER_SAMPLE_16)
            .setChannelMode(BluetoothCodecConfig.CHANNEL_MODE_STEREO)
            .build()

        assertEquals(
            listOf(
                BluetoothCodecConfig.SAMPLE_RATE_44100 to "44.1 kHz",
                BluetoothCodecConfig.SAMPLE_RATE_48000 to "48 kHz",
            ),
            A2dpCodecAccess.sampleRateOptions(capability),
        )
        assertEquals(
            listOf(BluetoothCodecConfig.BITS_PER_SAMPLE_16 to "16 bit"),
            A2dpCodecAccess.bitDepthOptions(capability),
        )
        assertEquals(
            listOf(BluetoothCodecConfig.CHANNEL_MODE_STEREO to "立體聲"),
            A2dpCodecAccess.channelModeOptions(capability),
        )
    }

    @Test
    fun explicitPreferenceMustBeOneSupportedFlagAndNoneRemainsWildcard() {
        val flags = listOf(1 to "first", 2 to "second", 4 to "third")
        A2dpCodecAccess.validateExactChoice(0, 3, flags, "測試欄位")
        A2dpCodecAccess.validateExactChoice(1, 3, flags, "測試欄位")
        A2dpCodecAccess.validateExactChoice(2, 3, flags, "測試欄位")
        assertThrows(ExplainedFailure::class.java) {
            A2dpCodecAccess.validateExactChoice(4, 3, flags, "測試欄位")
        }
        assertThrows(ExplainedFailure::class.java) {
            A2dpCodecAccess.validateExactChoice(3, 3, flags, "測試欄位")
        }
    }

    @Test
    fun peopleReadOurWordsAndNeverThoseOfTheSystem() {
        assertEquals("耳機的可選編碼已變更，請重新整理後再選",
            A2dpCodecAccess.failureMessage(ExplainedFailure("耳機的可選編碼已變更，請重新整理後再選")))
        val fromTheSystem = listOf(
            IllegalArgumentException("codecConfig cannot be null"),
            IllegalStateException("A2dp proxy is dead"),
            SecurityException("Need BLUETOOTH_PRIVILEGED for uid 10123"),
            SecurityException("BLUETOOTH_CONNECT is missing"),
            NoSuchMethodException("setCodecConfigPreference"),
            UnsupportedOperationException("not on this build"),
            java.io.IOException("Broken pipe"),
            NullPointerException(),
        )
        for (error in fromTheSystem) for (thrown in listOf(error, InvocationTargetException(error))) {
            val message = A2dpCodecAccess.failureMessage(thrown)
            assertTrue(message, message.isNotBlank())
            assertFalse(message, error.javaClass.simpleName in message)
            error.message?.let { assertFalse(message, it in message) }
        }
        assertEquals("無法讀取或切換藍牙編碼，請重新連接耳機後再試一次。",
            A2dpCodecAccess.failureMessage(java.io.IOException("Broken pipe")))
    }
}
