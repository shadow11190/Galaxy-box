package dev.galaxy.toolbox.ui

import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.util.TypedValue
import android.view.ContextThemeWrapper
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.WindowCompat
import androidx.test.core.app.ApplicationProvider
import dev.galaxy.toolbox.MainActivity
import dev.galaxy.toolbox.R
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** What the person sees before the first frame of the app: right brightness, right style. */
@RunWith(RobolectricTestRunner::class)
class AppStartTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val stored get() = context.getSharedPreferences("display", 0)

    @After fun forget() {
        runBlocking { AppearanceRepository(context).setStyle(AppStyle.LIQUID_GLASS) }
        stored.edit().clear().commit()
    }

    /** The system draws the starting window with this theme. */
    private fun assertBrightness(style: Int, dark: Boolean) {
        fun attribute(id: Int) = TypedValue().also { ContextThemeWrapper(context, style).theme.resolveAttribute(id, it, true) }.data
        assertEquals("page color", ThemeNeutrals.of(dark).page.toArgb(), attribute(android.R.attr.windowBackground))
        assertEquals("dark icons", !dark, attribute(android.R.attr.windowLightStatusBar) != 0)
    }

    @Test @Config(sdk = [26, 34, 36], qualifiers = "notnight")
    fun `starting window is light like the system`() {
        assertBrightness(R.style.Theme_Toolbox, dark = false)
        assertBrightness(AppThemeMode.startingTheme("dark"), dark = true)
    }

    @Test @Config(sdk = [26, 34, 36], qualifiers = "night")
    fun `starting window is dark like the system`() {
        assertBrightness(R.style.Theme_Toolbox, dark = true)
        assertBrightness(AppThemeMode.startingTheme("light"), dark = false)
    }

    @Test fun `only light and dark ignore the system`() {
        val modes = listOf("light", "dark", "system", "monet")
        assertEquals(listOf(false, true, true, true), modes.map { AppThemeMode.isDark(it, systemDark = true) })
        assertEquals(listOf(false, true, false, false), modes.map { AppThemeMode.isDark(it, systemDark = false) })
        assertEquals("back to the theme of the manifest", listOf(0, 0), listOf("system", "monet").map(AppThemeMode::startingTheme))
    }

    @Test @Config(sdk = [26, 34], qualifiers = "notnight")
    fun `window has the chosen theme before the first frame`() {
        listOf(null to false, "system" to false, "light" to false, "dark" to true).forEach { (mode, dark) ->
            stored.edit().putString("theme", mode).commit()
            val window = Robolectric.buildActivity(MainActivity::class.java).create().get().window
            assertEquals("$mode", ThemeNeutrals.of(dark).page.toArgb(), (shadowOf(window).backgroundDrawable as ColorDrawable).color)
            assertEquals("$mode", !dark, WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars)
        }
    }

    @Test @Config(sdk = [34])
    fun `first frame has the chosen style`() = runBlocking {
        val chosen = AppAppearance(AppStyle.MIUIX, glassEnabled = false, reduceTransparency = true, glassAreas = GlassArea.initial - GlassArea.TABS + GlassArea.CARDS)
        AppearanceRepository(context).run {
            setStyle(chosen.style); setGlassEnabled(chosen.glassEnabled); setReduceTransparency(chosen.reduceTransparency)
            setGlassArea(GlassArea.TABS, false); setGlassArea(GlassArea.CARDS, true)
        }
        assertEquals(chosen, AppearanceRepository(context).legacySettings())

        // Version 0.7.6 left these choices in the data store only.
        stored.edit().clear().commit()
        assertEquals(AppAppearance(), AppearanceRepository(context).legacySettings())
        AppearanceRepository(context).migrateLegacy()
        assertEquals(chosen, AppearanceRepository(context).legacySettings())
    }
}
