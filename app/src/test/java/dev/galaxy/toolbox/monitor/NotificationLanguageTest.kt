package dev.galaxy.toolbox.monitor

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Looper
import android.view.WindowManager
import dev.galaxy.toolbox.charging.ChargingNotification
import dev.galaxy.toolbox.charging.ChargingStatusService
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowSettings
import org.robolectric.shadows.ShadowWindowManagerImpl

/** Notifications that are already there get the words of a new language at once, not with the next reading or the next start. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NotificationLanguageTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val notifications get() = app.getSystemService(NotificationManager::class.java)
    private var controller: ServiceController<out Service>? = null

    @Before fun allowed() {
        speak("zh-TW")
        ShadowSettings.setCanDrawOverlays(true)
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }
    @After fun stop() {
        controller?.destroy()
        ChargingNotification.turnOffPreference(app)
        app.getSharedPreferences("display", 0).edit().clear().commit()
    }

    private fun speak(language: String) = app.getSharedPreferences("display", 0).edit().putString("language", language).commit()
    private fun started() = generateSequence { shadowOf(app).nextStartedService }.toList()

    private fun chinese(text: CharSequence?) = text!!.any { it in '\u4E00'..'\u9FFF' }
    /** Everything somebody can read: title, button and the name of the channel in the settings of the phone. */
    private fun words(id: Int): List<CharSequence?> = shadowOf(notifications).getNotification(id)!!.let {
        listOf(it.extras.getCharSequence(Notification.EXTRA_TITLE), it.actions.single().title, notifications.getNotificationChannel(it.channelId).name)
    }
    private fun waitForWords(id: Int, what: String, chinese: Boolean) {
        val end = System.nanoTime() + 3_000_000_000L
        while (shadowOf(notifications).getNotification(id) == null || words(id).any { chinese(it) != chinese }) {
            assertTrue("$what: ${shadowOf(notifications).getNotification(id)?.let { words(id) }}", System.nanoTime() < end)
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
    }

    /** The next readings are 5 or 60 seconds away, and no time passes on the clock of the test. */
    private inline fun <reified T : Service> speaksAtOnce(id: Int): T {
        val service = Robolectric.buildService(T::class.java).create().also { controller = it }.get()
        service.onStartCommand(Intent(), 0, 1)
        waitForWords(id, T::class.java.simpleName, chinese = true)
        started()
        speak("en")
        renewNotifications(app)
        val command = started().single()
        assertEquals(T::class.java.name, command.component?.className)
        assertNull(command.action)
        service.onStartCommand(command, 0, 2)
        waitForWords(id, T::class.java.simpleName, chinese = false)
        return service
    }

    @Test fun chargingNotificationFollows() {
        ChargingNotification.enable(app)
        speaksAtOnce<ChargingStatusService>(ChargingNotification.ID)
    }
    @Test fun performanceNotificationFollows() { speaksAtOnce<PerformanceNotificationService>(4612) }
    @Test fun floatingMonitorFollowsAndKeepsItsPanel() {
        val service = speaksAtOnce<FloatingMonitorService>(4611)
        assertEquals(1, Shadow.extract<ShadowWindowManagerImpl>(service.getSystemService(WindowManager::class.java)).views.size)
    }
    @Test fun nothingIsStartedForNotificationsThatAreNotShown() {
        renewNotifications(app)
        assertEquals(emptyList<Intent>(), started())
    }
}
