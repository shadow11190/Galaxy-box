package dev.galaxy.toolbox.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import dev.galaxy.toolbox.ToolboxState
import dev.galaxy.toolbox.data.TemperatureClassifier
import dev.galaxy.toolbox.data.TemperatureConversion
import dev.galaxy.toolbox.data.TemperatureFileResult
import dev.galaxy.toolbox.data.diagnostic
import dev.galaxy.toolbox.model.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** An empty temperature says why it is empty; "waiting" is only shown while something is really being read. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class TemperatureSummaryTest {
    @get:Rule val compose = createComposeRule()
    private val now = 100_000L
    private var state by mutableStateOf(ToolboxState(temperatureNowMs = now))
    private var language by mutableStateOf(AppLanguage.ZH_TW)

    private fun point(name: String, status: TemperatureReadStatus = TemperatureReadStatus.OK, source: TemperatureSource = TemperatureSource.THERMAL): TemperatureReading {
        val path = "/sys/class/thermal/$name/temp"
        val rule = TemperatureClassifier().classify(name, path, source, TemperatureUnit.MILLI_C)
        val sensor = TemperatureDescriptor(name, name, path, source, rule.unit, rule.classification)
        return TemperatureConversion.observation(sensor, TemperatureFileResult(if (status == TemperatureReadStatus.OK) "49000" else null, status), now)
    }
    private fun refused(path: String) = diagnostic(path, TemperatureReadStatus.PERMISSION_DENIED, now, "")
    private fun explain(group: TemperatureGroup, vararg readings: TemperatureReading, read: Boolean = true) =
        TemperatureAvailability.explain(group, readings.toList(), read, now)

    @Test fun everyReasonHasItsOwnWords() {
        val denied = arrayOf(point("cpu-0-0", TemperatureReadStatus.PERMISSION_DENIED), point("cpu-0-1", TemperatureReadStatus.PERMISSION_DENIED),
            point("cpu-0-2", TemperatureReadStatus.NO_DATA))
        assertNull("nothing has been read yet", explain(TemperatureGroup.CPU, read = false))
        assertEquals("找到 3 個 CPU 測點，目前都沒有有效讀值：系統不允許讀取 2、暫無讀值 1", explain(TemperatureGroup.CPU, *denied))
        assertEquals("a number without a meaning is no temperature", "找到 1 個 GPU 測點，目前都沒有有效讀值：用途待確認 1",
            explain(TemperatureGroup.GPU, point("gpu-unknown")))
        assertEquals("系統不允許 App 讀取溫度感測器", explain(TemperatureGroup.GPU, refused("/sys/class/thermal"), refused("/sys/class/hwmon")))
        assertEquals("這支手機沒有公開可辨識的 GPU 溫度", explain(TemperatureGroup.GPU, *denied))
        assertEquals("files were readable although the folder was not", "這支手機沒有公開可辨識的 GPU 溫度",
            explain(TemperatureGroup.GPU, refused("/sys/class/thermal"), point("skin")))
        assertEquals("the usual folder was readable", "這支手機沒有公開可辨識的 GPU 溫度",
            explain(TemperatureGroup.GPU, refused("/sys/class/hwmon"), point("skin")))
        assertEquals("系統沒有回報電池溫度", explain(TemperatureGroup.BATTERY, point("battery", TemperatureReadStatus.NO_DATA, TemperatureSource.BATTERY_API)))
        assertNull(explain(TemperatureGroup.BATTERY))
        assertEquals("系統不允許 App 讀取溫度感測器", SocTemperatureDiagnostics.build(listOf(refused("/sys/class/thermal")), now).explanation)
    }

    @Test fun theCardStopsWaitingWhenThereIsNothingToWaitFor() {
        show()
        compose.onAllNodesWithText("讀取中…").assertCountEquals(4)
        state = state.copy(temperatureSourcesRead = true, temperatures = listOf(refused("/sys/class/thermal"),
            point("battery", source = TemperatureSource.BATTERY_API)))
        compose.onAllNodesWithText("讀取中…").assertCountEquals(0)
        compose.onAllNodesWithText("—").assertCountEquals(3)
        // Three tiles and the text below for the selected one.
        compose.onAllNodesWithText("系統不允許 App 讀取溫度感測器").assertCountEquals(4)
        state = state.copy(temperatures = listOf(point("skin")))
        compose.onAllNodesWithText("這支手機沒有公開可辨識的 CPU 溫度").assertCountEquals(2)
        compose.onNodeWithText("這支手機沒有公開可辨識的 GPU 溫度").performScrollTo().performClick()
        compose.onAllNodesWithText("這支手機沒有公開可辨識的 GPU 溫度").assertCountEquals(2)
        compose.onNodeWithText("GPU · 溫度趨勢").assertExists()
    }

    @Test fun theReasonsAreTranslated() {
        AppText.install(RuntimeEnvironment.getApplication())
        language = AppLanguage.EN
        show()
        state = state.copy(temperatureSourcesRead = true, temperatures = listOf(point("cpu-0-0", TemperatureReadStatus.PERMISSION_DENIED),
            point("cpu-0-1", TemperatureReadStatus.NO_DATA), point("soc-therm", TemperatureReadStatus.FAULT)))
        compose.onAllNodesWithText("CPU sensors found: 2. None has a valid reading: Not permitted by Android (1), No reading available (1)").assertCountEquals(2)
        compose.onNodeWithText("This phone does not offer an identifiable GPU temperature").assertExists()
        compose.onNodeWithText("SoC sensors found: 1. None has a valid reading: Source reported a fault (1)").performScrollTo().performClick()
        compose.onNodeWithText("SoC sources identified: 1. None has a valid reading: Source reported a fault (1)").assertExists()
        for (text in listOf("系統不允許 App 讀取溫度感測器", "系統沒有回報電池溫度", "正在讀取溫度感測器"))
            assertTrue(text, AppText.translate(text, AppLanguage.EN).none { it in '\u4e00'..'\u9fff' })
        for (state in TemperatureReadStatus.entries.map { it.title } + TemperatureKind.UNKNOWN.title)
            assertTrue(state, AppText.translate("$state 2", AppLanguage.EN).let { text -> text.endsWith(" (2)") && text.none { it in '\u4e00'..'\u9fff' } })
    }

    @Test fun anOpenSheetSurvivesFolding() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent { Card() }
        compose.onNodeWithText("查看 SoC 來源與讀取狀態").performScrollTo().performClick()
        compose.onNodeWithText("SoC 來源診斷").assertIsDisplayed()
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("SoC 來源診斷").assertIsDisplayed()
    }

    @androidx.compose.runtime.Composable private fun Card() = GalaxyBoxTheme(dark = false) {
        CompositionLocalProvider(LocalAppLanguage provides language) {
            Column(Modifier.verticalScroll(rememberScrollState())) { TemperatureSummaryCard(state) }
        }
    }
    private fun show() = compose.setContent { Card() }
}
