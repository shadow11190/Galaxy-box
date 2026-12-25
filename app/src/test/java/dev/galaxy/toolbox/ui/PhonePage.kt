package dev.galaxy.toolbox.ui

import android.content.ComponentName
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.rules.ActivityScenarioRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowSystemClock
import org.robolectric.shadows.ShadowViewRootImpl
import top.yukonga.miuix.kmp.squircle.LocalSquircleEnabled
import java.io.File
import java.time.Duration

/** A page in a real activity: folding, turning and leaving the app happen here the way the phone does them. */
internal class PhonePage(private val rule: AndroidComposeTestRule<ActivityScenarioRule<ComponentActivity>, ComponentActivity>) {
    private var page: @Composable () -> Unit = {}

    init {
        // Like the app's own activity, this one takes another size and other letters as they come and goes on.
        val packages = RuntimeEnvironment.getApplication().packageManager
        shadowOf(packages).addOrUpdateActivity(packages.getActivityInfo(ComponentName(RuntimeEnvironment.getApplication(), ComponentActivity::class.java), 0).apply {
            configChanges = ActivityInfo.CONFIG_ORIENTATION or ActivityInfo.CONFIG_SCREEN_SIZE or ActivityInfo.CONFIG_SMALLEST_SCREEN_SIZE or
                ActivityInfo.CONFIG_SCREEN_LAYOUT or ActivityInfo.CONFIG_DENSITY or ActivityInfo.CONFIG_FONT_SCALE
        })
    }

    /** Shows a page anew, without anything the one before has kept. */
    fun show(style: AppStyle = AppStyle.LIQUID_GLASS, dark: Boolean = true, language: AppLanguage = AppLanguage.ZH_TW, content: @Composable () -> Unit) {
        page = {}
        compose()
        page = { CompositionLocalProvider(LocalAppLanguage provides language) { GalaxyBoxTheme(dark, style) {
            // The simulated phone does not know the shader MIUIX draws its corners with.
            CompositionLocalProvider(LocalSquircleEnabled provides false, content = content)
        } } }
        compose()
    }

    private fun compose() {
        rule.activityRule.scenario.onActivity { it.setContent { page() } }
        rule.waitForIdle()
    }

    /** The window gets another size or the letters another scale; Android neither stops the activity for that nor builds it anew. */
    fun resize(size: String, font: Float = 1f) {
        val activity = rule.activity
        RuntimeEnvironment.setQualifiers("$size-xhdpi")
        RuntimeEnvironment.setFontScale(font)
        // The activity has been told with that, but not a dialog, which is a window of its own.
        rule.runOnUiThread { WindowInspector.getGlobalWindowViews().forEach { Shadow.extract<ShadowViewRootImpl>(it.parent).callDispatchResized() } }
        rule.waitForIdle()
        assertSame("$size: still the same page", activity, rule.activity)
        val screen = activity.resources.displayMetrics
        WindowInspector.getGlobalWindowViews().forEach { assertEquals("$size: size of the window", screen.widthPixels to screen.heightPixels, it.width to it.height) }
    }

    /** Android builds the activity anew, as it does for changes the app does not take itself or after it has ended the app. */
    fun rebuild() {
        rule.activityRule.scenario.recreate()
        compose()
    }

    /** Both ways in which a page comes to another size. What it shows and does has to be the same after each. */
    fun everyWay(size: String, font: Float = 1f, check: (String) -> Unit) {
        resize(size, font); check("$size, letters x$font, in place")
        rebuild(); check("$size, letters x$font, built anew")
    }

    /** The app goes out of sight and is not asked for again for some [seconds]. */
    fun leave(seconds: Long = 60) {
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(seconds))
    }
    fun comeBack() { rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED); rule.waitForIdle() }

    /** What the person sees now: the dialog in front or else the page. */
    fun picture(): Bitmap {
        rule.waitForIdle()
        var bitmap: Bitmap? = null
        rule.activityRule.scenario.onActivity { activity ->
            val view: View = ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }?.window?.decorView ?: activity.window.decorView
            bitmap = createBitmap(view.width, view.height).also { view.draw(Canvas(it)) }
        }
        return bitmap!!
    }

    companion object {
        const val PHONE = "w411dp-h891dp"
        const val PHONE_ON_ITS_SIDE = "w891dp-h411dp-land"
        const val SMALL_PHONE = "w360dp-h640dp"
        const val WIDE_FOLDABLE_OUTSIDE = "w425dp-h622dp"
        const val WIDE_FOLDABLE_INSIDE = "w860dp-h608dp-land"
        const val TABLET = "w1280dp-h800dp-land"
        /** What is left of half of a small outer screen after its buttons and camera. */
        const val LOWEST = "w361dp-h315dp-land"
        val windows = listOf(PHONE, SMALL_PHONE, WIDE_FOLDABLE_OUTSIDE, WIDE_FOLDABLE_INSIDE, PHONE_ON_ITS_SIDE, LOWEST)
    }
}

/** No part is cut off, neither by the window nor by a scrolling area. */
internal fun SemanticsNodeInteraction.assertWhole(where: String = "") {
    val node = fetchSemanticsNode("$where: missing")
    val visible = node.boundsInWindow
    assertTrue("$where: nothing of it to be seen", visible.width > 0 && visible.height > 0)
    assertEquals("$where: width", node.size.width.toFloat(), visible.width, 1.5f)
    assertEquals("$where: height", node.size.height.toFloat(), visible.height, 1.5f)
}

/** Pictures to look at, side by side and at half size, under build/reports/visual-checks. */
internal fun pictureSheet(name: String, pictures: List<Bitmap>) {
    val small = pictures.map { it.scale(it.width / 2, it.height / 2) }
    val sheet = createBitmap(small.sumOf { it.width + 24 }, small.maxOf { it.height })
    val canvas = Canvas(sheet)
    canvas.drawColor(0xFF7A7A7A.toInt())
    var x = 0f
    small.forEach { canvas.drawBitmap(it, x, 0f, null); x += it.width + 24 }
    val file = File("build/reports/visual-checks/$name.png")
    file.parentFile?.mkdirs()
    file.outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
}
