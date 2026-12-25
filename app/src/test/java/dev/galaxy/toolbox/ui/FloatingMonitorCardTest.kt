package dev.galaxy.toolbox.ui

import android.Manifest
import android.app.ActivityManager
import android.app.Application
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.app.ActivityOptionsCompat
import dev.galaxy.toolbox.monitor.FloatingMonitorService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSettings

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class FloatingMonitorCardTest {
    @get:Rule val compose = createComposeRule()
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val asked = mutableListOf<Any?>()
    private var answer = false
    private val permissions = object : ActivityResultRegistryOwner {
        override val activityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                asked += input
                @Suppress("UNCHECKED_CAST") dispatchResult(requestCode, answer as O)
            }
        }
    }
    private fun show(overlays: Boolean, go: Boolean = false, language: AppLanguage = AppLanguage.ZH_TW) {
        ShadowSettings.setCanDrawOverlays(overlays)
        shadowOf(app.getSystemService(ActivityManager::class.java)).setIsLowRamDevice(go)
        compose.setContent {
            GalaxyBoxTheme(dark = false) {
                CompositionLocalProvider(LocalActivityResultRegistryOwner provides permissions, LocalAppLanguage provides language) {
                    Column { FloatingMonitorCard() }
                }
            }
        }
    }
    private fun started() = shadowOf(app).nextStartedService?.component?.className

    @Test fun itAsksForTheNotificationFirstAndStartsEvenAfterANo() {
        show(overlays = true)
        assertNull(started())
        compose.onNodeWithText("開啟浮動監控").performClick()
        compose.waitForIdle()
        assertEquals(listOf<Any?>(Manifest.permission.POST_NOTIFICATIONS), asked)
        assertEquals(FloatingMonitorService::class.java.name, started())
    }

    @Test fun itDoesNotAskAgainWhenNotificationsAreAllowed() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        show(overlays = true)
        compose.onNodeWithText("開啟浮動監控").performClick()
        compose.waitForIdle()
        assertTrue(asked.isEmpty())
        assertEquals(FloatingMonitorService::class.java.name, started())
    }

    @Test fun aGoPhoneIsNotSentToSettingsThatRefuse() {
        show(overlays = false, go = true)
        compose.onNodeWithText("這支手機是 Android Go 版，系統不允許浮動視窗；可以改用效能通知。").assertIsDisplayed()
        compose.onNodeWithText("允許顯示在其他 App 上層").assertDoesNotExist()
        compose.onNodeWithText("開啟浮動監控").assertDoesNotExist()
    }

    @Test fun aGoPhoneThatStillHasThePermissionCanUseIt() {
        show(overlays = true, go = true)
        compose.onNodeWithText("開啟浮動監控").assertIsDisplayed()
    }

    @Test fun otherPhonesStillGetTheWayToTheSettings() {
        show(overlays = false)
        compose.onNodeWithText("允許顯示在其他 App 上層").assertIsDisplayed()
        // Withdrawn after the card was drawn: an error, not a crash of the service.
        FloatingMonitorService.start(app)
        compose.onNodeWithText("無法開啟浮動監控。").assertIsDisplayed()
        assertNull(started())
        FloatingMonitorService.error.value = null
    }

    @Test @Config(sdk = [26]) fun android8GoStillAllowsTheWindow() {
        show(overlays = false, go = true)
        compose.onNodeWithText("允許顯示在其他 App 上層").assertIsDisplayed()
    }
}
