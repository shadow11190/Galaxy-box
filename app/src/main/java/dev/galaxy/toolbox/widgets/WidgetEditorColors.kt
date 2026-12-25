package dev.galaxy.toolbox.widgets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.galaxy.toolbox.ui.AppText
import dev.galaxy.toolbox.ui.GalaxyPalette
import dev.galaxy.toolbox.ui.GalaxySlider
import dev.galaxy.toolbox.ui.GalaxyText
import dev.galaxy.toolbox.ui.GalaxyTextField
import dev.galaxy.toolbox.ui.GalaxyTypography
import dev.galaxy.toolbox.ui.LocalAppDesignTokens
import dev.galaxy.toolbox.ui.LocalAppLanguage
import kotlin.math.roundToInt
import android.graphics.Color as AndroidColor

/** One row for a color that may stay automatic: the automatic look first, then ready colors, then any other color. */
@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun ColorChoice(automatic: String, color: Int?, onColor: (Int?) -> Unit) {
    val ready = WidgetGlassTokens.TINTS
    // Without a color there is nothing to mix, whichever button took it away.
    var mixing by rememberSaveable { mutableStateOf(false) }
    val other = color != null && (mixing || ready.none { it.second == color })
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(Modifier.fillMaxWidth().selectableGroup()) {
            Swatch(automatic, null, color == null && !other) { mixing = false; onColor(null) }
            ready.forEach { (name, value) -> Swatch(name, SolidColor(Color(value)), color == value && !other) { mixing = false; onColor(value) } }
            Swatch("自訂顏色", spectrum, other) { mixing = true; if (color == null) onColor(ready.first().second) }
        }
        if (color != null && other) ColorMixer(color, onColor)
    }
}

private val spectrum = Brush.sweepGradient((0..6).map { Color.hsv(it * 60f % 360f, .72f, .98f) })

/** A round color with a 48 dp touch area. Without a [paint] it stands for "no color of its own". */
@Composable private fun Swatch(name: String, paint: Brush?, selected: Boolean, onClick: () -> Unit) {
    val language = LocalAppLanguage.current
    val label = AppText.translate(name, language)
    val ink = GalaxyPalette.onSurface
    val ring = LocalAppDesignTokens.current.accent
    Box(Modifier.size(48.dp).clip(CircleShape)
        .selectable(selected, role = Role.RadioButton, onClick = onClick)
        .semantics { contentDescription = label }
        .drawBehind {
            val radius = 16.dp.toPx()
            if (paint != null) drawCircle(paint, radius)
            else {
                val reach = radius * .7071f
                drawCircle(ink.copy(alpha = .06f), radius)
                drawLine(ink.copy(alpha = .55f), Offset(center.x - reach, center.y + reach), Offset(center.x + reach, center.y - reach), 1.6.dp.toPx())
            }
            drawCircle(ink.copy(alpha = if (paint == null) .45f else .16f), radius, style = Stroke(1.dp.toPx()))
            if (selected) {
                drawCircle(ring, radius + 4.dp.toPx(), style = Stroke(2.4.dp.toPx()))
                if (paint is SolidColor) check(if (paint.value.luminance() > .55f) Color.Black else Color.White)
            }
        })
}

private fun DrawScope.check(color: Color) {
    val u = 1.dp.toPx()
    drawPath(Path().apply { moveTo(center.x - 5.2f * u, center.y + .4f * u); lineTo(center.x - 1.5f * u, center.y + 4.1f * u); lineTo(center.x + 5.6f * u, center.y - 3.9f * u) },
        color, style = Stroke(2.2f * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/** Hue, saturation and brightness are kept apart from the color, otherwise the hue would get lost in gray and black. */
private data class Mix(val hue: Float, val saturation: Float, val brightness: Float) {
    val color: Int get() = AndroidColor.HSVToColor(floatArrayOf(hue, saturation, brightness))
    companion object {
        fun of(color: Int) = FloatArray(3).also { AndroidColor.colorToHSV(color, it) }.let { Mix(it[0], it[1], it[2]) }
        val saver = listSaver<Mix?, Float>({ mix -> mix?.run { listOf(hue, saturation, brightness) }.orEmpty() }, { Mix(it[0], it[1], it[2]) })
    }
}

@Composable private fun ColorMixer(color: Int, onColor: (Int) -> Unit) {
    var edited by rememberSaveable(stateSaver = Mix.saver) { mutableStateOf<Mix?>(null) }
    val mix = edited?.takeIf { it.color == color or OPAQUE } ?: Mix.of(color)
    fun change(next: Mix) { edited = next; onColor(next.color) }
    MixSlider("色相", mix.hue, 360f, "${mix.hue.roundToInt()}°") { change(mix.copy(hue = it)) }
    MixSlider("飽和度", mix.saturation, 1f, "${(mix.saturation * 100).roundToInt()}%") { change(mix.copy(saturation = it)) }
    MixSlider("亮度", mix.brightness, 1f, "${(mix.brightness * 100).roundToInt()}%") { change(mix.copy(brightness = it)) }
    var code by rememberSaveable(color) { mutableStateOf("#%06X".format(color and 0xFFFFFF)) }
    GalaxyTextField(code, { value ->
        code = value.take(7)
        WidgetSettings.parseColor(code)?.let(onColor)
    }, "色碼 #RRGGBB", Modifier.fillMaxWidth(), singleLine = true)
    if (WidgetSettings.parseColor(code) == null) GalaxyText("色碼需要 6 位數，例如 #2F7BF6", color = GalaxyPalette.error, style = GalaxyTypography.bodySmall)
}

@Composable private fun MixSlider(title: String, value: Float, most: Float, shown: String, onChange: (Float) -> Unit) {
    val label = AppText.translate(title, LocalAppLanguage.current)
    Column {
        GalaxyText("$label $shown", style = GalaxyTypography.bodySmall)
        GalaxySlider(value, onChange, Modifier.fillMaxWidth().semantics { contentDescription = label }, valueRange = 0f..most)
    }
}
