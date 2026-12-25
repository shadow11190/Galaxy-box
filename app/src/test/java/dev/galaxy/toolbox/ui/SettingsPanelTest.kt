package dev.galaxy.toolbox.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Looper
import android.view.View
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.core.app.ActivityOptionsCompat
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import top.yukonga.miuix.kmp.squircle.LocalSquircleEnabled
import java.io.File

/** The settings as the app shows them, with a file picker that hands over one picture. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class SettingsScreen {
    @get:Rule val rule = createComposeRule()
    protected val context: Context = ApplicationProvider.getApplicationContext()
    protected val folder = File(context.filesDir, "backgrounds")
    protected fun pictures() = folder.list().orEmpty().toSet()
    protected val density get() = context.resources.displayMetrics.density
    protected lateinit var view: View
    internal var style by mutableStateOf(AppStyle.LIQUID_GLASS)
    protected var dark by mutableStateOf(false)
    protected var font by mutableFloatStateOf(1f)
    protected var visible by mutableStateOf(true)
    protected var glass by mutableStateOf(true)
    internal var areas by mutableStateOf(GlassArea.initial)
    internal var state by mutableStateOf(CustomBackgroundState())
    protected var previews = 0
    protected var stored = 0
    protected val felt = mutableListOf<HapticFeedbackType>()
    private val haptics = object : HapticFeedback {
        override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) { felt += hapticFeedbackType }
    }
    protected var phoneHasFiles = true
    private val picker = object : ActivityResultRegistryOwner {
        override val activityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                if (!phoneHasFiles) throw android.content.ActivityNotFoundException()
                @Suppress("UNCHECKED_CAST") dispatchResult(requestCode, PictureProvider.uri as O)
            }
        }
    }

    @Before fun pictureToChoose() {
        folder.deleteRecursively()
        BackgroundStore.save(context, CustomBackgroundState())
        BackgroundEditor.cleaned.set(false)
        PictureProvider.register()
        val photo = photo(File(context.cacheDir, "photo.png"))
        PictureProvider.offer("海邊.png", photo.length(), photo)
    }
    @After fun forget() { context.getSharedPreferences("custom_background", 0).edit().clear().commit() }

    /** Sky, sun and sea: one sees where up is and which part was cut out. */
    private fun photo(file: File) = file.apply {
        parentFile?.mkdirs()
        val bitmap = Bitmap.createBitmap(480, 320, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).run {
            drawColor(0xFF7FB6E6.toInt())
            drawCircle(360f, 70f, 34f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFE08A.toInt() })
            drawRect(0f, 200f, 480f, 320f, Paint().apply { color = 0xFF2F6E8E.toInt() })
            drawRect(60f, 120f, 130f, 210f, Paint().apply { color = 0xFFB04A3A.toInt() })
        }
        outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }
    internal fun saved(id: String = "beach", name: String = "海邊", file: Boolean = true): BackgroundPreset {
        val preset = BackgroundPreset(id, name, "$id.png", "png", missing = !file)
        if (file) photo(BackgroundStore.file(context, preset))
        return preset
    }
    internal fun use(vararg presets: BackgroundPreset) {
        state = CustomBackgroundState(true, presets.first().id, presets.toList())
        BackgroundStore.save(context, state)
    }

    @Composable protected fun Settings() {
        val own = LocalView.current
        SideEffect { view = own }
        // The shaders of the MIUIX corners cannot be compiled here.
        CompositionLocalProvider(LocalNativeMiuixCard provides false, LocalSquircleEnabled provides false,
            LocalDensity provides if (font == 1f) LocalDensity.current else Density(LocalDensity.current.density, font),
            LocalHapticFeedback provides haptics, LocalActivityResultRegistryOwner provides picker) {
            GalaxyBoxTheme(dark, style) {
                Box(Modifier.fillMaxSize()) {
                    GalaxyBackdrop()
                    val media = remember(state.active?.fileName) { state.active?.let { BackgroundStore.decode(BackgroundStore.file(context, it), it.format) } }
                    SettingsPanel(visible, { visible = false }, style, { style = it }, glass, "導覽與浮層使用純模糊效果。", { glass = it },
                        false, {}, true, {}, "system", {}, AppLanguage.ZH_TW, {}, TemperatureDisplayUnit.CELSIUS, {}, state,
                        onBackgroundState = { state = it; BackgroundStore.save(context, it) },
                        onBackgroundPreview = { state = it; previews++ },
                        onBackgroundSettled = { BackgroundStore.save(context, state); stored++ }, backgroundMedia = media,
                        glassAreas = areas, onGlassArea = { area, on -> areas = if (on) areas + area else areas - area })
                }
            }
        }
    }
    /** What a phone does when it is turned or folded: a new activity with the saved state. The view model stays. */
    protected fun show(): StateRestorationTester = StateRestorationTester(rule).also { it.setContent { Settings() }; rule.waitForIdle() }
    protected fun await(what: String, condition: () -> Boolean) = try { rule.waitUntil(20_000) { rule.waitForIdle(); condition() } } catch (error: Throwable) {
        val texts = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).fetchSemanticsNodes().flatMap { it.config[SemanticsProperties.Text] }
        throw AssertionError("$what: $state, ${pictures()}, $texts", error)
    }
    protected fun shown(text: String) = rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    /** Sizes in dp. */
    protected fun edges(top: Int = 24, bottom: Int = 0, end: Int = 0, keyboard: Int = 0, on: View = view) {
        fun px(dp: Int) = (dp * density).toInt()
        rule.runOnUiThread {
            ViewCompat.dispatchApplyWindowInsets(on, WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, px(top), 0, 0))
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, px(end), px(bottom)))
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, px(keyboard)))
                .setVisible(WindowInsetsCompat.Type.ime(), keyboard > 0).build())
        }
        rule.waitForIdle()
    }
}

class SettingsPanelTest : SettingsScreen() {
    /** The panel stands at the lower edge of a phone and goes with the finger. */
    private fun pull(on: String, way: Int, millis: Long = 1_500) {
        rule.onNodeWithText(on).performTouchInput { swipe(center, center + Offset(0f, way * density), millis) }
        rule.waitForIdle()
    }
    private fun title() = rule.onNodeWithText("設定").fetchSemanticsNode().boundsInRoot
    private fun row() = rule.onNodeWithText("介面風格").fetchSemanticsNode().positionInRoot.y

    @Test fun panelClosesWhenItIsPulledDown() {
        show()
        for (choice in AppStyle.entries) for (handle in listOf("設定", "介面風格")) {
            rule.runOnIdle { style = choice; visible = true }
            pull(handle, 380)
            rule.runOnIdle { assertFalse("$choice, $handle", visible) }
        }
    }

    @Test fun panelClosesWhenItIsThrownDown() {
        show()
        pull("設定", 120, millis = 90)
        rule.runOnIdle { assertFalse(visible) }
    }

    @Test fun panelGoesBackAfterAShortPull() {
        show()
        val before = title()
        for (handle in listOf("設定", "介面風格")) {
            pull(handle, 70)
            rule.runOnIdle { assertTrue(handle, visible) }
            assertEquals(handle, before, title())
        }
    }

    @Test fun scrolledListScrollsBackBeforeThePanelMoves() {
        show()
        val before = title()
        val start = row()
        pull("降低透明度", -160)
        assertTrue("scrolled", row() < start - 100 * density)
        pull("降低透明度", 60)
        assertEquals("only the list has moved", before, title())
        assertTrue(row() < start - 10 * density)
        rule.runOnIdle { assertTrue(visible) }
        pull("降低透明度", 500, millis = 3_000)
        rule.runOnIdle { assertFalse("the rest of the way pulls the panel", visible) }
    }

    /** A wheel has no end of a movement; the panel would stay where the last notch has left it. */
    @OptIn(ExperimentalTestApi::class)
    @Test fun mouseWheelDoesNotMoveThePanel() {
        show()
        val before = title()
        rule.onNodeWithText("介面風格").performMouseInput { moveTo(center); repeat(5) { scroll(-3f) } }
        rule.waitForIdle()
        assertEquals(before, title())
        rule.runOnIdle { assertTrue(visible) }
    }

    @Config(qualifiers = "w860dp-h608dp-land-xhdpi")
    @Test fun panelAtTheSideStaysWhereItIs() {
        show()
        val before = title()
        pull("設定", 300); pull("介面風格", 300)
        rule.runOnIdle { assertTrue(visible) }
        assertEquals(before, title())
    }

    @Test fun rowsOfSwitchesAreOneNamedElement() {
        show()
        val switches = rule.onAllNodes(isToggleable()).fetchSemanticsNodes()
        assertEquals(listOf("液態玻璃", "降低透明度", "導覽列背景", "導覽列", "右上角按鈕", "分頁列", "內容卡片", "設定面板", "對話框", "自訂背景"),
            switches.map { it.config[SemanticsProperties.Text].single().text })
        assertTrue(switches.all { it.config[SemanticsProperties.Role] == Role.Switch })
        rule.onNodeWithText("液態玻璃").assertIsOn().performClick().assertIsOff()
        rule.runOnIdle { assertFalse(glass) }
    }

    /** One switch for each area. They only stand there while glass is on at all, and none for what cannot be glass in this style. */
    @Test fun everyAreaHasItsOwnGlassSwitch() {
        show()
        for (choice in AppStyle.entries) {
            rule.runOnIdle { style = choice; glass = true; areas = GlassArea.initial }
            for (area in GlassArea.entries) {
                val row = rule.onAllNodes(hasText(area.label))
                if (area == GlassArea.DIALOGS && choice == AppStyle.MIUIX) { row.assertCountEquals(0); continue }
                val before = areas
                // MIUIX does not tell the state together with the name.
                row.onFirst().performScrollTo().also { if (choice != AppStyle.MIUIX) { if (area.initially) it.assertIsOn() else it.assertIsOff() } }.performClick()
                rule.runOnIdle { assertEquals("$choice, $area", if (area.initially) before - area else before + area, areas) }
            }
            rule.runOnIdle { glass = false }
            GlassArea.entries.forEach { rule.onAllNodes(hasText(it.label)).assertCountEquals(0) }
        }
    }

    @Test fun everyChangeOfASwitchIsFeltOnce() {
        show()
        for (choice in AppStyle.entries) {
            rule.runOnIdle { style = choice; glass = true; felt.clear() }
            val row = rule.onNodeWithText("液態玻璃").performScrollTo()
            row.performTouchInput { click(Offset(width * .2f, centerY)) }
            rule.runOnIdle { assertEquals("$choice, row", listOf(HapticFeedbackType.ToggleOff), felt); assertFalse(glass) }
            row.performTouchInput { click(Offset(width - 30 * density, centerY)) }
            rule.runOnIdle { assertEquals("$choice, switch", listOf(HapticFeedbackType.ToggleOff, HapticFeedbackType.ToggleOn), felt); assertTrue(glass) }
        }
    }

    @Test fun dragOverTheSegmentsTicksAndATapDoesNot() {
        show()
        rule.onNodeWithText("淺色").performClick()
        rule.runOnIdle { assertEquals(emptyList<HapticFeedbackType>(), felt) }
        // "system" stays selected here, because the test does not change the theme.
        val first = rule.onNodeWithText("跟隨系統")
        first.performTouchInput { down(center); repeat(20) { moveBy(Offset(width * .1f, 0f), 16) } }
        rule.runOnIdle { assertEquals(listOf(HapticFeedbackType.SegmentTick, HapticFeedbackType.SegmentTick), felt) }
        first.performTouchInput { up() }
    }

    @Test fun sliderIsStoredOnceWhenTheFingerLifts() {
        use(saved())
        show()
        for (choice in AppStyle.entries) {
            rule.runOnIdle { style = choice; previews = 0; stored = 0 }
            val slider = rule.onNodeWithContentDescription("亮度").performScrollTo()
            slider.performTouchInput { down(center); repeat(6) { moveBy(Offset(width * .04f, 0f), 32) } }
            rule.runOnIdle { assertTrue("$choice: $previews", previews >= 3); assertEquals("$choice", 0, stored) }
            slider.performTouchInput { up() }
            rule.runOnIdle { assertEquals("$choice", 1, stored); assertEquals(state, BackgroundStore.load(context)) }
        }
        rule.onNodeWithContentDescription("亮度").performTouchInput { down(center); moveBy(Offset(width * .2f, 0f), 32) }
        rule.runOnIdle { stored = 0; visible = false }
        rule.runOnIdle { assertEquals("The panel went away under the finger", 1, stored) }
    }

    /** A screen reader says what opened and finds the way out after what is in the panel. What lies behind a dialog is out of its reach. */
    @Test fun panelsHaveATitleAndTheirDimmedSurroundingsAName() {
        use(saved())
        show()
        fun titles() = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle)).fetchSemanticsNodes().map { it.config[SemanticsProperties.PaneTitle] }
        val scrim = hasContentDescription("關閉") and !SemanticsMatcher.keyIsDefined(SemanticsProperties.Role)
        assertEquals(listOf("設定"), titles())
        rule.onNodeWithText("刪除").performScrollTo().performClick()
        assertEquals(listOf("刪除背景組合？"), titles())
        rule.onNode(scrim).performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf("設定"), titles())
        rule.onNodeWithText("調整裁切").performScrollTo().performClick()
        assertEquals(listOf("裁切圖片"), titles())
        rule.onNodeWithText("取消").performClick()
        rule.onNode(scrim).performSemanticsAction(SemanticsActions.OnClick)
        rule.runOnIdle { assertFalse(visible) }
    }

    private fun choosePicture() {
        rule.onNodeWithContentDescription("選擇或拖曳圖片").performScrollTo().performClick()
        await("crop page") { shown("跳過裁切") }
    }
    private fun zoom() = rule.onNodeWithContentDescription("縮放").fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current
    private fun zoomTo(value: Float) { rule.onNodeWithContentDescription("縮放").performSemanticsAction(SemanticsActions.SetProgress) { it(value) } }

    @Test fun cropOutlivesTurningThePhone() {
        val phone = show()
        choosePicture()
        zoomTo(2.5f)
        val file = pictures().single()
        phone.emulateSavedInstanceStateRestore()
        assertEquals(2.5f, zoom(), .01f)
        assertEquals(setOf(file), pictures())
        pictureIsRead()
        rule.onNodeWithText("取消").performClick()
        rule.runOnIdle { assertEquals("Nothing is left of a cancelled crop", emptySet<String>(), pictures()) }

        choosePicture()
        zoomTo(3f)
        phone.emulateSavedInstanceStateRestore()
        rule.onNodeWithText("確認").performClick()
        rule.runOnIdle {
            assertEquals(3f, state.active!!.zoom, .01f)
            assertTrue(state.enabled)
            assertEquals(setOf(state.active!!.fileName), pictures())
        }
    }

    /** The picture in use must not be taken for the temporary one. */
    @Test fun cancelledChangeOfASavedBackgroundKeepsItsPicture() {
        use(saved())
        val phone = show()
        rule.onNodeWithText("調整裁切").performScrollTo().performClick()
        zoomTo(2f)
        phone.emulateSavedInstanceStateRestore()
        assertEquals(2f, zoom(), .01f)
        rule.onNodeWithText("取消").performClick()
        rule.runOnIdle { assertEquals(setOf("beach.png"), pictures()); assertEquals(1f, state.active!!.zoom, 0f) }

        rule.onNodeWithText("調整裁切").performScrollTo().performClick()
        rule.runOnIdle { visible = false }
        rule.runOnIdle { assertEquals(setOf("beach.png"), pictures()) }
    }

    /** Windows keeps a file that is still being read. Android does not. */
    private fun pictureIsRead() = await("the picture has been read") { folder.listFiles()!!.all { file -> File("$file.moved").let { file.renameTo(it) && it.renameTo(file) } } }

    @Test fun closingTheSettingsEndsACrop() {
        show()
        choosePicture()
        pictureIsRead()
        rule.runOnIdle { visible = false }
        rule.runOnIdle { assertEquals(emptySet<String>(), pictures()); visible = true }
        rule.waitForIdle()
        assertFalse(shown("跳過裁切"))
    }

    @Test fun aPhoneWithoutAPageForFilesSaysSo() {
        phoneHasFiles = false
        show()
        rule.onNodeWithContentDescription("選擇或拖曳圖片").performScrollTo().performClick()
        rule.onNodeWithText("這台手機沒有可以選擇檔案的 App，無法加入圖片。").performScrollTo().assertIsDisplayed()
        phoneHasFiles = true
        choosePicture()
        await("the sentence is gone") { !shown("這台手機沒有可以選擇檔案的 App，無法加入圖片。") }
    }

    /** A backup brings back names and adjustments. The person chooses the picture again. */
    @Test fun restoredBackgroundTakesANewPicture() {
        use(saved(name = "去年夏天", file = false).copy(blur = 3f))
        show()
        rule.onNodeWithText("備份不包含圖片，請重新選擇。").performScrollTo().assertIsDisplayed()
        rule.onAllNodesWithText("套用").assertCountEquals(0)
        rule.onNode(hasText("選擇圖片") and !hasContentDescription("選擇或拖曳圖片")).performScrollTo().performClick()
        await("crop page") { shown("跳過裁切") }
        rule.onNodeWithText("確認").performClick()
        rule.runOnIdle {
            val active = state.active!!
            assertEquals(listOf("beach", "去年夏天", 3f), listOf(active.id, active.name, active.blur))
            assertEquals(1, state.presets.size)
            assertEquals(setOf(active.fileName), pictures())
            assertEquals(state, BackgroundStore.load(context))
        }
    }

    @Test fun typedNameOutlivesTurningThePhone() {
        use(saved())
        val phone = show()
        rule.onNodeWithText("重新命名").performScrollTo().performClick()
        rule.onNode(hasSetTextAction()).performTextReplacement("沙灘")
        phone.emulateSavedInstanceStateRestore()
        rule.onNode(hasSetTextAction()).assertTextContains("沙灘")
        rule.onNodeWithText("確認").performClick()
        rule.runOnIdle { assertEquals("沙灘", state.active!!.name) }
        assertFalse(shown("背景名稱"))
    }

    @Test fun copyOfABackgroundHasItsOwnPicture() {
        use(saved())
        show()
        rule.onNodeWithText("儲存目前組合").performScrollTo().performClick()
        rule.onNodeWithText("確認").performClick()
        await("copy") { state.presets.size == 2 }
        rule.runOnIdle {
            assertEquals(listOf("海邊", "海邊 副本"), state.presets.map { it.name })
            assertEquals(state.presets.map { it.fileName }.toSet(), pictures())
        }
    }

    /** Even when Android ended the app while a picture was being cropped. */
    @Test fun cropComesBackAfterTheAppWasEnded() {
        fun idleUntil(what: String, condition: () -> Boolean) {
            repeat(400) { shadowOf(Looper.getMainLooper()).idle(); if (condition()) return; Thread.sleep(25) }
            throw AssertionError(what)
        }
        listOf("beach", "left-over").forEach { saved(it) }
        use(BackgroundPreset("beach", "海邊", "beach.png", "png"))
        val memory = SavedStateHandle()
        val editor = BackgroundEditor(context, memory)
        idleUntil("clean up") { pictures() == setOf("beach.png") }
        editor.import(PictureProvider.uri)
        assertTrue(editor.busy)
        idleUntil("import") { editor.pending != null && !editor.busy }
        editor.crop(editor.pending!!.copy(zoom = 2f, rotation = 30f))
        val cropped = editor.pending!!
        val kept = memory.savedStateProvider().saveState()

        BackgroundEditor.cleaned.set(false)
        saved("another-left-over")
        val again = BackgroundEditor(context, SavedStateHandle.createHandle(kept, null))
        assertEquals(cropped, again.pending)
        idleUntil("clean up") { pictures() == setOf("beach.png", cropped.fileName) }
        BackgroundStore.discard(context, cropped)
        assertNull("The picture is gone", BackgroundEditor(context, SavedStateHandle.createHandle(kept, null)).pending)
    }

    @Test fun problemsAreExplainedInTheWordsOfTheApp() {
        show()
        PictureProvider.offer("海邊.png", 10, null)
        rule.onNodeWithContentDescription("選擇或拖曳圖片").performScrollTo().performClick()
        await("message") { shown("無法讀取圖片。") }
        rule.runOnIdle { assertEquals(emptySet<String>(), pictures()) }
    }

    /** With an open keyboard the text field and both buttons are above it, also in a low window and with large text. */
    private fun nameDialogStaysAbove(keyboard: Int, vararg fonts: Float) {
        use(saved())
        show()
        for (size in fonts) {
            rule.runOnIdle { font = size }
            rule.onNodeWithText("重新命名").performScrollTo().performClick()
            edges(keyboard = keyboard)
            val limit = view.height - keyboard * density
            for (button in listOf("取消", "確認")) {
                val bounds = rule.onNodeWithText(button).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
                assertTrue("$button at $size: $bounds, keyboard from $limit", bounds.bottom <= limit && bounds.top >= 24 * density)
            }
            rule.onNode(hasSetTextAction()).performScrollTo().assertIsDisplayed()
            rule.onNodeWithText("取消").performClick()
            edges()
        }
    }
    @Test fun nameDialogStaysAboveTheKeyboard() = nameDialogStaysAbove(320, 1f, 2f)
    @Test @Config(qualifiers = "w891dp-h411dp-xhdpi") fun nameDialogStaysAboveTheKeyboardInLandscape() = nameDialogStaysAbove(190, 1f, 2f)
    @Test @Config(qualifiers = "w411dp-h420dp-xhdpi") fun nameDialogStaysAboveTheKeyboardInSplitScreen() = nameDialogStaysAbove(180, 1f, 2f)

    /** Three buttons of the system at the right edge. */
    @Test @Config(qualifiers = "w891dp-h411dp-xhdpi") fun nothingIsUnderTheButtonsOfTheSystem() {
        show()
        for (choice in AppStyle.entries) {
            rule.runOnIdle { style = choice }
            edges(end = 48)
            val close = rule.onNode(hasContentDescription("關閉") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)).fetchSemanticsNode().boundsInRoot
            assertTrue("$choice: $close", close.right <= view.width - 48 * density && close.top >= 24 * density)
            val row = rule.onNodeWithText("降低透明度").fetchSemanticsNode().boundsInRoot
            assertTrue("$choice: $row", row.right <= view.width - 48 * density)
        }
    }

    /** All that can be chosen on the crop page is there in every window, and its buttons need no scrolling. */
    private fun cropPageIsComplete() {
        use(saved())
        show()
        for (choice in AppStyle.entries) for (size in listOf(1f, 2f)) {
            rule.runOnIdle { style = choice; font = size }
            rule.onNodeWithText("調整裁切").performScrollTo().performClick()
            edges()
            val where = "$choice at $size"
            for (button in listOf("取消", "跳過裁切", "確認")) {
                val bounds = rule.onNodeWithText(button).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
                assertTrue("$where, $button: $bounds", bounds.bottom <= view.height && bounds.right <= view.width && bounds.left >= 0f)
            }
            BackgroundAspect.entries.forEach { rule.onNodeWithText(it.label).performScrollTo().assertIsDisplayed() }
            for (slider in listOf("縮放", "旋轉")) rule.onNodeWithContentDescription(slider).performScrollTo().assertIsDisplayed()
            rule.onNodeWithText("取消").performClick()
        }
    }
    @Test fun cropPageOnAPhone() = cropPageIsComplete()
    @Test @Config(qualifiers = "w360dp-h380dp-xhdpi") fun cropPageOnACoverScreen() = cropPageIsComplete()
    @Test @Config(qualifiers = "w411dp-h420dp-xhdpi") fun cropPageInSplitScreen() = cropPageIsComplete()
    @Test @Config(qualifiers = "w891dp-h411dp-xhdpi") fun cropPageInLandscape() = cropPageIsComplete()
    @Test @Config(qualifiers = "w425dp-h622dp-xhdpi") fun cropPageOnAWideFoldable() = cropPageIsComplete()
    @Test @Config(qualifiers = "w860dp-h608dp-xhdpi") fun cropPageOnAnOpenFoldable() = cropPageIsComplete()
    @Test @Config(qualifiers = "w1280dp-h800dp-xhdpi") fun cropPageOnATablet() = cropPageIsComplete()

    /** The preview has the proportions of the window, so that it does not promise more than the app shows. */
    @Test fun preparedPictureLooksLikeTheApp() {
        use(saved())
        show()
        rule.onNodeWithText("調整裁切").performScrollTo().performClick()
        val card = rule.onNodeWithText("Galaxy Box · 即時預覽", useUnmergedTree = true).fetchSemanticsNode()
        assertNotNull(card)
        assertNull(card.config.getOrNull(SemanticsActions.OnClick))
    }
}

/** Pictures to look at. Each sheet shows one window in both styles: settings, their end, a name with keyboard, the crop page. */
class SettingsPicturesTest : SettingsScreen() {
    private fun draw(target: View) = rule.runOnIdle {
        Bitmap.createBitmap(target.width, target.height, Bitmap.Config.ARGB_8888).also { target.draw(Canvas(it)) }
    }
    private fun sheet(name: String, keyboard: Int, bottom: Int = 24, end: Int = 0) {
        use(saved().copy(blur = 1f), saved("old", "去年夏天", file = false))
        show()
        val shots = ArrayList<List<Bitmap>>()
        for (choice in AppStyle.entries) {
            rule.runOnIdle { style = choice; dark = choice == AppStyle.MIUIX }
            edges(bottom = bottom, end = end)
            val row = ArrayList<Bitmap>()
            row += draw(view)
            rule.onNodeWithText("恢復預設背景").performScrollTo()
            row += draw(view)
            rule.onNodeWithText("儲存目前組合").performScrollTo().performClick()
            rule.waitForIdle()
            // MIUIX shows its dialogs in a window of their own.
            val dialog = if (choice == AppStyle.MIUIX) ShadowDialog.getLatestDialog()!!.window!!.decorView else view
            rule.mainClock.advanceTimeBy(1000)
            edges(bottom = bottom, end = end, keyboard = keyboard, on = dialog)
            rule.mainClock.advanceTimeBy(1000)
            row += draw(dialog).also { shade(it, keyboard) }
            rule.onNodeWithText("取消").performClick()
            rule.mainClock.advanceTimeBy(1000)
            edges(bottom = bottom, end = end)
            rule.onNodeWithText("調整裁切").performScrollTo().performClick()
            await("picture") { !shown("圖片載入中…") }
            row += draw(view)
            rule.onNodeWithText("取消").performClick()
            shots += row
        }
        val scale = minOf(1f, 2400f / shots.maxOf { row -> row.sumOf { it.width + 24 } })
        val width = (shots.maxOf { row -> row.sumOf { it.width + 24 } } * scale).toInt()
        val height = (shots.sumOf { row -> row.maxOf { it.height } + 24 } * scale).toInt()
        val sheet = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet).apply { drawColor(0xFFFF00FF.toInt()); scale(scale, scale) }
        var y = 12f
        for (row in shots) {
            var x = 12f
            for (shot in row) { canvas.drawBitmap(shot, x, y, Paint(Paint.FILTER_BITMAP_FLAG)); x += shot.width + 24 }
            y += row.maxOf { it.height } + 24
        }
        val file = File("build/reports/visual-checks/settings/$name.png")
        file.parentFile?.mkdirs()
        file.outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    /** Where the keyboard is. */
    private fun shade(shot: Bitmap, keyboard: Int) = Canvas(shot).drawRect(0f, shot.height - keyboard * density, shot.width.toFloat(), shot.height.toFloat(),
        Paint().apply { color = 0xFF70757C.toInt() })

    @Test fun phone() = sheet("phone", 320)
    @Test @Config(fontScale = 2f) fun phoneWithLargeText() = sheet("phone-font200", 320)
    @Test @Config(qualifiers = "w891dp-h411dp-xhdpi", fontScale = 2f) fun landscapeWithLargeText() = sheet("landscape-font200", 190, bottom = 0, end = 48)
    @Test @Config(qualifiers = "w360dp-h380dp-xhdpi", fontScale = 1.3f) fun coverScreen() = sheet("cover-font130", 160, bottom = 0)
    @Test @Config(qualifiers = "w891dp-h411dp-xhdpi") fun landscape() = sheet("landscape", 190, bottom = 0, end = 48)
    @Test @Config(qualifiers = "w411dp-h420dp-xhdpi") fun splitScreen() = sheet("split", 180, bottom = 0)
    @Test @Config(qualifiers = "w425dp-h622dp-xhdpi") fun wideFoldableClosed() = sheet("foldable-closed", 260)
    @Test @Config(qualifiers = "w860dp-h608dp-xhdpi") fun wideFoldableOpen() = sheet("foldable-open", 260)
    @Test @Config(qualifiers = "w800dp-h1280dp-hdpi") fun tablet() = sheet("tablet", 380)
}
