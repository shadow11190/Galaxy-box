package dev.galaxy.toolbox.ui

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.core.graphics.createBitmap
import dev.galaxy.toolbox.ui.PhonePage.Companion.LOWEST
import dev.galaxy.toolbox.ui.PhonePage.Companion.PHONE
import dev.galaxy.toolbox.ui.PhonePage.Companion.PHONE_ON_ITS_SIDE
import dev.galaxy.toolbox.ui.PhonePage.Companion.SMALL_PHONE
import dev.galaxy.toolbox.ui.PhonePage.Companion.TABLET
import dev.galaxy.toolbox.ui.PhonePage.Companion.WIDE_FOLDABLE_INSIDE
import dev.galaxy.toolbox.ui.PhonePage.Companion.WIDE_FOLDABLE_OUTSIDE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FilmScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val phone by lazy { PhonePage(rule) }
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val picture get() = rule.onNodeWithTag("film-preview")
    private val hint = "雙擊開啟設定 · 返回鍵也可開啟 · 手勢導覽請從邊緣滑兩次"

    @Test fun smoothingTheFilmDoesNotOpenThePanel() {
        phone.show { FilmAssistant {} }
        rule.onNodeWithText("全螢幕開始").performClick()
        rule.onNodeWithText("貼膜輔助").assertDoesNotExist()
        rule.onNodeWithText(hint).assertIsDisplayed()
        rule.mainClock.advanceTimeBy(3500)
        rule.onNodeWithText(hint).assertDoesNotExist()
        picture.performTouchInput { longClick() }
        rule.onNodeWithText("貼膜輔助").assertDoesNotExist()
        picture.performTouchInput { click() }
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithText("貼膜輔助").assertDoesNotExist()
        rule.onNodeWithText(hint).assertIsDisplayed()
        phone.everyWay(WIDE_FOLDABLE_INSIDE) { rule.onNodeWithText("貼膜輔助").assertDoesNotExist() }
        picture.performTouchInput { doubleClick() }
        rule.onNodeWithText("貼膜輔助").assertIsDisplayed()
        rule.onNodeWithText("全螢幕開始").performClick()
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.onNodeWithText("貼膜輔助").assertIsDisplayed()
    }

    @Test fun whatWasChosenOutlivesFoldingAndTheApp() {
        phone.show { FilmAssistant {} }
        rule.onAllNodes(hasText("黑"))[0].performScrollTo().performClick()
        rule.onNode(hasSetTextAction()).performScrollTo().performTextReplacement("對齊聽筒")
        phone.everyWay(WIDE_FOLDABLE_INSIDE) {
            rule.onAllNodes(hasText("黑"))[0].performScrollTo().assertIsSelected()
            rule.onNode(hasSetTextAction() and hasText("對齊聽筒")).performScrollTo().assertIsDisplayed()
        }
        assertEquals(1, FilmSettingsStore(app).read().background)
        assertEquals("對齊聽筒", FilmSettingsStore(app).read().label)
    }

    @Test fun everyScreenOfAFoldableKeepsItsOwnCorners() {
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_SENSOR_HINGE_ANGLE, true)
        fun insets() = rule.onAllNodes(hasText("水平內縮", substring = true)).fetchSemanticsNodes().size to
            rule.onAllNodes(hasText("水平內縮 12 px")).fetchSemanticsNodes().size
        phone.show { FilmAssistant {} }
        phone.resize(WIDE_FOLDABLE_OUTSIDE)
        rule.onNodeWithText("摺疊手機的外螢幕和內螢幕大小、圓角都不同", substring = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("目前畫面 850 × 1244 px · 長寬比 1.46：1").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("圓角邊框").performScrollTo().performClick()
        assertEquals(1 to 1, insets())
        phone.everyWay(WIDE_FOLDABLE_INSIDE) { place ->
            rule.onNodeWithText("目前畫面 1720 × 1216 px · 長寬比 1.41：1").performScrollTo().assertIsDisplayed()
            assertEquals("$place: the inner screen has not been fitted yet", 1 to 0, insets())
        }
        phone.everyWay(WIDE_FOLDABLE_OUTSIDE) { place -> assertEquals(place, 1 to 1, insets()) }
        assertEquals(setOf("850x1244"), FilmSettingsStore(app).read().fits.keys)
    }

    @Test fun panelLeavesAPartOfThePictureAndItsTwoButtonsInViewInEveryWindow() {
        var closed = 0
        phone.show { FilmAssistant { closed++ } }
        for (window in PhonePage.windows + TABLET) for (font in listOf(1f, 2f)) {
            phone.resize(window, font)
            val place = "$window, letters x$font"
            rule.onNodeWithText("儲存測試圖 PNG").performScrollTo().assertWhole("$place: last control")
            // In the lowest windows only the exit keeps its place, the start stands first in the part that scrolls.
            val low = window == LOWEST || window == PHONE_ON_ITS_SIDE && font == 2f
            rule.onNodeWithText("全螢幕開始").apply { if (low) performScrollTo() }.assertWhole("$place: start")
            rule.onNodeWithText("結束").apply { assertWhole("$place: exit") }.performClick()
            val seen = phone.picture()
            val beside = seen.width >= 1200 && seen.width > seen.height
            val (x, y) = if (beside) seen.width / 6 to seen.height / 4 else seen.width / 3 to seen.height / 16
            assertEquals("$place: the picture beside or above the panel", Color.WHITE, seen.getPixel(x, y))
        }
        assertEquals((PhonePage.windows.size + 1) * 2, closed)
    }

    @Test fun savedPictureHasTheSizeOfTheScreen() {
        phone.show { FilmAssistant {} }
        rule.onNodeWithText("儲存測試圖 PNG").performScrollTo().performClick()
        val request = shadowOf(rule.activity).nextStartedActivityForResult
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, request.intent.action)
        val uri = Uri.parse("content://documents/film")
        val file = ByteArrayOutputStream()
        shadowOf(app.contentResolver).registerOutputStream(uri, file)
        rule.runOnUiThread { shadowOf(rule.activity).receiveResult(request.intent, Activity.RESULT_OK, Intent().setData(uri)) }
        rule.waitUntil(10_000) { rule.onAllNodes(hasText("已儲存 822 × 1782 PNG")).fetchSemanticsNodes().isNotEmpty() }
        BitmapFactory.decodeByteArray(file.toByteArray(), 0, file.size()).run { assertEquals(822 to 1782, width to height) }

        // The phone is unfolded while the place is being chosen. The answer comes first, the picture has its new size only then.
        rule.onNodeWithText("儲存測試圖 PNG").performScrollTo().performClick()
        val second = shadowOf(rule.activity).nextStartedActivityForResult
        val inner = ByteArrayOutputStream()
        shadowOf(app.contentResolver).registerOutputStream(uri, inner)
        rule.runOnUiThread { shadowOf(rule.activity).receiveResult(second.intent, Activity.RESULT_OK, Intent().setData(uri)) }
        phone.resize(WIDE_FOLDABLE_INSIDE)
        rule.waitUntil(10_000) { rule.onAllNodes(hasText("已儲存 1720 × 1216 PNG")).fetchSemanticsNodes().isNotEmpty() }
        BitmapFactory.decodeByteArray(inner.toByteArray(), 0, inner.size()).run { assertEquals(1720 to 1216, width to height) }
    }

    @Test @Config(sdk = [26]) fun aPartOfTheScreenIsNamedAsSuch() {
        val notice = "App 視窗沒有占滿螢幕，圖樣只到視窗邊緣。請改成全螢幕再對位。"
        phone.show { FilmAssistant {} }
        rule.onNodeWithText(notice).assertDoesNotExist()
        phone.show {}
        shadowOf(rule.activity).setInMultiWindowMode(true)
        phone.show { FilmAssistant {} }
        rule.onNodeWithText(notice).performScrollTo().assertIsDisplayed()
    }

    @Test fun everyCornerIsDrawnWithItsOwnRadius() {
        val bitmap = createBitmap(400, 800)
        FilmPattern(Color.WHITE, Color.BLACK, 6, cross = false, grid = false, text = "", cornersPx = listOf(0f, 60f, 120f, 180f)).draw(Canvas(bitmap), 400f, 800f)
        fun corner(x: Int, y: Int) = bitmap.getPixel(x, y) == Color.BLACK
        assertTrue("a sharp corner reaches into the edge", corner(1, 1))
        assertTrue(!corner(398, 1) && !corner(398, 798) && !corner(1, 798))
        // A quarter of a circle cuts the diagonal at 0.293 of its radius.
        fun along(radius: Int) = (radius * .293f + 2).toInt()
        assertTrue(corner(399 - along(60), along(60)) && corner(399 - along(120), 799 - along(120)) && corner(along(180), 799 - along(180)))
    }

    @Test fun storeKeepsTheLastTwelveScreensAndSurvivesDamage() {
        val store = FilmSettingsStore(app)
        assertEquals(FilmSettings(), store.read())
        val fits = (1..14).associate { "${it}x$it" to FilmFit(true, listOf(1f, 2f, 3f, it.toFloat()), 4f, 5f) }
        val settings = FilmSettings(3, 2, 7f, cross = false, grid = true, label = "一\n二", showLabel = false, fits = fits)
        store.save(settings)
        assertEquals(settings.copy(fits = fits.filterKeys { it != "1x1" && it != "2x2" }), FilmSettingsStore(app).read())
        app.getSharedPreferences("film_assistant", 0).edit().putString("fits", """{"9x9":{"manual":true}}""").commit()
        assertEquals(settings.copy(fits = emptyMap()), store.read())
    }

    /** Only to be looked at. */
    @Test fun pictures() {
        val pages = mutableListOf<Bitmap>()
        fun page(style: AppStyle, dark: Boolean, window: String, font: Float, scrollTo: String? = null) {
            phone.show(style, dark) { FilmAssistant {} }
            phone.resize(window, font)
            scrollTo?.let { rule.onNodeWithText(it, substring = true).performScrollTo() }
            pages += phone.picture()
        }
        page(AppStyle.LIQUID_GLASS, true, PHONE, 1f)
        page(AppStyle.LIQUID_GLASS, false, WIDE_FOLDABLE_OUTSIDE, 1f, "使用系統回報 R 角")
        page(AppStyle.MIUIX, false, WIDE_FOLDABLE_INSIDE, 1f)
        page(AppStyle.LIQUID_GLASS, true, PHONE_ON_ITS_SIDE, 1f)
        pictureSheet("te-film", pages)
        pages.clear()
        page(AppStyle.LIQUID_GLASS, false, SMALL_PHONE, 2f)
        page(AppStyle.MIUIX, true, WIDE_FOLDABLE_INSIDE, 2f, "重設圓角與內縮")
        page(AppStyle.LIQUID_GLASS, false, PHONE_ON_ITS_SIDE, 2f)
        pictureSheet("te-film-large-letters", pages)
        pages.clear()
        page(AppStyle.LIQUID_GLASS, true, LOWEST, 1f)
        page(AppStyle.MIUIX, false, LOWEST, 2f)
        // The words over the white picture, in the light theme as well.
        for (dark in listOf(false, true)) {
            page(AppStyle.LIQUID_GLASS, dark, WIDE_FOLDABLE_OUTSIDE, 1f)
            rule.onNodeWithText("全螢幕開始").performClick()
            pages += phone.picture()
        }
        pictureSheet("te-film-lowest-and-hint", pages)
        assertNotEquals(0, pages.size)
    }
}
