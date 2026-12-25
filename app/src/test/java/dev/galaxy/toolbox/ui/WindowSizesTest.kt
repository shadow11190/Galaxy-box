package dev.galaxy.toolbox.ui

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Intent
import androidx.test.core.app.ActivityScenario
import dev.galaxy.toolbox.R
import dev.galaxy.toolbox.diagnostics.DeviceTest
import dev.galaxy.toolbox.widgets.OverviewWidgetProvider
import dev.galaxy.toolbox.widgets.WidgetConfigurationActivity
import dev.galaxy.toolbox.widgets.WidgetRenderer
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Walks through the app in one window. The windows are spread over three classes so that they can run side by side. */
abstract class WindowWalk internal constructor(private val case: WindowCase) : AppWindows() {
    @Test fun pages() = inApp(case) {
        listOf("總覽", "硬體", "電池", "更新", "檢測").forEachIndexed { index, page ->
            tab(page); look("page$index"); toEnd(); look("page$index-end")
        }
    }
    @Test fun hardware() = inApp(case) {
        tab("硬體")
        listOf("圖形", "溫度", "記憶體", "螢幕", "音訊").forEachIndexed { index, name -> category(name); look("hardware$index") }
    }
    @Test fun panels() = inApp(case) {
        button("設定"); look("settings"); scrollDown(); look("settings-end"); back()
        button("關於本應用"); look("about"); scrollDown(); look("about-end"); back()
        tab("硬體"); reveal("SoC 原始型號"); button("SoC 原始型號"); look("reading"); back()
        category("溫度"); reveal("分類感測器"); toStart(); button("查看原始資料與來源"); look("temperature"); back()
    }
    @Test fun tests() = inApp(case) {
        tab("檢測")
        listOf(DeviceTest.BATTERY, DeviceTest.SPEAKER, DeviceTest.VIBRATION, DeviceTest.STYLUS, DeviceTest.WIFI_SCAN, DeviceTest.PERMISSIONS).forEach { test ->
            reveal(test.title); button(test.title); look("test-${test.name.lowercase()}"); scrollDown(); look("test-${test.name.lowercase()}-end"); back()
        }
        listOf(DeviceTest.DISPLAY, DeviceTest.TOUCH).forEach { test ->
            reveal(test.title); button(test.title); button("開始全螢幕檢查"); look("full-${test.name.lowercase()}"); back(); back()
        }
        reveal("開啟貼膜輔助"); button("開啟貼膜輔助"); look("film"); scrollDown(); look("film-end")
    }
    @Test fun widgetEditor() {
        prepare(case)
        ActivityScenario.launch<WidgetConfigurationActivity>(Intent(app, WidgetConfigurationActivity::class.java)).use { scenario ->
            Screen(case, scenario).look("widget-none")
        }
        val widgets = shadowOf(AppWidgetManager.getInstance(app))
        val id = widgets.createWidget(OverviewWidgetProvider::class.java, R.layout.widget_loading)
        // Without this the system does not know which kind of widget it is, and the page asks for one instead of opening it.
        widgets.addBoundWidget(id, AppWidgetProviderInfo().apply { provider = ComponentName(app, OverviewWidgetProvider::class.java) })
        ActivityScenario.launch<WidgetConfigurationActivity>(WidgetRenderer.configurationIntent(app, id)).use { scenario ->
            Screen(case, scenario).apply { look("widget-editor"); scrollDown(); look("widget-editor-end") }
        }
        report(case)
    }
}

@RunWith(ParameterizedRobolectricTestRunner::class) @Config(sdk = [34]) @GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneWindowsTest internal constructor(case: WindowCase) : WindowWalk(case) {
    companion object { @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}") fun cases() = TestWindows.cases(TestWindows.phones).map { arrayOf<Any>(it) } }
}

@RunWith(ParameterizedRobolectricTestRunner::class) @Config(sdk = [34]) @GraphicsMode(GraphicsMode.Mode.NATIVE)
class FoldableWindowsTest internal constructor(case: WindowCase) : WindowWalk(case) {
    companion object { @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}") fun cases() = TestWindows.cases(TestWindows.foldables).map { arrayOf<Any>(it) } }
}

@RunWith(ParameterizedRobolectricTestRunner::class) @Config(sdk = [34]) @GraphicsMode(GraphicsMode.Mode.NATIVE)
class TabletWindowsTest internal constructor(case: WindowCase) : WindowWalk(case) {
    companion object { @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}") fun cases() = TestWindows.cases(TestWindows.tablets).map { arrayOf<Any>(it) } }
}
