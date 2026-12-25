package dev.galaxy.toolbox.ui

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.runtime.staticCompositionLocalOf

internal enum class GlassTier { REFRACTIVE, STATIC, REDUCED, OFF }

/** How refracting glass is made. Both ways show the same glass. */
internal enum class GlassRenderer {
    /** Android 13 and newer: the graphics processor blurs and bends the page with shaders. */
    SHADER,
    /** Every other device: small copies of the page, see [GlassCopies]. */
    LAYERED,
}

/**
 * The glass is complete on every Android version, with power saving and little memory too. Only the person can
 * turn it down, or a window without hardware acceleration, which cannot show the page behind anything.
 */
internal object GlassCompatibility {
    val shadersSupported: Boolean by lazy {
        Build.VERSION.SDK_INT >= 33 && runCatching {
            RuntimeShader("uniform shader source; half4 main(float2 p) { return source.eval(p); }")
        }.isSuccess
    }

    fun renderer(api: Int = Build.VERSION.SDK_INT, shaders: () -> Boolean = { shadersSupported }): GlassRenderer =
        if (api >= 33 && shaders()) GlassRenderer.SHADER else GlassRenderer.LAYERED

    fun tier(enabled: Boolean, reduceTransparency: Boolean, accelerated: Boolean): GlassTier = when {
        !enabled -> GlassTier.OFF
        reduceTransparency -> GlassTier.REDUCED
        !accelerated -> GlassTier.STATIC
        else -> GlassTier.REFRACTIVE
    }
}

internal val LocalGlassRenderer = staticCompositionLocalOf { GlassCompatibility.renderer() }
