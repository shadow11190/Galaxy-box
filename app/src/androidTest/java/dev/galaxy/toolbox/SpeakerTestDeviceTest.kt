package dev.galaxy.toolbox

import android.media.AudioAttributes
import android.media.AudioManager
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import dev.galaxy.toolbox.ui.GalaxyBoxTheme
import dev.galaxy.toolbox.ui.SpeakerTest
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Needs a real Android: on the PC (Robolectric) a static AudioTrack accepts no sound at all. */
class SpeakerTestDeviceTest {
    @get:Rule val rule = createComposeRule()

    @Test fun everyChannelIsPlayed() {
        val audio = InstrumentationRegistry.getInstrumentation().targetContext.getSystemService(AudioManager::class.java)
        fun playing() = audio.activePlaybackConfigurations.any { it.audioAttributes.usage == AudioAttributes.USAGE_MEDIA }
        rule.setContent { GalaxyBoxTheme(false) { Column { SpeakerTest() } } }
        for (channel in listOf("左聲道", "右聲道", "雙聲道")) {
            rule.waitUntil(3000) { !playing() }
            rule.onNodeWithText("播放 $channel").performClick()
            val heard = runCatching { rule.waitUntil(2000) { playing() } }.isSuccess
            assertTrue("$channel: an error is shown", shown("無法播放").isEmpty())
            assertTrue("$channel: nothing is playing", heard)
            assertTrue("$channel: no message", shown("已送出").isNotEmpty() || shown("播放路徑").isNotEmpty())
        }
    }

    private fun shown(text: String) = rule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes()
}
