package dev.galaxy.toolbox.data

import android.app.Activity
import android.app.Application
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.BatteryManager
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextClock
import android.widget.TextView
import dev.galaxy.toolbox.R
import dev.galaxy.toolbox.ToolboxViewModel
import dev.galaxy.toolbox.model.GpuSnapshot
import dev.galaxy.toolbox.ui.AppText
import dev.galaxy.toolbox.ui.TemperatureDisplayUnit
import dev.galaxy.toolbox.widgets.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowBroadcastPendingResult
import org.robolectric.shadows.ShadowSystemClock
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter
import java.io.File
import java.time.Duration
import java.util.TimeZone
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** When the phone is read for the widgets, which of them show the result, and what can be seen meanwhile. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-420dpi")
class WidgetUpdateTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val widgets get() = Shadows.shadowOf(AppWidgetManager.getInstance(app))
    private val battery = 61
    private val row = 62

    @Before fun place() {
        language("zh-TW")
        place(battery, BatteryWidgetProvider::class.java)
        place(row, RowWidgetProvider::class.java)
        endProcess()
    }
    @After fun clear() {
        WidgetKind.entries.forEach { WidgetUpdates.forget(app, it) }
        endProcess()
        language(null)
    }
    private fun language(tag: String?) {
        app.getSharedPreferences("display", 0).edit().run { if (tag == null) remove("language") else putString("language", tag) }.commit()
        AppText.install(app)
    }
    private fun place(id: Int, type: Class<out GalaxyWidgetProvider>) = widgets.addBoundWidget(id, AppWidgetProviderInfo().apply { provider = ComponentName(app, type) })
    private fun member(owner: Any, name: String) = owner.javaClass.getDeclaredField(name).apply { isAccessible = true }
    /** Android ends apps in the background whenever it likes. Everything they only had in memory is gone then. */
    private fun endProcess() {
        settle()
        (member(WidgetUpdates, "recent").get(WidgetUpdates) as MutableMap<*, *>).clear()
        (member(WidgetUpdates, "drawn").get(WidgetUpdates) as MutableSet<*>).clear()
        member(WidgetDataReader, "resolvedDevice").set(WidgetDataReader, null)
    }
    private fun settle() {
        val done = CountDownLatch(1)
        WidgetUpdates.inBackground { done.countDown() }
        assertTrue(done.await(30, TimeUnit.SECONDS))
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }
    @Suppress("DEPRECATION")
    private fun charge(percent: Int) = app.sendStickyBroadcast(Intent(Intent.ACTION_BATTERY_CHANGED).putExtra(BatteryManager.EXTRA_LEVEL, percent).putExtra(BatteryManager.EXTRA_SCALE, 100)
        .putExtra(BatteryManager.EXTRA_TEMPERATURE, 312))
    private fun update(receiver: GalaxyWidgetProvider, id: Int) {
        receiver.onReceive(app, Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE).putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, intArrayOf(id)))
        settle()
    }
    private fun tap(receiver: GalaxyWidgetProvider) = receiver.onReceive(app, Intent(WidgetUpdates.REFRESH))
    private fun all(view: View): List<View> = if (view.visibility != View.VISIBLE) emptyList() else
        listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { all(view.getChildAt(it)) } else emptyList()
    private fun texts(id: Int) = widgets.getViewFor(id)?.let(::all).orEmpty().filterIsInstance<TextView>().map { it.text.toString() }.filter(String::isNotEmpty)

    @Test fun oneLookAtThePhoneServesAllWidgets() {
        charge(78)
        update(BatteryWidgetProvider(), battery)
        assertTrue("${texts(battery)}", "78%" in texts(battery))
        assertTrue("The others show the same moment: ${texts(row)}", "78%" in texts(row))
        // Android asks for every kind on its own, one shortly after the other.
        ShadowSystemClock.advanceBy(Duration.ofMinutes(3))
        charge(50)
        update(RowWidgetProvider(), row)
        assertTrue("${texts(row)}", "78%" in texts(row))
        ShadowSystemClock.advanceBy(Duration.ofMinutes(3))
        update(RowWidgetProvider(), row)
        assertTrue("${texts(row)}", "50%" in texts(row))
        assertTrue("${texts(battery)}", "50%" in texts(battery))
    }

    @Test fun aWidgetThatHasJustBeenAddedStartsWithNewValues() {
        charge(78)
        update(BatteryWidgetProvider(), battery)
        ShadowSystemClock.advanceBy(Duration.ofMinutes(2))
        charge(50)
        place(63, RowWidgetProvider::class.java)
        update(RowWidgetProvider(), 63)
        for (id in listOf(battery, row, 63)) assertTrue("$id ${texts(id)}", "50%" in texts(id))
    }

    /** The clock of a widget follows by itself, so the time of the sample beside it has to follow as well. Only the manifest says which messages arrive. */
    @Test fun theTimeOfTheSampleFollowsTheTimeZoneAndTheTwelveHours() {
        val home = TimeZone.getDefault()
        fun hours(choice: String?) = Settings.System.putString(app.contentResolver, Settings.System.TIME_12_24, choice)
        // A screen reader hears the time even where there is no room to show it.
        fun words() = all(widgets.getViewFor(battery)).filter { it !is TextClock }.flatMap { listOfNotNull((it as? TextView)?.text, it.contentDescription) }.map { it.toString() }
        fun time() = words().firstNotNullOf { Regex("""(\d?\d):(\d\d)""").find(it) }.destructured.let { (hour, minute) -> hour.toInt() * 60 + minute.toInt() }
        fun happens(action: String) { app.sendBroadcast(Intent(action)); Shadows.shadowOf(Looper.getMainLooper()).idle(); settle() }
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Taipei")); hours("24")
            charge(78)
            update(BatteryWidgetProvider(), battery)
            val taipei = time()
            charge(50)
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"))
            happens(Intent.ACTION_TIMEZONE_CHANGED)
            assertEquals("${words()}", (taipei + 60) % (24 * 60), time())
            // A clock that was only set right is no reason to draw anything; another language would show that it was.
            val before = words()
            language("en")
            happens(Intent.ACTION_TIME_CHANGED)
            assertEquals(before, words())
            language("zh-TW")
            hours("12")
            happens(Intent.ACTION_TIME_CHANGED)
            assertTrue("${words()}", words().any { "上午" in it || "下午" in it || "AM" in it || "PM" in it })
            assertTrue("the phone was not read again: ${words()}", "78%" in words())
        } finally { TimeZone.setDefault(home); hours(null) }
    }

    /** From Android 15 on the widget list of the system shows real widgets. The system keeps them until it gets others. */
    @Test @Config(sdk = [36]) fun theWidgetListFollowsTheUnitAndTheLanguage() {
        val manager = AppWidgetManager.getInstance(app)
        val home = AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN
        WidgetKind.entries.forEach { widgets.addInstalledProvider(AppWidgetProviderInfo().apply { provider = WidgetUpdates.component(app, it); generatedPreviewCategories = home }) }
        fun newProcess() = member(WidgetPreviews, "tried").set(WidgetPreviews, null)
        fun unit(choice: TemperatureDisplayUnit) = app.getSharedPreferences("display", 0).edit().putString("temperature_unit", choice.key).commit()
        fun shown(): String {
            WidgetPreviews.update(app); settle()
            val view = manager.getWidgetPreview(WidgetUpdates.component(app, WidgetKind.OVERVIEW), null, home)!!.apply(app, FrameLayout(app))
            return all(view).filterIsInstance<TextView>().filter { it !is TextClock }.joinToString(" ") { it.text }
        }
        val chinese = Regex("[\u4e00-\u9fff]")
        charge(78)
        unit(TemperatureDisplayUnit.FAHRENHEIT)
        newProcess()
        shown().let { assertTrue(it, "°F" in it) }
        unit(TemperatureDisplayUnit.CELSIUS)
        shown().let { assertTrue(it, "°C" in it && "°F" !in it && chinese in it) }
        language("en")
        shown().let { assertTrue(it, chinese !in it) }
        language("zh-TW")
        shown().let { assertTrue("back to the first language: $it", chinese in it) }
        unit(TemperatureDisplayUnit.FAHRENHEIT)
        newProcess()
        shown().let { assertTrue("after a new start: $it", "°F" in it) }
    }

    /** The process has been ended since the last update, so at first there is only what it left behind. */
    @Test fun aTapIsAnsweredBeforeThePhoneIsRead() {
        charge(78)
        update(BatteryWidgetProvider(), battery)
        endProcess()
        charge(50)
        val sign = widgets.getViewFor(battery).findViewById<ViewGroup>(R.id.widget_busy)
        val seen = ArrayList<List<String>>()
        var since = 0L
        var turned = 0L
        sign.setOnHierarchyChangeListener(object : ViewGroup.OnHierarchyChangeListener {
            override fun onChildViewAdded(parent: View, child: View) { seen += texts(battery); since = SystemClock.elapsedRealtime() }
            override fun onChildViewRemoved(parent: View, child: View) { turned = SystemClock.elapsedRealtime() - since }
        })
        tap(BatteryWidgetProvider())
        settle()
        assertEquals("$seen", 1, seen.size)
        assertTrue("$seen", "78%" in seen.single())
        assertTrue("Long enough to be seen: $turned ms", turned >= 900)
        assertEquals(0, sign.childCount)
        assertTrue("${texts(battery)}", "50%" in texts(battery))
        assertTrue("A tap is for this kind only: ${texts(row)}", "78%" in texts(row))
    }

    /** Nothing in memory and a phone that cannot be read: the values the earlier process left are still better than dashes, as long as the widget says so. */
    @Test fun aFailedReadingKeepsWhatAnEarlierProcessLeft() {
        charge(78)
        update(BatteryWidgetProvider(), battery)
        endProcess()
        WidgetUpdates.refresh(object : ContextWrapper(app) {
            override fun getApplicationContext(): Context = this
            override fun getFilesDir(): File = error("Cannot be read")
        }, WidgetKind.BATTERY)
        assertTrue("${texts(battery)}", "78%" in texts(battery))
        assertTrue(all(widgets.getViewFor(battery)).any { "更新失敗" in it.contentDescription?.toString().orEmpty() })
        assertFalse("What was read before is not replaced", LastValues.load(app, WidgetKind.BATTERY)!!.failed)
    }

    @Test fun whatIsKeptGoesWithTheLastWidget() {
        fun kept() = app.noBackupFilesDir.listFiles().orEmpty().filter { it.name.startsWith("widget-") }
        assertEquals(emptyList<File>(), kept())
        charge(78)
        update(BatteryWidgetProvider(), battery)
        assertEquals("78%", LastValues.load(app, WidgetKind.BATTERY)?.battery)
        assertEquals(2, kept().size)
        // Another version of the app may have stored something else.
        kept().forEach { it.writeText("something else") }
        assertNull(LastValues.load(app, WidgetKind.BATTERY))
        endProcess()
        tap(BatteryWidgetProvider())
        settle()
        assertTrue("${texts(battery)}", "78%" in texts(battery))
        BatteryWidgetProvider().onReceive(app, Intent(AppWidgetManager.ACTION_APPWIDGET_DISABLED))
        settle()
        assertEquals(1, kept().size)
        assertNull(LastValues.load(app, WidgetKind.BATTERY))
    }

    /** Android ends an app that does not answer within ten seconds. */
    @Test fun aLongWaitIsNoReasonToEndTheApp() {
        val hold = CountDownLatch(1)
        WidgetUpdates.inBackground { hold.await(60, TimeUnit.SECONDS) }
        val receiver = BatteryWidgetProvider()
        val result = ReflectionHelpers.callStaticMethod<BroadcastReceiver.PendingResult>(ShadowBroadcastPendingResult::class.java, "create",
            ClassParameter.from(Int::class.javaPrimitiveType!!, 0), ClassParameter.from(String::class.java, null), ClassParameter.from(Bundle::class.java, null),
            ClassParameter.from(Boolean::class.javaPrimitiveType!!, false))
        ReflectionHelpers.callInstanceMethod<Any?>(receiver, "setPendingResult", ClassParameter.from(BroadcastReceiver.PendingResult::class.java, result))
        val answered = Shadow.extract<ShadowBroadcastPendingResult>(result).future
        tap(receiver)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5))
        assertFalse(answered.isDone)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4))
        assertTrue(answered.isDone)
        hold.countDown()
        settle()
    }

    @Test fun screenReadersHearThatNewValuesAreBeingRead() {
        val host = Robolectric.buildActivity(Activity::class.java).setup()
        fun view(kind: WidgetKind, width: Float, height: Float, busy: Boolean): View {
            val holder = FrameLayout(app)
            host.get().setContentView(holder)
            return WidgetComposer(app, kind, 1, WidgetDataReader.read(app, kind), WidgetSettings.defaults(kind), wallpaper = null, busy = busy).views(width, height).apply(app, holder)
        }
        for ((tag, updating, ready) in listOf(Triple("zh-TW", "更新中", "重新取樣小工具資料"), Triple("zh-CN", "更新中", null), Triple("en", "Updating", null))) {
            language(tag)
            for (kind in listOf(WidgetKind.BATTERY, WidgetKind.STRIP)) {
                val button = { busy: Boolean -> view(kind, 360f, 180f, busy).findViewById<View>(R.id.widget_refresh) }
                assertEquals("$tag $kind", updating, button(true).contentDescription)
                assertEquals("$tag $kind", View.ACCESSIBILITY_LIVE_REGION_POLITE, button(true).accessibilityLiveRegion)
                assertNotEquals("$tag $kind", updating, button(false).contentDescription)
                if (ready != null) assertEquals("$tag $kind", ready, button(false).contentDescription)
            }
            // The smallest widgets have no button; there a sign takes the place of the values.
            val small = listOf(56f, 48f, 40f, 32f).first { side -> WidgetComposer(app, WidgetKind.SINGLE, 1, WidgetDataReader.read(app, WidgetKind.SINGLE),
                WidgetSettings.defaults(WidgetKind.SINGLE), wallpaper = null).planOf(side, side).refresh == null }
            val place = { busy: Boolean -> view(WidgetKind.SINGLE, small, small, busy).findViewById<View>(R.id.widget_waiting) }
            assertEquals(tag, updating, place(true).contentDescription)
            assertNull(tag, place(false).contentDescription)
        }
        host.pause().stop().destroy()
    }

    /** Looking the name up means reading more than fifty thousand lines. */
    @Test fun theNameOfThePhoneIsLookedUpOnce() {
        val store = app.getSharedPreferences("widget_device", 0)
        val name = WidgetDataReader.read(app).model
        assertEquals(name, store.getString("model", null))
        store.edit().putString("model", "Kept").commit()
        endProcess()
        assertEquals("Kept", WidgetDataReader.read(app).model)
        // A new version of the system or of the app may know another name.
        store.edit().putString("version", "before").commit()
        endProcess()
        assertEquals(name, WidgetDataReader.read(app).model)
    }

    @Test fun widgetsDoNotLookForTheGpu() {
        val without = HardwareRepository(app).sample(includeGpu = false)
        assertEquals(GpuSnapshot(), without.gpu)
        assertTrue(without.hardware.isNotEmpty())
        assertNotNull(without.sampledAtMillis)
        assertNotNull(HardwareRepository(app).sample().gpu.atMs)
    }

    /** The app hides the home screen, so its widgets only need the values it leaves behind. */
    @Test fun theAppLeavesItsLastValues() {
        for (shares in listOf(false, true)) {
            charge(78)
            val model = ToolboxViewModel(app)
            model.sharesScreen = shares
            fun until(what: String, condition: () -> Boolean) {
                val end = System.nanoTime() + 30_000_000_000
                while (!condition()) {
                    assertTrue("$shares: $what, ${texts(battery)}", System.nanoTime() < end)
                    // The next reading comes two seconds after the widgets have been drawn, and that takes a while.
                    Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
                    Thread.sleep(5)
                }
            }
            model.startMonitoring()
            until("opened") { "78%" in texts(battery) }
            charge(50)
            repeat(20) {
                val before = model.state.value.snapshot
                Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
                until("sample $it") { model.state.value.snapshot !== before }
            }
            settle()
            assertEquals(50, model.state.value.snapshot.batteryPercent)
            assertTrue("$shares ${texts(battery)}", (if (shares) "50%" else "78%") in texts(battery))
            charge(33)
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
            until("last sample") { model.state.value.snapshot.batteryPercent == 33 }
            model.onAppHidden()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            until("left") { settle(); "33%" in texts(battery) }
            ShadowSystemClock.advanceBy(Duration.ofMinutes(1))
        }
    }
}
