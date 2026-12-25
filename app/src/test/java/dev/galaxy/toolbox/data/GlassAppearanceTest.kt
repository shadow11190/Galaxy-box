package dev.galaxy.toolbox.data

import dev.galaxy.toolbox.ui.GlassAppearance
import dev.galaxy.toolbox.ui.GlassTone
import dev.galaxy.toolbox.ui.SampleArea
import org.junit.Assert.*
import org.junit.Test

class GlassAppearanceTest {
    private fun glass(systemDark: Boolean) = GlassAppearance(systemDark, if (systemDark) 0f else .95f, SampleArea.ELEMENT)

    @Test fun glassTakesTheSideOfThePageBehindIt() {
        val inDark = glass(true)
        assertTrue(inDark.dark)
        inDark.see(1f); assertFalse("White page in the dark theme", inDark.dark)
        inDark.see(0f); assertTrue(inDark.dark)
        val inLight = glass(false)
        assertFalse(inLight.dark)
        inLight.see(0f); assertTrue("Black page in the light theme", inLight.dark)
        inLight.see(1f); assertFalse(inLight.dark)
    }

    @Test fun glassDoesNotFlickerBetweenTheLimits() {
        for (systemDark in listOf(true, false)) for (start in listOf(0f, 1f)) {
            val glass = glass(systemDark)
            glass.see(start)
            val before = glass.dark
            val middle = if (systemDark) .72f else .35f
            for (value in listOf(middle, middle + .05f, middle - .05f)) { glass.see(value); assertEquals(before, glass.dark) }
        }
    }

    @Test fun changingTheThemeStartsOver() {
        val glass = glass(true)
        glass.see(1f)
        glass.reset(systemDark = true, pageBrightness = 0f); assertFalse("Same theme, nothing to do", glass.dark)
        glass.reset(systemDark = false, pageBrightness = .95f); assertFalse(glass.dark)
        glass.reset(systemDark = true, pageBrightness = 0f); assertTrue(glass.dark)
        glass.see(Float.NaN); assertTrue(glass.dark)
    }

    /** Labels are white on dark glass and nearly black on light glass. */
    @Test fun labelsStayReadableOverThePagesEachSideIsUsedFor() {
        fun luminance(v: Float) = if (v <= .04045f) v / 12.92f else Math.pow((v + .055) / 1.055, 2.4).toFloat()
        fun contrast(a: Float, b: Float) = (maxOf(luminance(a), luminance(b)) + .05f) / (minOf(luminance(a), luminance(b)) + .05f)
        for (step in 0..32) {
            val page = step / 32f
            for (dark in listOf(true, false)) {
                // The largest and the smallest page brightness at which this side can still be shown.
                if (dark && page > .867f || !dark && page < .210f) continue
                val tone = GlassTone.of(dark, page)
                val face = (tone.offset + tone.luma * page).coerceIn(0f, 1f)
                val ratio = contrast(face, if (dark) 1f else .1f)
                assertTrue("dark=$dark page=$page face=$face contrast=$ratio", ratio >= 4.5f)
            }
        }
    }
}