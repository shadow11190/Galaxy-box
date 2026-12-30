package dev.galaxy.toolbox.ui

import android.app.Activity
import android.app.Application
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import dev.galaxy.toolbox.model.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowToast
import java.io.File

/** Every value can be copied and shared, and says where it comes from. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CopyShareTest {
    @get:Rule val rule = createComposeRule()
    private val app: Application = RuntimeEnvironment.getApplication()
    private val voltage = Reading("電壓", "4.012 V", "ACTION_BATTERY_CHANGED / EXTRA_VOLTAGE")
    private val missing = Reading("循環次數", null, "ACTION_BATTERY_CHANGED / EXTRA_CYCLE_COUNT", status = TemperatureReadStatus.UNSUPPORTED)
    private var view: View? = null

    @Before fun install() = AppText.install(app)
    private fun clip() = app.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.toString()

    private fun show(dark: Boolean = false, scale: Float = 1f, style: AppStyle = AppStyle.LIQUID_GLASS, language: AppLanguage = AppLanguage.ZH_TW,
                     content: @Composable () -> Unit) {
        RuntimeEnvironment.setFontScale(scale)
        rule.setContent {
            val current = LocalView.current
            SideEffect { view = current }
            CompositionLocalProvider(LocalAppLanguage provides language) {
                GalaxyBoxTheme(dark, style) { Box(Modifier.fillMaxSize()) { GalaxyBackdrop(); content() } }
            }
        }
    }

    private fun picture(name: String, from: View? = view) {
        val bitmap = rule.runOnIdle { from!!.let { v -> Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) } } }
        val file = File("build/reports/visual-checks/$name.png")
        file.parentFile?.mkdirs(); file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun onlyOldVersionsConfirmACopy() {
        assertTrue(copyText(app, "電壓", "4.012 V"))
        assertEquals("4.012 V", clip())
        assertNull(ShadowToast.getLatestToast())
    }

    @Config(sdk = [26]) @Test fun android8SaysThatTheTextWasCopied() {
        app.getSharedPreferences("display", 0).edit().putString("language", "en").commit()
        assertTrue(copyText(app, "電壓", "4.012 V"))
        assertEquals("4.012 V", clip())
        assertEquals("Copied", ShadowToast.getTextOfLatestToast())
    }

    @Test fun sharingOpensTheSystemSheetWithPlainText() {
        assertTrue(shareText(Robolectric.buildActivity(Activity::class.java).setup().get(), "電壓：4.012 V"))
        val chooser = shadowOf(app).nextStartedActivity
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        @Suppress("DEPRECATION") val send = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals("text/plain", send.type)
        assertEquals("電壓：4.012 V", send.getStringExtra(Intent.EXTRA_TEXT))
    }

    @Test fun copiedTextUsesTheLanguageAndUnitOfTheApp() {
        assertEquals("電壓：4.012 V", readingText(voltage, AppLanguage.ZH_TW, TemperatureDisplayUnit.CELSIUS))
        val temperature = Reading("電池溫度", "30.0 °C", "x")
        assertEquals("Battery temperature: 86.0 °F", readingText(temperature, AppLanguage.EN, TemperatureDisplayUnit.FAHRENHEIT))
        assertEquals("循環次數：此裝置未提供", readingText(missing, AppLanguage.ZH_TW, TemperatureDisplayUnit.CELSIUS))
    }

    @Test fun longPressCopiesAndATapOpensTheDetails() {
        var opened: Reading? = null
        show { LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            batteryInformation(listOf(voltage)) { opened = it }
            item { HardwareDetailCard("儲存空間", listOf(Reading("總容量", "256 GB", "StatFs")), HardwareCategory.MEMORY) { opened = it } }
        } }
        rule.onNodeWithText("來源：ACTION_BATTERY_CHANGED / EXTRA_VOLTAGE", substring = true).performTouchInput { longClick() }
        assertEquals("電壓：4.012 V", clip())
        assertNull(opened)
        rule.onNodeWithText("4.012 V", substring = true).performClick()
        assertEquals(voltage, opened)
        rule.onNodeWithText("256 GB", substring = true).performTouchInput { longClick() }
        assertEquals("總容量：256 GB", clip())
        rule.onNodeWithText("256 GB", substring = true).performClick()
        assertEquals("總容量", opened?.label)
    }

    private fun sheet(name: String, dark: Boolean, scale: Float, style: AppStyle) {
        val reading = Reading("記憶體用量", "62% · 6.8 / 11.0 GiB", "/proc/meminfo", "已用包含系統快取以外的部分。")
        var open by mutableStateOf(true)
        show(dark, scale, style) { if (open) ReadingDetailSheet(reading) { open = false } }
        rule.onNodeWithText("來源：/proc/meminfo").assertIsDisplayed()
        rule.onNodeWithText("驅動回報").assertIsDisplayed()
        rule.onNodeWithText("複製").performScrollTo().performClick()
        assertEquals("記憶體用量：62% · 6.8 / 11.0 GiB", clip())
        rule.onNodeWithText("分享").performClick()
        assertEquals(Intent.ACTION_CHOOSER, shadowOf(app).nextStartedActivity.action)
        picture(name, ShadowDialog.getLatestDialog()?.window?.decorView ?: view)
        rule.onNodeWithText("關閉").performClick()
        rule.waitForIdle()
        assertFalse(open)
    }

    @Test fun detailSheet() = sheet("hw-sheet-classic-light", false, 1f, AppStyle.LIQUID_GLASS)
    @Test fun detailSheetLargeDark() = sheet("hw-sheet-classic-dark-large", true, 1.8f, AppStyle.LIQUID_GLASS)
    /** The graphics library of this test cannot run the shader that MIUIX draws its sheet with from Android 13 on. */
    @Config(sdk = [26]) @Test fun detailSheetMiuix() = sheet("hw-sheet-miuix-light", false, 1f, AppStyle.MIUIX)

    @Test fun aMissingValueCannotBeCopiedAsIfItWereOne() {
        show { ReadingDetailSheet(missing) {} }
        rule.onNodeWithText("此裝置未提供").assertIsDisplayed()
        rule.onNodeWithText("來源：ACTION_BATTERY_CHANGED / EXTRA_CYCLE_COUNT").assertIsDisplayed()
        rule.onNodeWithText("系統回報").assertDoesNotExist()
        rule.onNodeWithText("複製").assertDoesNotExist()
        rule.onNodeWithText("分享").assertDoesNotExist()
    }

    @Test fun anOpenSheetSurvivesARotation() {
        val full = Reading("CPU 溫度", null, "a", "b", HardwareCategory.THERMAL, "g", TemperatureReadStatus.UNSUPPORTED, 31, ReadingReliability.ESTIMATE)
        fun save(reading: Reading?) = with(ReadingSaver) { SaverScope { true }.save(reading) }
        assertNull(save(null))
        for (reading in listOf(voltage, missing, full, voltage.copy(readAtMs = 1_798_600_000_000L))) assertEquals(reading, ReadingSaver.restore(save(reading)!!))
        @Suppress("UNCHECKED_CAST")
        assertEquals("kept by the version before", voltage, ReadingSaver.restore((save(voltage) as List<Any?>).dropLast(1)))
        val tester = StateRestorationTester(rule)
        var seen: Reading? = null
        var choose: (Reading) -> Unit = {}
        tester.setContent {
            var reading by rememberSaveable(stateSaver = ReadingSaver) { mutableStateOf(null) }
            val current = reading
            SideEffect { seen = current; choose = { reading = it } }
        }
        rule.runOnIdle { choose(full) }
        rule.runOnIdle { assertEquals(full, seen) }
        tester.emulateSavedInstanceStateRestore()
        rule.runOnIdle { assertEquals(full, seen) }
    }

    @Test fun reliabilityFollowsTheSource() {
        assertEquals(ReadingReliability.SYSTEM, voltage.reliability)
        assertEquals(ReadingReliability.DRIVER, Reading("CPU 0 當前頻率", "1 MHz", "/sys/devices/x").reliability)
        assertEquals(ReadingReliability.ESTIMATE, Reading("電壓 · 估算", "4.0 V", "x").reliability)
        assertEquals(ReadingReliability.SPECIFICATION, Reading("處理器名稱", "Exynos 2400", "完整型號規格對照\nhttps://semiconductor.samsung.com/").reliability)
    }

    private fun battery(name: String, dark: Boolean, scale: Float, style: AppStyle, language: AppLanguage = AppLanguage.ZH_TW) {
        val readings = listOf(Reading("電量", "78%", "ACTION_BATTERY_CHANGED"), voltage,
            Reading("瞬時電流", "1235 mA", "BatteryManager.CURRENT_NOW · µA → mA", "正值代表流入，負值代表流出；原始值 1235000 µA。"), missing)
        show(dark, scale, style, language) { LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            batteryInformation(readings) {}
        } }
        rule.waitForIdle()
        picture(name)
    }

    @Test fun batteryCards() = battery("hw-battery-classic-light", false, 1f, AppStyle.LIQUID_GLASS)
    @Test fun batteryCardsLargeDark() = battery("hw-battery-classic-dark-large", true, 1.6f, AppStyle.LIQUID_GLASS)
    @Test fun batteryCardsMiuixEnglish() = battery("hw-battery-miuix-dark-en", true, 1f, AppStyle.MIUIX, AppLanguage.EN)
}
