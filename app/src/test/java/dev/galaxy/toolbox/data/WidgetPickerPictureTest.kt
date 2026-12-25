package dev.galaxy.toolbox.data

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import android.widget.FrameLayout
import dev.galaxy.toolbox.model.*
import dev.galaxy.toolbox.ui.AppText
import dev.galaxy.toolbox.widgets.*
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

/**
 * The pictures in the launcher's widget list are the real widgets with made-up values, so the list never promises something else.
 * After a change of the design run this test once with the environment variable UPDATE_WIDGET_PICTURES=true; it then writes them again.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetPickerPictureTest {
    private val base: Context get() = RuntimeEnvironment.getApplication()
    private val write = System.getenv("UPDATE_WIDGET_PICTURES") == "true"

    private class Language(val tag: String, val folder: String, val locale: String, val earbuds: String, val watch: String)
    private val languages = listOf(Language("zh-TW", "drawable-zh-rTW-xhdpi", "zh-rTW", "耳機", "手錶"), Language("en", DEFAULT, "en-rUS", "Earbuds", "Watch"),
        Language("zh-CN", "drawable-zh-rCN-xhdpi", "zh-rCN", "耳机", "手表"))

    private val locale = Locale.getDefault()
    @After fun clearLanguage() { base.getSharedPreferences("display", 0).edit().remove("language").remove("temperature_unit").commit(); Locale.setDefault(locale) }

    @Test fun traditionalPicturesShowTheRealWidgets() = check(languages[0])
    @Test fun englishPicturesShowTheRealWidgets() = check(languages[1])
    @Test fun simplifiedPicturesShowTheRealWidgets() = check(languages[2])

    private fun check(language: Language) {
        RuntimeEnvironment.setQualifiers("${language.locale}-w411dp-h914dp-xhdpi")
        Locale.setDefault(Locale.forLanguageTag(language.tag))
        base.getSharedPreferences("display", 0).edit().putString("language", language.tag).putString("temperature_unit", "c").commit()
        AppText.install(base)
        Settings.System.putString(base.contentResolver, Settings.System.TIME_12_24, "24")
        val now = Calendar.getInstance(TimeZone.getDefault()).apply { set(2026, Calendar.OCTOBER, 28, 10, 28, 0) }.timeInMillis
        SystemClock.setCurrentTimeMillis(now)
        val data = WidgetPresentation.from(Snapshot(batteryPercent = 78, batteryTemperature = 31.2f, memory = ByteUsage.of(6_600_000_000, 11_900_000_000),
            storage = ByteUsage.of(140_000_000_000, 245_000_000_000), cores = listOf(CpuCoreSample(0, 2_840_000, 3_300_000)),
            battery = listOf(Reading("充放電狀態", "放電中", "")), sampledAtMillis = now - 480_000), trafficBytes = 13_300_000_000, uptimeMillis = 187_440_000L)
            .copy(connectedBatteries = listOf(ConnectedBattery("手機", 78, ConnectedBattery.Kind.PHONE), ConnectedBattery(language.earbuds, 42, ConnectedBattery.Kind.HEADPHONES),
                ConnectedBattery(language.watch, 65, ConnectedBattery.Kind.WATCH)))
        // The smallest one has no words, so one picture is enough.
        val outdated = (WidgetKind.entries - if (language.folder == DEFAULT) emptySet() else setOf(WidgetKind.SINGLE)).mapNotNull { kind ->
            val picture = draw(kind, data)
            val file = File("src/main/res/${language.folder}/widget_picture_${kind.name.lowercase()}.webp")
            if (write) {
                file.parentFile?.mkdirs()
                file.outputStream().use { picture.compress(Bitmap.CompressFormat.WEBP_LOSSY, 84, it) }
            }
            val difference = if (file.exists()) BitmapFactory.decodeFile(file.path).let { difference(it, picture) } else Float.MAX_VALUE
            "${file.path}: $difference".takeIf { difference > MOST_DIFFERENCE }
        }
        assertTrue(outdated.joinToString("\n"), outdated.isEmpty())
    }

    private fun draw(kind: WidgetKind, data: WidgetPresentation): Bitmap {
        val activity = Robolectric.buildActivity(Activity::class.java).setup()
        val context = activity.get()
        val density = context.resources.displayMetrics.density
        // Five cells are wider than four in the same list.
        val size = PreviewSize.usual(context, kind).let { if (kind.cells.first == 5) it.copy(width = it.width * 1.14f) else it }
        val holder = FrameLayout(context)
        context.setContentView(holder)
        val view = WidgetComposer(context, kind, 0, data, WidgetSettings.defaults(kind), preview = true, wallpaper = WidgetWallpaper(BACKDROP.map(Long::toInt), false))
            .views(size.width, size.height).apply(context, holder)
        holder.addView(view)
        val width = (size.width * density).toInt()
        val height = (size.height * density).toInt()
        repeat(2) {
            holder.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
            holder.layout(0, 0, width, height)
        }
        assertTrue("$kind: ${WidgetChecks.problems(view)}", WidgetChecks.problems(view).isEmpty())
        val picture = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(picture)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), Paint().apply {
            shader = LinearGradient(0f, 0f, width.toFloat(), height.toFloat(), BACKDROP.map(Long::toInt).toIntArray(), null, Shader.TileMode.CLAMP) })
        view.draw(canvas)
        // Everything outside the rounded widget stays clear.
        val radius = minOf(context.resources.getDimension(android.R.dimen.system_app_widget_background_radius), height / 2f)
        val outside = Path().apply { addRoundRect(0f, 0f, width.toFloat(), height.toFloat(), radius, radius, Path.Direction.CW); toggleInverseFillType() }
        canvas.drawPath(outside, Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) })
        activity.pause().stop().destroy()
        return picture
    }

    /** Average difference of a color channel, or everything when the sizes differ. */
    private fun difference(first: Bitmap, second: Bitmap): Float {
        if (first.width != second.width || first.height != second.height) return Float.MAX_VALUE
        val a = IntArray(first.width * first.height).also { first.getPixels(it, 0, first.width, 0, 0, first.width, first.height) }
        val b = IntArray(a.size).also { second.getPixels(it, 0, second.width, 0, 0, second.width, second.height) }
        var sum = 0L
        for (i in a.indices) for (shift in 0..24 step 8) sum += abs((a[i] ushr shift and 0xFF) - (b[i] ushr shift and 0xFF))
        return sum / (a.size * 4f)
    }

    private companion object {
        /** Shown in every language without its own pictures. */
        const val DEFAULT = "drawable-xhdpi"
        val BACKDROP = listOf(0xFF1B2C66, 0xFF55499A, 0xFFB4708F, 0xFF2B5C8C)
        const val MOST_DIFFERENCE = 2.5f
    }
}
