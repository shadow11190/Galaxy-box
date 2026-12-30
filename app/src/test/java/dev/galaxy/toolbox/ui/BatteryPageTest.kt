package dev.galaxy.toolbox.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.BatteryManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import dev.galaxy.toolbox.MainActivity
import dev.galaxy.toolbox.ToolboxViewModel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLog
import java.io.File
import java.util.Locale

/** The battery page of the complete app: the values stand first, and the switches that change them come last. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BatteryPageTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app = RuntimeEnvironment.getApplication()
    private val before = Locale.getDefault()
    private val page get() = rule.onAllNodesWithTag("app-scroll-content").onFirst()

    @After fun restore() = Locale.setDefault(before)

    @Suppress("DEPRECATION") private fun phoneInTheUnitedStates() {
        Locale.setDefault(Locale.US)
        app.getSharedPreferences("display", 0).edit().putString("language", "zh-TW").commit()
        // Glass needs a graphics processor.
        runBlocking { AppearanceRepository(app).apply { setStyle(AppStyle.LIQUID_GLASS); setGlassEnabled(false) } }
        shadowOf(app).grantPermissions("${app.packageName}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION")
        shadowOf(app.getSystemService(BatteryManager::class.java)).setIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW, -1_234_567)
        app.sendStickyBroadcast(Intent(Intent.ACTION_BATTERY_CHANGED).putExtra(BatteryManager.EXTRA_LEVEL, 62)
            .putExtra(BatteryManager.EXTRA_SCALE, 100).putExtra(BatteryManager.EXTRA_VOLTAGE, 4312)
            .putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_DISCHARGING).putExtra(BatteryManager.EXTRA_TEMPERATURE, 310))
    }

    @Test fun valuesFirstAndTheSwitchesThatChangeThemLast() {
        phoneInTheUnitedStates()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var model: ToolboxViewModel
            scenario.onActivity { model = ViewModelProvider(it)[ToolboxViewModel::class.java] }
            try {
                rule.waitUntil(60_000) { model.state.value.run { snapshot.sampledAtMillis != null && hardwareLoadedAtMs != null } }
            } catch (late: Throwable) {
                val log = ShadowLog.getLogsForTag("GalaxyBox").mapNotNull { it.throwable?.stackTraceToString()?.lines()?.take(6) }
                throw AssertionError(model.state.value.run { "values ${snapshot.sampledAtMillis}, hardware $hardwareLoadedAtMs, $monitorError, $log" }, late)
            }
            rule.onAllNodes(hasText("電池") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).onFirst().performClick()
            rule.waitForIdle()

            rule.onNodeWithText("62%").assertIsDisplayed()
            rule.onNodeWithText("電池讀值校正").assertDoesNotExist()
            scenario.onActivity { activity ->
                val view = activity.window.decorView
                val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
                File("build/reports/visual-checks/hw-battery-page.png").apply { parentFile?.mkdirs() }.outputStream()
                    .use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            page.performScrollToNode(hasText("87.8 °F", substring = true))
            page.performScrollToNode(hasText("4.312 V"))
            page.performScrollToNode(hasText("-1235 mA"))
            page.performScrollToNode(hasText("-1235 mA · 4.312 V"))
            rule.onNodeWithText("電池讀值校正").assertDoesNotExist()
            page.performScrollToNode(hasText("電池讀值校正"))
            rule.onNodeWithText("電池讀值校正").assertIsDisplayed()
            rule.onNodeWithText("62%").assertDoesNotExist()
        }
    }
}
