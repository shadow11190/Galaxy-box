package dev.galaxy.toolbox.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import dev.galaxy.toolbox.ui.AppStyle
import org.junit.Test
import java.io.File

internal class AboutSheetPictureTest : AboutSheetHost() {
    /** For looking at: the top of the page and an open licence, side by side. */
    @Test fun picturesOfFoldableAndLandscapeWindows() {
        for (style in AppStyle.entries) for ((width, height) in listOf(425 to 622, 860 to 608, 891 to 411)) for (scale in listOf(1f, 2f)) {
            AboutHostActivity.dark = scale > 1f
            val host = open(style, "w${width}dp-h${height}dp-mdpi", scale)
            val top = picture()
            rule.onNodeWithText("隱私權政策").performScrollTo()
            val privacy = picture()
            rule.onNodeWithText("Shizuku API").performScrollTo().performClick()
            rule.waitForIdle()
            val licence = picture()
            val pictures = listOf(top, privacy, licence)
            val sheet = Bitmap.createBitmap(pictures.sumOf { it.width + 8 }, top.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(sheet).apply { drawColor(Color.MAGENTA) }
            var x = 0f
            pictures.forEach { canvas.drawBitmap(it, x, 0f, null); x += it.width + 8 }
            File("build/reports/visual-checks/about-${style.preferenceValue}-$width-$scale.png").apply { parentFile?.mkdirs() }
                .outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
            close(host)
        }
    }

    private fun picture(): Bitmap {
        rule.waitForIdle()
        // The classic sheet has a window of its own.
        val view = (page.fetchSemanticsNode().root as ViewRootForTest).view.rootView
        return rule.runOnIdle {
            Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { Canvas(it).drawColor(Color.GRAY); view.draw(Canvas(it)) }
        }
    }
}
