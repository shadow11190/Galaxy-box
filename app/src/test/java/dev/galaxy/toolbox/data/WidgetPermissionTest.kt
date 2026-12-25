package dev.galaxy.toolbox.data

import android.Manifest
import android.app.Activity
import android.app.Application
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import dev.galaxy.toolbox.R
import dev.galaxy.toolbox.ui.AppText
import dev.galaxy.toolbox.widgets.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** As long as the app may not read connected devices, a widget says so where they would be, and a tap there leads to Android's question. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetPermissionHintTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val density get() = app.resources.displayMetrics.density
    private lateinit var host: ActivityController<Activity>

    @Before fun openHost() { language("zh-TW"); host = Robolectric.buildActivity(Activity::class.java).setup() }
    @After fun clear() {
        host.pause().stop().destroy()
        app.getSharedPreferences("display", 0).edit().remove("language").commit()
    }
    private fun language(tag: String) {
        app.getSharedPreferences("display", 0).edit().putString("language", tag).commit()
        AppText.install(app)
    }

    private val asking = WidgetPresentation("78%", "31.2 °C", "55%", "6.1 / 11.1 GiB", "57%", "可用 97.8 GiB", "2.84", "放電中", "快照", 78, 55, 57,
        model = "Galaxy S26 Ultra", traffic = "12.4 GiB", uptime = "2 天 4 小時", connectedBatteries = listOf(ConnectedBattery("手機", 78, ConnectedBattery.Kind.PHONE)),
        accessoryStatus = AccessoryStatus.NEEDS_PERMISSION, sampledAtMillis = 1792380000000L)
    private val refused = asking.copy(accessoryStatus = AccessoryStatus.REFUSED)

    private fun widget(kind: WidgetKind, data: WidgetPresentation, width: Int, height: Int, settings: WidgetSettings = WidgetSettings.defaults(kind), preview: Boolean = false): View {
        val holder = FrameLayout(app)
        host.get().setContentView(holder)
        holder.addView(WidgetComposer(app, kind, 71, data, settings, preview).views(width.toFloat(), height.toFloat()).apply(app, holder))
        repeat(2) {
            holder.measure(View.MeasureSpec.makeMeasureSpec((width * density).toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec((height * density).toInt(), View.MeasureSpec.EXACTLY))
            holder.layout(0, 0, holder.measuredWidth, holder.measuredHeight)
        }
        return holder.getChildAt(0)
    }
    private fun all(view: View): List<View> = if (view.visibility != View.VISIBLE) emptyList() else
        listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { all(view.getChildAt(it)) } else emptyList()
    private fun texts(view: View) = all(view).filterIsInstance<TextView>().map { it.text.toString() }.filter(String::isNotEmpty)
    private fun hint(view: View) = all(view).firstOrNull { it.contentDescription?.contains("點此允許") == true }

    /** Whether a tap on [view] leads to the question whether the app may read connected devices. */
    private fun asks(view: View): Boolean {
        Shadows.shadowOf(app).clearNextStartedActivities()
        if (!view.performClick()) return false
        val intent = Shadows.shadowOf(app).nextStartedActivity ?: return false
        if (intent.action != WidgetConfigurationActivity.ACTION_ALLOW_DEVICES) return false
        assertEquals(WidgetConfigurationActivity::class.java.name, intent.component?.className)
        assertEquals(71, intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0))
        assertEquals("The same task as the settings of this widget", WidgetRenderer.configurationIntent(app, 71).data, intent.data)
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        return true
    }

    @Test fun aLargeWidgetAsksInThePlaceOfTheDevices() {
        for (click in WidgetClick.entries) {
            val settings = WidgetSettings.defaults(WidgetKind.OVERVIEW).copy(click = click)
            val view = widget(WidgetKind.OVERVIEW, asking, 335, 390, settings)
            val hint = hint(view)
            assertNotNull("$click ${texts(view)}", hint)
            assertTrue("$click", asks(hint!!))
            assertFalse("The rest keeps its own action", click != WidgetClick.NONE && asks(view))
        }
        assertNull("After a no it stops", hint(widget(WidgetKind.OVERVIEW, refused, 335, 390)))
        for (status in AccessoryStatus.entries.filterNot { it.canBeAllowed })
            assertNull("$status", hint(widget(WidgetKind.OVERVIEW, asking.copy(accessoryStatus = status), 335, 390)))
    }

    /** The question never takes the place of a value that was there without it. */
    @Test fun theQuestionOnlyFillsRoomThatDevicesWouldGet() {
        val composer = WidgetComposer(app, WidgetKind.OVERVIEW, 1, asking, WidgetSettings.defaults(WidgetKind.OVERVIEW), preview = true, wallpaper = null)
        val before = WidgetComposer(app, WidgetKind.OVERVIEW, 1, refused, WidgetSettings.defaults(WidgetKind.OVERVIEW), preview = true, wallpaper = null)
        var shown = 0
        val problems = ArrayList<String>()
        for (width in 44..700 step 18) for (height in 40..440 step 18) {
            val with = composer.chosen(width.toFloat(), height.toFloat())
            if (!with.showDevices) continue
            shown++
            if (!WidgetSizes.haveRoomForDevices(width.toFloat(), height.toFloat())) problems += "$width x $height is too small"
            val lost = before.chosen(width.toFloat(), height.toFloat()).fields - with.fields
            if (lost.isNotEmpty()) problems += "$width x $height loses $lost"
        }
        assertTrue("$shown sizes", shown > 100)
        assertTrue("${problems.size} of $shown\n" + problems.take(40).joinToString("\n"), problems.isEmpty())
    }

    @Test fun theQuestionFitsInEveryLanguage() {
        for (tag in listOf("zh-TW", "en", "zh-CN")) {
            language(tag)
            var shown = 0
            for ((width, height) in listOf(335 to 185, 335 to 290, 335 to 390, 420 to 290, 503 to 260, 600 to 180, 624 to 102, 160 to 390))
                for (settings in listOf(WidgetSettings.defaults(WidgetKind.OVERVIEW), WidgetSettings(fields = setOf(WidgetField.BATTERY, WidgetField.MEMORY), showDevices = true),
                    WidgetSettings(fields = emptySet(), showClock = false, showModel = false, showDevices = true))) {
                    val view = widget(WidgetKind.OVERVIEW, asking, width, height, settings)
                    assertEquals("$tag $width x $height ${texts(view)}", emptyList<String>(), WidgetChecks.problems(view))
                    if (AppText.translate("點此允許", dev.galaxy.toolbox.ui.AppLanguage.entries.first { it.key == tag }) in texts(view)) shown++
                }
            assertTrue("$tag: shown $shown times", shown >= 12)
        }
    }

    @Test fun chosenDevicesAskInsteadOfShowingADash() {
        for (data in listOf(asking, refused)) {
            val several = widget(WidgetKind.RESOURCES, data, 335, 185, WidgetSettings(fields = setOf(WidgetField.BATTERY, WidgetField.MEMORY), showClock = false, showModel = false, showDevices = true, click = WidgetClick.REFRESH))
            assertTrue("${texts(several)}", asks(hint(several)!!))
            assertFalse("—" in texts(several))
            assertFalse(asks(several))
            // With nothing else to show the whole widget leads there and says why.
            val only = widget(WidgetKind.RESOURCES, data, 335, 185, WidgetSettings(fields = emptySet(), showClock = false, showModel = false, showDevices = true))
            assertTrue("${texts(only)}", "需允許藍牙裝置權限" in texts(only))
            assertTrue(asks(only))
        }
    }

    /** The reason has to be in sight in the usual sizes, not only for screen readers. */
    @Test fun theWidgetOfDevicesSaysWhyInEveryLanguage() {
        for ((tag, reason) in listOf("zh-TW" to "需允許藍牙裝置權限", "zh-CN" to "需要蓝牙设备权限", "en" to "Allow Bluetooth")) {
            language(tag)
            for ((width, height) in listOf(335 to 84, 360 to 84, 160 to 185, 335 to 185, 335 to 290))
                assertTrue("$tag $width x $height", reason in texts(widget(WidgetKind.STRIP, asking, width, height)))
        }
    }

    @Test fun theWidgetOfDevicesLeadsThereAsAWhole() {
        for (data in listOf(asking, refused)) for ((width, height) in listOf(150 to 84, 360 to 84, 335 to 290)) {
            val view = widget(WidgetKind.STRIP, data, width, height)
            assertTrue("$width x $height", asks(view))
            assertEquals("$width x $height", emptyList<View>(), all(view).filter { it !== view && it.id != R.id.widget_refresh && it.hasOnClickListeners() })
            // Somebody who switched taps off does not want to end up anywhere.
            assertFalse(widget(WidgetKind.STRIP, data, width, height, WidgetSettings.defaults(WidgetKind.STRIP).copy(click = WidgetClick.NONE)).hasOnClickListeners())
            assertFalse(widget(WidgetKind.STRIP, data, width, height, preview = true).hasOnClickListeners())
        }
        val off = widget(WidgetKind.STRIP, asking.copy(accessoryStatus = AccessoryStatus.OFF), 360, 84)
        assertFalse("A permission does not switch Bluetooth on", asks(off))
        assertTrue("${texts(off)}", "藍牙已關閉" in texts(off))
    }
}

/** From the tap on the widget to the answer on the home screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-420dpi")
class WidgetPermissionRequestTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val widgets get() = Shadows.shadowOf(AppWidgetManager.getInstance(app))
    private val strip = 41
    private val overview = 42

    @Before fun place() {
        app.getSharedPreferences("display", 0).edit().putString("language", "zh-TW").commit()
        AppText.install(app)
        widgets.addBoundWidget(strip, AppWidgetProviderInfo().apply { provider = ComponentName(app, StripWidgetProvider::class.java) })
        widgets.addBoundWidget(overview, AppWidgetProviderInfo().apply { provider = ComponentName(app, OverviewWidgetProvider::class.java) })
        WidgetSettingsStore(app).save(overview, WidgetSettings(fields = setOf(WidgetField.BATTERY), showDevices = true))
        WidgetUpdates.inBackground { WidgetUpdates.refreshAll(app) }
        settle()
    }
    @After fun clear() {
        WidgetSettingsStore(app).run { delete(strip); delete(overview); devicesRefused = false }
        app.getSharedPreferences("display", 0).edit().remove("language").commit()
    }
    private fun settle() {
        val done = CountDownLatch(1)
        WidgetUpdates.inBackground { done.countDown() }
        assertTrue(done.await(20, TimeUnit.SECONDS))
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
    }
    private fun shown(id: Int): List<String> {
        fun all(view: View): List<View> = listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { all(view.getChildAt(it)) } else emptyList()
        return all(widgets.getViewFor(id)).filter { it.visibility == View.VISIBLE }.flatMap { listOfNotNull((it as? TextView)?.text?.toString(), it.contentDescription?.toString()) }.filter(String::isNotEmpty)
    }
    private fun ask(id: Int): Intent = WidgetRenderer.permissionIntent(app, id)
    /** Nothing is drawn before the style of the app has been read. */
    private fun waitForScreen() = compose.waitUntil(10_000) { compose.onAllNodesWithText("外觀").fetchSemanticsNodes().isNotEmpty() }
    private fun open(intent: Intent) = Robolectric.buildActivity(WidgetConfigurationActivity::class.java, intent).setup().also { waitForScreen() }
    private fun requested(activity: Activity) = Shadows.shadowOf(activity).lastRequestedPermission
    private fun answer(controller: ActivityController<WidgetConfigurationActivity>, yes: Boolean) {
        val request = requested(controller.get())
        controller.pause()
        if (yes) Shadows.shadowOf(app).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        controller.get().onRequestPermissionsResult(request.requestCode, request.requestedPermissions,
            intArrayOf(if (yes) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED))
        controller.resume()
        compose.waitForIdle()
        settle()
    }

    @Test fun aTapAsksAndAYesReachesEveryWidget() {
        assertTrue("${shown(strip)}", shown(strip).any { "需允許藍牙裝置權限" in it })
        assertTrue("${shown(overview)}", shown(overview).any { "點此允許" in it })
        val controller = open(ask(strip))
        assertArrayEquals(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), requested(controller.get()).requestedPermissions)
        answer(controller, yes = true)
        assertFalse("Without pressing save: ${shown(strip)}", shown(strip).any { "需允許藍牙裝置權限" in it })
        assertFalse("The other widgets too: ${shown(overview)}", shown(overview).any { "點此允許" in it })
        assertFalse(controller.get().isFinishing)
        controller.pause().stop().destroy()
    }

    @Test fun theQuestionComesOncePerTap() {
        val controller = open(ask(strip))
        assertNotNull(requested(controller.get()))
        // Folding or turning the phone meanwhile builds the screen anew.
        controller.recreate()
        waitForScreen()
        assertNull(requested(controller.get()))
        controller.newIntent(ask(strip))
        compose.waitForIdle()
        assertNotNull("Another tap asks again", requested(controller.get()))
        controller.pause().stop().destroy()
        val settings = open(WidgetRenderer.configurationIntent(app, strip))
        assertNull("The settings alone do not ask", requested(settings.get()))
        settings.pause().stop().destroy()
    }

    @Test fun aNoIsRemembered() {
        val controller = open(ask(overview))
        assertFalse(WidgetSettingsStore(app).devicesRefused)
        answer(controller, yes = false)
        assertTrue(WidgetSettingsStore(app).devicesRefused)
        assertEquals(AccessoryStatus.REFUSED, WidgetDataReader.read(app, WidgetKind.STRIP).accessoryStatus)
        assertTrue("A widget that was chosen for devices still says what is missing: ${shown(strip)}", shown(strip).any { "需允許藍牙裝置權限" in it })
        controller.pause()
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        controller.resume()
        assertFalse("Allowed in the phone's settings", WidgetSettingsStore(app).devicesRefused)
        settle()
        assertFalse("${shown(strip)}", shown(strip).any { "需允許藍牙裝置權限" in it })
        controller.pause().stop().destroy()
    }

    /** What is missing comes first; afterwards nothing jumps away below the finger. */
    @Test fun theWidgetOfDevicesStartsWithThePermission() {
        fun top(text: String) = compose.onAllNodesWithText(text).onFirst().fetchSemanticsNode().positionInRoot.y
        val controller = open(ask(strip))
        assertTrue(top("已連線裝置") < top("外觀"))
        answer(controller, yes = true)
        assertTrue(top("已連線裝置") < top("外觀"))
        assertEquals(0, compose.onAllNodesWithText("允許讀取藍牙裝置").fetchSemanticsNodes().size)
        controller.pause().stop().destroy()
        val later = open(WidgetRenderer.configurationIntent(app, strip))
        assertTrue("With the permission the look comes first", top("已連線裝置") > top("外觀"))
        later.pause().stop().destroy()
    }
}
