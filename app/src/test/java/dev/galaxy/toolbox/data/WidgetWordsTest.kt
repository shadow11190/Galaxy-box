package dev.galaxy.toolbox.data

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.ContextWrapper
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextClock
import android.widget.TextView
import dev.galaxy.toolbox.R
import dev.galaxy.toolbox.model.*
import dev.galaxy.toolbox.ui.AppText
import dev.galaxy.toolbox.widgets.*
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
import java.io.File
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** What widgets say, on the screen and to screen readers: names, dates, how long the phone has been on, and what went wrong. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetWordsTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private lateinit var activity: ActivityController<Activity>
    private val locale = Locale.getDefault()
    private val zone = TimeZone.getDefault()

    @Before fun openHost() { language("zh-TW"); TimeZone.setDefault(TimeZone.getTimeZone("UTC")); activity = Robolectric.buildActivity(Activity::class.java).setup() }
    @After fun clear() {
        activity.pause().stop().destroy()
        context.getSharedPreferences("display", 0).edit().remove("language").commit()
        Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, null)
        Locale.setDefault(locale)
        TimeZone.setDefault(zone)
    }
    private fun language(tag: String) {
        context.getSharedPreferences("display", 0).edit().putString("language", tag).commit()
        AppText.install(context)
    }

    private val phone = ConnectedBattery("手機", 78, ConnectedBattery.Kind.PHONE)
    /** 19 October 2026, 3:20 in UTC. */
    private val known = WidgetPresentation.from(Snapshot(batteryPercent = 78, batteryTemperature = 31.2f, memory = ByteUsage.of(6_600_000_000, 11_900_000_000),
        storage = ByteUsage.of(140_000_000_000, 245_000_000_000), cores = listOf(CpuCoreSample(0, 2_840_000, 3_300_000)), battery = listOf(Reading("充放電狀態", "放電中", "")),
        sampledAtMillis = 1792380000000L), model = "Galaxy S26 Ultra", trafficBytes = 13_300_000_000, uptimeMillis = 187_440_000L)
        .copy(connectedBatteries = listOf(phone), accessoryStatus = AccessoryStatus.NONE)
    private val nothing = WidgetPresentation.from(Snapshot()).copy(connectedBatteries = listOf(phone.copy(percent = null)), accessoryStatus = AccessoryStatus.NEEDS_PERMISSION)
    private val everything = WidgetSettings(fields = WidgetField.entries.toSet(), showDevices = true)

    private fun widget(kind: WidgetKind, data: WidgetPresentation, width: Int, height: Int, settings: WidgetSettings = WidgetSettings.defaults(kind), busy: Boolean = false): View {
        val holder = FrameLayout(context)
        activity.get().setContentView(holder)
        holder.addView(WidgetComposer(context, kind, 71, data, settings, preview = true, busy = busy).views(width.toFloat(), height.toFloat()).apply(context, holder))
        val density = context.resources.displayMetrics.density
        repeat(2) {
            holder.measure(View.MeasureSpec.makeMeasureSpec((width * density).toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec((height * density).toInt(), View.MeasureSpec.EXACTLY))
            holder.layout(0, 0, holder.measuredWidth, holder.measuredHeight)
        }
        return holder.getChildAt(0)
    }
    private fun visible(view: View): List<View> = if (view.visibility != View.VISIBLE) emptyList() else
        listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { visible(view.getChildAt(it)) } else emptyList()
    private fun texts(view: View) = visible(view).filterIsInstance<TextView>().map { it.text.toString() }.filter(String::isNotEmpty)
    private fun descriptions(view: View) = visible(view).mapNotNull { it.contentDescription?.toString() }

    /** A screen reader cannot say a dash or an arrow, and the short time since the start would become letters. */
    @Test fun screenReadersOnlyGetWords() {
        val states = mapOf("known" to known, "nothing" to nothing, "failed" to known.copy(failed = true), "failed at once" to nothing.copy(failed = true))
        for (kind in WidgetKind.entries) for ((name, data) in states) for ((width, height) in listOf(75 to 85, 160 to 185, 335 to 45, 335 to 85, 335 to 185, 335 to 390)) for (settings in listOf(WidgetSettings.defaults(kind), everything)) {
            val said = descriptions(widget(kind, data, width, height, settings))
            assertTrue("$kind $name $width x $height", said.isNotEmpty())
            assertTrue("$kind $name $width x $height: $said", said.none { "—" in it || "↻" in it || "null" in it })
            // Where a value comes from cannot be seen either.
            assertTrue("$kind $name $width x $height: $said", said.none { "API" in it || "TrafficStats" in it || "核心最高值" in it })
        }
        val said = descriptions(widget(WidgetKind.OVERVIEW, nothing, 335, 185, everything))
        assertTrue("$said", said.containsAll(listOf("儲存空間 未知", "藍牙電量 點此允許", "尚未取樣，請按重新取樣")))
        val alone = descriptions(widget(WidgetKind.OVERVIEW, nothing.copy(accessoryStatus = AccessoryStatus.NONE), 335, 185, everything))
        assertTrue("$alone", "已連線裝置 未知 沒有已連線裝置" in alone)
        for ((tag, words) in listOf("zh-TW" to "已開機 2 天 4 小時 4 分鐘", "zh-CN" to "已开机 2天4小时4分钟", "en" to "Uptime 2 days, 4 hours, 4 minutes")) {
            language(tag)
            fun simple(text: String) = text.replace(" ", "")
            val heard = descriptions(widget(WidgetKind.OVERVIEW, known, 335, 185, everything))
            assertTrue("$tag: $heard", heard.any { simple(it) == simple(words) })
        }
    }
    @Test fun theButtonSaysThatNewValuesAreBeingRead() {
        for (kind in WidgetKind.entries) for ((width, height) in listOf(160 to 185, 335 to 185)) {
            fun said(busy: Boolean) = visible(widget(kind, known, width, height, busy = busy)).single { it.id == R.id.widget_refresh }.contentDescription.toString()
            assertEquals("重新取樣小工具資料", said(false))
            assertEquals("更新中", said(true))
        }
    }

    @Test fun theTimeSinceTheStartIsNoTimeOfDay() {
        for ((tag, words) in listOf("zh-TW" to "2 天 4 小時", "zh-CN" to "2 天 4 小时", "en" to "2 d 4 h")) {
            language(tag)
            val shown = texts(widget(WidgetKind.OVERVIEW, known, 335, 185, everything))
            assertTrue("$tag: $shown", words in shown)
        }
    }

    /** Day and month stand in the order the rest of the phone uses, whatever the format of the clock is. */
    @Test fun datesFollowTheSystemLanguage() {
        for ((tag, date) in listOf("zh-TW" to "10/19", "en-US" to "10/19", "en-GB" to "19/10", "de-DE" to "19.10.")) for (format in listOf("12", "24")) {
            Locale.setDefault(Locale.forLanguageTag(tag))
            Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, format)
            val view = widget(WidgetKind.OVERVIEW, known, 335, 290)
            val pattern = visible(view).filterIsInstance<TextClock>().single { it.id == R.id.widget_date }.let { if (it.is24HourModeEnabled) it.format24Hour else it.format12Hour }.toString()
            assertEquals("$tag $format: $pattern", date.startsWith("10"), pattern.startsWith("MM"))
            assertTrue("$tag $format: ${texts(view)}", texts(view).any { date in it })
            val sampled = texts(widget(WidgetKind.RESOURCES, known, 335, 185))
            assertTrue("$tag $format: $sampled", sampled.any { date in it && it.trimEnd().last().let { last -> last.isDigit() || last == 'M' || last == 'm' } })
        }
    }

    /** Values that could not be read again stay on the screen; the place of their time says so. */
    @Test fun aFailedReadingKeepsTheLastValues() {
        val broken = object : ContextWrapper(context) {
            override fun getApplicationContext(): Context = this
            override fun getFilesDir(): File = error("Cannot be read")
        }
        assertEquals("Nothing was there before", null, WidgetDataReader.read(broken, WidgetKind.OVERVIEW).sampledAtMillis)
        val kept = WidgetDataReader.read(broken, WidgetKind.OVERVIEW, before = known)
        assertEquals(known.copy(failed = true), kept)
        val shown = widget(WidgetKind.OVERVIEW, kept, 335, 290)
        assertTrue("${texts(shown)}", texts(shown).containsAll(listOf("78%", "更新失敗 · 點 ↻ 重試")))
        assertTrue("${descriptions(shown)}", descriptions(shown).any { it.startsWith("更新失敗，請按重新取樣 快照 10/19") })

        // Without a size this host shows the smallest arrangement, which has no place for the time but tells it to screen readers.
        val host = Shadows.shadowOf(AppWidgetManager.getInstance(context))
        val id = host.createWidget(ResourcesWidgetProvider::class.java, R.layout.widget_loading)
        fun said() = descriptions(host.getViewFor(id)).joinToString()
        // A new widget asks for its first values in the background.
        CountDownLatch(1).let { done -> WidgetUpdates.inBackground { done.countDown() }; assertTrue(done.await(30, TimeUnit.SECONDS)) }
        val snapshot = Snapshot(batteryPercent = 78, memory = ByteUsage.of(6_600_000_000, 11_900_000_000), sampledAtMillis = 1792380000000L)
        WidgetUpdates.publishAll(context, snapshot)
        val before = said()
        assertTrue(before, "快照 " in before && "更新失敗" !in before && "尚未取樣" !in before)
        WidgetUpdates.refresh(broken, WidgetKind.RESOURCES)
        assertEquals(before.replaceFirst("快照 ", "更新失敗，請按重新取樣 快照 "), said())
        // A widget that only gets another size or wallpaper must not look as if it were fresh again.
        WidgetUpdates.redraw(context)
        assertTrue(said(), "更新失敗" in said())
        WidgetUpdates.publishAll(context, snapshot)
        assertEquals(before, said())
    }
    /** Without a place for the time the first value tells it; it is never told twice. */
    @Test fun screenReadersAlwaysLearnHowOldTheValuesAre() {
        for (kind in WidgetKind.entries) for (data in listOf(known, known.copy(connectedBatteries = listOf(phone, ConnectedBattery("Buds", 42, ConnectedBattery.Kind.HEADPHONES)))))
            for ((width, height) in listOf(60 to 85, 75 to 85, 110 to 40, 160 to 85, 128 to 185, 160 to 185, 335 to 45, 335 to 85, 335 to 185, 335 to 390)) {
                val said = descriptions(widget(kind, data, width, height))
                assertEquals("$kind $width x $height: $said", 1, said.count { "快照 10/19" in it })
            }
    }

    /** Samsung puts its brand first and a code last, so cutting the end would leave the same letters of every device. */
    @Test fun devicesCanBeToldApart() {
        val devices = known.copy(connectedBatteries = listOf(phone, ConnectedBattery("Galaxy Buds3 Pro (A1B2)", 42, ConnectedBattery.Kind.HEADPHONES),
            ConnectedBattery("Galaxy Watch (13BD)", 65, ConnectedBattery.Kind.WATCH), ConnectedBattery("Galaxy Watch (7C2A)", 12, ConnectedBattery.Kind.WATCH)))
        for ((kind, width, height) in listOf(Triple(WidgetKind.STRIP, 335, 85), Triple(WidgetKind.STRIP, 335, 134), Triple(WidgetKind.STRIP, 160, 185),
            Triple(WidgetKind.WIDE, 335, 290), Triple(WidgetKind.OVERVIEW, 335, 390), Triple(WidgetKind.OVERVIEW, 303, 426))) {
            val view = widget(kind, devices, width, height)
            assertEquals("$kind $width x $height", emptyList<String>(), WidgetChecks.problems(view))
            val shown = texts(view)
            assertTrue("$kind $width x $height: $shown", shown.none { "…" in it || it.startsWith("Galaxy W") && it.length < 18 })
            val watches = shown.filter { "Watch" in it }
            assertEquals("$kind $width x $height: $shown", watches.distinct(), watches)
            // Nothing is left out for those who listen.
            if (kind == WidgetKind.STRIP) assertTrue("$kind $width x $height: ${descriptions(view)}", listOf("Galaxy Buds3 Pro (A1B2) 42%", "Galaxy Watch (13BD) 65%", "Galaxy Watch (7C2A) 12%").all { name -> descriptions(view).any { it.startsWith(name) } })
        }
        val single = known.copy(connectedBatteries = devices.connectedBatteries.take(3))
        assertTrue(texts(widget(WidgetKind.STRIP, single, 265, 85)).containsAll(listOf("Buds3 Pro", "Watch")))
    }

    /** The settings only call a value missing after the phone has really been asked. */
    @Test fun missingValuesAreKnownAfterAReadingOnly() {
        assertEquals(emptySet<WidgetField>(), (null as WidgetPresentation?).missing())
        assertEquals(emptySet<WidgetField>(), nothing.missing())
        assertEquals(emptySet<WidgetField>(), known.missing())
        assertEquals(setOf(WidgetField.CPU), known.copy(cpu = "—").missing())
        assertEquals(emptySet<WidgetField>(), known.copy(cpu = "—", failed = true).missing())
        for ((tag, words) in listOf("zh-TW" to "CPU 最高頻率 · 此手機不提供", "zh-CN" to "CPU 最高频率 · 此手机不提供", "en" to "Highest CPU frequency · Not available on this phone")) {
            language(tag)
            assertFalse(tag == "en" && Regex("[\\u3400-\\u9FFF]").containsMatchIn(AppText.forContext(context, "${WidgetField.TRAFFIC.title} · 此手機不提供")))
            assertEquals(words, AppText.forContext(context, "${WidgetField.CPU.title} · 此手機不提供"))
        }
    }
}
