package dev.galaxy.toolbox.data

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import dev.galaxy.toolbox.ui.AppStyle
import org.junit.Assert.assertTrue
import org.junit.Test

internal class AboutSheetLicenceTest : AboutSheetHost() {
    @Test fun licenceTextOpensRightBelowItsButton() {
        for (style in AppStyle.entries) for (window in listOf("w425dp-h622dp", "w860dp-h608dp", "w891dp-h411dp")) for (scale in listOf(1f, 2f)) {
            val host = open(style, window, scale)
            // Scrolled in from above, the button stands at the lower edge: the place where the text used to stay out of sight.
            rule.onNodeWithText("Shizuku API").performScrollTo().performClick()
            rule.waitForIdle()
            val text = rule.onNodeWithText("Copyright (c) 2021 RikkaW", substring = true)
            val case = "$style $window $scale"
            assertTrue(case, text.getUnclippedBoundsInRoot().top - bounds("Shizuku API").bottom in 0.dp..12.dp)
            assertTrue("$case: ${text.getBoundsInRoot()}", text.getBoundsInRoot().height >= 60.dp)
            rule.onNodeWithText("Shizuku API").assertIsDisplayed()

            // A second licence takes the place of the first one.
            rule.onNodeWithText("Protocol Buffers").performScrollTo().performClick()
            rule.waitForIdle()
            text.assertDoesNotExist()
            rule.onNodeWithText("Protocol Buffers").assertIsDisplayed()
            rule.onNodeWithText("Copyright 2008 Google Inc.", substring = true).assertIsDisplayed()

            // Closing at the end of the text leads back to the button.
            rule.onNodeWithText("收合").performScrollTo().performClick()
            rule.waitForIdle()
            rule.onNodeWithText("Copyright 2008 Google Inc.", substring = true).assertDoesNotExist()
            rule.onNodeWithText("Protocol Buffers").assertIsDisplayed()
            close(host)
        }
    }
}
