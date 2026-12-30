package dev.galaxy.toolbox.ui

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Build
import android.view.View
import android.view.WindowManager
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.activity.ComponentDialog
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import dev.galaxy.toolbox.MainActivity
import dev.galaxy.toolbox.ToolboxState
import dev.galaxy.toolbox.ToolboxViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.rules.TestName
import org.robolectric.RuntimeEnvironment
import org.robolectric.android.controller.ActivityController
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowSensor
import org.robolectric.util.ReflectionHelpers
import java.io.File

/** A window in dp and the strips that system bars and camera cut-outs take at its edges. */
internal data class TestWindow(val name: String, val width: Int, val height: Int,
    val left: Int = 0, val top: Int = 28, val right: Int = 0, val bottom: Int = 24, val font: Float = 1f, val extra: Boolean = false)

internal data class WindowCase(val window: TestWindow, val style: AppStyle, val dark: Boolean) {
    override fun toString() = "${window.name}-${if (style == AppStyle.MIUIX) "miuix" else "classic"}"
}

/**
 * The windows the app has to fit, in dp. Wide foldables open to a window that is wider than tall and rather low:
 * "wide" is the Xiaomi 18 Fold (860 x 608 open, 425 x 622 outside at its standard 440 dpi), "fold8" the Galaxy Z Fold8.
 * ALL_WINDOWS=true adds the split, turned and enlarged ones that take too long for every run.
 */
internal object TestWindows {
    val phones = listOf(
        TestWindow("phone", 411, 891), TestWindow("phone-small", 360, 640, bottom = 48, extra = true),
        TestWindow("phone-large-text", 411, 891, font = 2f), TestWindow("phone-turned", 891, 411, left = 40, right = 48, bottom = 0),
        TestWindow("phone-split", 411, 420, bottom = 0, extra = true))
    val foldables = listOf(
        TestWindow("wide-outer", 425, 622, top = 46), TestWindow("wide-inner", 860, 608, top = 40), TestWindow("wide-inner-turned", 608, 860, top = 40),
        TestWindow("wide-outer-turned", 622, 425, left = 46, bottom = 15, extra = true), TestWindow("wide-inner-enlarged", 788, 557, top = 36, font = 1.3f),
        TestWindow("wide-outer-large-text", 425, 622, top = 46, font = 1.6f, extra = true), TestWindow("wide-half", 430, 608, top = 40, extra = true),
        TestWindow("wide-third", 287, 608, top = 40, extra = true), TestWindow("wide-outer-half", 425, 311, top = 46, bottom = 0, extra = true),
        TestWindow("fold8-inner", 933, 704, top = 40, bottom = 48), TestWindow("fold8-inner-turned", 704, 933, top = 39, bottom = 15, extra = true),
        TestWindow("fold8-outer", 475, 751, top = 42, bottom = 15, extra = true), TestWindow("fold8-outer-turned", 751, 475, left = 48, right = 40, top = 30, bottom = 0),
        TestWindow("book-inner", 692, 763, top = 38, extra = true), TestWindow("book-outer", 351, 805, top = 42, extra = true),
        TestWindow("flip-cover", 361, 399, top = 0, bottom = 84))
    val tablets = listOf(
        TestWindow("tablet-small", 601, 1007, top = 30, bottom = 48, extra = true), TestWindow("tablet", 753, 1205, top = 30, bottom = 15),
        TestWindow("tablet-turned", 1205, 753, top = 30, bottom = 48), TestWindow("tablet-large", 1691, 1056, top = 34, bottom = 48, extra = true))
    private val everything = System.getenv("ALL_WINDOWS") == "true"
    fun cases(windows: List<TestWindow>) = windows.filter { everything || !it.extra }
        .flatMap { listOf(WindowCase(it, AppStyle.LIQUID_GLASS, false), WindowCase(it, AppStyle.MIUIX, true)) }
}

/** Opens the complete app in a given window, takes pictures of what the person sees and lists what does not fit. */
abstract class AppWindows {
    @get:Rule val rule = createEmptyComposeRule()
    @get:Rule val test = TestName()
    protected val app: Context get() = RuntimeEnvironment.getApplication()
    protected val folder = File(System.getenv("WINDOW_PICTURES") ?: "build/reports/windows")
    private val density = 1.5f
    protected val findings = mutableListOf<String>()
    /** The language of the app. The steps below always name things in traditional Chinese. */
    internal open val language get() = AppLanguage.ZH_TW
    private fun said(text: String) = AppText.translate(text, language)

    /** Miuix draws its corners with a shader that the test environment cannot compile; below Android 13 it draws the same shapes without. */
    @After fun restoreVersion() = ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", RuntimeEnvironment.getApiLevel())

    /** The store of the look lives as long as the process: without this the next test would start in the style of the last one. */
    @After fun restoreStyle() = runBlocking { AppearanceRepository(app).setStyle(AppStyle.LIQUID_GLASS) }

    internal fun prepare(case: WindowCase) {
        if (case.style == AppStyle.MIUIX) ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", 32)
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions("${app.packageName}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION")
        resize(case.window, case.dark)
        RuntimeEnvironment.setFontScale(case.window.font)
        java.util.Locale.setDefault(java.util.Locale.forLanguageTag(language.key))
        app.getSharedPreferences("display", Context.MODE_PRIVATE).edit().putString("theme", if (case.dark) "dark" else "light")
            .putString("language", language.key).putString("visual_style", case.style.preferenceValue).putBoolean("liquid_glass", false).commit()
        // The glass itself needs a graphics processor; only the arrangement is looked at here.
        runBlocking { AppearanceRepository(app).apply { setStyle(case.style); setGlassEnabled(false) } }
        val features = shadowOf(app.packageManager)
        listOf(PackageManager.FEATURE_NFC, PackageManager.FEATURE_TELEPHONY, PackageManager.FEATURE_CAMERA_ANY, PackageManager.FEATURE_LOCATION, PackageManager.FEATURE_WIFI,
            PackageManager.FEATURE_BLUETOOTH, PackageManager.FEATURE_AUDIO_OUTPUT, PackageManager.FEATURE_MICROPHONE, PackageManager.FEATURE_FINGERPRINT, PackageManager.FEATURE_TOUCHSCREEN,
            PackageManager.FEATURE_USB_HOST, PackageManager.FEATURE_LOCATION_GPS, "com.sec.feature.spen_usp").forEach { features.setSystemFeature(it, true) }
        val sensors = shadowOf(app.getSystemService(SensorManager::class.java))
        listOf(Sensor.TYPE_ACCELEROMETER, Sensor.TYPE_PROXIMITY, Sensor.TYPE_PRESSURE).forEach { sensors.addSensor(ShadowSensor.newInstance(it)) }
    }

    internal fun resize(window: TestWindow, dark: Boolean) = RuntimeEnvironment.setQualifiers(
        "${when (language) { AppLanguage.ZH_TW -> "zh-rTW"; AppLanguage.ZH_CN -> "zh-rCN"; AppLanguage.EN -> "en-rUS" }}-w${window.width}dp-h${window.height}dp-${if (window.width > window.height) "land" else "port"}-${if (dark) "night" else "notnight"}-hdpi")

    /** Runs [steps] in the started app with the sample readings; live sampling is switched off. */
    internal fun inApp(case: WindowCase, steps: Screen.() -> Unit) {
        prepare(case)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val screen = Screen(case, scenario)
            screen.settle(); screen.fill(); screen.settle()
            try { screen.steps() } catch (problem: Throwable) { runCatching { screen.save("failed-${test.methodName.substringBefore('[')}"); println(rule.onAllNodes(isRoot()).printToString(6)) }; throw problem }
        }
        report(case)
    }

    internal fun report(case: WindowCase) {
        folder.mkdirs()
        File(folder, "$case-${test.methodName.substringBefore('[')}.txt").writeText(findings.distinct().joinToString("\n", postfix = "\n"))
    }

    @Suppress("UNCHECKED_CAST")
    internal inner class Screen(val case: WindowCase, val scenario: ActivityScenario<out ComponentActivity>) {
        private var window = case.window
        private val prepared = java.util.Collections.newSetFromMap(java.util.WeakHashMap<View, Boolean>())
        fun <T> onActivity(block: (ComponentActivity) -> T): T { var result: T? = null; scenario.onActivity { result = block(it) }; return result as T }
        fun model(): ToolboxViewModel = onActivity { ViewModelProvider(it)[ToolboxViewModel::class.java] }

        /** The readings shown from now on. */
        var sample: () -> ToolboxState = { SampleDevice.state() }
        fun fill(state: ToolboxState = sample()) {
            val model = model()
            rule.waitUntil(20_000) { model.state.value.hardwareLoadedAtMs != null }
            // A job that does nothing in the place of the sampling, so that the app does not start its own again.
            val monitor = ToolboxViewModel::class.java.getDeclaredField("monitor").apply { isAccessible = true }
            onActivity { (monitor.get(model) as? Job)?.cancel(); monitor.set(model, Job()) }
            val field = ToolboxViewModel::class.java.getDeclaredField("mutable").apply { isAccessible = true }
            onActivity { (field.get(model) as MutableStateFlow<ToolboxState>).value = state }
        }

        /** Every window gets the bars and cut-outs of the case, also dialogs that have just opened. */
        fun settle() {
            repeat(2) {
                rule.waitForIdle()
                onActivity { roots().forEach { root ->
                    if (prepared.add(root)) {
                        ViewCompat.setOnApplyWindowInsetsListener(root) { view, _ -> ViewCompat.onApplyWindowInsets(view, insets()) }
                        root.requestApplyInsets()
                    }
                } }
            }
            rule.waitForIdle()
        }

        /**
         * The device is folded, unfolded or turned. The app only takes the other size then; [anew] is what happens to it when
         * the language or dark mode changes, or when the system had ended it: the screen starts again with what it has saved.
         */
        fun become(next: TestWindow, anew: Boolean = false) {
            resize(next, case.dark); window = next
            if (anew) scenario.recreate() else onActivity { activity ->
                // ActivityController.of() would attach the running activity a second time.
                ActivityController::class.java.getDeclaredConstructor(Activity::class.java, Intent::class.java).apply { isAccessible = true }
                    .newInstance(activity, activity.intent).configurationChange()
                roots().forEach { it.requestApplyInsets(); it.requestLayout() }
            }
            settle()
            if (onActivity { it is MainActivity }) { fill(); settle() }
        }
        fun windows() = onActivity { roots().size }

        private fun px(dp: Int) = (dp * density).toInt()
        private fun insets() = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, px(window.top), 0, 0))
            .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, px(window.right), px(window.bottom)))
            .setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of(px(window.left), 0, 0, 0)).build()

        private fun roots(): List<View> = WindowInspector.getGlobalWindowViews().filter { it.isAttachedToWindow && it.visibility == View.VISIBLE }

        fun tab(name: String) {
            val tab = rule.onAllNodes(hasText(said(name)) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).onFirst()
            runCatching { tab.performScrollTo() }
            tab.performClick(); settle()
        }
        fun click(matcher: SemanticsMatcher) {
            val node = rule.onAllNodes(matcher and hasClickAction()).onFirst()
            runCatching { node.performScrollTo() }
            // Not by touch: after the shortest scroll the control may still lie below the floating bar.
            node.performSemanticsAction(SemanticsActions.OnClick); settle()
        }
        fun button(name: String) = click(hasText(said(name)) or hasContentDescription(said(name)))
        /** The categories stand in a row that is wider than most windows. */
        fun category(name: String) {
            toStart()
            // Not by the names in it: a narrow window shows only a few of them, and others after scrolling.
            rule.onAllNodesWithTag("hardware-category-tabs").onFirst().performScrollToNode(hasText(said(name)))
            button(name)
        }
        fun reveal(text: String, part: Boolean = false) { rule.onAllNodesWithTag("app-scroll-content").onFirst().performScrollToNode(hasText(said(text), substring = part)); settle() }
        fun toStart() { rule.onAllNodesWithTag("app-scroll-content").onFirst().performScrollToIndex(0); settle() }
        fun toEnd() {
            rule.onAllNodesWithTag("app-scroll-content").onFirst().let { list ->
                val last = list.fetchSemanticsNode().config[SemanticsProperties.IndexForKey]("page-disclaimer")
                list.performScrollToIndex(last)
            }
            settle()
        }
        /** Scrolls the topmost window's largest scroll area as far as it goes. */
        fun scrollDown(times: Int = 1) {
            repeat(times) {
                val area = rule.onAllNodes(hasScrollAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).fetchSemanticsNodes()
                    .lastOrNull() ?: return
                rule.runOnUiThread { area.config.getOrNull(SemanticsActions.ScrollBy)?.action?.invoke(0f, 20_000f) }
                settle()
            }
        }
        fun back() {
            onActivity { activity ->
                val dialog: Dialog? = ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }
                when (dialog) {
                    null -> activity.onBackPressedDispatcher.onBackPressed()
                    is ComponentDialog -> dialog.onBackPressedDispatcher.onBackPressed()
                    else -> @Suppress("DEPRECATION") dialog.onBackPressed()
                }
            }
            settle()
        }

        fun look(name: String) {
            settle()
            check(name)
            save(name)
        }

        /** What the person sees, without the marks for the system bars. */
        fun picture(): Bitmap = onActivity {
            val bitmap = Bitmap.createBitmap(px(window.width), px(window.height), Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val at = IntArray(2)
            roots().forEach { root ->
                val params = root.layoutParams as? WindowManager.LayoutParams
                if (params != null && params.flags and WindowManager.LayoutParams.FLAG_DIM_BEHIND != 0) canvas.drawColor(Color.argb((params.dimAmount * 255).toInt(), 0, 0, 0))
                root.getLocationOnScreen(at)
                canvas.save(); canvas.translate(at[0].toFloat(), at[1].toFloat()); root.draw(canvas); canvas.restore()
            }
            bitmap
        }

        fun save(name: String) = onActivity {
            val bitmap = picture()
            val canvas = Canvas(bitmap)
            val bars = Paint().apply { color = Color.argb(70, 255, 0, 120) }
            val w = bitmap.width.toFloat(); val h = bitmap.height.toFloat()
            canvas.drawRect(0f, 0f, w, px(window.top).toFloat(), bars); canvas.drawRect(0f, h - px(window.bottom), w, h, bars)
            canvas.drawRect(0f, 0f, px(window.left).toFloat(), h, bars); canvas.drawRect(w - px(window.right), 0f, w, h, bars)
            folder.mkdirs()
            File(folder, "$case-$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }

        private fun check(name: String) {
            fun note(text: String) { findings += "$name: $text" }
            val nodes = rule.onAllNodes(SemanticsMatcher("any") { true }, useUnmergedTree = true).fetchSemanticsNodes(atLeastOneRootRequired = false)
            val safe = Rect(px(window.left) - 1f, px(window.top) - 1f, px(window.width - window.right) + 1f, px(window.height - window.bottom) + 1f)
            val top = nodes.map { it.root }.lastOrNull()
            val controls = mutableListOf<Pair<SemanticsNode, Rect>>()
            nodes.filter { it.root == top }.forEach { node ->
                val bounds = node.onScreen()
                if (bounds.width <= 0f || bounds.height <= 0f) return@forEach
                // The dimmed page behind a panel: pressing it anywhere closes the panel.
                if (bounds.width >= px(window.width) - 3f && bounds.height >= px(window.height) - 3f) return@forEach
                val label = node.label()
                val vertical = node.ancestors().any { it.config.contains(SemanticsProperties.VerticalScrollAxisRange) }
                val horizontal = node.ancestors().any { it.config.contains(SemanticsProperties.HorizontalScrollAxisRange) }
                if (node.config.contains(SemanticsActions.OnClick) && !node.config.contains(SemanticsProperties.Disabled)) {
                    if (!horizontal && (bounds.left < safe.left || bounds.right > safe.right)) note("control under a side bar or cut-out: $label ${bounds.dp()}")
                    if (!vertical && (bounds.top < safe.top || bounds.bottom > safe.bottom)) note("control under the top or bottom bar: $label ${bounds.dp()}")
                    if (!vertical && !horizontal) controls += node to bounds
                }
                if (node.config.contains(SemanticsActions.OnClick) && bounds.width > px(620) && bounds.height < px(72)) note("button stretched to ${(bounds.width / density).toInt()} dp: $label")
                node.layout()?.let { text ->
                    val words = text.layoutInput.text.text.take(60)
                    if (text.multiParagraph.didExceedMaxLines || (0 until text.lineCount).any(text::isLineEllipsized)) note("text cut short: $words")
                    if (!vertical && !horizontal && (node.size.width - bounds.width > 3 || node.size.height - bounds.height > 3)) note("text cut by its surroundings: $words")
                    if (text.lineCount >= 5 && text.size.width < px(80)) note("text squeezed into ${text.lineCount} lines: $words")
                    if (text.lineCount > 1 && text.getLineRight(0) - text.getLineLeft(0) > px(640)) note("line of ${((text.getLineRight(0) - text.getLineLeft(0)) / density).toInt()} dp: $words")
                    if (!horizontal && (bounds.left < safe.left || bounds.right > safe.right)) note("text under a side bar or cut-out: $words")
                }
            }
            controls.forEachIndexed { i, (a, first) -> controls.drop(i + 1).forEach { (b, second) ->
                val common = first.intersect(second)
                if (common.width > px(4) && common.height > px(4) && a !in b.ancestors() && b !in a.ancestors()) note("controls overlap: ${a.label()} / ${b.label()}")
            } }
        }

        private fun Rect.dp() = "${(left / density).toInt()},${(top / density).toInt()}–${(right / density).toInt()},${(bottom / density).toInt()} dp"
        private fun SemanticsNode.ancestors() = generateSequence(parent) { it.parent }.toList()
        private fun SemanticsNode.layout(): TextLayoutResult? {
            val found = mutableListOf<TextLayoutResult>()
            config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(found)
            return found.firstOrNull()
        }
        private fun SemanticsNode.label(): String = config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull()
            ?: config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text ?: children.firstNotNullOfOrNull { child -> child.label().takeIf { it != "?" } } ?: "?"
        private fun SemanticsNode.onScreen(): Rect {
            val at = IntArray(2)
            (root as? RootForTest as? ViewRootForTest)?.view?.rootView?.getLocationOnScreen(at)
            return boundsInWindow.translate(at[0].toFloat(), at[1].toFloat())
        }
    }

}
