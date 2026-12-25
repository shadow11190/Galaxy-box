package dev.galaxy.toolbox.ui

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import dev.galaxy.toolbox.diagnostics.DeviceTest
import dev.galaxy.toolbox.model.Snapshot
import dev.galaxy.toolbox.ui.PhonePage.Companion.LOWEST
import dev.galaxy.toolbox.ui.PhonePage.Companion.PHONE
import dev.galaxy.toolbox.ui.PhonePage.Companion.PHONE_ON_ITS_SIDE
import dev.galaxy.toolbox.ui.PhonePage.Companion.WIDE_FOLDABLE_INSIDE
import dev.galaxy.toolbox.ui.PhonePage.Companion.WIDE_FOLDABLE_OUTSIDE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Colours and traces over the whole screen, with the panel that lies on them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenToolTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val phone by lazy { PhonePage(rule) }

    @Test fun colourGridAndPanelSurviveFoldingAndTurning() {
        phone.show { DeviceTestSession(DeviceTest.DISPLAY, Snapshot(), 3, {}) {} }
        rule.onNodeWithText("開始全螢幕檢查").performClick()
        repeat(5) { rule.onNodeWithText("切換顏色").performClick() }
        rule.onNodeWithText("顯示格線").performClick()
        rule.onNodeWithText("面板移到下方").performClick()
        for (window in listOf(WIDE_FOLDABLE_INSIDE, WIDE_FOLDABLE_OUTSIDE, PHONE_ON_ITS_SIDE)) phone.everyWay(window) { place ->
            rule.onNodeWithText("螢幕 · 灰色").assertWhole(place)
            rule.onNodeWithText("隱藏格線").assertExists(place)
            rule.onNodeWithText("面板移到上方").assertExists(place)
        }
    }

    @Test fun panelNeverCoversTheScreenForGoodAndItsExitIsAlwaysThere() {
        var closed = 0
        phone.show { ScreenToolContent(touch = false) { closed++ } }
        for (window in PhonePage.windows) for (font in listOf(1f, 2f)) {
            phone.resize(window, font)
            val place = "$window, letters x$font"
            rule.onNode(hasText("結束") and hasClickAction()).apply { assertWhole("$place: exit of the open panel") }.performClick()
            listOf("切換顏色", "顯示格線", "面板移到下方", "收起面板").forEach { rule.onNodeWithText(it).performScrollTo().assertWhole("$place: $it") }
            rule.onNodeWithText("收起面板").performClick()
            val root = rule.onRoot().fetchSemanticsNode().size
            val left = listOf("顯示面板", "結束").map { rule.onNodeWithContentDescription(it).apply { assertWhole("$place: $it") }.fetchSemanticsNode().boundsInRoot }
            assertTrue("$place: $left", left.sumOf { (it.width * it.height).toDouble() } < root.width * root.height * .06)
            rule.onNodeWithContentDescription("結束").performClick()
            rule.onNodeWithContentDescription("顯示面板").performClick()
            // A tap on the picture does the same.
            rule.onRoot().performTouchInput { click(Offset(8f, height - 8f)) }
            rule.onNodeWithText("收起面板").assertDoesNotExist()
            rule.onRoot().performTouchInput { click(Offset(8f, height - 8f)) }
            rule.onNodeWithText("收起面板").assertExists()
        }
        assertEquals(PhonePage.windows.size * 4, closed)
    }

    private val startedAnew = "螢幕大小改變了，這一面重新開始。換回原來的大小，先前的軌跡還在。"
    private fun Bitmap.around(x: Float, y: Float) = (-4..4).flatMap { a -> (-4..4).map { b -> getPixel(x.toInt() + a, y.toInt() + b) } }.toSet()
    private fun touch(at: Offset) = rule.onRoot().performTouchInput { down(at); moveTo(at + Offset(10f, 0f)); up() }

    @Test fun tracesSurviveFoldingAndStayOnTheirPlaceOfTheGlassWhenThePhoneIsTurned() {
        phone.show { ScreenToolContent(touch = true) {} }
        val untouched = phone.picture().around(200f, 1200f)
        touch(Offset(200f, 1200f))
        rule.onNodeWithText("觸控 0 指 · 本次最多 1 指").assertIsDisplayed()
        val traced = phone.picture().around(200f, 1200f)
        assertNotEquals(untouched, traced)

        phone.everyWay("w600dp-h800dp") { place ->
            assertEquals("$place: the other screen of a foldable has not been touched", untouched, phone.picture().around(200f, 1200f))
            rule.onNodeWithText("觸控 0 指 · 本次最多 1 指").assertIsDisplayed()
            rule.onNodeWithText(startedAnew).assertWhole(place)
        }
        phone.everyWay(PHONE) { place ->
            assertEquals(place, traced, phone.picture().around(200f, 1200f))
            rule.onNodeWithText(startedAnew).assertDoesNotExist()
        }
        phone.everyWay(PHONE_ON_ITS_SIDE) { place ->
            val turned = phone.picture()
            assertNotEquals("$place: the same place of the glass", untouched, turned.around(1200f, turned.height - 200f))
            rule.onNodeWithText(startedAnew).assertDoesNotExist()
        }
        rule.onNodeWithText("清除軌跡").performClick()
        phone.picture().run { assertEquals(untouched, around(1200f, height - 200f)) }
        rule.onNodeWithText(startedAnew).assertDoesNotExist()
    }

    @Test fun theTouchTestSaysWhyItIsEmptyOnAnotherScreenAndTheNoteCoversNothing() {
        phone.show { ScreenToolContent(touch = true) {} }
        rule.onNodeWithText("收起面板").performScrollTo().performClick()
        phone.resize(WIDE_FOLDABLE_OUTSIDE)
        rule.onNodeWithText(startedAnew).assertDoesNotExist()
        touch(Offset(200f, 1000f))
        phone.everyWay("w622dp-h425dp-land") { rule.onNodeWithText(startedAnew).assertDoesNotExist() }
        for (font in listOf(1f, 2f)) phone.everyWay(LOWEST, font) { place -> rule.onNodeWithText(startedAnew).assertWhole(place) }
        phone.resize(WIDE_FOLDABLE_INSIDE)
        val note = rule.onNodeWithText(startedAnew).fetchSemanticsNode().boundsInRoot
        val untouched = phone.picture().around(200f, 400f)
        // The finger draws through the note, which has done its work with that.
        touch(note.center)
        rule.onNodeWithText(startedAnew).assertDoesNotExist()
        assertNotEquals(untouched, phone.picture().around(note.center.x, note.center.y))
        phone.resize(WIDE_FOLDABLE_OUTSIDE)
        assertNotEquals("the first screen has kept its traces", untouched, phone.picture().around(200f, 1000f))
    }

    @Test fun panelGeometryGoesThereAndBack() {
        for (rotation in 0..3) {
            val shown = PanelGeometry(if (rotation % 2 == 0) 1080 else 2340, if (rotation % 2 == 0) 2340 else 1080, rotation)
            assertEquals("1080x2340", shown.key)
            val point = Offset(100f, 300f)
            assertEquals(point, shown.toPanel(shown.fromPanel(point)))
            assertEquals(listOf(1, 2, 3, 4), shown.cornersToPanel(shown.cornersFromPanel(listOf(1, 2, 3, 4))))
        }
        // Turned to the left, the top left corner of the glass lies at the bottom left.
        assertEquals(Offset(0f, 1080f), PanelGeometry(2340, 1080, 1).fromPanel(Offset.Zero))
        assertEquals(1, PanelGeometry(2340, 1080, 1).cornersFromPanel(listOf(1, 2, 3, 4))[3])
    }

    /** Only to be looked at. */
    @Test fun pictures() {
        val pages = mutableListOf<Bitmap>()
        fun tool(touch: Boolean, dark: Boolean, window: String, font: Float) {
            phone.show(dark = dark) { DeviceTestSession(if (touch) DeviceTest.TOUCH else DeviceTest.DISPLAY, Snapshot(), 3, {}) {} }
            phone.resize(window, font)
            rule.onNodeWithText("開始全螢幕檢查").performScrollTo().performClick()
            pages += phone.picture()
        }
        fun foldedUp() {
            rule.onNodeWithText("收起面板").performScrollTo().performClick()
            pages += phone.picture()
        }
        tool(false, false, PHONE, 1f)
        tool(true, true, WIDE_FOLDABLE_OUTSIDE, 1f)
        tool(false, true, WIDE_FOLDABLE_INSIDE, 2f)
        tool(false, true, PHONE_ON_ITS_SIDE, 2f)
        foldedUp()
        pictureSheet("te-screen-tool", pages)
        pages.clear()
        phone.resize(PHONE)
        phone.show { ScreenToolContent(touch = true) {} }
        touch(Offset(200f, 1200f))
        pages += phone.picture()
        phone.resize(WIDE_FOLDABLE_INSIDE)
        pages += phone.picture()
        foldedUp()
        phone.resize(LOWEST, 2f)
        pages += phone.picture()
        rule.onNodeWithContentDescription("顯示面板").performClick()
        pages += phone.picture()
        pictureSheet("te-screen-tool-started-anew", pages)
    }
}
