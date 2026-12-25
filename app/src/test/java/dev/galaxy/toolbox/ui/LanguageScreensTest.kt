package dev.galaxy.toolbox.ui

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.test.core.app.ActivityScenario
import dev.galaxy.toolbox.R
import dev.galaxy.toolbox.diagnostics.DeviceTest
import dev.galaxy.toolbox.widgets.OverviewWidgetProvider
import dev.galaxy.toolbox.widgets.WidgetConfigurationActivity
import dev.galaxy.toolbox.widgets.WidgetRenderer
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Walks through all screens in English and in simplified Chinese and reads every word, also those only spoken by screen readers. */
@RunWith(ParameterizedRobolectricTestRunner::class) @Config(sdk = [34]) @GraphicsMode(GraphicsMode.Mode.NATIVE)
class LanguageScreensTest internal constructor(private val key: String, private val style: AppStyle) : AppWindows() {
    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun cases() = listOf(arrayOf<Any>("en", AppStyle.LIQUID_GLASS), arrayOf<Any>("en", AppStyle.MIUIX), arrayOf<Any>("zh-CN", AppStyle.LIQUID_GLASS))
    }

    override val language get() = AppLanguage.from(key)
    private val case get() = WindowCase(TestWindows.phones.first(), style, false)
    private val found = linkedMapOf<String, String>()
    private val foreign: Regex by lazy {
        if (language == AppLanguage.EN) Regex("[\\u3400-\\u4DBF\\u4E00-\\u9FFF\\uF900-\\uFAFF]")
        else {
            // Characters that only traditional Chinese has.
            val characters = JSONObject(app.assets.open("i18n/zh-CN-chars.json").bufferedReader().use { it.readText() })
            Regex("[" + characters.keys().asSequence().filter { it != characters.getString(it) }.joinToString("") + "]")
        }
    }

    private fun read(where: String) = rule.onAllNodes(SemanticsMatcher("any") { true }, useUnmergedTree = true)
        .fetchSemanticsNodes(atLeastOneRootRequired = false).forEach { node ->
            val shown = node.config
            buildList {
                shown.getOrNull(SemanticsProperties.Text)?.forEach { add(it.text) }
                shown.getOrNull(SemanticsProperties.EditableText)?.let { add(it.text) }
                shown.getOrNull(SemanticsProperties.ContentDescription)?.let(::addAll)
                shown.getOrNull(SemanticsProperties.StateDescription)?.let(::add)
                shown.getOrNull(SemanticsProperties.PaneTitle)?.let(::add)
                shown.getOrNull(SemanticsActions.OnClick)?.label?.let(::add)
                shown.getOrNull(SemanticsActions.OnLongClick)?.label?.let(::add)
                shown.getOrNull(SemanticsActions.CustomActions)?.forEach { add(it.label) }
            }.filter(foreign::containsMatchIn).forEach { found.getOrPut(it) { where } }
        }

    /** The names of the languages are written in their own language. */
    private fun verify() {
        val wrong = found.filterKeys { text -> AppLanguage.entries.none { it.title == text } }
        folder.mkdirs()
        java.io.File(folder, "language-$key-${style.name}-${test.methodName.substringBefore('[')}.txt").writeText(wrong.entries.joinToString("\n") { "${it.value}: ${it.key}" })
        assertTrue("${wrong.size} texts in the wrong language:\n" + wrong.entries.joinToString("\n") { "${it.value}: ${it.key}" }, wrong.isEmpty())
    }

    private fun Screen.readAll(where: String) {
        val list = rule.onAllNodesWithTag("app-scroll-content").onFirst()
        val last = list.fetchSemanticsNode().config[SemanticsProperties.IndexForKey]("page-disclaimer")
        for (index in 0..last) { list.performScrollToIndex(index); rule.waitForIdle(); read(where) }
        toStart()
    }

    @Test fun pages() {
        inApp(case) {
            listOf("總覽", "電池", "更新", "檢測").forEach { tab(it); readAll(it) }
            tab("硬體")
            dev.galaxy.toolbox.model.HardwareCategory.entries.forEach { category(it.title); readAll(it.title) }
        }
        verify()
    }

    @Test fun panels() {
        inApp(case) {
            button("設定"); read("settings"); repeat(3) { scrollDown(); read("settings") }; back()
            button("關於本應用"); read("about"); repeat(3) { scrollDown(); read("about") }; back()
            tab("硬體"); reveal("SoC 原始型號"); button("SoC 原始型號"); read("reading"); back()
            category("溫度"); reveal("分類感測器"); toStart(); button("查看原始資料與來源"); read("temperature"); repeat(3) { scrollDown(); read("temperature") }; back()
        }
        verify()
    }

    @Test fun tests() {
        inApp(case) {
            tab("檢測")
            DeviceTest.entries.forEach { test ->
                if (runCatching { reveal(test.title) }.isFailure) return@forEach
                button(test.title); read(test.name); scrollDown(); read(test.name)
                if (test == DeviceTest.DISPLAY || test == DeviceTest.TOUCH) { button("開始全螢幕檢查"); read("full ${test.name}"); back() }
                back()
            }
            reveal("開啟貼膜輔助"); button("開啟貼膜輔助"); read("film"); repeat(3) { scrollDown(); read("film") }
        }
        verify()
    }

    @Test fun widgetEditor() {
        prepare(case)
        val widgets = shadowOf(AppWidgetManager.getInstance(app))
        val id = widgets.createWidget(OverviewWidgetProvider::class.java, R.layout.widget_loading)
        widgets.addBoundWidget(id, AppWidgetProviderInfo().apply { provider = ComponentName(app, OverviewWidgetProvider::class.java) })
        ActivityScenario.launch<WidgetConfigurationActivity>(WidgetRenderer.configurationIntent(app, id)).use { scenario ->
            Screen(case, scenario).apply { settle(); read("widget"); repeat(3) { scrollDown(); read("widget") } }
        }
        verify()
    }
}
