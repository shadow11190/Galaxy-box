package dev.galaxy.toolbox.monitor

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.os.PowerManager
import android.util.Size
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import dev.galaxy.toolbox.MainActivity
import dev.galaxy.toolbox.R
import dev.galaxy.toolbox.charging.ChargingNotification
import dev.galaxy.toolbox.charging.ChargingStatusService
import dev.galaxy.toolbox.connectCharger
import dev.galaxy.toolbox.waitOnMainThread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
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
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowSettings
import org.robolectric.shadows.ShadowWindowManagerImpl
import java.io.File
import java.time.Duration

/** The three monitors that go on while other apps are open. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MonitorServicesTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val notifications get() = app.getSystemService(NotificationManager::class.java)
    private var controller: ServiceController<out Service>? = null

    @Before fun openedByTheUser() {
        app.getSharedPreferences("display", 0).edit().putString("language", "zh-TW").commit()
        ShadowSettings.setCanDrawOverlays(true)
        app.connectCharger()
    }
    @After fun stop() { controller?.destroy() }

    private inline fun <reified T : Service> start(): T {
        val created = Robolectric.buildService(T::class.java).create()
        controller = created
        created.get().onStartCommand(Intent(), 0, 1)
        return created.get()
    }
    private fun <T : Service> T.notification(): Notification = shadowOf(this).lastForegroundNotification
    private fun PendingIntent.target(): Intent = shadowOf(this).savedIntent
    private fun screen(on: Boolean) {
        shadowOf(app.getSystemService(PowerManager::class.java)).turnScreenOn(on)
        app.sendBroadcast(Intent(if (on) Intent.ACTION_SCREEN_ON else Intent.ACTION_SCREEN_OFF))
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test fun bothSayThatTheyAreReadingUntilTheFirstReading() {
        assertEquals("讀取中…", start<PerformanceNotificationService>().notification().extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        controller?.destroy()
        val panel = panels(start<FloatingMonitorService>()).single()
        assertEquals("讀取中…", panel.findViewById<TextView>(R.id.monitor_text).text.toString())
    }

    @Test fun aSwipeEndsThePerformanceNotification() {
        val service = start<PerformanceNotificationService>()
        waitOnMainThread("first reading") { shadowOf(notifications).getNotification(PerformanceNotificationService.ID)?.extras
            ?.getCharSequence(Notification.EXTRA_TEXT)?.contains("CPU") == true }
        for (shown in listOf(service.notification(), shadowOf(notifications).getNotification(PerformanceNotificationService.ID))) {
            assertEquals(PerformanceNotificationService.STOP, shown.deleteIntent?.target()?.action)
            assertEquals(R.drawable.ic_performance_status, shown.smallIcon.resId)
        }
        service.onStartCommand(service.notification().deleteIntent!!.target(), 0, 2)
        assertTrue(shadowOf(service).isStoppedBySelf)
    }

    @Test fun aTapBringsTheOpenAppBackInsteadOfASecondOne() {
        val performance = start<PerformanceNotificationService>().notification()
        controller?.destroy()
        val floating = start<FloatingMonitorService>().notification()
        assertEquals(R.drawable.ic_floating_monitor, floating.smallIcon.resId)
        for (notification in listOf(performance, floating)) {
            val open = notification.contentIntent.target()
            assertEquals(MainActivity::class.java.name, open.component?.className)
            val wanted = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            assertEquals(wanted, open.flags and wanted)
        }
    }

    private fun restsWhileTheScreenIsOff(id: Int, what: String) {
        waitOnMainThread("$what: first reading") { shadowOf(notifications).getNotification(id) != null }
        screen(on = false)
        // What was being read when the screen went off may still arrive.
        repeat(20) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(10) }
        notifications.cancel(id)
        repeat(40) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(10)); Thread.sleep(5) }
        assertNull("$what: nothing is read or shown while the screen is off", shadowOf(notifications).getNotification(id))
        screen(on = true)
        // No time passes on the clock of the test here, so this is the reading that the screen itself asked for.
        waitOnMainThread("$what: read again at once", stepMs = 0) { shadowOf(notifications).getNotification(id) != null }
    }

    @Test fun thePerformanceNotificationRestsAndWakesWithTheScreen() {
        start<PerformanceNotificationService>()
        restsWhileTheScreenIsOff(PerformanceNotificationService.ID, "performance")
    }

    @Test fun theChargingNotificationRestsAndWakesWithTheScreen() {
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        ChargingNotification.enable(app)
        assertTrue(ChargingNotification.enabled(app))
        start<ChargingStatusService>()
        restsWhileTheScreenIsOff(ChargingNotification.ID, "charging")
        ChargingNotification.turnOffPreference(app)
    }

    // --- The floating panel ---

    private fun panels(service: FloatingMonitorService): List<View> =
        Shadow.extract<ShadowWindowManagerImpl>(service.getSystemService(WindowManager::class.java)).views
    private val View.place get() = layoutParams as WindowManager.LayoutParams
    private val View.size get() = Size(maxOf(width, measuredWidth), maxOf(height, measuredHeight))
    private fun View.touch(action: Int, x: Int, y: Int) = MotionEvent.obtain(0, 0, action, x.toFloat(), y.toFloat(), 0).let {
        dispatchTouchEvent(it); it.recycle()
    }
    private fun View.drag(dx: Int, dy: Int) {
        // On the text, not on the button.
        touch(MotionEvent.ACTION_DOWN, 40, 40)
        touch(MotionEvent.ACTION_MOVE, 40 + dx, 40 + dy)
        touch(MotionEvent.ACTION_UP, 40 + dx, 40 + dy)
        shadowOf(Looper.getMainLooper()).idle()
    }
    private fun FloatingMonitorService.showOn(qualifiers: String) {
        RuntimeEnvironment.setQualifiers(qualifiers)
        onConfigurationChanged(resources.configuration)
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test fun thePanelHasItsOwnButtonToStop() {
        val service = start<FloatingMonitorService>()
        shadowOf(Looper.getMainLooper()).idle()
        val panel = panels(service).single()
        val button = panel.findViewById<View>(R.id.monitor_close)
        val least = (48 * service.resources.displayMetrics.density).toInt()
        assertTrue("${button.width} x ${button.height}", button.width >= least && button.height >= least)
        assertEquals("停止浮動監控", button.contentDescription)
        app.getSharedPreferences("display", 0).edit().putString("language", "en").commit()
        service.onStartCommand(null, 0, 2)
        assertEquals("Stop floating monitor", button.contentDescription)
        assertTrue(FloatingMonitorService.running.value)
        button.performClick()
        assertTrue(shadowOf(service).isStoppedBySelf)
        controller?.destroy(); controller = null
        assertTrue(panels(service).isEmpty())
        assertFalse(FloatingMonitorService.running.value)
    }

    @Test fun thePanelStaysOnTheScreenAndOnItsSide() {
        RuntimeEnvironment.setQualifiers("w860dp-h608dp-land-xhdpi")
        val service = start<FloatingMonitorService>()
        shadowOf(Looper.getMainLooper()).idle()
        val panel = panels(service).single()
        assertEquals("16 dp from the side", 32, panel.place.x)
        assertEquals("72 dp from the top", 144f, panel.place.y.toFloat(), 4f)
        // With the first reading the panel grows, and at the lower edge it makes room for that.
        waitOnMainThread("first reading") { panel.findViewById<TextView>(R.id.monitor_text).text.toString() != "讀取中…" }
        panel.drag(5_000, 5_000)
        val unfolded = Size(panel.place.x, panel.place.y)
        val screen = service.resources.displayMetrics
        assertEquals("right edge", 1720 - panel.size.width, unfolded.width)
        assertTrue("$unfolded", unfolded.height + panel.size.height <= screen.heightPixels)
        for ((qualifiers, width) in listOf("w360dp-h380dp-port-xhdpi" to 720, "w425dp-h622dp-port-xhdpi" to 850, "w622dp-h425dp-land-xhdpi" to 1244)) {
            service.showOn(qualifiers)
            val metrics = service.resources.displayMetrics
            assertEquals(qualifiers, width - panel.size.width, panel.place.x)
            assertTrue("$qualifiers ${panel.place.y}", panel.place.y >= 0 && panel.place.y + panel.size.height <= metrics.heightPixels)
        }
        service.showOn("w860dp-h608dp-land-xhdpi")
        assertEquals("unfolded again it is back where it was put", unfolded, Size(panel.place.x, panel.place.y))
        // Half of the way back, then upright.
        panel.drag(-unfolded.width / 2, -unfolded.height)
        assertEquals(0, panel.place.y)
        service.showOn("w608dp-h860dp-port-xhdpi")
        assertEquals("still in the middle", (1216 - panel.size.width) / 2f, panel.place.x.toFloat(), 2f)
        assertEquals("still at the top", 0, panel.place.y)
    }

    @Test fun anotherResolutionBuildsThePanelInItsNewSize() {
        val service = start<FloatingMonitorService>()
        shadowOf(Looper.getMainLooper()).idle()
        val before = panels(service).single()
        before.drag(5_000, 0)
        val width = before.size.width
        service.showOn("w411dp-h891dp-xxhdpi")
        val after = panels(service).single()
        assertNotEquals(before, after)
        assertEquals("one and a half times the pixels", width * 1.5f, after.size.width.toFloat(), 3f)
        assertEquals("right edge", service.resources.displayMetrics.widthPixels - after.size.width, after.place.x)
        assertNotNull(after.findViewById<TextView>(R.id.monitor_text).text.toString().takeIf { it.isNotBlank() })
    }

    @Test @Config(sdk = [26]) fun thePanelWorksOnTheOldestAndroid() {
        val service = start<FloatingMonitorService>()
        shadowOf(Looper.getMainLooper()).idle()
        val panel = panels(service).single()
        panel.drag(5_000, 5_000)
        service.showOn("w891dp-h411dp-land-xhdpi")
        val metrics = service.resources.displayMetrics
        assertEquals(metrics.widthPixels - panel.size.width, panel.place.x)
        assertTrue(panel.place.y in 0..metrics.heightPixels - panel.size.height)
    }

    @Test fun aSpotIsAShareOfTheRoomToMove() {
        val panel = Size(200, 100)
        val open = Size(1000, 600)
        val spot = PanelSpot().moved(800, 250, open, panel)
        assertEquals(PanelSpot(1f, .5f), spot)
        assertEquals(PanelSpot(1f, 0f), spot.moved(9_999, -50, open, panel))
        val cover = Size(200, 900)
        assertEquals("no room to the side", 0, spot.x(cover, panel))
        assertEquals(400, spot.y(cover, panel))
        assertEquals("a screen as narrow as the panel does not change its side", PanelSpot(1f, 1f), spot.moved(0, 800, cover, panel))
        assertEquals(0, spot.y(Size(1000, 50), panel))
    }

    /** Picture for people: the panel with large letters on a narrow screen, and the three icons next to each other. */
    @Test @Config(qualifiers = "w360dp-h640dp-xhdpi") fun pictures() {
        RuntimeEnvironment.setFontScale(1f)
        val sheet = Bitmap.createBitmap(720, 900, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet).apply { drawColor(0xff7a8794.toInt()) }
        var top = 20f
        for ((font, text) in listOf(1f to "電池淨功率  約 +12.3 W（估算）\n電池溫度  31.5 °C\nCPU 最高頻率  2.84 GHz",
            1f to "電池淨功率  -0.4 W\n電池溫度  31.5 °C\nCPU 最高頻率  —", 2f to "電池淨功率  約\u00a0+12.3\u00a0W（估算）\n電池溫度  31.5\u00a0°C\nCPU 最高頻率  2.84\u00a0GHz")) {
            RuntimeEnvironment.setFontScale(font)
            val service = start<FloatingMonitorService>()
            val panel = panels(service).single()
            panel.findViewById<TextView>(R.id.monitor_text).text = text
            panel.measure(View.MeasureSpec.makeMeasureSpec(640, View.MeasureSpec.AT_MOST), View.MeasureSpec.makeMeasureSpec(1200, View.MeasureSpec.AT_MOST))
            panel.layout(0, 0, panel.measuredWidth, panel.measuredHeight)
            val button = panel.findViewById<View>(R.id.monitor_close)
            assertTrue("the button keeps its size at $font", button.width >= 96 && button.height >= 96 && button.right <= panel.width)
            canvas.save(); canvas.translate(20f, top); panel.draw(canvas); canvas.restore()
            top += panel.height + 20
            controller?.destroy(); controller = null
        }
        canvas.drawRect(0f, top, 720f, 900f, android.graphics.Paint().apply { color = Color.BLACK })
        listOf(R.drawable.ic_charging_status, R.drawable.ic_performance_status, R.drawable.ic_floating_monitor).forEachIndexed { index, icon ->
            app.getDrawable(icon)!!.apply { setBounds(20 + index * 160, top.toInt() + 16, 140 + index * 160, top.toInt() + 136) }.draw(canvas)
            app.getDrawable(icon)!!.apply { setBounds(520 + index * 60, top.toInt() + 50, 562 + index * 60, top.toInt() + 92) }.draw(canvas)
        }
        File("build/reports/visual-checks/monitor-panel.png").apply { parentFile?.mkdirs() }.outputStream()
            .use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
