package dev.galaxy.toolbox.data

import android.app.Application
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Intent
import dev.galaxy.toolbox.widgets.BatteryWidgetProvider
import dev.galaxy.toolbox.widgets.GalaxyWidgetProvider
import dev.galaxy.toolbox.widgets.RowWidgetProvider
import dev.galaxy.toolbox.widgets.WidgetBackground
import dev.galaxy.toolbox.widgets.WidgetClick
import dev.galaxy.toolbox.widgets.WidgetKind
import dev.galaxy.toolbox.widgets.WidgetSettings
import dev.galaxy.toolbox.widgets.WidgetSettingsStore
import dev.galaxy.toolbox.widgets.WidgetTone
import dev.galaxy.toolbox.widgets.WidgetUpdates
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** The home screen moves to another phone, where its widgets get new numbers. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 34])
class WidgetRestoreTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val rowUsual = WidgetSettings.defaults(WidgetKind.ROW)
    private val batteryUsual = WidgetSettings.defaults(WidgetKind.BATTERY)
    private val rowOwn = rowUsual.copy(tone = WidgetTone.DARK, click = WidgetClick.REFRESH)
    private val batteryOwn = batteryUsual.copy(background = WidgetBackground.SOLID, backgroundColor = 0xFF123456.toInt())
    private fun row(id: Int) = WidgetSettingsStore(app).load(id, WidgetKind.ROW)
    private fun battery(id: Int) = WidgetSettingsStore(app).load(id, WidgetKind.BATTERY)

    /** A backup only takes the settings along. */
    private fun move() { app.getSharedPreferences("widget_device", 0).edit().clear().commit() }
    private fun restored(receiver: GalaxyWidgetProvider, old: Int, new: Int) {
        Shadows.shadowOf(AppWidgetManager.getInstance(app)).addBoundWidget(new, AppWidgetProviderInfo().apply { provider = ComponentName(app, receiver.javaClass) })
        receiver.onReceive(app, Intent(AppWidgetManager.ACTION_APPWIDGET_RESTORED).putExtra(AppWidgetManager.EXTRA_APPWIDGET_OLD_IDS, intArrayOf(old))
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, intArrayOf(new)))
    }
    @After fun settle() {
        val done = CountDownLatch(1)
        WidgetUpdates.inBackground { done.countDown() }
        assertTrue(done.await(30, TimeUnit.SECONDS))
    }

    /** Both get the number that the other one had. Every kind hears of its own widgets only, in any order. */
    @Test fun widgetsKeepTheirSettingsUnderNewNumbers() {
        for (rowFirst in listOf(true, false)) {
            WidgetSettingsStore(app).run { save(5, rowOwn); save(6, batteryOwn) }
            move()
            if (rowFirst) restored(RowWidgetProvider(), 5, 6)
            restored(BatteryWidgetProvider(), 6, 5)
            if (!rowFirst) restored(RowWidgetProvider(), 5, 6)
            assertEquals("row first: $rowFirst", rowOwn, row(6))
            assertEquals("row first: $rowFirst", batteryOwn, battery(5))
            settle()
        }
    }

    @Test fun theHomeScreenLearnsThatTheWidgetIsReady() {
        WidgetSettingsStore(app).save(5, rowOwn)
        move()
        restored(RowWidgetProvider(), 5, 8)
        val ready = AppWidgetManager.getInstance(app).getAppWidgetOptions(8).getBoolean("appWidgetRestoreCompleted")
        assertEquals(android.os.Build.VERSION.SDK_INT >= 30, ready)
    }

    /** Not every home screen brings its widgets along. */
    @Test fun aNewWidgetDoesNotLookLikeAnOldOneWithTheSameNumber() {
        WidgetSettingsStore(app).save(5, rowOwn)
        move()
        assertEquals(rowUsual, row(5))
        WidgetSettingsStore(app).save(5, rowUsual.copy(tone = WidgetTone.LIGHT))
        assertEquals(WidgetTone.LIGHT, row(5).tone)
        // The next phone gets what was chosen here, and nothing from the phone before.
        WidgetSettingsStore(app).save(6, batteryOwn)
        move()
        restored(RowWidgetProvider(), 5, 1)
        restored(BatteryWidgetProvider(), 6, 2)
        assertEquals(WidgetTone.LIGHT, row(1).tone)
        assertEquals(batteryOwn, battery(2))
    }

    @Test fun anUpdateOfTheAppIsNotAnotherPhone() {
        app.getSharedPreferences("widget_settings_v1", 0).edit().run { rowOwn.encode().forEach { (key, value) -> putString("5/$key", value) }; commit() }
        assertEquals(rowOwn, row(5))
        assertEquals(rowOwn, row(5))
        WidgetSettingsStore(app).devicesRefused = true
        move()
        assertEquals(rowUsual, row(5))
        assertTrue("What somebody does not want holds on the next phone too", WidgetSettingsStore(app).devicesRefused)
    }
}
