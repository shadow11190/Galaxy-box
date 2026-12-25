package dev.galaxy.toolbox.data

import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import dev.galaxy.toolbox.ui.AppLanguage
import dev.galaxy.toolbox.ui.AppStyle
import dev.galaxy.toolbox.ui.AppText
import dev.galaxy.toolbox.ui.GalaxyBoxTheme
import dev.galaxy.toolbox.ui.LocalAppLanguage
import dev.galaxy.toolbox.widgets.PreviewSize
import dev.galaxy.toolbox.widgets.WidgetBackground
import dev.galaxy.toolbox.widgets.WidgetChooser
import dev.galaxy.toolbox.widgets.WidgetClick
import dev.galaxy.toolbox.widgets.WidgetComposer
import dev.galaxy.toolbox.widgets.WidgetDataReader
import dev.galaxy.toolbox.widgets.WidgetEditor
import dev.galaxy.toolbox.widgets.WidgetField
import dev.galaxy.toolbox.widgets.WidgetKind
import dev.galaxy.toolbox.widgets.WidgetSettings
import dev.galaxy.toolbox.widgets.WidgetSettingsStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import top.yukonga.miuix.kmp.squircle.LocalSquircleEnabled

/** The settings screen of a widget: complete in every language, usable in both styles, and it stores exactly what was chosen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-420dpi")
class WidgetEditorTest {
    @get:Rule val compose = createComposeRule()
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val id = 41

    @Before fun battery() {
        @Suppress("DEPRECATION")
        context.sendStickyBroadcast(Intent(Intent.ACTION_BATTERY_CHANGED).putExtra(BatteryManager.EXTRA_LEVEL, 78).putExtra(BatteryManager.EXTRA_SCALE, 100)
            .putExtra(BatteryManager.EXTRA_TEMPERATURE, 312).putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_DISCHARGING))
    }
    @Before fun english() = language("en")
    private fun language(tag: String) {
        context.getSharedPreferences("display", 0).edit().putString("language", tag).commit()
        AppText.install(context)
    }
    @After fun clear() {
        context.getSharedPreferences("display", 0).edit().remove("language").commit()
        WidgetSettingsStore(context).delete(id)
    }

    private fun texts(): List<String> {
        fun all(node: SemanticsNode): List<String> = node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
            node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() + node.children.flatMap(::all)
        return compose.onAllNodes(SemanticsMatcher("root") { it.isRoot }, useUnmergedTree = true).fetchSemanticsNodes().flatMap(::all)
    }
    private fun assertEnglish(where: String) {
        val left = texts().filter { text -> text.any { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.HAN } }
        assertTrue("$where: ${left.distinct()}", left.isEmpty())
    }

    /** Opens every widget and everything that only appears after a choice. */
    private fun everyText(language: AppLanguage, styles: List<AppStyle>, save: String, custom: String, color: String, plain: String, check: (String) -> Unit) {
        val shown = mutableStateOf(styles.first() to WidgetKind.OVERVIEW)
        compose.setContent {
            val (style, kind) = shown.value
            key(style, kind) {
                GalaxyBoxTheme(dark = false, style = style) {
                    CompositionLocalProvider(LocalAppLanguage provides language) { WidgetEditor(id, kind, onSave = {}, onCancel = {}) }
                }
            }
        }
        for (style in styles) for (kind in WidgetKind.entries) {
            compose.runOnIdle { shown.value = style to kind }
            compose.waitForIdle()
            assertTrue("$style $kind: ${texts()}", save in texts())
            check("$style $kind")
            if (kind != WidgetKind.STRIP) {
                compose.onNodeWithText(custom).performScrollTo().performClick()
                compose.onNodeWithContentDescription(color).performScrollTo().performClick()
                check("$style $kind, own content and color")
                compose.onNodeWithText(plain).performScrollTo().performClick()
                check("$style $kind, no background")
            }
        }
    }
    @Test fun everyTextIsTranslatedInBothStyles() = everyText(AppLanguage.EN, AppStyle.entries, "Save and apply", "Custom", "Custom color", "No background", ::assertEnglish)
    @Test fun simplifiedChineseHasNoTraditionalCharacters() {
        language("zh-CN")
        val simplified = java.nio.charset.Charset.forName("GB2312").newEncoder()
        everyText(AppLanguage.ZH_CN, listOf(AppStyle.LIQUID_GLASS), "保存并应用", "自选", "自定义颜色", "无背景") { where ->
            val left = texts().filter { text -> text.any { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.HAN && !simplified.canEncode(it) } }
            assertTrue("$where: ${left.distinct()}", left.isEmpty())
        }
    }

    @Test fun chooserIsTranslatedAndExplainsAnEmptyHomeScreen() {
        compose.setContent {
            GalaxyBoxTheme(dark = false) { CompositionLocalProvider(LocalAppLanguage provides AppLanguage.EN) { WidgetChooser(onSelect = {}, onClose = {}) } }
        }
        assertEnglish("chooser")
        assertTrue(texts().any { it.contains("Touch and hold the home screen") })
    }

    @Test fun savesWhatWasChosenAndNothingElse() {
        var saved = 0
        compose.setContent {
            GalaxyBoxTheme(dark = false) {
                CompositionLocalProvider(LocalAppLanguage provides AppLanguage.EN) { WidgetEditor(id, WidgetKind.OVERVIEW, onSave = { saved++ }, onCancel = {}) }
            }
        }
        waitForPreview()
        compose.onNodeWithContentDescription("Clear").performScrollTo().assertIsSelected()
        compose.onNodeWithContentDescription("Blue").performScrollTo().performClick()
        compose.onNodeWithText("Custom").performScrollTo().performClick()
        // The simulated phone does not tell its storage, and the choice says so.
        compose.onAllNodesWithText("Storage", substring = true).onFirst().performScrollTo().performClick()
        compose.onNodeWithText("No action").performScrollTo().performClick()
        assertEquals("Nothing is stored before saving", WidgetSettings.defaults(WidgetKind.OVERVIEW), WidgetSettingsStore(context).load(id, WidgetKind.OVERVIEW))
        compose.onNodeWithText("Save and apply").performClick()
        compose.waitUntil(5_000) { saved == 1 }
        val stored = WidgetSettingsStore(context).load(id, WidgetKind.OVERVIEW)
        assertEquals(0xFF2F7BF6.toInt(), stored.backgroundColor)
        assertEquals("A colored widget is still glass", WidgetBackground.GLASS, stored.background)
        assertEquals("and still translucent", WidgetSettings.DEFAULT_OPACITY, stored.opacity)
        assertFalse(stored.automatic)
        assertFalse(WidgetField.STORAGE in stored.fields)
        assertTrue("The rest of what the widget showed stays: ${stored.fields}",
            stored.fields.containsAll(setOf(WidgetField.BATTERY, WidgetField.TEMPERATURE, WidgetField.MEMORY)))
        assertEquals(WidgetClick.NONE, stored.click)
        assertNull(stored.textColor); assertNull(stored.accentColor)
    }

    /** Before the first values are there, nobody knows what the widget shows. */
    private fun waitForPreview() = compose.waitUntil(20_000) { "Loading…" !in texts() }

    @Test fun ownSelectionStartsWithWhatIsShownAndIsKept() {
        var saved = 0
        compose.setContent {
            GalaxyBoxTheme(dark = false) {
                CompositionLocalProvider(LocalAppLanguage provides AppLanguage.EN) { WidgetEditor(id, WidgetKind.ROW, onSave = { saved++ }, onCancel = {}) }
            }
        }
        waitForPreview()
        compose.onNodeWithText("1 × 1").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Custom").performScrollTo().performClick()
        val shown = WidgetComposer(context, WidgetKind.ROW, id, WidgetDataReader.read(context, WidgetKind.ROW), WidgetSettings.defaults(WidgetKind.ROW), preview = true)
            .chosen(PreviewSize.all(context, id, WidgetKind.ROW)[0].width, PreviewSize.all(context, id, WidgetKind.ROW)[0].height)
        assertNotEquals("One cell cannot show everything", WidgetSettings.defaults(WidgetKind.ROW).fields, shown.fields)
        compose.onAllNodesWithText("Connected devices").onFirst().performScrollTo().performClick()
        // Trying the automatic contents in between does not lose the own ones.
        compose.onAllNodesWithText("Auto").onFirst().assertExists()
        compose.onNodeWithText("Save and apply").performClick()
        compose.waitUntil(5_000) { saved == 1 }
        val stored = WidgetSettingsStore(context).load(id, WidgetKind.ROW)
        assertEquals(shown.fields, stored.fields)
        assertTrue(stored.showDevices); assertFalse(stored.showClock); assertFalse(stored.showModel); assertFalse(stored.automatic)
    }

    @Test fun acceptsAnyColorCodeAndExplainsWrongOnes() {
        var saved = 0
        compose.setContent {
            GalaxyBoxTheme(dark = false) {
                CompositionLocalProvider(LocalAppLanguage provides AppLanguage.EN) { WidgetEditor(id, WidgetKind.BATTERY, onSave = { saved++ }, onCancel = {}) }
            }
        }
        compose.onNodeWithContentDescription("Custom color").performScrollTo().performClick()
        compose.onNodeWithText("#2F7BF6").performScrollTo().performTextReplacement("#12")
        assertTrue(texts().any { it.startsWith("Enter 6 digits") })
        compose.onNodeWithText("#12").performTextReplacement("#7A1B9C")
        assertFalse(texts().any { it.startsWith("Enter 6 digits") })
        compose.onNodeWithText("Save and apply").performClick()
        compose.waitUntil(5_000) { saved == 1 }
        assertEquals(0xFF7A1B9C.toInt(), WidgetSettingsStore(context).load(id, WidgetKind.BATTERY).backgroundColor)
    }

    /** The mixer shows the color in use, never one that nobody applied. */
    @Test fun customColorIsAlwaysTheOneInUse() {
        var saved = 0
        compose.setContent {
            GalaxyBoxTheme(dark = false) {
                CompositionLocalProvider(LocalAppLanguage provides AppLanguage.EN) { WidgetEditor(id, WidgetKind.BATTERY, onSave = { saved++ }, onCancel = {}) }
            }
        }
        compose.onNodeWithContentDescription("Custom color").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Custom color").assertIsSelected()
        compose.onNodeWithText("#2F7BF6").assertExists()
        compose.onNodeWithText("All automatic").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Clear").performScrollTo().assertIsSelected()
        compose.onNodeWithContentDescription("Custom color").assertIsNotSelected()
        compose.onAllNodesWithText("#2F7BF6").assertCountEquals(0)
        compose.onNodeWithContentDescription("Custom color").performScrollTo().performClick()
        compose.onNodeWithText("Save and apply").performClick()
        compose.waitUntil(5_000) { saved == 1 }
        assertEquals("What the mixer showed is stored", 0xFF2F7BF6.toInt(), WidgetSettingsStore(context).load(id, WidgetKind.BATTERY).backgroundColor)
    }
}

/** A narrow phone, also with large texts: nothing on the settings screen may be cut off. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetEditorTextTest {
    @get:Rule val compose = createComposeRule()
    private val context: Context get() = RuntimeEnvironment.getApplication()

    @After fun clear() { context.getSharedPreferences("display", 0).edit().remove("language").commit() }

    private fun cut(): List<String> = compose.onAllNodes(SemanticsMatcher("text") { SemanticsActions.GetTextLayoutResult in it.config }, useUnmergedTree = true).fetchSemanticsNodes().also { assertTrue("${it.size} texts", it.size > 20) }.mapNotNull { node ->
        val results = ArrayList<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        results.firstOrNull()?.takeIf { text -> text.multiParagraph.didExceedMaxLines || text.multiParagraph.height > text.size.height + 1 ||
            (0 until text.lineCount).any { text.isLineEllipsized(it) || text.getLineRight(it) - text.getLineLeft(it) > text.size.width + 1 } }?.let { "'${it.layoutInput.text}' in ${it.size}" }
    }

    // Real text widths need the native graphics of Robolectric, which cannot compile the shaders of the glass and of the MIUIX corners.
    @Test @Config(sdk = [26]) fun textsAreCompleteInTheOriginalStyle() = check(AppStyle.LIQUID_GLASS)
    @Test fun textsAreCompleteInTheMiuixStyle() = check(AppStyle.MIUIX)

    private fun check(style: AppStyle) {
        val problems = ArrayList<String>()
        class Case(val kind: WidgetKind, val font: Float, val language: AppLanguage)
        val shown = mutableStateOf(Case(WidgetKind.STRIP, 1f, AppLanguage.EN))
        compose.setContent {
            val case = shown.value
            key(case) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, case.font), LocalAppLanguage provides case.language) {
                    GalaxyBoxTheme(dark = false, style = style) {
                        CompositionLocalProvider(LocalSquircleEnabled provides false) { WidgetEditor(41, case.kind, onSave = {}, onCancel = {}) }
                    }
                }
            }
        }
        for (language in listOf(AppLanguage.EN, AppLanguage.ZH_TW)) {
            context.getSharedPreferences("display", 0).edit().putString("language", language.key).commit()
            AppText.install(context)
            for (kind in listOf(WidgetKind.STRIP, WidgetKind.RESOURCES)) for (font in listOf(1f, 1.5f)) {
                compose.runOnIdle { shown.value = Case(kind, font, language) }
                compose.waitForIdle()
                problems += cut().map { "$language $kind $font: $it" }
            }
        }
        assertTrue(problems.distinct().joinToString("\n"), problems.isEmpty())
    }
}
