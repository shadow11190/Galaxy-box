package dev.galaxy.toolbox.ui

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.view.Window
import androidx.annotation.StyleRes
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.edit
import androidx.core.content.res.ResourcesCompat
import dev.galaxy.toolbox.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The theme chosen in the settings: always light, always dark, or like the system ("system" and "monet"). */
internal object AppThemeMode {
    fun stored(context: Context): String =
        context.getSharedPreferences("display", Context.MODE_PRIVATE).getString("theme", null) ?: "system"

    fun isDark(mode: String, systemDark: Boolean): Boolean = when (mode) {
        "dark" -> true
        "light" -> false
        else -> systemDark
    }

    /** For the time before the first frame. Afterwards the screens follow the configuration by themselves. */
    fun isDark(context: Context): Boolean {
        val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return isDark(stored(context), systemDark = night == Configuration.UI_MODE_NIGHT_YES)
    }

    /** No theme of its own means the one in the manifest, which has the brightness of the system. */
    @StyleRes fun startingTheme(mode: String): Int = when (mode) {
        "dark" -> R.style.Theme_Toolbox_Dark
        "light" -> R.style.Theme_Toolbox_Light
        else -> ResourcesCompat.ID_NULL
    }

    /**
     * The system draws the starting window before any code of the app runs. From Android 12 on it remembers the theme
     * for it. Unlike a night mode for the whole app this changes nothing else: "like the system" and the widgets still
     * see the real brightness of the system, and no screen has to be built again. Call it on the main thread.
     */
    suspend fun tellSystem(activity: Activity, mode: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        // Belongs to this installation, so it is not part of the backup.
        val told = activity.getSharedPreferences("starting_window", Context.MODE_PRIVATE)
        if (withContext(Dispatchers.IO) { told.getString("theme", null) } == mode) return
        // Only the starting window depends on it, so a system that refuses must not stop the app.
        runCatching { activity.splashScreen.setSplashScreenTheme(startingTheme(mode)) }
            .onSuccess { told.edit { putString("theme", mode) } }
    }

    /** The window shows through until the first frame is drawn and at its edges while its size changes. */
    fun paintWindow(window: Window, dark: Boolean) {
        window.setBackgroundDrawable(ColorDrawable(ThemeNeutrals.of(dark).page.toArgb()))
    }
}
