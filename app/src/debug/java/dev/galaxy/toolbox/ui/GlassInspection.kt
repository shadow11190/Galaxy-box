package dev.galaxy.toolbox.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Debug builds only; the release source set has an empty counterpart.
 *
 * adb shell am start -n dev.galaxy.toolbox/.MainActivity --ez glass_stripes true
 * adb shell am start -n dev.galaxy.toolbox/.MainActivity --es glass_tier REDUCED
 * adb shell am start -n dev.galaxy.toolbox/.MainActivity --es glass_renderer LAYERED
 */
internal object GlassInspection {
    @Composable fun stripes(): Boolean {
        val activity = LocalActivity.current
        return remember(activity) { activity?.intent?.getBooleanExtra("glass_stripes", false) == true }
    }

    /** Shows how a lower tier looks on this device. */
    @Composable fun tier(detected: GlassTier): GlassTier {
        val requested = extra("glass_tier")
        return GlassTier.entries.firstOrNull { it.name == requested } ?: detected
    }

    /** Shows the glass of older Android versions. It does not emulate the version itself. */
    @Composable fun renderer(detected: GlassRenderer): GlassRenderer {
        val requested = extra("glass_renderer")
        return GlassRenderer.entries.firstOrNull { it.name == requested } ?: detected
    }

    @Composable private fun extra(name: String): String? {
        val activity = LocalActivity.current
        return remember(activity) { activity?.intent?.getStringExtra(name) }
    }

    /**
     * The lens moves pixels along the edge normal, so lines at a right angle to a straight edge
     * would look unchanged there. Diagonal lines bend along every edge.
     */
    @Composable fun Stripes(modifier: Modifier = Modifier) {
        Canvas(modifier.fillMaxSize()) {
            drawRect(Color.White)
            val band = 16.dp.toPx()
            val reach = size.height
            var x = -reach
            while (x < size.width + reach) {
                drawLine(Color.Black, Offset(x, size.height), Offset(x + reach, 0f), strokeWidth = band)
                x += band * 2.83f
            }
        }
    }
}
