package dev.galaxy.toolbox.ui

import android.content.DialogInterface
import android.graphics.Bitmap
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.view.WindowCompat
import dev.galaxy.toolbox.data.TestVerdict
import dev.galaxy.toolbox.diagnostics.DeviceTest
import dev.galaxy.toolbox.model.Snapshot
import dev.galaxy.toolbox.ui.PhonePage.Companion.LOWEST
import dev.galaxy.toolbox.ui.PhonePage.Companion.PHONE
import dev.galaxy.toolbox.ui.PhonePage.Companion.PHONE_ON_ITS_SIDE
import dev.galaxy.toolbox.ui.PhonePage.Companion.TABLET
import dev.galaxy.toolbox.ui.PhonePage.Companion.WIDE_FOLDABLE_INSIDE
import dev.galaxy.toolbox.ui.PhonePage.Companion.WIDE_FOLDABLE_OUTSIDE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowSystemClock
import org.robolectric.util.ReflectionHelpers
import java.time.Duration
import java.util.concurrent.Executor

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DeviceTestPageTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val phone by lazy { PhonePage(rule) }

    private fun button(vararg names: String): SemanticsNodeInteraction =
        rule.onNode(names.map { hasText(it) }.reduce { one, other -> one or other } and hasClickAction())

    /** So low for large letters that only the exit keeps its place and everything else scrolls. */
    private fun low(window: String, font: Float) = font == 2f && (window == PHONE_ON_ITS_SIDE || window == LOWEST)

    @Test fun titleExitAndVerdictStayInViewInEveryWindow() {
        var verdict: TestVerdict? = null
        var closed = 0
        phone.show { DeviceTestPage(DeviceTest.VIBRATION, Snapshot(), 12, {}, { verdict = it }) { closed++ } }
        for (window in PhonePage.windows) for (font in listOf(1f, 2f)) {
            phone.resize(window, font)
            val place = "$window, letters x$font"
            val low = low(window, font)
            rule.onNodeWithText("脈衝間隔", substring = true).performScrollTo().assertWhole("$place: the test")
            rule.onNodeWithContentDescription("結束檢查").apply { assertWhole("$place: exit") }.performClick()
            listOf(DeviceTest.VIBRATION.title, "結果由你手動判讀 · 剩餘 12 項").forEach { text ->
                rule.onNodeWithText(text).apply { if (low) performScrollTo() }.assertWhole("$place: $text")
            }
            listOf(button("正常", "我確認正常") to TestVerdict.NORMAL, button("有問題", "我觀察到問題") to TestVerdict.PROBLEM,
                button("略過", "略過此項") to TestVerdict.SKIPPED).forEach { (button, expected) ->
                // Beside the test the three may need more height than the lowest window has.
                if (low || window == PHONE_ON_ITS_SIDE) button.performScrollTo()
                button.assertWhole("$place: $expected")
                button.performClick()
                assertEquals(place, expected, verdict)
            }
            rule.onNodeWithContentDescription("結束檢查").assertWhole("$place: exit after scrolling")
        }
        assertEquals(PhonePage.windows.size * 2, closed)
    }

    @Test fun theTestKeepsMostOfALowWindow() {
        phone.show { DeviceTestPage(DeviceTest.VIBRATION, Snapshot(), 12, {}, {}) {} }
        for (window in PhonePage.windows) for (font in listOf(1f, 2f)) {
            phone.resize(window, font)
            val place = "$window, letters x$font"
            val root = rule.onRoot().fetchSemanticsNode().size
            val test = rule.onAllNodes(hasScrollAction())[0].fetchSemanticsNode().boundsInRoot
            val share = test.width * test.height / root.width / root.height
            assertTrue("$place: the test has $share of the window", share > if (font == 1f) .55f else .45f)
            if (window == PHONE_ON_ITS_SIDE || window == WIDE_FOLDABLE_INSIDE) {
                val normal = button("正常", "我確認正常").fetchSemanticsNode().boundsInRoot
                assertTrue("$place: the verdict stands beside the test", normal.left >= test.right)
            }
        }
    }

    @Test fun linesDoNotRunAcrossATablet() {
        phone.show { DeviceTestPage(DeviceTest.PERMISSIONS, Snapshot(), 1, {}, {}) {} }
        phone.resize(TABLET)
        val exit = rule.onNodeWithContentDescription("關閉").fetchSemanticsNode().boundsInRoot
        val title = rule.onNodeWithText(DeviceTest.PERMISSIONS.title).fetchSemanticsNode().boundsInRoot
        assertTrue("${(exit.right - title.left) / 2} dp", exit.right - title.left <= 640 * 2)
    }

    @Test @Config(sdk = [26, 34]) fun theStatusBarStaysReadableOverALightTest() {
        for (dark in listOf(false, true)) {
            phone.show(dark = dark) { DeviceTestSession(DeviceTest.SYSTEM, Snapshot(), 3, {}) {} }
            val window = ShadowDialog.getLatestDialog().window!!
            val bars = WindowCompat.getInsetsController(window, window.decorView)
            assertEquals("dark symbols on a light page only", !dark, bars.isAppearanceLightStatusBars)
        }
    }

    @Test fun aConnectionCanOnlyBeConfirmedWhileThePhoneUsesIt() {
        assertNull(connectionNotice(DeviceTest.WIFI, wifi = true, mobile = false))
        assertNull(connectionNotice(DeviceTest.MOBILE, wifi = false, mobile = true))
        assertEquals("目前使用 Wi-Fi，請先關閉 Wi-Fi 再檢查行動網路。", connectionNotice(DeviceTest.MOBILE, wifi = true, mobile = false))
        assertEquals("目前沒有使用行動網路，請開啟行動數據後再檢查。", connectionNotice(DeviceTest.MOBILE, wifi = false, mobile = false))
        val notUsed = "手機目前沒有使用 Wi-Fi 上網，請確認 Wi-Fi 已連線且可上網。"
        assertEquals(notUsed, connectionNotice(DeviceTest.WIFI, wifi = false, mobile = true))

        // The simulated phone uses its mobile network.
        phone.show { DeviceTestPage(DeviceTest.WIFI, Snapshot(), 2, {}, {}) {} }
        rule.waitUntil(5000) { rule.onAllNodes(hasText(notUsed)).fetchSemanticsNodes().isNotEmpty() }
        button("正常", "我確認正常").assertIsNotEnabled()
        button("有問題", "我觀察到問題").assertIsEnabled()
    }

    /** Reports as Android does: the button of its window goes to the listener of that button only. */
    @Implements(BiometricPrompt::class) class PromptOfThePhone {
        @RealObject private lateinit var prompt: BiometricPrompt
        @Implementation fun authenticate(signal: CancellationSignal, executor: Executor, callback: BiometricPrompt.AuthenticationCallback) {
            answer = callback
            cancelButton = ReflectionHelpers.getField(ReflectionHelpers.getField(prompt, "mNegativeButtonInfo"), "listener")
        }
        companion object {
            lateinit var answer: BiometricPrompt.AuthenticationCallback
            lateinit var cancelButton: DialogInterface.OnClickListener
        }
    }

    @Test @Config(shadows = [PromptOfThePhone::class]) fun aCancelledSecondTryIsNotReportedAsTheSuccessOfTheFirst() {
        val success = "系統回報辨識成功；未確認具體使用哪一種生物辨識。"
        phone.show { DeviceTestPage(DeviceTest.BIOMETRIC, Snapshot(), 1, {}, {}) {} }
        rule.onNodeWithText("開始系統生物辨識").performScrollTo().performClick()
        rule.runOnUiThread { PromptOfThePhone.answer.onAuthenticationSucceeded(null) }
        rule.onNodeWithText(success).assertExists()
        rule.onNodeWithText("開始系統生物辨識").performScrollTo().performClick()
        rule.onNodeWithText(success).assertDoesNotExist()
        rule.runOnUiThread { PromptOfThePhone.cancelButton.onClick(null, DialogInterface.BUTTON_NEGATIVE) }
        rule.onNodeWithText("辨識已取消，可再試一次。").assertExists()
    }

    private var touchedAt = 0L
    /** One event of a pen or a finger, a hundredth of a second after the one before. */
    private fun touch(tool: Int, action: Int, at: Offset) {
        ShadowSystemClock.advanceBy(Duration.ofMillis(10))
        rule.runOnUiThread {
            val now = SystemClock.uptimeMillis()
            if (action == MotionEvent.ACTION_DOWN) touchedAt = now
            val event = MotionEvent.obtain(touchedAt, now, action, 1, arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = tool }),
                arrayOf(MotionEvent.PointerCoords().apply { x = at.x; y = at.y; pressure = .5f }), 0, 0, 1f, 1f, 0, 0,
                if (tool == MotionEvent.TOOL_TYPE_STYLUS) InputDevice.SOURCE_STYLUS else InputDevice.SOURCE_TOUCHSCREEN, 0)
            rule.activity.window.decorView.dispatchTouchEvent(event)
        }
        rule.waitForIdle()
    }
    /** What stands below the area for the pen, which has no text of its own and is 280 dp high. */
    private val belowThePen get() = rule.onNodeWithText("數值由系統即時回報", substring = true).fetchSemanticsNode().positionInWindow.y

    @Test fun lineOfThePenSurvivesFoldingAndKeepsItsPlaceInTheArea() {
        fun middle() = Offset(rule.activity.window.decorView.width / 2f, belowThePen - 280f)
        fun drawn() = middle().let { phone.picture().run { getPixel(it.x.toInt(), it.y.toInt()) != getPixel(it.x.toInt() / 2, it.y.toInt()) } }
        phone.show { Column { StylusTest() } }
        assertFalse(drawn())
        touch(MotionEvent.TOOL_TYPE_STYLUS, MotionEvent.ACTION_DOWN, middle()); touch(MotionEvent.TOOL_TYPE_STYLUS, MotionEvent.ACTION_UP, middle())
        rule.onNodeWithText("筆輸入 · 壓力 0.500", substring = true).assertExists()
        assertTrue(drawn())
        phone.everyWay(WIDE_FOLDABLE_INSIDE) { place ->
            rule.onNodeWithText("筆輸入 · 壓力 0.500", substring = true).assertExists(place)
            assertTrue(place, drawn())
        }
        rule.onNodeWithText("清除筆跡").performClick()
        assertFalse(drawn())
    }

    @Test fun thePenDrawsDownwardsWhereAFingerScrolls() {
        phone.show { DeviceTestPage(DeviceTest.STYLUS, Snapshot(), 1, {}, {}) {} }
        phone.resize(PHONE_ON_ITS_SIDE)
        // In this low window the area reaches below the edge, so the page can scroll in both directions of the line.
        val before = belowThePen
        val x = 300f
        val from = before - 540f
        fun line(tool: Int) {
            touch(tool, MotionEvent.ACTION_DOWN, Offset(x, from + 200f))
            for (step in 1..20) touch(tool, MotionEvent.ACTION_MOVE, Offset(x, from + 200f - step * 10f))
        }
        line(MotionEvent.TOOL_TYPE_STYLUS)
        assertEquals("the page stays where it is", before, belowThePen, .5f)
        phone.picture().run { assertNotEquals("the line reaches its end", getPixel(x.toInt() + 100, from.toInt()), getPixel(x.toInt(), from.toInt())) }
        touch(MotionEvent.TOOL_TYPE_STYLUS, MotionEvent.ACTION_UP, Offset(x, from))
        line(MotionEvent.TOOL_TYPE_FINGER)
        assertTrue("$belowThePen instead of $before", belowThePen < before - 60)
        touch(MotionEvent.TOOL_TYPE_FINGER, MotionEvent.ACTION_UP, Offset(x, from))
    }

    @Test fun countedVolumeKeysSurviveFolding() {
        fun press(key: Int) = rule.runOnUiThread { rule.activity.window.decorView.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key)) }
        phone.show { DeviceTestPage(DeviceTest.KEYS, Snapshot(), 1, {}, {}) {} }
        var down = 0
        press(KeyEvent.KEYCODE_VOLUME_UP)
        phone.everyWay(WIDE_FOLDABLE_OUTSIDE) { place ->
            rule.onNodeWithText("音量＋：1 次　音量－：$down 次").assertExists(place)
            press(KeyEvent.KEYCODE_VOLUME_DOWN)
            rule.onNodeWithText("音量＋：1 次　音量－：${++down} 次").assertExists(place)
        }
    }

    /** Only to be looked at. */
    @Test fun pictures() {
        val pages = mutableListOf<Bitmap>()
        fun page(style: AppStyle, dark: Boolean, test: DeviceTest, window: String, font: Float) {
            phone.show(style, dark) { DeviceTestSession(test, Snapshot(), 12, {}) {} }
            phone.resize(window, font)
            pages += phone.picture()
        }
        page(AppStyle.LIQUID_GLASS, true, DeviceTest.VIBRATION, PHONE, 1f)
        page(AppStyle.LIQUID_GLASS, false, DeviceTest.VIBRATION, WIDE_FOLDABLE_OUTSIDE, 1f)
        page(AppStyle.MIUIX, false, DeviceTest.VIBRATION, WIDE_FOLDABLE_INSIDE, 1f)
        page(AppStyle.MIUIX, true, DeviceTest.VIBRATION, PHONE_ON_ITS_SIDE, 1f)
        pictureSheet("te-pages", pages)
        pages.clear()
        page(AppStyle.MIUIX, false, DeviceTest.SPEAKER, PhonePage.SMALL_PHONE, 2f)
        page(AppStyle.LIQUID_GLASS, false, DeviceTest.SPEAKER, WIDE_FOLDABLE_OUTSIDE, 2f)
        page(AppStyle.LIQUID_GLASS, true, DeviceTest.SPEAKER, WIDE_FOLDABLE_INSIDE, 2f)
        page(AppStyle.LIQUID_GLASS, false, DeviceTest.SPEAKER, PHONE_ON_ITS_SIDE, 2f)
        pictureSheet("te-pages-large-letters", pages)
        pages.clear()
        page(AppStyle.LIQUID_GLASS, true, DeviceTest.SPEAKER, LOWEST, 1f)
        page(AppStyle.MIUIX, false, DeviceTest.SPEAKER, LOWEST, 2f)
        page(AppStyle.LIQUID_GLASS, false, DeviceTest.STYLUS, LOWEST, 1f)
        pictureSheet("te-pages-lowest", pages)
    }
}
