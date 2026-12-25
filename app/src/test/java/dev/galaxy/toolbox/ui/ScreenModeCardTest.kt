package dev.galaxy.toolbox.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import dev.galaxy.toolbox.performance.RefreshMode
import dev.galaxy.toolbox.performance.RefreshSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class ScreenModeCardTest {
    @get:Rule val compose = createComposeRule()
    private val inner = listOf(RefreshMode(1, 1092, 984, 60f), RefreshMode(2, 2184, 1968, 60f), RefreshMode(3, 2184, 1968, 120f),
        RefreshMode(4, 2184, 1968, 120f))
    private var snapshot by mutableStateOf(RefreshSnapshot(120f, 119.9f, 2184, 1968, "已請求同解析度最高候選；實際由系統與你的設定決定", null, inner))
    private var language by mutableStateOf(AppLanguage.ZH_TW)
    private val requested = mutableListOf<Int?>()

    @Test fun theCardShowsTheScreenOfTheWindowAndTheAnswerAboveTheList() {
        show()
        compose.onNodeWithText("目前螢幕 · 內建螢幕 · 2184 × 1968").assertExists()
        val answer = compose.onNodeWithText("螢幕更新率 · 119.90 Hz").getUnclippedBoundsInRoot()
        val first = compose.onNodeWithText("2184 × 1968 · 120.00 Hz").getUnclippedBoundsInRoot()
        assertTrue("whoever picks a mode sees the result without scrolling", answer.bottom <= first.top)
        assertTrue(first.top < compose.onNodeWithText("2184 × 1968 · 60.00 Hz").getUnclippedBoundsInRoot().top)
        assertTrue(first.top < compose.onNodeWithText("1092 × 984 · 60.00 Hz").getUnclippedBoundsInRoot().top)
        compose.onNodeWithText("自動 · 同解析度最高更新率").assertIsSelected()
        compose.onNodeWithText("2184 × 1968 · 60.00 Hz").performScrollTo().performClick()
        compose.onNodeWithText("自動 · 同解析度最高更新率").performScrollTo().performClick()
        assertEquals(listOf(2, null), requested)
        snapshot = snapshot.copy(preferredModeId = 4)
        compose.onNodeWithText("2184 × 1968 · 120.00 Hz").assertIsSelected()
    }

    @Test fun foldingAndAMonitorShowTheirOwnModes() {
        show()
        snapshot = snapshot.copy(modes = listOf(RefreshMode(1, 1080, 2520, 60f)))
        compose.onNodeWithText("目前螢幕 · 內建螢幕 · 1080 × 2520").assertExists()
        compose.onNodeWithText("2184 × 1968 · 120.00 Hz").assertDoesNotExist()
        snapshot = snapshot.copy(modes = listOf(RefreshMode(1, 3840, 2160, 60f)), monitorName = "DELL U2723")
        compose.onNodeWithText("目前螢幕 · 外接螢幕 · DELL U2723 · 3840 × 2160").assertExists()
    }

    @Test fun everyAnswerIsTranslated() {
        AppText.install(RuntimeEnvironment.getApplication())
        language = AppLanguage.EN
        show()
        compose.onNodeWithText("Current screen · Built-in screen · 2184 × 1968").assertExists()
        for (reason in listOf("目前螢幕不支援此模式", "先前選的模式在這個螢幕不存在，已改用自動", "已請求選定的 App 顯示模式；實際是否切換由系統決定",
            "已請求同解析度最高候選；實際由系統與你的設定決定", "系統未接受刷新率偏好", "螢幕視窗已離開")) {
            val english = AppText.translate("前景請求 · 120.00 Hz\n$reason", AppLanguage.EN)
            assertTrue(english, english.none { it in '\u4e00'..'\u9fff' })
            snapshot = snapshot.copy(reason = reason)
            compose.onNodeWithText(english).assertExists()
        }
    }

    @Test fun aNewRateReachesOnlyThePlacesThatShowIt() {
        val others = AtomicInteger()
        compose.setContent {
            CompositionLocalProvider(LocalRefreshSnapshot provides snapshot) {
                Column { RestOfTheApp(others); RefreshStatus() }
            }
        }
        compose.waitForIdle()
        for (rate in listOf(60f, 90f, 24f)) {
            snapshot = snapshot.copy(reportedHz = rate)
            compose.onNodeWithText("螢幕更新率 · ${"%.2f".format(rate)} Hz").assertExists()
        }
        assertEquals("composed once", 1, others.get())
    }

    @Composable private fun RestOfTheApp(composed: AtomicInteger) { SideEffect { composed.incrementAndGet() } }
    private fun show() = compose.setContent {
        GalaxyBoxTheme(dark = false) {
            CompositionLocalProvider(LocalAppLanguage provides language, LocalRefreshSnapshot provides snapshot,
                LocalDisplayModeSetter provides { requested += it }) {
                Column(Modifier.verticalScroll(rememberScrollState())) { ScreenModeCard() }
            }
        }
    }
}
