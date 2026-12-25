package dev.galaxy.toolbox.data

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.DpSize
import dev.galaxy.toolbox.ui.*
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers

/** Shows the About page where ToolboxApp shows it: inside the page host with MIUIX, above it with the classic style. */
internal class AboutHostActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val usual = LocalUriHandler.current
            CompositionLocalProvider(LocalUriHandler provides (uriHandler ?: usual), LocalNativeMiuixCard provides false) {
                GalaxyBoxTheme(dark = dark, style = style) { Box(size?.let { Modifier.requiredSize(it) } ?: Modifier) { Page() } }
            }
        }
    }

    @Composable private fun Page() {
        val pages = listOf("總覽", "硬體", "電池", "更新", "檢測")
        AppScaffold(pages, 0, {}, rememberAppBackdrops().controls, rememberNavigationMotion(0, pages.size), true,
            rememberPageScroll(), {}, {}) {
            if (style == AppStyle.MIUIX) AboutApp {}
        }
        if (style != AppStyle.MIUIX) AboutApp {}
    }

    companion object {
        var style = AppStyle.MIUIX
        var dark = false
        var uriHandler: UriHandler? = null
        /** Changes the size without creating the activity again, as an activity that handles folding itself does. */
        var size by mutableStateOf<DpSize?>(null)
    }
}

/** The About page on a test screen. Its tests are spread over several classes, because one long class would hold up all the others. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
internal abstract class AboutSheetHost {
    @get:Rule val rule = createEmptyComposeRule()

    @Before fun usualHost() { AboutHostActivity.dark = false; AboutHostActivity.uriHandler = null; AboutHostActivity.size = null }

    @After fun usualSystem() = pretendApi(34)

    /** From API 33 on MIUIX draws its sheet with a shader that Robolectric cannot compile; below that it uses a plain shape. */
    private fun pretendApi(level: Int) = ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", level)

    protected fun open(style: AppStyle, window: String, fontScale: Float = 1f): ActivityController<AboutHostActivity> {
        RuntimeEnvironment.setQualifiers(window)
        RuntimeEnvironment.setFontScale(fontScale)
        AboutHostActivity.style = style
        pretendApi(if (style == AppStyle.MIUIX) 32 else 34)
        return Robolectric.buildActivity(AboutHostActivity::class.java).setup().also { rule.waitForIdle() }
    }

    /** The activity is destroyed and created again with its saved state, as Android does it. */
    protected fun fold(host: ActivityController<AboutHostActivity>, window: String) {
        RuntimeEnvironment.setQualifiers(window)
        host.configurationChange().visible()
        rule.waitForIdle()
    }

    protected fun close(host: ActivityController<AboutHostActivity>) { host.pause().stop().destroy(); rule.waitForIdle() }

    /** The scrolling content of the sheet; on wide windows the navigation rail scrolls as well. */
    protected val page get() = rule.onNode(hasScrollAction() and hasAnyDescendant(hasText("可以做什麼")))

    protected fun bounds(text: String): DpRect = rule.onNodeWithText(text).getUnclippedBoundsInRoot()

    /** Share of the page that lies above the visible part. */
    protected fun readingPosition(): Float = page.fetchSemanticsNode()
        .config[SemanticsProperties.VerticalScrollAxisRange].let { it.value() / it.maxValue() }
}
