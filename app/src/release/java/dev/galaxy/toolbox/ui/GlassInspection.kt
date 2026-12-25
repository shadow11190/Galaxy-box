package dev.galaxy.toolbox.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** The inspection background and the overrides exist only in the debug source set. */
internal object GlassInspection {
    fun stripes(): Boolean = false
    fun tier(detected: GlassTier): GlassTier = detected
    fun renderer(detected: GlassRenderer): GlassRenderer = detected
    @Suppress("UNUSED_PARAMETER") @Composable fun Stripes(modifier: Modifier = Modifier) = Unit
}
