package dev.galaxy.toolbox.widgets

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import dev.galaxy.toolbox.R
import dev.galaxy.toolbox.ui.TelemetryColors
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Strengths and colors of the widget glass. A widget cannot blur or bend the wallpaper on any Android version, so the look
 * comes from a thin film, a soft sheen and a light edge. Colors the layouts need as well are in widget_colors.xml.
 */
internal object WidgetGlassTokens {
    /** White haze of dark glass at the default strength, in front of a black wallpaper and in front of a white one, where it would only cost the text its contrast. */
    const val HAZE = .15f
    const val HAZE_ON_BRIGHT = .06f
    /** White film of light glass at the default strength. Dark wallpapers need more, up to a certain brightness and never more than the last value. */
    const val LIGHT_FILM = .36f
    const val LIGHT_LEVEL = .56f
    const val MOST_LIGHT = .66f
    /** Tinted glass at the default strength and at 100 %: it never becomes opaque. */
    const val TINT = .36f
    const val TINT_MOST = .80f
    /** How much more glass 100 % adds to clear glass. */
    const val MORE = .80f
    const val DARK_NEUTRAL = 0xFF262B34.toInt()
    const val SOLID_DARK = 0xFF162237.toInt()
    const val SOLID_LIGHT = 0xFFF8FBFD.toInt()
    /** Lowest contrast between the main text and the wallpaper's own main colors behind clear glass, and behind a color somebody chose. */
    const val CONTRAST = 5.0
    const val TINT_CONTRAST = 4.5
    /** Names, details and times are only as faint as this allows; they are small, so Android asks for at least this much. */
    const val SMALL_CONTRAST = 4.5
    /** Darkest clear glass at the default strength, strongest tint, and how much deeper a tint may get for the text on it. */
    const val MOST_SHADE = .75f
    const val MOST_TINT = 166
    const val DEEPEST = .56f
    /** White text looks better on glass, so it may cost this much more: share of the wallpaper that clear glass hides, and of its color that tinted glass gives up. */
    const val WHITE_ON_CLEAR = .2f
    const val WHITE_ON_TINT = .25f
    /** Darkest layer (0 to 255) behind the glass of white text on a wallpaper that has just turned white. */
    const val MOST_VEIL = 184
    /** Colored rings that stay below this on the whole wallpaper take the text color. */
    const val ACCENT_CONTRAST = 2.0
    /** Stands for wallpapers Android tells nothing about: one dark and one bright photo. */
    val UNKNOWN_WALLPAPER = listOf(0xFF303030, 0xFFCCCCCC).map(Long::toInt)
    /** The thin edge all around. */
    const val EDGE_ON_DARK = .2f
    const val EDGE_ON_LIGHT = .13f
    /** Share of widget_light.xml on the top left corner, and what is left of it on the opposite one and on widgets that are lit evenly. */
    const val LIGHT_ON_DARK = .9f
    const val LIGHT_ON_LIGHT = 1f
    const val LIGHT_FAR = .62f
    const val LIGHT_EVEN = .5f
    /** Shortest straight edge in dp the light can fade out on. */
    const val LIGHT_WAY = 44f
    const val LOW_BATTERY_ON_DARK = 0xFFE7A55B.toInt()
    const val LOW_BATTERY_ON_LIGHT = 0xFFA4551B.toInt()

    /** Ready colors in the widget settings; any other color can be mixed there. */
    val TINTS = listOf("藍色" to 0xFF2F7BF6, "青色" to 0xFF1AA6B7, "綠色" to 0xFF2FB573, "黃色" to 0xFFF0B429, "橘色" to 0xFFF2743A,
        "紅色" to 0xFFE5485D, "粉色" to 0xFFEE6FA8, "紫色" to 0xFF8A62F0, "黑色" to 0xFF1B212B, "白色" to 0xFFFFFFFF).map { (name, color) -> name to color.toInt() }
    /** Background, text and accent of the two complete color sets. */
    val DARK_PRESET = listOf(SOLID_DARK, 0xFFEDF3FF.toInt(), 0xFF76E1C3.toInt())
    val LIGHT_PRESET = listOf(SOLID_LIGHT, 0xFF142537.toInt(), 0xFF096B56.toInt())
    /** Plain wallpapers for the preview. */
    val PREVIEW_DARK = listOf(0xFF111827, 0xFF33456B, 0xFF4A3558).map(Long::toInt)
    val PREVIEW_LIGHT = listOf(0xFFF3F6FB, 0xFFD3E1F4, 0xFFF2DDD0).map(Long::toInt)
}

/** The few facts Android tells about the wallpaper: its main colors, but not what is behind one widget. */
internal data class WidgetWallpaper(val colors: List<Int>, val prefersDarkText: Boolean) {
    companion object {
        /** Reads through the system service, so call it from a background thread. */
        fun read(context: Context): WidgetWallpaper? {
            if (Build.VERSION.SDK_INT < 27) return null
            val found = runCatching { WallpaperManager.getInstance(context).getWallpaperColors(WallpaperManager.FLAG_SYSTEM) }.getOrNull() ?: return null
            val colors = listOfNotNull(found.primaryColor, found.secondaryColor, found.tertiaryColor).map { it.toArgb() or OPAQUE }
            val dark = if (Build.VERSION.SDK_INT >= 31) found.colorHints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT != 0
                else ColorUtils.calculateLuminance(colors.first()) > .7 && colors.all { ColorUtils.calculateLuminance(it) > .45 }
            return WidgetWallpaper(colors, dark)
        }
    }
}

/** Film color with alpha (null: nothing is drawn), strength of the [light] on its edge, its [sheen] at the top, and the colors of everything on top of it. */
internal class WidgetLook(val film: Int?, val light: Float, val sheen: Int, val onDark: Boolean, val text: Int, val label: Int, val detail: Int,
    private val accent: Int?, private val colorful: Boolean) {
    fun accent(field: WidgetField?): Int {
        accent?.let { return it }
        return if (colorful) color(field, onDark) else text
    }
    val lowBattery: Int get() = if (onDark) WidgetGlassTokens.LOW_BATTERY_ON_DARK else WidgetGlassTokens.LOW_BATTERY_ON_LIGHT

    companion object {
        fun color(field: WidgetField?, onDark: Boolean): Int {
            val palette = if (onDark) TelemetryColors.dark else TelemetryColors.light
            return when (field) {
                WidgetField.MEMORY, WidgetField.TRAFFIC -> palette.memory
                WidgetField.STORAGE -> palette.storage
                WidgetField.CPU, WidgetField.TEMPERATURE -> palette.cpu
                WidgetField.BATTERY, WidgetField.UPTIME, null -> palette.battery
            }.toArgb()
        }
    }
}

internal object WidgetGlass {
    fun look(context: Context, settings: WidgetSettings, wallpaper: WidgetWallpaper?): WidgetLook {
        val dark = ContextCompat.getColor(context, R.color.widget_on_light) or OPAQUE
        val behind = wallpaper?.colors ?: WidgetGlassTokens.UNKNOWN_WALLPAPER
        val tint = settings.backgroundColor
        val light = if (settings.drawsDecoration) split(settings.opacity).first else 0f
        val sheen = ContextCompat.getColor(context, R.color.widget_sheen_top).let { ColorUtils.setAlphaComponent(it, (Color.alpha(it) * light).toInt()) }
        fun film(onDark: Boolean): Int? = when {
            !settings.drawsBackground -> null
            tint != null -> filmOf(tint, settings.background, settings.opacity)
            settings.background == WidgetBackground.SOLID ->
                withAlpha(if (onDark) WidgetGlassTokens.SOLID_DARK else WidgetGlassTokens.SOLID_LIGHT, settings.opacity.coerceIn(0, 100) / 100f)
            else -> clear(onDark, settings.opacity, behind, Color.alpha(sheen) / 255f)
        }
        fun contrasts(color: Int, film: Int?) = behind.map { contrast(color, film, sheen, it) }
        /** Weaker glass was chosen to be weak; from the default strength on it makes sure that its text can be read. */
        val adapts = settings.background == WidgetBackground.GLASS && settings.opacity >= WidgetSettings.DEFAULT_OPACITY
        fun tinted(onDark: Boolean, opacity: Int) = (if (onDark) Color.WHITE else dark).let { text ->
            readable(filmOf(tint ?: OPAQUE, settings.background, opacity), text) { contrasts(text, it).min() < WidgetGlassTokens.TINT_CONTRAST } }
        /** What text of one brightness costs: the wallpaper that clear glass hides for it, or the color that tinted glass gives up. */
        fun cost(onDark: Boolean) = if (tint != null) tinted(onDark, WidgetSettings.DEFAULT_OPACITY).second
            else Color.alpha(clear(onDark, WidgetSettings.DEFAULT_OPACITY, behind, Color.alpha(sheen) / 255f)) / 255f
        val onDark = settings.textColor?.let { ColorUtils.calculateLuminance(it) > .35 } ?: when (settings.tone) {
            WidgetTone.DARK -> true
            WidgetTone.LIGHT -> false
            WidgetTone.SYSTEM -> context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
            WidgetTone.AUTO -> when {
                tint == null && wallpaper?.prefersDarkText == true -> false
                adapts -> cost(true) <= cost(false) + if (tint == null) WidgetGlassTokens.WHITE_ON_CLEAR else WidgetGlassTokens.WHITE_ON_TINT
                // Without any background nothing makes up for the weaker color, so the better one is taken as measured.
                else -> contrasts(Color.WHITE, film(true)).min() * (if (settings.drawsBackground) WHITE_TEXT_BONUS else 1.0) >= contrasts(dark, film(false)).min()
            }
        }
        val film = if (tint != null && adapts) tinted(onDark, settings.opacity).first else film(onDark)
        val colorful = tint == null && WidgetField.entries.all {
            contrasts(WidgetLook.color(it, onDark), film).max() >= WidgetGlassTokens.ACCENT_CONTRAST
        }
        /** The color of the resources, made stronger where this wallpaper leaves it too faint. */
        fun color(onDarkColor: Int, onLightColor: Int): Int {
            val own = ContextCompat.getColor(context, if (onDark) onDarkColor else onLightColor)
            var color = settings.textColor?.let { ColorUtils.setAlphaComponent(it, Color.alpha(own)) } ?: own
            while (Color.alpha(color) < 255 && contrasts(color, film).min() < WidgetGlassTokens.SMALL_CONTRAST) color = ColorUtils.setAlphaComponent(color, min(255, Color.alpha(color) + 4))
            return color
        }
        return WidgetLook(film, light, sheen, onDark,
            text = settings.textColor ?: color(R.color.widget_on_dark, R.color.widget_on_light),
            label = color(R.color.widget_on_dark_secondary, R.color.widget_on_light_secondary),
            detail = color(R.color.widget_on_dark_tertiary, R.color.widget_on_light_tertiary),
            accent = settings.accentColor, colorful = colorful)
    }

    private fun filmOf(color: Int, background: WidgetBackground, opacity: Int): Int {
        if (background == WidgetBackground.SOLID) return withAlpha(color, opacity / 100f)
        val (low, high) = split(opacity.coerceIn(0, 100))
        return withAlpha(color, WidgetGlassTokens.TINT * low + (WidgetGlassTokens.TINT_MOST - WidgetGlassTokens.TINT) * high)
    }

    /** Contrast of [color] on the glass in front of [paper]. The sheen lifts the upper part of the glass, so the weaker one of the two counts. */
    private fun contrast(color: Int, film: Int?, sheen: Int, paper: Int): Double {
        val glass = if (film == null) paper else ColorUtils.compositeColors(film, paper)
        return min(ColorUtils.calculateContrast(color, glass), ColorUtils.calculateContrast(color, ColorUtils.compositeColors(sheen, glass)))
    }

    /**
     * Tinted glass gets a little stronger, and then a little deeper or paler, as long as it [swallowsText] in front of the wallpaper's own colors.
     * The second value is the share of its color it gives up for that.
     */
    private fun readable(film: Int, text: Int, swallowsText: (Int) -> Boolean): Pair<Int, Float> {
        var result = film
        while (Color.alpha(result) < WidgetGlassTokens.MOST_TINT && swallowsText(result)) result = ColorUtils.setAlphaComponent(result, Color.alpha(result) + 6)
        val away = if (ColorUtils.calculateLuminance(text) > .5) Color.BLACK else Color.WHITE
        var deeper = 0f
        while (deeper < WidgetGlassTokens.DEEPEST && swallowsText(result)) {
            deeper += .04f
            result = ColorUtils.setAlphaComponent(ColorUtils.blendARGB(film or OPAQUE, away, deeper), Color.alpha(result))
        }
        return result to deeper
    }

    /** Neutral glass: only as strong as the wallpaper needs, stronger with the slider. */
    private fun clear(onDark: Boolean, opacity: Int, behind: List<Int>, sheen: Float): Int {
        val (low, high) = split(opacity.coerceIn(0, 100))
        val grays = behind.map { gray(ColorUtils.calculateLuminance(it).toFloat()) }
        if (onDark) {
            // White text needs a composite no brighter than this, the sheen included.
            val limit = (gray((1.05 / WidgetGlassTokens.CONTRAST - .05).toFloat()) - sheen) / (1 - sheen)
            val brightest = grays.max()
            val haze = WidgetGlassTokens.HAZE + (WidgetGlassTokens.HAZE_ON_BRIGHT - WidgetGlassTokens.HAZE) * brightest
            val shade = (1 - (limit - haze) / (brightest * (1 - haze)).coerceAtLeast(.01f)).coerceIn(.08f, WidgetGlassTokens.MOST_SHADE)
            return over(withAlpha(WidgetGlassTokens.DARK_NEUTRAL, WidgetGlassTokens.MORE * high), over(withAlpha(Color.WHITE, haze * low), withAlpha(Color.BLACK, shade * low)))
        }
        val darkest = grays.min()
        val film = max(WidgetGlassTokens.LIGHT_FILM, (WidgetGlassTokens.LIGHT_LEVEL - darkest) / (1 - darkest).coerceAtLeast(.01f)).coerceAtMost(WidgetGlassTokens.MOST_LIGHT)
        return over(withAlpha(Color.WHITE, WidgetGlassTokens.MORE * high), withAlpha(Color.WHITE, film * low))
    }

    /** Below the default strength everything fades out together; above it glass is added. */
    private fun split(opacity: Int): Pair<Float, Float> = min(1f, opacity / WidgetSettings.DEFAULT_OPACITY.toFloat()) to
        max(0f, (opacity - WidgetSettings.DEFAULT_OPACITY) / (100f - WidgetSettings.DEFAULT_OPACITY))
    private fun withAlpha(color: Int, alpha: Float) = ColorUtils.setAlphaComponent(color, (alpha.coerceIn(0f, 1f) * 255).toInt())
    private fun over(top: Int, bottom: Int) = if (Color.alpha(top) == 0) bottom else ColorUtils.compositeColors(top, bottom)
    private fun gray(luminance: Float) = if (luminance <= .0031308f) luminance * 12.92f else 1.055f * luminance.toDouble().pow(1 / 2.4).toFloat() - .055f

    /** Strength (0 to 255) of the dark layer behind [look]'s glass that keeps white text readable on a white wallpaper. Glass that is dark by itself needs little. */
    fun veil(look: WidgetLook): Int {
        if (!look.onDark || look.film == null) return 0
        return (0 until WidgetGlassTokens.MOST_VEIL step 4).firstOrNull { contrast(look.text, look.film, look.sheen, Color.rgb(255 - it, 255 - it, 255 - it)) >= WidgetGlassTokens.CONTRAST } ?: WidgetGlassTokens.MOST_VEIL
    }

    /**
     * Sets every layer each time: launchers reuse old views, so nothing may be left over from other settings. Only strengths and colors come from
     * here. Every shape is a drawable of its own, so the launcher draws all of them in its density and with the corners it knows; pictures made
     * by the app would only fit where both are the same.
     */
    fun apply(context: Context, views: RemoteViews, look: WidgetLook, width: Float, height: Float) {
        views.setViewVisibility(R.id.widget_background_layer, if (look.film == null) View.GONE else View.VISIBLE)
        if (look.film == null) views.setImageViewResource(R.id.widget_background_layer, 0)
        else {
            views.setImageViewResource(R.id.widget_background_layer, R.drawable.widget_panel)
            views.setInt(R.id.widget_background_layer, "setColorFilter", look.film or OPAQUE)
            views.setInt(R.id.widget_background_layer, "setImageAlpha", Color.alpha(look.film))
        }
        views.setViewVisibility(R.id.widget_rim, if (look.light > 0f) View.VISIBLE else View.GONE)
        if (look.light <= 0f) return
        fun strength(view: Int, alpha: Float) = views.setInt(view, "setImageAlpha", (alpha * look.light * 255).toInt())
        strength(R.id.widget_sheen, 1f)
        views.setInt(R.id.widget_edge, "setColorFilter", if (look.onDark) Color.WHITE else Color.BLACK)
        strength(R.id.widget_edge, if (look.onDark) WidgetGlassTokens.EDGE_ON_DARK else WidgetGlassTokens.EDGE_ON_LIGHT)
        // Between two round corners the light needs some way to fade out; without it, it would break off.
        val round = context.resources.getDimension(R.dimen.widget_corner_radius) / context.resources.displayMetrics.density
        val even = min(width, height) < 2 * round + WidgetGlassTokens.LIGHT_WAY
        views.setViewVisibility(R.id.widget_light_even, if (even) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.widget_lights, if (even) View.GONE else View.VISIBLE)
        val light = if (look.onDark) WidgetGlassTokens.LIGHT_ON_DARK else WidgetGlassTokens.LIGHT_ON_LIGHT
        strength(R.id.widget_light_even, light * WidgetGlassTokens.LIGHT_EVEN)
        for (part in intArrayOf(R.id.widget_light_corner, R.id.widget_light_top, R.id.widget_light_left)) strength(part, light)
        for (part in intArrayOf(R.id.widget_light_corner_end, R.id.widget_light_bottom, R.id.widget_light_right)) strength(part, light * WidgetGlassTokens.LIGHT_FAR)
    }

    /** White text on a medium color looks clearer than its measured contrast says. */
    private const val WHITE_TEXT_BONUS = 1.5
}

internal const val OPAQUE = 0xFF000000.toInt()
