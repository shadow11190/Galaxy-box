package dev.galaxy.toolbox.data

import android.app.Activity
import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import dev.galaxy.toolbox.MainActivity
import dev.galaxy.toolbox.R
import dev.galaxy.toolbox.ui.AppText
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
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What happens when somebody taps a widget: every value leads to the page that tells more about it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetTapTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val density get() = app.resources.displayMetrics.density
    private lateinit var activity: ActivityController<Activity>

    @Before fun openHost() {
        app.getSharedPreferences("display", 0).edit().putString("language", "zh-TW").commit()
        AppText.install(app)
        activity = Robolectric.buildActivity(Activity::class.java).setup()
    }
    @After fun clear() {
        activity.pause().stop().destroy()
        app.getSharedPreferences("display", 0).edit().remove("language").commit()
    }

    private val phone = ConnectedBattery("手機", 78, ConnectedBattery.Kind.PHONE)
    private val data = WidgetPresentation("78%", "31.2 °C", "55%", "6.1 / 11.1 GiB", "57%", "可用 97.8 GiB", "2.84", "放電中", "快照", 78, 55, 57,
        model = "Galaxy S26 Ultra", traffic = "12.4 GiB", uptime = "2 天 4 小時", connectedBatteries = listOf(phone, ConnectedBattery("Buds3 Pro", 42, ConnectedBattery.Kind.HEADPHONES)),
        sampledAtMillis = 1792380000000L)

    private fun widget(kind: WidgetKind, width: Int, height: Int, settings: WidgetSettings = WidgetSettings.defaults(kind).copy(click = WidgetClick.APP), preview: Boolean = false): View {
        val holder = FrameLayout(app)
        activity.get().setContentView(holder)
        holder.addView(WidgetComposer(app, kind, 71, data, settings, preview).views(width.toFloat(), height.toFloat()).apply(app, holder))
        repeat(2) {
            holder.measure(View.MeasureSpec.makeMeasureSpec((width * density).toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec((height * density).toInt(), View.MeasureSpec.EXACTLY))
            holder.layout(0, 0, holder.measuredWidth, holder.measuredHeight)
        }
        return holder.getChildAt(0)
    }
    private fun all(view: View): List<View> = listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { all(view.getChildAt(it)) } else emptyList()
    /** Everything with an action of its own besides the whole widget and the refresh button. */
    private fun targets(root: View) = all(root).filter { it !== root && it.id != R.id.widget_refresh && it.hasOnClickListeners() }
    private fun name(view: View): String = all(view).firstNotNullOf { it.contentDescription?.toString() }

    private fun tapped(view: View): Intent {
        Shadows.shadowOf(app).clearNextStartedActivities()
        assertTrue(view.performClick())
        return Shadows.shadowOf(app).nextStartedActivity
    }
    private fun page(view: View): String? = tapped(view).run {
        assertEquals(MainActivity::class.java.name, component?.className)
        // The app is brought to the front as it is, with everything that runs in it.
        val wanted = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        assertEquals(wanted, flags and wanted)
        getStringExtra(MainActivity.EXTRA_PAGE)
    }

    private val pages = linkedMapOf("電量" to "2/CPU", "電池溫度" to "1/THERMAL", "記憶體" to "1/MEMORY", "儲存空間" to "1/MEMORY", "CPU 最高頻率" to "1/CPU",
        "流量 · 自開機累計" to "1/NETWORK", "已開機" to "1/DEVICE", "Buds3 Pro" to "1/AUDIO")

    @Test @Config(sdk = [26, 34, 36]) fun aValueOpensItsPage() {
        val seen = LinkedHashSet<String>()
        val everything = WidgetSettings(fields = WidgetField.entries.toSet(), showDevices = true)
        for ((width, height) in listOf(335 to 185, 335 to 290, 335 to 390, 600 to 180, 600 to 420, 160 to 390)) for (settings in listOf(WidgetSettings.defaults(WidgetKind.OVERVIEW), everything)) {
            val view = widget(WidgetKind.OVERVIEW, width, height, settings)
            assertNull("The rest opens the app where it was left", page(view))
            for (target in targets(view)) {
                val label = pages.keys.single { name(target).startsWith("$it ") }
                assertEquals("$width x $height ${name(target)}", pages[label], page(target))
                // One pixel for rounding.
                assertTrue("$width x $height ${name(target)} is only ${target.height / density} dp tall", target.height >= 48 * density - 1)
                seen += label
            }
        }
        assertEquals("Every value is large enough somewhere", pages.keys, pages.keys.filterTo(LinkedHashSet()) { it in seen })
    }

    /** Several lines in one place of 48 dp would only be hit by chance. */
    @Test fun smallLinesAreNotSplit() {
        val lines = widget(WidgetKind.RESOURCES, 335, 85, WidgetSettings(fields = setOf(WidgetField.MEMORY, WidgetField.STORAGE, WidgetField.CPU, WidgetField.TEMPERATURE), showClock = false, showModel = false))
        assertEquals(emptyList<String>(), targets(lines).filter { it.height < 48 * density - 1 }.map(::name))
        val row = widget(WidgetKind.ROW, 335, 45)
        assertEquals(emptyList<String>(), targets(row).map(::name))
        assertNull(page(row))
    }

    @Test fun aWidgetWithOneValueOpensItsPageEverywhere() {
        for ((field, wanted) in listOf(WidgetField.MEMORY to "1/MEMORY", WidgetField.BATTERY to "2/CPU", WidgetField.UPTIME to "1/DEVICE")) for ((width, height) in listOf(75 to 85, 160 to 185, 335 to 45)) {
            val view = widget(WidgetKind.SINGLE, width, height, WidgetSettings(fields = setOf(field), showClock = false, showModel = false))
            assertEquals("$field $width x $height", wanted, page(view))
            // Screen readers then stop at the widget once and not at the same thing twice.
            assertEquals("$field $width x $height", emptyList<String>(), targets(view).map(::name))
        }
    }

    @Test fun devicesLeadToTheBluetoothPage() {
        for ((width, height) in listOf(250 to 84, 360 to 84, 170 to 190, 335 to 290)) {
            val view = widget(WidgetKind.STRIP, width, height)
            assertEquals("$width x $height", "1/AUDIO", page(view))
            val targets = targets(view).associate { name(it) to page(it) }
            // Where there is room the other values of the phone follow, each with its own page.
            for ((name, page) in targets) assertEquals("$width x $height $name", pages.entries.firstOrNull { name.startsWith("${it.key} ") }?.value ?: "2/CPU", page)
            assertTrue("$width x $height $targets", targets.isEmpty() || targets.keys.first().startsWith("手機 "))
            // The rings side by side.
            if (width == 250) assertEquals(listOf("手機 78%" to "2/CPU", "Buds3 Pro 42%" to "1/AUDIO"), targets.toList())
        }
    }

    @Test fun otherActionsBelongToTheWholeWidget() {
        fun view(click: WidgetClick) = widget(WidgetKind.OVERVIEW, 335, 290, WidgetSettings.defaults(WidgetKind.OVERVIEW).copy(click = click))
        for (click in listOf(WidgetClick.SETTINGS, WidgetClick.REFRESH, WidgetClick.NONE)) assertEquals("$click", emptyList<String>(), targets(view(click)).map(::name))
        assertFalse(view(WidgetClick.NONE).hasOnClickListeners())
        val settings = tapped(view(WidgetClick.SETTINGS))
        assertEquals(WidgetConfigurationActivity::class.java.name, settings.component?.className)
        assertEquals(71, settings.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0))
        // A task of its own for every widget: closing it shows the home screen again.
        val own = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NEW_DOCUMENT
        assertEquals(own, settings.flags and own)
        view(WidgetClick.REFRESH).performClick()
        assertEquals(WidgetUpdates.REFRESH, Shadows.shadowOf(app).broadcastIntents.last().action)
        val preview = widget(WidgetKind.OVERVIEW, 335, 290, preview = true)
        assertFalse(preview.hasOnClickListeners())
        assertEquals("A preview only shows", emptyList<String>(), targets(preview).map(::name))
    }

    /** Android opens a second screen on top of a running one when the icon asks for something else than what started the app. */
    @Test fun theIconFindsTheScreenThatAWidgetOpened() {
        val icon = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(android.content.ComponentName(app as Context, MainActivity::class.java))
        val view = widget(WidgetKind.OVERVIEW, 335, 290)
        for (tap in listOf(view) + targets(view)) assertTrue("${tapped(tap)}", icon.filterEquals(tapped(tap)))
    }
}
