package dev.galaxy.toolbox.data

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.graphics.*
import android.view.View
import android.widget.FrameLayout
import dev.galaxy.toolbox.model.*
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
import kotlin.math.max

/** Draws widgets on bright, dark and busy wallpapers and checks that no text is cut off or covered. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class WidgetSheets {
    private val base: Context get() = RuntimeEnvironment.getApplication()
    internal val data = WidgetPresentation.from(Snapshot(batteryPercent = 78, batteryTemperature = 31.2f,
        memory = ByteUsage.of(6_600_000_000, 11_900_000_000), storage = ByteUsage.of(140_000_000_000, 245_000_000_000),
        cores = listOf(CpuCoreSample(0, 2_840_000, 3_300_000)), battery = listOf(Reading("充放電狀態", "放電中", "")),
        sampledAtMillis = 1792380000000L), model = "Galaxy S26 Ultra", brandMark = "SAMSUNG", trafficBytes = 13_300_000_000, uptimeMillis = 187_440_000L)
        .copy(connectedBatteries = listOf(ConnectedBattery("手機", 78, ConnectedBattery.Kind.PHONE), ConnectedBattery("Buds3 Pro", 42, ConnectedBattery.Kind.HEADPHONES),
            ConnectedBattery("Watch Ultra", 15, ConnectedBattery.Kind.WATCH)))

    internal class Paper(val name: String, val info: WidgetWallpaper, val draw: (Canvas, Float, Float) -> Unit)
    private fun gradient(vararg colors: Long): (Canvas, Float, Float) -> Unit = { canvas, w, h ->
        canvas.drawRect(0f, 0f, w, h, Paint().apply { shader = LinearGradient(0f, 0f, w, h, colors.map { it.toInt() }.toIntArray(), null, Shader.TileMode.CLAMP) })
    }
    internal val dusk = Paper("dusk", WidgetWallpaper(listOf(0xFF1D2F6F.toInt(), 0xFF8E5AA8.toInt(), 0xFFE58F7B.toInt()), false)) { canvas, w, h ->
        gradient(0xFF14235C, 0xFF5A4C9C, 0xFFE58F7B, 0xFF2A5D8F)(canvas, w, h)
        val blob = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0..14) { blob.color = if (i % 2 == 0) 0x40FFFFFF else 0x30102040; canvas.drawCircle(w * ((i * 37) % 100) / 100f, h * ((i * 61) % 100) / 100f, w * (.05f + (i % 5) * .02f), blob) }
    }
    internal val white = Paper("white", WidgetWallpaper(listOf(0xFFF6F7F9.toInt(), 0xFFDDE6EE.toInt()), true), gradient(0xFFFFFFFF, 0xFFE9EFF5, 0xFFFFFFFF))
    internal val beach = Paper("beach", WidgetWallpaper(listOf(0xFFBFD9EA.toInt(), 0xFFE9D8B4.toInt(), 0xFF3E7C97.toInt()), false)) { canvas, w, h ->
        gradient(0xFFCFE6F4, 0xFFE9D8B4, 0xFF3E7C97, 0xFFF4EBD5)(canvas, w, h)
        val stripe = Paint().apply { color = 0x55FFFFFF }
        var y = 0f
        while (y < h) { canvas.drawRect(0f, y, w, y + 14f, stripe); y += 46f }
    }
    internal val black = Paper("black", WidgetWallpaper(listOf(Color.BLACK), false), gradient(0xFF000000, 0xFF0B0D12))

    @After fun clearLanguage() { base.getSharedPreferences("display", 0).edit().remove("language").commit() }

    private fun themed(font: Float, language: String): Context {
        base.getSharedPreferences("display", 0).edit().putString("language", language).commit()
        dev.galaxy.toolbox.ui.AppText.install(base)
        return base.createConfigurationContext(Configuration(base.resources.configuration).apply { fontScale = font })
    }

    internal class Shot(val kind: WidgetKind, val width: Int, val height: Int, val settings: WidgetSettings = WidgetSettings.defaults(kind))

    internal fun sheet(name: String, paper: Paper, shots: List<Shot>, sheetWidth: Int = 1180, font: Float = 1f, language: String = "zh-TW", data: WidgetPresentation = this.data) {
        val context = themed(font, language)
        val activity = Robolectric.buildActivity(Activity::class.java).setup()
        val density = context.resources.displayMetrics.density
        val gap = 14
        val places = ArrayList<Point>()
        var x = gap; var y = gap; var line = 0
        for (shot in shots) {
            if (x + shot.width + gap > sheetWidth) { x = gap; y += line + gap; line = 0 }
            places += Point(x, y); x += shot.width + gap; line = max(line, shot.height)
        }
        val sheetHeight = y + line + gap
        val bitmap = Bitmap.createBitmap((sheetWidth * density).toInt(), (sheetHeight * density).toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        paper.draw(canvas, bitmap.width.toFloat(), bitmap.height.toFloat())
        val problems = ArrayList<String>()
        shots.forEachIndexed { index, shot ->
            val holder = FrameLayout(context)
            activity.get().setContentView(holder)
            val views = WidgetComposer(context, shot.kind, 1, data, shot.settings, preview = true, wallpaper = paper.info).views(shot.width.toFloat(), shot.height.toFloat())
            val view = views.apply(context, holder)
            holder.addView(view)
            val w = (shot.width * density).toInt(); val h = (shot.height * density).toInt()
            repeat(2) {
                holder.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
                holder.layout(0, 0, w, h)
            }
            problems += WidgetChecks.problems(view).map { "${shot.kind} ${shot.width}x${shot.height} $font $language: $it" }
            canvas.save()
            canvas.translate(places[index].x * density, places[index].y * density)
            view.draw(canvas)
            canvas.restore()
        }
        val file = File("build/reports/visual-checks/sheets/$name-${paper.name}.png")
        file.parentFile?.mkdirs()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        activity.pause().stop().destroy()
        println(problems.joinToString("\n"))
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    internal fun real(kind: WidgetKind, vararg sizes: Pair<Int, Int>) = sizes.map { (width, height) -> Shot(kind, width, height) }
}

/** The whole family from one cell to a board, about as large as phones with different grids show it. */
class WidgetFamilySheetTest : WidgetSheets() {
    private fun family() = real(WidgetKind.SINGLE, 75 to 85, 67 to 134) + real(WidgetKind.BATTERY, 160 to 85) + real(WidgetKind.ROW, 335 to 85, 303 to 134) +
        real(WidgetKind.BATTERY, 144 to 144, 160 to 185, 146 to 280) + real(WidgetKind.RESOURCES, 317 to 150, 335 to 185, 303 to 280) +
        real(WidgetKind.OVERVIEW, 335 to 290, 303 to 426, 335 to 390) + real(WidgetKind.STRIP, 335 to 85, 382 to 134)
    @Test fun familyOnDusk() = sheet("family", dusk, family(), 1080)
    @Test fun familyOnWhite() = sheet("family", white, family(), 1080)
    /** One UI has two grids: 4 x 6 and 5 x 6 cells. */
    private fun samsung() = real(WidgetKind.BATTERY, 60 to 85, 128 to 85, 128 to 185, 197 to 85, 197 to 185, 128 to 290, 60 to 185) + real(WidgetKind.RESOURCES, 265 to 85, 265 to 185, 335 to 185) +
        real(WidgetKind.OVERVIEW, 265 to 290, 335 to 290, 197 to 290) + real(WidgetKind.BATTERY, 75 to 85, 160 to 85, 160 to 185, 160 to 290, 248 to 185, 75 to 185) + real(WidgetKind.STRIP, 265 to 85, 335 to 85, 160 to 185, 128 to 185, 335 to 185)
    @Test fun samsungGrids() = sheet("samsung", dusk, samsung(), 1000)
    @Test fun samsungGridsPlain() = sheet("samsung-plain", white, samsung(), 1000, data = data.copy(connectedBatteries = data.connectedBatteries.take(1), accessoryStatus = AccessoryStatus.NONE))
    /** Most phones: nothing is connected. */
    @Test fun familyWithoutDevices() = sheet("family-plain", dusk, family(), 1080, data = data.copy(connectedBatteries = data.connectedBatteries.take(1), accessoryStatus = AccessoryStatus.NONE))
    /** Every size of a grid with five columns of tall cells, as Pixel phones have it. */
    private fun grid() = listOf(136, 285, 434, 582).flatMap { height -> listOf(67, 146, 224, 303, 382).map { width -> Shot(WidgetKind.OVERVIEW, width, height) } }
    @Test fun tallGrid() = sheet("grid", dusk, grid(), 1210)
    @Test fun tallGridPlain() = sheet("grid-plain", dusk, grid(), 1210, data = data.copy(connectedBatteries = data.connectedBatteries.take(1), accessoryStatus = AccessoryStatus.NONE))
    @Test fun familyWithoutData() = sheet("family-unknown", dusk, family(), 1080, data = WidgetPresentation.from(Snapshot()).copy(accessoryStatus = AccessoryStatus.NEEDS_PERMISSION))
    @Test fun familyEnglish() = sheet("family-en", beach, family(), 1080, language = "en")
    @Test fun familyLargeFont() = sheet("family-font130", dusk, family(), 1080, font = 1.3f)
    /** Devices with their names as Samsung writes them, two of them the same model. */
    @Test fun devicesWithTheirFullNames() = sheet("names", dusk, real(WidgetKind.STRIP, 335 to 85, 382 to 85, 335 to 134, 160 to 185, 335 to 185, 460 to 85) +
        real(WidgetKind.OVERVIEW, 335 to 290, 303 to 426) + real(WidgetKind.WIDE, 382 to 280, 600 to 180), 1100, data = data.copy(connectedBatteries = data.connectedBatteries.take(1) +
        listOf(ConnectedBattery("Galaxy Buds3 Pro (A1B2)", 42, ConnectedBattery.Kind.HEADPHONES), ConnectedBattery("Galaxy Watch (13BD)", 65, ConnectedBattery.Kind.WATCH),
            ConnectedBattery("Galaxy Watch (7C2A)", 12, ConnectedBattery.Kind.WATCH))))
}

/** Backgrounds, tints and tones. */
class WidgetLookSheetTest : WidgetSheets() {
    private fun common() = listOf(
        Shot(WidgetKind.OVERVIEW, 345, 330), Shot(WidgetKind.OVERVIEW, 303, 434), Shot(WidgetKind.BATTERY, 160, 160), Shot(WidgetKind.BATTERY, 129, 212),
        Shot(WidgetKind.RESOURCES, 345, 150), Shot(WidgetKind.RESOURCES, 303, 284), Shot(WidgetKind.BATTERY, 110, 110), Shot(WidgetKind.BATTERY, 185, 190),
        Shot(WidgetKind.WIDE, 382, 280), Shot(WidgetKind.WIDE, 349, 210), Shot(WidgetKind.STRIP, 382, 136), Shot(WidgetKind.STRIP, 349, 88))

    @Test fun defaultsOnDusk() = sheet("default", dusk, common())
    @Test fun defaultsOnWhite() = sheet("default", white, common())
    @Test fun defaultsOnBeach() = sheet("default", beach, common())
    @Test fun defaultsOnBlack() = sheet("default", black, common())

    private fun tints() = listOf(0x0A84FF, 0x30D158, 0xFF9F0A, 0xFF375F, 0xBF5AF2, 0x101418, 0xFFFFFF, 0xFFD60A).flatMap { color ->
        val tint = color or 0xFF000000.toInt()
        listOf(Shot(WidgetKind.BATTERY, 160, 160, WidgetSettings.defaults(WidgetKind.BATTERY).copy(backgroundColor = tint)),
            Shot(WidgetKind.RESOURCES, 345, 130, WidgetSettings.defaults(WidgetKind.RESOURCES).copy(backgroundColor = tint))) }
    @Test fun tintedOnDusk() = sheet("tinted", dusk, tints())
    @Test fun tintedOnWhite() = sheet("tinted", white, tints())
    @Test fun tintedOnBeach() = sheet("tinted", beach, tints())

    private fun modes() = listOf(0, 10, 30, 60, 100).flatMap { opacity -> listOf(WidgetBackground.GLASS, WidgetBackground.SOLID, WidgetBackground.TRANSPARENT).map { mode ->
        Shot(WidgetKind.BATTERY, 160, 160, WidgetSettings.defaults(WidgetKind.BATTERY).copy(background = mode, opacity = opacity)) } } +
        WidgetTone.entries.map { Shot(WidgetKind.RESOURCES, 345, 130, WidgetSettings.defaults(WidgetKind.RESOURCES).copy(tone = it)) }
    @Test fun modesOnDusk() = sheet("modes", dusk, modes())
    @Test fun modesOnBeach() = sheet("modes", beach, modes())

}

/** Large and wide widgets: both screens of wide and of book-like foldables, tablets, and phones lying on their side. */
class WidgetWideSheetTest : WidgetSheets() {
    /** The outer screen of a wide foldable, half and all of its inner screen. */
    private fun foldable() = real(WidgetKind.ROW, 395 to 100, 466 to 85, 620 to 100, 820 to 95) + real(WidgetKind.RESOURCES, 393 to 313, 395 to 210, 466 to 190, 620 to 200, 820 to 200) +
        real(WidgetKind.STRIP, 395 to 100, 620 to 100, 820 to 95, 620 to 200)
    private fun boards() = real(WidgetKind.OVERVIEW, 395 to 430, 395 to 560, 466 to 300, 466 to 560, 620 to 300, 620 to 410, 620 to 560, 820 to 300, 820 to 410, 820 to 560)
    /** Few wide columns, and widgets that take a whole page of a tablet. */
    private fun tablet() = real(WidgetKind.SINGLE, 140 to 130) + real(WidgetKind.BATTERY, 290 to 270, 200 to 560, 300 to 560) + real(WidgetKind.RESOURCES, 580 to 270, 1000 to 200) + real(WidgetKind.OVERVIEW, 730 to 420, 1000 to 600)
    private fun plain() = data.copy(connectedBatteries = data.connectedBatteries.take(1), accessoryStatus = AccessoryStatus.NONE)
    @Test fun foldableWidgets() = sheet("wide", dusk, foldable(), 1300)
    @Test fun foldableBoards() = sheet("boards", dusk, boards(), 1700)
    @Test fun foldableBoardsPlain() = sheet("boards-plain", white, boards(), 1700, data = plain())
    @Test fun tabletWidgets() = sheet("tablet", dusk, tablet(), 1500)
    @Test fun tabletWidgetsPlain() = sheet("tablet-plain", beach, tablet(), 1500, data = plain())
    @Test fun tabletWidgetsLargeFont() = sheet("tablet-font130-en", beach, tablet(), 1500, font = 1.3f, language = "en")
}

/** Sizes that launchers of different makers really use. */
class WidgetLauncherSheetTest : WidgetSheets() {
    private fun launchers() = real(WidgetKind.BATTERY, 109 to 115, 129 to 212, 203 to 132, 144 to 144, 124 to 145, 130 to 220, 269 to 117, 306 to 276, 182 to 184) +
        real(WidgetKind.RESOURCES, 245 to 115, 317 to 136, 356 to 190, 402 to 220, 624 to 276, 245 to 185, 180 to 110) +
        real(WidgetKind.OVERVIEW, 245 to 185, 317 to 220, 356 to 290, 624 to 422, 180 to 250) +
        real(WidgetKind.WIDE, 349 to 337, 697 to 184) + real(WidgetKind.STRIP, 349 to 102, 697 to 51, 317 to 60, 150 to 84, 230 to 70, 100 to 40)
    @Test fun launcherSizes() = sheet("launchers", dusk, launchers(), 1500)
    @Test fun launcherSizesEnglish() = sheet("launchers-en", dusk, launchers(), 1500, language = "en")
    @Test fun launcherSizesLargeFont() = sheet("launchers-font160", beach, launchers(), 1500, font = 1.6f)

    private fun selections() = listOf(setOf(WidgetField.BATTERY), setOf(WidgetField.CPU), WidgetField.entries.take(3).toSet(), WidgetField.entries.toSet()).flatMap { fields ->
        listOf(160 to 160, 345 to 150, 345 to 330, 180 to 110).map { (width, height) -> Shot(WidgetKind.OVERVIEW, width, height, WidgetSettings(fields = fields)) } }
    @Test fun selections_() = sheet("selections", dusk, selections(), 1300)
    @Test fun selectionsEnglish() = sheet("selections-en", white, selections(), 1300, language = "en")
}
