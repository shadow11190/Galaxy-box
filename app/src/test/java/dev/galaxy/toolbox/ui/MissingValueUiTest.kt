package dev.galaxy.toolbox.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.galaxy.toolbox.ToolboxState
import dev.galaxy.toolbox.model.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** What stands in the place of a value that is not there. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MissingValueUiTest {
    @get:Rule val rule = createComposeRule()
    private var dark by mutableStateOf(false)
    private var scale by mutableFloatStateOf(1f)
    private var state by mutableStateOf(ToolboxState())
    private var view: View? = null

    private fun show(items: LazyListScope.() -> Unit) = rule.setContent {
        val density = LocalDensity.current; val current = LocalView.current
        SideEffect { view = current }
        CompositionLocalProvider(LocalDensity provides Density(density.density, scale)) {
            GalaxyBoxTheme(dark) {
                Box(Modifier.fillMaxSize()) {
                    GalaxyBackdrop()
                    LazyColumn(Modifier.fillMaxSize().testTag("list"), contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp), content = items)
                }
            }
        }
    }

    private fun picture(name: String) {
        val bitmap = rule.runOnIdle { val v = view!!; Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) } }
        val file = File("build/reports/visual-checks/$name.png")
        file.parentFile?.mkdirs(); file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun overviewSaysThatItIsStillReadingAndLaterWhy() {
        show { dashboardItems(state, {}, {}) }
        rule.onNodeWithText("GPU · 讀取中…").assertIsDisplayed()
        rule.onAllNodesWithText("讀取中…").onFirst().assertIsDisplayed()
        rule.onAllNodesWithText("未知", substring = true).assertCountEquals(0)
        picture("hw-overview-loading")

        state = ToolboxState(monitorError = "x", hardwareLoadedAtMs = 1L, hardware = listOf(
            Reading("裝置名稱", null, "x", status = TemperatureReadStatus.NOT_LISTED),
            Reading("GPU 名稱", "Mali-G715", "OpenGL")))
        rule.onNodeWithText("資料庫尚未收錄").assertIsDisplayed()
        rule.onNodeWithText("處理器 · 讀取失敗").assertIsDisplayed()
        rule.onNodeWithText("GPU · Mali-G715").assertIsDisplayed()
        rule.onAllNodesWithText("讀取失敗").onFirst().assertIsDisplayed()
        rule.onAllNodesWithText("讀取中", substring = true).assertCountEquals(0)

        state = state.copy(monitorError = null, snapshot = Snapshot(sampledAtMillis = 1L, batteryPercent = 0, cores = listOf(
            CpuCoreSample(0, null, null, TemperatureReadStatus.PERMISSION_DENIED), CpuCoreSample(1, 1_804_800, 3_000_000, TemperatureReadStatus.OK))))
        rule.onNodeWithText("0%").assertIsDisplayed()
        rule.onNodeWithTag("list").performScrollToNode(hasText("沒有讀值的核心：系統不允許讀取"))
        picture("hw-overview-missing")
        for (isDark in listOf(false, true)) {
            rule.runOnIdle { dark = isDark; scale = 1.6f }
            rule.onNodeWithTag("list").performScrollToNode(hasText("沒有讀值的核心：系統不允許讀取"))
            picture("hw-overview-missing-large-${if (isDark) "dark" else "light"}")
        }
    }

    @Test fun chargingSaysWhyAValueIsNotThere() {
        var reading by mutableStateOf(ChargingPowerReading())
        var status by mutableStateOf<String?>(null)
        var failed by mutableStateOf(false)
        show { item { ChargingPowerCard(reading, 1_000L, status, failed) } }
        fun noDashes() = rule.onAllNodesWithText("—", substring = true).assertCountEquals(0)
        rule.onNodeWithText("讀取中…").assertIsDisplayed()
        noDashes()
        rule.runOnIdle { failed = true }
        rule.onNodeWithText("讀取失敗").assertIsDisplayed()
        rule.onNodeWithText("讀取中…").assertDoesNotExist()
        noDashes()
        rule.runOnIdle { failed = false; reading = ChargingPowerReading(atMs = 1_000L) }
        rule.onNodeWithText("此裝置未提供").assertIsDisplayed()
        rule.onNodeWithText("電流：此裝置未提供 · 電壓：此裝置未提供").assertIsDisplayed()
        noDashes()
        picture("charging-not-offered")
        rule.runOnIdle { reading = ChargingPowerReading(currentMicroAmps = 1_500_000, atMs = 1_000L); status = "充電中" }
        rule.onNodeWithText("充電中").assertIsDisplayed()
        rule.onNodeWithText("1500 mA · 電壓：此裝置未提供").assertIsDisplayed()
        rule.runOnIdle { reading = reading.copy(voltageMilliVolts = 4_123) }
        rule.onNodeWithText("1500 mA · 4.123 V").assertIsDisplayed()
    }

    @Test fun thermalDetailsSayWhyAValueIsNotThere() {
        fun thermal(status: TemperatureReadStatus) = Snapshot(systemThermal = SystemThermalReading(null, status, 1L, headroom = ThermalHeadroomReading(null, status, 1L)))
        state = ToolboxState(temperatureNowMs = 1L, snapshot = thermal(TemperatureReadStatus.OK))
        show { item { TemperatureSummaryCard(state) } }
        rule.onNodeWithTag("list").performScrollToNode(hasText("系統熱狀態"))
        rule.onNode(hasText("系統熱狀態") and hasClickAction()).performClick()
        rule.onNodeWithText("此裝置未提供 · 系統熱壓力等級（不是 °C）").assertExists()
        rule.onNodeWithText("\n此裝置未提供 · 無單位\n", substring = true).assertExists()
        rule.runOnIdle { state = state.copy(snapshot = thermal(TemperatureReadStatus.NEEDS_NEWER_ANDROID)) }
        rule.onNodeWithText("需要 Android 10 以上 · 系統熱壓力等級（不是 °C）").assertExists()
        rule.onNodeWithText("\n需要 Android 11 以上 · 無單位\n", substring = true).assertExists()
    }

    @Test fun gpuWithoutAPublicWayOffersNoButtonThatCannotWork() {
        state = ToolboxState(hardware = listOf(Reading("GPU 名稱", "Mali-G715", "OpenGL")), hardwareLoadedAtMs = 1L,
            snapshot = Snapshot(sampledAtMillis = 1L, gpu = GpuSnapshot(1L)))
        show { hardwareItems(state, HardwareCategory.GPU, {}, {}, categoryTabs = PinnedRow("tabs", PageScroll()) {}) }
        val text = "這台裝置的 GPU 沒有公開的讀取方式。即時頻率與使用率目前只支援高通 Adreno。"
        rule.onNodeWithText(text).assertIsDisplayed()
        rule.onNodeWithText("重新偵測一般 GPU 來源").assertDoesNotExist()
        picture("hw-gpu-unsupported")
        state = state.copy(hardware = listOf(Reading("GPU 名稱", "Adreno (TM) 830", "OpenGL")))
        rule.onNodeWithText(text).assertDoesNotExist()
        rule.onNodeWithText("重新偵測一般 GPU 來源").assertIsDisplayed()
    }
}
