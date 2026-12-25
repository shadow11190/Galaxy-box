package dev.galaxy.toolbox.ui

import android.Manifest
import android.location.LocationManager
import android.os.Looper
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Before Android 11 the system calls onProviderEnabled and onProviderDisabled on every listener, and they have no default there. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 34])
class LocationSwitchedOffTest {
    @get:Rule val rule = createComposeRule()

    @Test fun accuracyTestSurvives() = switchWhileReading("開始定位（最多 20 秒）") { LocationAccuracyTest() }

    @Test fun satelliteToolSurvives() = switchWhileReading("開始 GPS 讀取") { GnssTool() }

    private fun switchWhileReading(start: String, content: @Composable () -> Unit) {
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        val manager = shadowOf(app.getSystemService(LocationManager::class.java))
        manager.setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        rule.setContent { GalaxyBoxTheme(false) { Column { content() } } }
        rule.onNodeWithText(start).performClick()
        rule.waitForIdle()
        assertEquals("the tool is reading", 1, manager.getLocationUpdateListeners(LocationManager.GPS_PROVIDER).size)
        for (enabled in listOf(false, true)) {
            manager.setProviderEnabled(LocationManager.GPS_PROVIDER, enabled)
            shadowOf(Looper.getMainLooper()).idle()
        }
    }
}
