package dev.galaxy.toolbox.data

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Parcel
import android.os.Bundle
import android.provider.Settings
import android.util.SizeF
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.core.graphics.ColorUtils
import dev.galaxy.toolbox.R
import dev.galaxy.toolbox.model.*
import dev.galaxy.toolbox.ui.AppText
import dev.galaxy.toolbox.widgets.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.Before
import org.junit.After
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Widgets as a launcher shows them: created, sent, laid out and drawn. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class WidgetHost {
    protected val context: Context get() = RuntimeEnvironment.getApplication()
    protected lateinit var activity: ActivityController<Activity>

    @Before fun openHost() {
        // Without a choice the unit follows the region, and tests run in the United States.
        context.getSharedPreferences("display", 0).edit().putString("temperature_unit", "c").commit()
        language("zh-TW"); activity = Robolectric.buildActivity(Activity::class.java).setup()
    }
    @After fun clear() {
        activity.pause().stop().destroy()
        context.getSharedPreferences("display", 0).edit().remove("language").remove("temperature_unit").commit()
    }
    protected fun language(tag: String) {
        context.getSharedPreferences("display", 0).edit().putString("language", tag).commit()
        AppText.install(context)
    }

    protected val data = WidgetPresentation.from(Snapshot(batteryPercent = 0, batteryTemperature = 0f,
        memory = ByteUsage.of(40, 100), storage = ByteUsage.of(65, 100), sampledAtMillis = 1792380000000L), model = "Galaxy box · 渲染測試")
    protected val full = WidgetPresentation("78%", "31.2 °C", "55%", "6.1 / 11.1 GiB", "57%", "可用 97.8 GiB", "2.84", "放電中", "快照 12/24 06:20", 78, 55, 57,
        model = "Galaxy S26 Ultra", traffic = "12.4 GiB", uptime = "2 天 4 小時", uptimeMillis = 187_440_000L, connectedBatteries = listOf(ConnectedBattery("手機", 78, ConnectedBattery.Kind.PHONE),
            ConnectedBattery("Buds3 Pro", 42, ConnectedBattery.Kind.HEADPHONES)), sampledAtMillis = 1792380000000L)
    protected val transparent = WidgetSettings(background = WidgetBackground.TRANSPARENT, opacity = 100, click = WidgetClick.NONE)

    protected fun laidOut(views: RemoteViews, width: Int, height: Int, on: Context = context): View {
        val holder = FrameLayout(on)
        activity.get().setContentView(holder)
        holder.addView(views.apply(on, holder))
        val density = on.resources.displayMetrics.density
        val w = (width * density).toInt()
        val h = (height * density).toInt()
        repeat(2) {
            holder.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            holder.layout(0, 0, w, h)
        }
        return holder.getChildAt(0)
    }
    protected fun widget(kind: WidgetKind, data: WidgetPresentation, width: Int, height: Int, settings: WidgetSettings = WidgetSettings.defaults(kind), on: Context = context) =
        laidOut(WidgetRenderer.create(on, kind, 71, data, width, height, settings, preview = true), width, height, on)
    protected fun draw(view: View) = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
    protected fun Bitmap.save(name: String) = File("build/reports/visual-checks/$name.png").let { file ->
        file.parentFile?.mkdirs(); file.outputStream().use { compress(Bitmap.CompressFormat.PNG, 100, it) } }
    protected fun descendants(view: View): List<View> = listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { descendants(view.getChildAt(it)) } else emptyList()
    /** Everything that can really be seen, not only what exists. */
    protected fun visible(view: View): List<View> = if (view.visibility != View.VISIBLE) emptyList() else
        listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { visible(view.getChildAt(it)) } else emptyList()
    protected fun texts(view: View) = visible(view).filterIsInstance<TextView>().map { it.text.toString() }.filter(String::isNotEmpty)
    protected fun descriptions(view: View) = visible(view).mapNotNull { it.contentDescription?.toString() }
}

/** What widgets show, and that all of it arrives. */
class WidgetRenderingTest : WidgetHost() {
    @Test fun zeroIsAValueAndEveryValueIsNamedForScreenReaders() {
        val view = widget(WidgetKind.OVERVIEW, data, 320, 280)
        val texts = texts(view)
        assertTrue("$texts", texts.containsAll(listOf("0%", "0.0 °C", "40%", "65%", "電池溫度", "記憶體")))
        for (name in listOf("電量 0%", "電池溫度 0.0 °C", "記憶體 40%", "儲存空間 65%", "重新取樣小工具資料"))
            assertTrue("$name: ${descriptions(view)}", descriptions(view).any { it.startsWith(name) })
        assertEquals(View.VISIBLE, view.findViewById<TextClock>(R.id.widget_clock).visibility)
        assertTrue(view.findViewById<TextClock>(R.id.widget_clock).text.isNotBlank())
        assertEquals(View.GONE, view.findViewById<View>(R.id.widget_ring_arc).visibility)
    }
    @Test fun simplifiedLanguageAlsoUpdatesWidgetLabelsAndAccessibility() {
        language("zh-CN")
        val view = widget(WidgetKind.OVERVIEW, data, 320, 280)
        assertTrue("${texts(view)}", texts(view).containsAll(listOf("电池温度", "内存")))
        assertTrue(descendants(view).any { it.id == R.id.widget_cell && it.contentDescription?.contains("电池温度") == true })
    }
    @Test fun wideWidgetUsesTheSharedRecognizedBrandMark() {
        val samsung = data.copy(model = "Galaxy S26 Ultra", brandMark = "SAMSUNG")
        val view = widget(WidgetKind.WIDE, samsung, 380, 220, WidgetSettings.defaults(WidgetKind.WIDE).copy(automatic = false))
        draw(view).save("wide-with-model")
        assertTrue("${texts(view)}", "Galaxy S26 Ultra" in texts(view))
        val logo = view.findViewById<ImageView>(R.id.widget_model_logo)
        assertEquals(View.VISIBLE, logo.visibility)
        assertNotNull(logo.drawable)
    }

    @Test fun deviceWidgetShowsEveryDeviceAndNeverTheModel() {
        val snapshot = data.copy(battery = "77%", batteryProgress = 77, model = "不應顯示的型號", connectedBatteries = listOf(ConnectedBattery("手機", 77, ConnectedBattery.Kind.PHONE),
            ConnectedBattery("耳機", 42, ConnectedBattery.Kind.HEADPHONES), ConnectedBattery("手錶", null, ConnectedBattery.Kind.WATCH), ConnectedBattery("其他裝置", 100, ConnectedBattery.Kind.ACCESSORY)))
        val wide = widget(WidgetKind.STRIP, snapshot, 360, 84)
        assertEquals(4, visible(wide).count { it.id == R.id.widget_battery_slot })
        assertTrue("${texts(wide)}", texts(wide).containsAll(listOf("手機", "耳機", "手錶", "其他裝置", "77%", "42%", "—", "100%")))
        val unknown = visible(wide).single { it.id == R.id.widget_battery_slot && it.contentDescription == "手錶 未知" }
        assertEquals("An unknown charge leaves the ring empty", View.GONE, unknown.findViewById<View>(R.id.widget_ring_arc).visibility)
        for ((width, height) in listOf(360 to 84, 150 to 84, 170 to 190, 335 to 290)) {
            val view = widget(WidgetKind.STRIP, snapshot, width, height)
            assertEquals("$width x $height", emptyList<String>(), WidgetChecks.problems(view))
            assertFalse("$width x $height", texts(view).any { "不應顯示的型號" in it })
            assertTrue("$width x $height ${descriptions(view)}", descriptions(view).any { it.startsWith("手機 77%") })
            draw(view).save("devices-${width}x$height")
        }
        val narrow = descriptions(widget(WidgetKind.STRIP, snapshot, 170, 190))
        assertTrue("$narrow", listOf("手機 77%", "耳機 42%", "手錶 未知", "其他裝置 100%").all { wanted -> narrow.any { it.startsWith(wanted) } })
    }
    @Test fun deviceWidgetSaysWhyThereIsNothingToShow() {
        val empty = WidgetPresentation.from(Snapshot(batteryPercent = null)).copy(connectedBatteries = listOf(ConnectedBattery("手機", null, ConnectedBattery.Kind.PHONE)), accessoryStatus = AccessoryStatus.NEEDS_PERMISSION)
        val settings = WidgetSettings.defaults(WidgetKind.STRIP).copy(background = WidgetBackground.TRANSPARENT)
        for ((width, height) in listOf(150 to 84, 300 to 84, 360 to 84, 303 to 285)) {
            val view = widget(WidgetKind.STRIP, empty, width, height, settings)
            assertEquals(View.GONE, view.findViewById<View>(R.id.widget_background_layer).visibility)
            assertTrue("$width x $height ${texts(view)}", "—" in texts(view))
            assertTrue("$width x $height ${descriptions(view)}", (texts(view) + descriptions(view)).any { "需允許藍牙裝置權限" in it })
        }
        assertTrue("A usual size says it in plain sight", "需允許藍牙裝置權限" in texts(widget(WidgetKind.STRIP, empty, 360, 84, settings)))
        // Where both do not fit in one line, the reason comes first and the time of the values below it.
        val narrow = widget(WidgetKind.STRIP, full.copy(connectedBatteries = full.connectedBatteries.take(1), accessoryStatus = AccessoryStatus.NEEDS_PERMISSION), 160, 185)
        draw(narrow).save("devices-reason-160x185")
        assertEquals(emptyList<String>(), WidgetChecks.problems(narrow))
        assertTrue("${texts(narrow)}", "需允許藍牙裝置權限" in texts(narrow) && texts(narrow).any { Regex("\\d\\d/\\d\\d ").containsMatchIn(it) })
    }
    /** Somebody who chose the devices has to learn why there are none. */
    @Test fun chosenDevicesShowADashAndTheReasonWhileThereAreNone() {
        val alone = full.copy(connectedBatteries = full.connectedBatteries.take(1), accessoryStatus = AccessoryStatus.OFF)
        val several = widget(WidgetKind.RESOURCES, alone, 335, 185, WidgetSettings(fields = setOf(WidgetField.BATTERY, WidgetField.MEMORY), showClock = false, showModel = false, showDevices = true))
        assertTrue("${descriptions(several)}", descriptions(several).any { it.startsWith("已連線裝置 未知") && "藍牙已關閉" in it })
        assertTrue("${texts(several)}", "—" in texts(several))
        val only = widget(WidgetKind.RESOURCES, alone, 335, 185, WidgetSettings(fields = emptySet(), showClock = false, showModel = false, showDevices = true))
        assertTrue("${texts(only)}", texts(only).containsAll(listOf("—", "藍牙已關閉")))
        val there = widget(WidgetKind.RESOURCES, full, 335, 185, WidgetSettings(fields = emptySet(), showClock = false, showModel = false, showDevices = true))
        assertTrue("${texts(there)}", "42%" in texts(there) && "—" !in texts(there))
        assertFalse("A widget that fills itself leaves missing devices out", texts(widget(WidgetKind.OVERVIEW, alone, 335, 390)).any { it == "—" })
    }
    /** Bluetooth is only asked for widgets with room for the answer, so that limit must never be too strict. */
    @Test fun everySizeThatCanShowDevicesAsksForThem() {
        val many = full.copy(connectedBatteries = full.connectedBatteries + ConnectedBattery("Watch", 65, ConnectedBattery.Kind.WATCH))
        val few = many.copy(cpu = "—", traffic = "—", uptime = "—")
        val missed = ArrayList<String>()
        for (font in listOf(.85f, 1f, 1.3f)) for ((name, data) in listOf("all values" to many, "few values" to few)) {
            val on = context.createConfigurationContext(Configuration(context.resources.configuration).apply { fontScale = font })
            val composer = WidgetComposer(on, WidgetKind.OVERVIEW, 1, data, WidgetSettings.defaults(WidgetKind.OVERVIEW), preview = true, wallpaper = null)
            for (width in 44..700 step 12) for (height in 40..440 step 12) if (!WidgetSizes.haveRoomForDevices(width.toFloat(), height.toFloat()) &&
                composer.chosen(width.toFloat(), height.toFloat()).showDevices) missed += "$name $font ${width}x$height"
        }
        assertTrue("${missed.size}\n" + missed.take(60).joinToString("\n"), missed.isEmpty())
    }
    @Test fun previewKnowsTheRoomOnTheScreenInUse() {
        fun sizes(vararg sizes: Pair<Int, Int>) = sizes.map { (width, height) -> SizeF(width.toFloat(), height.toFloat()) }
        fun check(expected: Pair<Int, Int>, from: List<SizeF>, upright: Boolean, large: Boolean) = assertEquals(sizes(expected).single(), WidgetSizes.onThisScreen(from, upright, large))
        val phone = sizes(335 to 185, 624 to 102)
        check(335 to 185, phone, upright = true, large = false); check(624 to 102, phone, upright = false, large = false)
        // 4 x 2 on a phone that unfolds: small screen upright, large screen upright and lying.
        val foldable = sizes(339 to 170, 503 to 154, 565 to 132)
        check(339 to 170, foldable, upright = true, large = false)
        check(503 to 154, foldable, upright = true, large = true); check(565 to 132, foldable, upright = false, large = true)
        // The same with a small screen that also turns.
        val turning = foldable + sizes(640 to 90)
        check(339 to 170, turning, upright = true, large = false); check(640 to 90, turning, upright = false, large = false)
        check(503 to 154, turning, upright = true, large = true); check(565 to 132, turning, upright = false, large = true)
        val tablet = sizes(420 to 210, 600 to 160)
        check(420 to 210, tablet, upright = true, large = true); check(600 to 160, tablet, upright = false, large = true)
        assertNull(WidgetSizes.onThisScreen(emptyList(), upright = true, large = false))
    }

    @Test fun unknownDataHasDashesAndNoProgress() {
        for (kind in WidgetKind.entries) for ((width, height) in listOf(75 to 85, 160 to 185, 335 to 290)) {
            val view = widget(kind, WidgetPresentation.from(Snapshot()), width, height)
            assertTrue("$kind ${texts(view)}", "—" in texts(view))
            assertFalse("$kind ${texts(view)}", texts(view).any { it == "0%" || "null" in it })
            assertTrue(visible(view).none { it.id == R.id.widget_metric_progress || it.id == R.id.widget_ring_arc || it.id == R.id.widget_bar_fill })
        }
    }

    /** No size and no missing value may leave Chinese words in an English widget. */
    @Test fun englishWidgetsAreEnglishEverywhere() {
        language("en")
        val phone = listOf(ConnectedBattery("手機", 78, ConnectedBattery.Kind.PHONE))
        val states = listOf(full, WidgetPresentation.from(Snapshot()), full.copy(connectedBatteries = phone, accessoryStatus = AccessoryStatus.NONE), full.copy(connectedBatteries = phone, accessoryStatus = AccessoryStatus.NEEDS_PERMISSION))
        val chinese = Regex("[\\u3400-\\u9FFF]")
        for (kind in WidgetKind.entries) for (data in states) for ((width, height) in listOf(75 to 85, 128 to 185, 160 to 185, 335 to 45, 335 to 85, 335 to 185, 335 to 390))
            for (settings in listOf(WidgetSettings.defaults(kind), WidgetSettings(fields = WidgetField.entries.toSet(), showDevices = true))) {
                val view = widget(kind, data, width, height, settings)
                val left = (texts(view) + descriptions(view)).filter(chinese::containsMatchIn)
                assertTrue("$kind $width x $height: $left", left.isEmpty())
            }
    }
    @Test fun temperatureFollowsTheUnitOfTheApp() {
        val store = context.getSharedPreferences("display", 0)
        assertTrue("31.2 °C" in texts(widget(WidgetKind.BATTERY, full, 160, 185)))
        store.edit().putString("temperature_unit", "f").commit()
        try {
            val view = widget(WidgetKind.BATTERY, full, 160, 185)
            assertTrue("${texts(view)}", "88.2 °F" in texts(view) && texts(view).none { "°C" in it })
            assertTrue("${descriptions(view)}", descriptions(view).any { it.startsWith("電池溫度 88.2 °F") })
            assertTrue("A missing value stays a dash", texts(widget(WidgetKind.BATTERY, WidgetPresentation.from(Snapshot()), 160, 185)).none { "°" in it })
        } finally { store.edit().putString("temperature_unit", "c").commit() }
    }

    /** The launcher runs the clock in the system's language. The time of the sample stands in a sentence of the app. */
    @Test fun timesFollowTheirLanguage() {
        val before = Locale.getDefault()
        val zone = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
            for ((tag, chosen, morning) in listOf(Triple("en-US", "en", "3:20 AM"), Triple("zh-TW", "zh-TW", "上午3:20"), Triple("zh-CN", "zh-CN", "上午3:20"),
                Triple("zh-TW", "en", "3:20 AM"), Triple("en-US", "zh-TW", "上午3:20"))) {
                Locale.setDefault(Locale.forLanguageTag(tag))
                context.getSharedPreferences("display", 0).edit().putString("language", chosen).commit()
                val shown = texts(widget(WidgetKind.RESOURCES, full, 335, 185))
                assertTrue("$tag: $shown", shown.any { it.endsWith(morning) })
                val clock = visible(widget(WidgetKind.OVERVIEW, full, 335, 120, WidgetSettings(fields = setOf(WidgetField.CPU, WidgetField.UPTIME)))).filterIsInstance<TextClock>().first()
                assertTrue("$tag: ${clock.text}", clock.text.any { it.isLetter() })
            }
            Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, "24")
            assertTrue(texts(widget(WidgetKind.RESOURCES, full, 335, 185)).any { it.endsWith("03:20") })
        } finally {
            Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, null)
            Locale.setDefault(before)
            TimeZone.setDefault(zone)
        }
    }

    /** A launcher keeps the running clock through every update, and a new one is never empty. */
    @Test fun clockKeepsRunningThroughUpdates() {
        val holder = FrameLayout(context)
        val first = WidgetRenderer.create(context, WidgetKind.OVERVIEW, 71, full, 335, 290, WidgetSettings(), preview = true)
        // Not on any screen yet, so nobody told the clock that it can be seen.
        val view = first.apply(context, holder)
        val clock = view.findViewById<TextClock>(R.id.widget_clock)
        val date = view.findViewById<TextClock>(R.id.widget_date)
        assertTrue("${clock.text} ${date.text}", clock.text.isNotBlank() && date.text.isNotBlank())
        for (update in listOf(data, full.copy(battery = "12%"), full))
            for ((width, height) in listOf(335 to 290, 310 to 290, 325 to 290)) {
                WidgetRenderer.create(context, WidgetKind.OVERVIEW, 71, update, width, height, WidgetSettings(), preview = true).reapply(context, view)
                assertSame("$width x $height", clock, view.findViewById<TextClock>(R.id.widget_clock))
                assertSame("$width x $height", date, view.findViewById<TextClock>(R.id.widget_date))
            }
        assertEquals(1, descendants(view).count { it.id == R.id.widget_clock })
    }

    /** Launchers put new values into the widget they already show. It has to look like one that was made for them. */
    @Test fun usedWidgetsLookLikeNewOnes() {
        val states = listOf(full to WidgetSettings(), data to WidgetSettings(), full to transparent,
            full to WidgetSettings(fields = setOf(WidgetField.BATTERY, WidgetField.CPU), showClock = false, showModel = true),
            full to WidgetSettings(fields = setOf(WidgetField.CPU, WidgetField.UPTIME), showClock = true, showModel = false), full.copy(brandMark = "SAMSUNG") to WidgetSettings())
        for (kind in listOf(WidgetKind.OVERVIEW, WidgetKind.RESOURCES, WidgetKind.STRIP)) {
            val start = WidgetRenderer.create(context, kind, 71, full, 335, 290, WidgetSettings(), preview = true)
            var layout = start.layoutId
            var used = laidOut(start, 335, 290)
            var reused = 0
            for ((width, height) in listOf(335 to 290, 335 to 185, 335 to 85, 160 to 185, 160 to 85, 75 to 85, 250 to 180, 335 to 390, 600 to 180, 335 to 290)) for ((values, settings) in states) {
                val views = WidgetRenderer.create(context, kind, 71, values, width, height, settings, preview = true)
                val new = laidOut(views, width, height)
                val fresh = draw(new)
                // Every launcher starts anew when the layout is another one.
                if (views.layoutId != layout) { layout = views.layoutId; used = new; continue }
                reused++
                val holder = FrameLayout(context)
                (used.parent as? ViewGroup)?.removeView(used)
                activity.get().setContentView(holder)
                holder.addView(used)
                views.reapply(context, used)
                val w = (width * context.resources.displayMetrics.density).toInt()
                val h = (height * context.resources.displayMetrics.density).toInt()
                repeat(2) {
                    holder.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
                    holder.layout(0, 0, w, h)
                }
                val again = draw(used)
                if (!fresh.sameAs(again)) { fresh.save("used-new"); again.save("used-old") }
                assertTrue("$kind $width x $height $settings", fresh.sameAs(again))
            }
            assertTrue("$kind: $reused", reused >= 30)
        }
    }

    /** Percentages have to look like percentages, on the oldest and on the newest Android. */
    @Test @Config(sdk = [26, 34, 36]) fun ringsAndBarsAreFilledAsFarAsTheirValue() {
        val red = 0xFFFF0000.toInt()
        fun filled(percent: Int, fields: Set<WidgetField>): Int {
            // A nearly empty battery has its own color.
            val wanted = if (WidgetField.BATTERY in fields && percent < 20) WidgetGlassTokens.LOW_BATTERY_ON_DARK else red
            val value = full.copy(battery = "$percent%", batteryProgress = percent, memory = "$percent%", memoryProgress = percent)
            val settings = transparent.copy(accentColor = red, textColor = Color.WHITE, fields = fields, showClock = false, showModel = false)
            val picture = draw(widget(WidgetKind.BATTERY, value, 160, if (WidgetField.MEMORY in fields) 40 else 160, settings))
            // The refresh button has the same color, so its corner does not count.
            val pixels = IntArray(picture.width * picture.height).also { picture.getPixels(it, 0, picture.width, 0, 0, picture.width, picture.height) }
            val corner = 40 * context.resources.displayMetrics.density
            return pixels.indices.count { i -> pixels[i] == wanted && !(i % picture.width > picture.width - corner && (WidgetField.MEMORY in fields || i / picture.width < corner)) }
        }
        val rings = listOf(0, 1, 15, 50, 100).associateWith { filled(it, setOf(WidgetField.BATTERY)) }
        assertEquals("$rings", 0, rings.getValue(0))
        assertTrue("$rings", rings.getValue(1) > 0)
        assertTrue("$rings", rings.values.zipWithNext().all { (less, more) -> more > less })
        assertEquals("$rings", .5f, rings.getValue(50) / rings.getValue(100).toFloat(), .05f)
        assertEquals("$rings", .15f, rings.getValue(15) / rings.getValue(100).toFloat(), .05f)
        val bars = listOf(0, 1, 15, 50).associateWith { filled(it, setOf(WidgetField.MEMORY)) }
        assertEquals("$bars", 0, bars.getValue(0))
        assertTrue("$bars", bars.values.zipWithNext().all { (less, more) -> more > less })
    }

    /** The system refuses a widget as a whole when it calls a method that is not allowed there. */
    @Test @Config(sdk = [26, 36]) fun everyAndroidVersionAcceptsAllParts() {
        for (kind in WidgetKind.entries) for ((width, height) in listOf(75 to 85, 160 to 185, 335 to 85, 335 to 185, 335 to 390))
            for (settings in listOf(WidgetSettings.defaults(kind), transparent.copy(fields = WidgetField.entries.toSet(), showDevices = true),
                WidgetSettings(background = WidgetBackground.SOLID, backgroundColor = 0xFFE5485D.toInt(), tone = WidgetTone.LIGHT))) {
                val view = widget(kind, full, width, height, settings)
                assertEquals("$kind $width x $height", emptyList<String>(), WidgetChecks.problems(view))
            }
        val busy = WidgetComposer(context, WidgetKind.BATTERY, 1, full, WidgetSettings.defaults(WidgetKind.BATTERY), preview = true, busy = true).views(160f, 185f)
        assertEquals(1, visible(laidOut(busy, 160, 185)).count { it is ProgressBar })
    }

    /** One cell has no room for the button, but its tap can be set to ask for new values. */
    @Test fun everySizeShowsThatNewValuesAreBeingRead() {
        for (kind in WidgetKind.entries) for ((width, height) in listOf(60 to 85, 75 to 85, 160 to 185, 335 to 45, 335 to 185)) {
            fun composer(busy: Boolean) = WidgetComposer(context, kind, 1, full, WidgetSettings.defaults(kind), preview = true, busy = busy).views(width.toFloat(), height.toFloat())
            val normal = laidOut(composer(false), width, height)
            assertEquals("$kind $width x $height", 0, visible(normal).count { it is ProgressBar })
            val before = texts(normal)
            // Launchers change the views they already have.
            composer(true).reapply(context, normal)
            assertEquals("$kind $width x $height", 1, visible(normal).count { it is ProgressBar })
            if (visible(normal).none { it.id == R.id.widget_refresh }) assertEquals("$kind $width x $height: ${texts(normal)}", emptyList<String>(), texts(normal))
            composer(false).reapply(context, normal)
            assertEquals("$kind $width x $height", 0, visible(normal).count { it is ProgressBar })
            assertEquals("$kind $width x $height", before, texts(normal))
        }
    }
    /** The bar and all other sizes have different layouts; views of one must not be reused for the other. */
    @Test fun previewShowsEverythingAfterEachChangeOfSize() {
        val devices = full.copy(connectedBatteries = full.connectedBatteries + ConnectedBattery("Watch", 65, ConnectedBattery.Kind.WATCH) + ConnectedBattery("Pen", 100, ConnectedBattery.Kind.ACCESSORY))
        val composer = WidgetComposer(context, WidgetKind.STRIP, 1, devices, WidgetSettings.defaults(WidgetKind.STRIP), preview = true)
        val bar = composer.views(360f, 84f) to (360 to 84)
        val tall = composer.views(170f, 190f) to (170 to 190)
        assertNotEquals(bar.first.layoutId, tall.first.layoutId)
        val host = PictureLayout(activity.get())
        activity.get().setContentView(host)
        val density = context.resources.displayMetrics.density
        for ((views, size) in listOf(bar, tall, bar, tall)) {
            host.show(views)
            val (width, height) = size
            val expected = texts(laidOut(composer.views(width.toFloat(), height.toFloat()), width, height))
            activity.get().setContentView(host)
            repeat(2) {
                host.measure(View.MeasureSpec.makeMeasureSpec((width * density).toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec((height * density).toInt(), View.MeasureSpec.EXACTLY))
                host.layout(0, 0, host.measuredWidth, host.measuredHeight)
            }
            assertEquals(1, host.childCount)
            assertEquals("$size", expected, texts(host.getChildAt(0)))
            assertEquals("$size", emptyList<String>(), WidgetChecks.problems(host.getChildAt(0)))
        }
    }
}

/** Glass, colors, settings, and what launchers read before a widget exists. */
class WidgetGlassRenderingTest : WidgetHost() {
    @Test fun switchingFromGlassToTransparentRemovesAllBackgroundsAndDecorations() {
        val view = widget(WidgetKind.OVERVIEW, data, 320, 280)
        assertNotNull(view.findViewById<ImageView>(R.id.widget_background_layer).drawable)
        assertEquals(View.VISIBLE, view.findViewById<View>(R.id.widget_rim).visibility)
        WidgetRenderer.create(context, WidgetKind.OVERVIEW, 71, data, 320, 280, transparent, preview = true).reapply(context, view)
        assertNull(view.findViewById<ImageView>(R.id.widget_background_layer).drawable)
        assertEquals(View.GONE, view.findViewById<View>(R.id.widget_background_layer).visibility)
        assertEquals(View.GONE, view.findViewById<View>(R.id.widget_rim).visibility)
        descendants(view).forEach { assertNull("Background at ${it.id}", it.background); assertEquals(0f, it.elevation) }
    }
    @Test fun glassFadesWithItsOpacityAndStaysMoreSeeThroughThanAPlainColor() {
        /** The empty panel. */
        fun picture(settings: WidgetSettings) = draw(widget(WidgetKind.SINGLE, data, 320, 280, settings).apply {
            for (id in intArrayOf(R.id.widget_metrics, R.id.widget_button)) findViewById<View>(id).visibility = View.GONE })
        fun strongest(picture: Bitmap) = IntArray(picture.width * picture.height).also { picture.getPixels(it, 0, picture.width, 0, 0, picture.width, picture.height) }.maxOf(Color::alpha)
        fun middle(picture: Bitmap) = Color.alpha(picture.getPixel(picture.width / 2, picture.height * 3 / 4))
        val glass = listOf(0, 5, 15, 30, 60, 100).associateWith { picture(WidgetSettings(opacity = it)) }
        assertEquals("Nothing is drawn at 0 %", 0, strongest(glass.getValue(0)))
        assertTrue("The light on the edge fades as well: ${glass.mapValues { strongest(it.value) }}", glass.values.map(::strongest).zipWithNext().all { (less, more) -> more >= less } && strongest(glass.getValue(5)) < 70)
        assertTrue("${glass.mapValues { middle(it.value) }}", glass.values.map(::middle).zipWithNext().all { (less, more) -> more > less })
        assertTrue("Even the strongest glass lets something through", middle(glass.getValue(100)) < middle(picture(WidgetSettings(background = WidgetBackground.SOLID, opacity = 100))) - 8)
        val night = WidgetGlass.look(context, WidgetSettings(), WidgetWallpaper(listOf(0xFF14213D.toInt()), false)).film!!
        assertTrue("In front of a dark wallpaper the usual glass is nearly clear", Color.alpha(night) < 80)
        for (picture in listOf(glass.getValue(100), picture(WidgetSettings(background = WidgetBackground.SOLID, opacity = 100)))) {
            assertEquals("Round corners", 0, Color.alpha(picture.getPixel(0, 0)))
            assertEquals("Round corners", 0, Color.alpha(picture.getPixel(picture.width - 1, picture.height - 1)))
        }
    }

    /** A plain navy widget of version 0.7.5 must not turn white on a bright wallpaper. */
    @Test fun plainColorsOfTheLastVersionLookTheSameOnEveryWallpaper() {
        val stored = WidgetSettings.decode(mapOf("background" to "SOLID", "opacity" to "80", "backgroundColor" to "${0xFF162237.toInt()}", "textColor" to "${0xFFEDF3FF.toInt()}", "accentColor" to "${0xFF76E1C3.toInt()}"), WidgetKind.OVERVIEW)
        for (wallpaper in listOf(null, WidgetWallpaper(listOf(Color.WHITE), true), WidgetWallpaper(listOf(Color.BLACK), false))) {
            val look = WidgetGlass.look(context, stored, wallpaper)
            assertEquals("$wallpaper", 0x162237, look.film!! and 0xFFFFFF)
            assertTrue("$wallpaper", look.onDark)
        }
    }

    @Test fun eachWidgetHasIndependentSettingsAndDeletionIsIsolated() {
        val store = WidgetSettingsStore(context)
        store.save(901, WidgetSettings(background = WidgetBackground.TRANSPARENT, click = WidgetClick.NONE))
        store.save(902, WidgetSettings(background = WidgetBackground.SOLID, showClock = false))
        assertEquals(WidgetBackground.TRANSPARENT, store.load(901, WidgetKind.OVERVIEW).background)
        assertEquals(WidgetBackground.SOLID, store.load(902, WidgetKind.BATTERY).background)
        store.delete(901)
        assertEquals(WidgetSettings.defaults(WidgetKind.OVERVIEW), store.load(901, WidgetKind.OVERVIEW))
        assertFalse(store.load(902, WidgetKind.BATTERY).showClock)
        store.delete(902)
    }

    /** Nothing tells a stopped app about a new wallpaper or text size, so every start of its process compares and draws all widgets anew if needed. */
    @Test fun allWidgetsFollowTheirSurroundingsWhenTheAppAwakes() {
        fun settle() = CountDownLatch(1).let { done -> WidgetUpdates.inBackground { done.countDown() }; assertTrue(done.await(30, TimeUnit.SECONDS)) }
        val host = Shadows.shadowOf(AppWidgetManager.getInstance(context))
        val store = WidgetSettingsStore(context)
        val ids = listOf(BatteryWidgetProvider::class.java, SingleWidgetProvider::class.java, RowWidgetProvider::class.java).map { host.createWidget(it, R.layout.widget_loading) }
        ids.forEach { store.save(it, WidgetSettings(showClock = false)) }
        settle()
        fun oldOnes(): Int {
            ids.forEach { id -> descendants(host.getViewFor(id)).filterIsInstance<TextView>().forEach { it.text = "old" } }
            WidgetUpdates.followWallpaper(context)
            settle()
            return ids.count { id -> texts(host.getViewFor(id)).all { it == "old" } }
        }
        store.drawnFor = "another wallpaper"
        assertEquals("All follow together", 0, oldOnes())
        assertNotEquals("another wallpaper", store.drawnFor)
        assertEquals("Nothing is drawn without a reason", ids.size, oldOnes())
        RuntimeEnvironment.setQualifiers("+night")
        assertEquals("Some may follow the dark mode of the phone", 0, oldOnes())
        // It is kept next to the settings of the single widgets.
        store.delete(ids.first())
        assertNotNull(store.drawnFor)
        assertEquals(WidgetSettings.defaults(WidgetKind.BATTERY), store.load(ids.first(), WidgetKind.BATTERY))
        ids.forEach(store::delete)
    }

    @Test fun ownSelectionHoldsExactlyWhatEachSizeShows() {
        val composer = WidgetComposer(context, WidgetKind.OVERVIEW, 41, full, WidgetSettings.defaults(WidgetKind.OVERVIEW), preview = true)
        val small = composer.chosen(71f, 85f)
        assertEquals(setOf(WidgetField.BATTERY, WidgetField.TEMPERATURE), small.fields)
        assertFalse(small.showDevices); assertFalse(small.showClock); assertFalse(small.showModel); assertFalse(small.automatic)
        val large = composer.chosen(335f, 391f)
        assertEquals(WidgetField.entries.toSet(), large.fields)
        assertTrue(large.showDevices); assertTrue(large.showClock)
    }

    @Test fun lightDarkResizeAndFontScaleRenderMatrix() {
        for (mode in WidgetBackground.entries) for (dark in listOf(false, true)) for (font in listOf(1f, 1.6f)) {
            val config = Configuration(context.resources.configuration).apply {
                fontScale = font
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
            }
            val themed = context.createConfigurationContext(config)
            val settings = WidgetSettings(background = mode, backgroundColor = if (dark) 0xFF162237.toInt() else 0xFFF8FBFD.toInt(), textColor = if (dark) 0xFFEDF3FF.toInt() else 0xFF142537.toInt(),
                accentColor = if (dark) 0xFF76E1C3.toInt() else 0xFF096B56.toInt())
            for (width in listOf(200, 320)) {
                val height = if (font > 1f || width < 260) 420 else 280
                val view = widget(WidgetKind.OVERVIEW, data, width, height, settings, themed)
                val name = "${mode.name}-${if (dark) "dark" else "light"}-$width-$font"
                assertEquals(name, emptyList<String>(), WidgetChecks.problems(view))
                assertTrue(name, view.findViewById<TextClock>(R.id.widget_clock).text.isNotBlank())
                assertTrue("$name ${descriptions(view)}", listOf("電量", "電池溫度", "記憶體", "儲存空間").all { field -> descriptions(view).any { it.startsWith(field) } })
                val picture = draw(view)
                picture.save("widget-$name")
                if (mode == WidgetBackground.TRANSPARENT) assertEquals(0, Color.alpha(picture.getPixel(picture.width / 2, 0)))
            }
        }
    }

    /** Contrast of [color] on the glass of [look] in front of the least suitable color of the wallpaper, in the light at the top or below it. */
    private fun contrast(color: Int, look: WidgetLook, wallpaper: List<Int>) = wallpaper.minOf { paper ->
        val glass = look.film?.let { ColorUtils.compositeColors(it, paper) } ?: paper
        minOf(ColorUtils.calculateContrast(color, glass), ColorUtils.calculateContrast(color, ColorUtils.compositeColors(look.sheen, glass)))
    }

    /** All texts on clear, tinted and light glass, the small ones as well, measured against the wallpaper's own main colors. */
    @Test fun textStaysReadableOnTypicalWallpapers() {
        fun colors(vararg colors: Long) = colors.map(Long::toInt)
        val wallpapers = mapOf("black" to colors(0xFF000000), "navy" to colors(0xFF14213D, 0xFF27406B), "gray" to colors(0xFF808080), "photo" to colors(0xFF1D2B3A, 0xFF7A8C99, 0xFFC9B79C),
            "beach" to colors(0xFFE9D8B4, 0xFF5BA7C9, 0xFF2E5A6E), "dusk" to colors(0xFF1D2F6F, 0xFF8E5AA8, 0xFFE58F7B), "cloudy" to colors(0xFFB0B0B0), "unknown" to WidgetGlassTokens.UNKNOWN_WALLPAPER,
            "pastel" to colors(0xFFF3D9E5, 0xFFD6E6F7), "white" to colors(0xFFFFFFFF))
        val weak = ArrayList<String>()
        for ((name, wallpaper) in wallpapers) for (tone in listOf(WidgetTone.AUTO, WidgetTone.DARK, WidgetTone.LIGHT)) for (tint in listOf(null) + WidgetGlassTokens.TINTS.map { it.second }) {
            if (tint != null && tone != WidgetTone.AUTO) continue
            val look = WidgetGlass.look(context, WidgetSettings(backgroundColor = tint, tone = tone), WidgetWallpaper(wallpaper, name == "white" || name == "pastel").takeIf { name != "unknown" })
            val (text, label, detail) = listOf(look.text, look.label, look.detail).map { contrast(it, look, wallpaper) }
            if (text < (if (tint == null) 4.9 else 4.5) || minOf(label, detail) < 4.5) weak += "$name $tone ${tint?.let(Integer::toHexString)}: $text $label $detail"
            // The text takes the color that lets the glass keep its own: orange must not turn into brown.
            if (tint != null && ColorUtils.calculateLuminance(tint) > .3) listOf<(Int) -> Int>(Color::red, Color::green, Color::blue).map { it(tint) to it(look.film!!) }.maxBy { it.first }.let { (chosen, shown) ->
                if (shown < chosen * .55) weak += "$name ${Integer.toHexString(tint)} became ${Integer.toHexString(look.film!!)}" }
        }
        assertTrue(weak.joinToString("\n"), weak.isEmpty())
        // Where the wallpaper leaves enough room, small texts still step back behind the values.
        val night = WidgetGlass.look(context, WidgetSettings(), WidgetWallpaper(wallpapers.getValue("navy"), false))
        assertTrue(Color.alpha(night.text) > Color.alpha(night.label) && Color.alpha(night.label) > Color.alpha(night.detail))
    }

    /** Without glass nothing helps the text but the better one of both colors. */
    @Test fun textWithoutBackgroundTakesTheColorThatReadsBetter() {
        for (gray in 0..255 step 15) {
            val paper = listOf(Color.rgb(gray, gray, gray))
            val look = WidgetGlass.look(context, transparent, WidgetWallpaper(paper, false))
            val dark = context.getColor(R.color.widget_on_light) or OPAQUE
            assertEquals("$gray", ColorUtils.calculateContrast(Color.WHITE, paper[0]) >= ColorUtils.calculateContrast(dark, paper[0]), look.onDark)
            for (color in listOf(look.text, look.label, look.detail)) assertTrue("$gray: ${contrast(color, look, paper)}", contrast(color, look, paper) >= 4.2)
        }
    }

    /** The wallpaper decides about dark or light glass, unless somebody wants the widget to follow the dark mode of the phone. */
    @Test fun brightnessFollowsTheSystemOnlyWhenChosen() {
        fun phone(night: Boolean) = context.createConfigurationContext(Configuration(context.resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO })
        assertEquals(WidgetTone.AUTO, WidgetSettings().tone)
        for (paper in listOf(null, WidgetWallpaper(listOf(Color.WHITE), true), WidgetWallpaper(listOf(0xFF14213D.toInt()), false))) for (background in WidgetBackground.entries) {
            val settings = WidgetSettings(background = background, opacity = if (background == WidgetBackground.SOLID) 100 else 30)
            fun look(night: Boolean, tone: WidgetTone) = WidgetGlass.look(phone(night), settings.copy(tone = tone), paper)
            for (night in listOf(false, true)) {
                val look = look(night, WidgetTone.SYSTEM)
                assertEquals("$paper $background", night, look.onDark)
                if (background != WidgetBackground.TRANSPARENT) assertTrue("$paper $background", contrast(look.text, look, paper?.colors ?: WidgetGlassTokens.UNKNOWN_WALLPAPER) > 4.9)
            }
            assertEquals("$paper $background", look(false, WidgetTone.AUTO).onDark, look(true, WidgetTone.AUTO).onDark)
        }
    }

    /** Somebody changes a dark wallpaper to a white one while the app is not running: launchers then ask for the other layout by themselves. */
    @Test @Config(sdk = [34, 36]) fun whiteTextStaysReadableWhenTheWallpaperTurnsBright() {
        val night = WidgetWallpaper(listOf(0xFF14213D.toInt()), false)
        /** AppWidgetHostView does the same after setOnLightBackground(true). */
        fun RemoteViews.onLightBackground() = RemoteViews::class.java.getMethod("getDarkTextViews").invoke(this) as RemoteViews
        fun host(kind: WidgetKind, settings: WidgetSettings, wallpaper: WidgetWallpaper?, size: Pair<Int, Int>, bright: Boolean): View {
            val views = WidgetComposer(context, kind, 1, full, settings, preview = true, wallpaper = wallpaper).views(size.first.toFloat(), size.second.toFloat())
            return laidOut(if (bright) views.onLightBackground() else views, size.first, size.second)
        }
        fun veil(view: View) = view.findViewById<View>(R.id.widget_veil)
        for (kind in listOf(WidgetKind.OVERVIEW, WidgetKind.STRIP)) for (size in listOf(75 to 85, 160 to 185, 335 to 85, 335 to 290)) {
            for (tint in listOf(null) + WidgetGlassTokens.TINTS.map { it.second }) {
                val settings = WidgetSettings(backgroundColor = tint)
                if (!WidgetGlass.look(context, settings, night).onDark) continue
                val name = "$kind $size ${tint?.let(Integer::toHexString)}"
                assertNull(name, veil(host(kind, settings, night, size, bright = false)))
                val view = host(kind, settings, night, size, bright = true)
                assertNotNull(name, veil(view))
                assertEquals(name, texts(host(kind, settings, night, size, bright = false)), texts(view))
                val empty = view.apply { for (id in intArrayOf(R.id.widget_metrics, R.id.widget_battery_slots, R.id.widget_button)) findViewById<View>(id)?.visibility = View.INVISIBLE }
                val picture = Bitmap.createBitmap(empty.width, empty.height, Bitmap.Config.ARGB_8888).also { val canvas = Canvas(it); canvas.drawColor(Color.WHITE); empty.draw(canvas) }
                val contrast = (1..9).minOf { ColorUtils.calculateContrast(Color.WHITE, picture.getPixel(picture.width / 2, picture.height * it / 10)) }
                // The brightest spot of the sheen; without the veil it is about 1.2, and 1.0 on white glass.
                assertTrue("$name: $contrast", contrast > when (tint) { null -> 4.8; Color.WHITE -> 2.9; else -> 3.6 })
                assertEquals("$name: round corners", Color.WHITE, picture.getPixel(0, 0))
            }
            // Nothing is left to do once the widget knows the bright wallpaper, and no background means none.
            assertNull(veil(host(kind, WidgetSettings(tone = WidgetTone.DARK), WidgetWallpaper(listOf(Color.WHITE), true), size, bright = true)))
            assertNull(veil(host(kind, transparent, night, size, bright = true)))
        }
        // Launchers may call a wallpaper bright that Android does not. Glass that is already darker because of it must hardly change then.
        fun veil(vararg colors: Long) = WidgetGlass.veil(WidgetGlass.look(context, WidgetSettings(tone = WidgetTone.DARK), WidgetWallpaper(colors.map(Long::toInt), false)))
        assertTrue("${veil(0xFF14213D)}", veil(0xFF14213D) in 130..184)
        assertTrue("${veil(0xFFC0C0C0)}", veil(0xFFC0C0C0) in 1..75)
        assertTrue("${veil(0xFFF0F0F0)}", veil(0xFFF0F0F0) < 30)
        assertEquals(0, WidgetGlass.veil(WidgetGlass.look(context, WidgetSettings(background = WidgetBackground.SOLID, opacity = 100, tone = WidgetTone.DARK), night)))
        // Launchers get all sizes in one parcel.
        val all = WidgetSizes.remoteViews(Bundle(), WidgetKind.OVERVIEW, WidgetComposer(context, WidgetKind.OVERVIEW, 1, full, WidgetSettings(), preview = true, wallpaper = night)::views)
        assertNotNull(veil(laidOut(all.onLightBackground(), 335, 290)))
    }

    /** All sizes of a widget travel together; the system drops updates that are too large. */
    @Test fun allSizesTogetherAreSmallEnoughToBeSent() {
        for (kind in WidgetKind.entries) {
            val composer = WidgetComposer(context, kind, 1, full, WidgetSettings.defaults(kind))
            val parcel = Parcel.obtain()
            try {
                WidgetSizes.remoteViews(Bundle(), kind, composer::views).writeToParcel(parcel, 0)
                assertTrue("$kind takes ${parcel.dataSize()} bytes", parcel.dataSize() in 10_000..220_000)
            } finally { parcel.recycle() }
        }
    }

    @Test @Config(qualifiers = "zh-rCN-w411dp-h891dp-xhdpi") fun pickerDescriptionsUseSimplifiedSystemResources() {
        assertTrue(context.getString(R.string.widget_overview_description).contains("内存"))
        assertTrue(context.getString(R.string.widget_battery_description).contains("电池温度"))
    }
    /** The launcher's list follows the same rule as the app: Traditional or Simplified Chinese by the script, English for everybody else. */
    @Test fun pickerTextsFollowTheSystemLanguage() {
        for ((qualifier, word, name) in listOf(Triple("zh-rTW", "記憶體", "大型"), Triple("zh-rHK", "記憶體", "大型"), Triple("zh-rMO", "記憶體", "大型"), Triple("zh-rCN", "内存", "大型"), Triple("zh-rSG", "内存", "大型"),
            Triple("en-rUS", "memory", "Large"), Triple("en-rGB", "memory", "Large"), Triple("de-rDE", "memory", "Large"), Triple("ja-rJP", "memory", "Large"))) {
            RuntimeEnvironment.setQualifiers("$qualifier-w411dp-h891dp-xhdpi")
            assertTrue("$qualifier: ${context.getString(R.string.widget_overview_description)}", word in context.getString(R.string.widget_overview_description))
            assertEquals(qualifier, "Galaxy Box · $name", context.getString(R.string.widget_overview_name))
        }
    }

    /** Dark and light glass need separate layouts because a widget cannot switch text styles; nothing else may differ. */
    @Test fun darkAndLightLayoutsAreTheSame() {
        val layouts = File("src/main/res/layout").listFiles().orEmpty().filter { it.name.startsWith("widget_") }
        val dark = layouts.filter { it.name.endsWith("_dark.xml") }
        assertTrue(dark.size >= 10)
        for (file in dark) {
            val light = File(file.path.replace("_dark.xml", "_light.xml"))
            assertEquals(file.name, file.readText().replace("Dark", "").replace("_dark", ""), light.readText().replace("Light", "").replace("_light", ""))
        }
    }

    /** Android 16 may offer widgets for the lock screen unless they say no; nothing else differs there. */
    @Test fun widgetsStayOffTheLockScreen() {
        fun content(file: File) = file.readText().replace("\r", "").substringAfter("<appwidget-provider")
        val names = File("src/main/res/xml").listFiles().orEmpty().map { it.name }.filter { it.startsWith("widget_") && it.endsWith("_info.xml") }
        assertEquals(WidgetKind.entries.size, names.size)
        for (name in names) assertEquals(name, content(File("src/main/res/xml/$name")), content(File("src/main/res/xml-v36/$name")).replace("home_screen|not_keyguard", "home_screen"))
    }
    /** Launchers announce odd sizes while they are starting or folding, or none at all; there is always something to show. */
    @Test fun oddReportsStillGiveAWidget() {
        val nonsense = listOf(SizeF(0f, 0f), SizeF(90_000f, 90f), SizeF(-20f, 300f))
        fun bundle(sizes: List<SizeF>?, limits: List<Int> = emptyList()) = Bundle().apply {
            if (sizes != null) putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, ArrayList(sizes))
            listOf(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).zip(limits).forEach { (key, value) -> putInt(key, value) }
        }
        val reports = listOf(bundle(null), bundle(emptyList()), bundle(nonsense), bundle(nonsense, listOf(393, 100, 860, 313)), bundle(nonsense + SizeF(393f, 313f)), bundle(null, listOf(-1, 0, 90_000, 5)),
            Bundle().apply { putString(AppWidgetManager.OPTION_APPWIDGET_SIZES, "?") })
        for (kind in WidgetKind.entries) for ((index, report) in reports.withIndex()) {
            val asked = ArrayList<SizeF>()
            val composer = WidgetComposer(context, kind, 1, full, WidgetSettings.defaults(kind), wallpaper = null)
            for (build in listOf(WidgetSizes::remoteViews, WidgetSizes::simple)) {
                assertNotNull(build(report, kind) { width, height -> asked += SizeF(width, height); composer.views(width, height) })
                assertTrue("$kind $index: $asked", asked.isNotEmpty() && asked.all { it.width in 40f..3_000f && it.height in 30f..3_000f })
                if (index == 3 || index == 4) assertTrue("$kind $index: $asked", SizeF(393f, 313f) in asked)
                asked.clear()
            }
        }
        assertTrue(WidgetSizes.prepared(WidgetKind.OVERVIEW, List(9) { SizeF(300f + it * 40, 200f) }).size <= WidgetSizes.MOST)
    }
    /** What the widget list of Android 15 and later shows: real values on a plain background, but no names of somebody's devices. */
    @Test @Config(sdk = [34, 36]) fun previewsForTheListAreComplete() {
        for (kind in WidgetKind.entries) {
            val views = WidgetPreviews.views(context, kind, full.copy(connectedBatteries = emptyList()))
            val (width, height) = PreviewSize.usual(context, kind).let { it.width.toInt() to it.height.toInt() }
            val view = laidOut(views, width, height)
            assertTrue("$kind: ${texts(view)}", "78" in texts(view).joinToString())
            assertEquals("$kind", emptyList<String>(), WidgetChecks.problems(view))
            if (kind == WidgetKind.STRIP) assertTrue("${texts(view)}", texts(view).containsAll(listOf("手機", "耳機", "手錶")))
        }
    }

    /** What launchers read before the widget exists. */
    @Test fun providersMatchTheirKinds() {
        val android = "http://schemas.android.com/apk/res/android"
        for (kind in WidgetKind.entries) {
            val name = when (kind) { WidgetKind.OVERVIEW -> "overview"; else -> kind.name.lowercase() }
            val id = context.resources.getIdentifier("widget_${name}_info", "xml", context.packageName)
            val xml = context.resources.getXml(id)
            while (xml.next() != org.xmlpull.v1.XmlPullParser.START_TAG) Unit
            fun number(attribute: String) = xml.getAttributeIntValue(android, attribute, -1)
            fun dp(attribute: String) = xml.getAttributeValue(android, attribute).removeSuffix("dip").toFloat()
            assertEquals("$kind", kind.cells, number("targetCellWidth") to number("targetCellHeight"))
            assertEquals("$kind", 1_800_000, number("updatePeriodMillis"))
            // A launcher ignores the cells above when the smallest size needs more of them.
            assertTrue("$kind", dp("minResizeWidth") <= dp("minWidth") && dp("minResizeHeight") <= dp("minHeight"))
            assertTrue("$kind", dp("minWidth") <= 330 && dp("minResizeHeight") <= 40)
            // Full width of an unfolded phone, but not a whole tablet of empty glass; WidgetEverySizeTest goes just as far.
            assertEquals("$kind", 1000f to 600f, dp("maxResizeWidth") to dp("maxResizeHeight"))
            for (picture in listOf("previewImage", "initialLayout", "description")) assertTrue("$kind $picture", xml.getAttributeResourceValue(android, picture, 0) != 0)
            assertNotNull(context.getDrawable(xml.getAttributeResourceValue(android, "previewImage", 0)))
        }
    }
}
