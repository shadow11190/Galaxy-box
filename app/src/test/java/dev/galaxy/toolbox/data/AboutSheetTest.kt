package dev.galaxy.toolbox.data

import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import dev.galaxy.toolbox.ui.*
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import java.io.File

internal class AboutSheetTest : AboutSheetHost() {
    private val app get() = RuntimeEnvironment.getApplication()
    private val licences = File("src/main/assets/licenses")

    @Test fun pageOpensInBothStyles() {
        for (style in AppStyle.entries) {
            val host = open(style, "w411dp-h891dp")
            rule.onNodeWithText("Galaxy Box").assertIsDisplayed()
            rule.onNodeWithText("可以做什麼").assertIsDisplayed()
            close(host)
        }
    }

    @Test fun openLicenceAndReadingPositionSurviveFolding() {
        for (style in AppStyle.entries) {
            val host = open(style, "w425dp-h622dp")
            rule.onNodeWithText("Miuix").performScrollTo().performClick()
            rule.waitForIdle()
            repeat(2) { page.performTouchInput { swipeUp(durationMillis = 400) }; rule.waitForIdle() }
            val before = readingPosition()
            assertTrue("$style $before", before > .3f)

            fold(host, "w860dp-h608dp")
            rule.onNodeWithText("TERMS AND CONDITIONS FOR USE", substring = true).assertIsDisplayed()
            assertEquals(style.name, before, readingPosition(), .02f)

            fold(host, "w425dp-h622dp")
            assertEquals(style.name, before, readingPosition(), .02f)
            close(host)
        }
    }

    /** With MIUIX the page belongs to the scaffold, which gets a navigation rail when the window becomes wide. */
    @Test fun openLicenceAndReadingPositionSurviveANewSizeInTheSameActivity() {
        AboutHostActivity.size = DpSize(425.dp, 622.dp)
        val host = open(AppStyle.MIUIX, "w860dp-h622dp")
        rule.onNodeWithText("Miuix").performScrollTo().performClick()
        rule.waitForIdle()
        repeat(2) { page.performTouchInput { swipeUp(durationMillis = 400) }; rule.waitForIdle() }
        val before = readingPosition()
        assertTrue("$before", before > .3f)
        for (size in listOf(DpSize(860.dp, 608.dp), DpSize(425.dp, 622.dp))) {
            rule.runOnIdle { AboutHostActivity.size = size }
            rule.waitForIdle()
            rule.onNodeWithText("TERMS AND CONDITIONS FOR USE", substring = true).assertIsDisplayed()
            assertEquals("$size", before, readingPosition(), .05f)
        }
        close(host)
    }

    @Test fun linkThatCannotBeOpenedIsReportedAtItsButton() {
        for (style in AppStyle.entries) {
            var works = false
            val opened = mutableListOf<String>()
            AboutHostActivity.uriHandler = object : UriHandler {
                override fun openUri(uri: String) { if (works) opened += uri else throw IllegalArgumentException("no browser") }
            }
            val host = open(style, "w425dp-h622dp")
            val message = rule.onNodeWithText("無法開啟連結。請確認手機有可用的瀏覽器，或自行輸入下方網址。")
            message.assertDoesNotExist()
            rule.onNodeWithText("隱私權政策").performScrollTo().performClick()
            rule.waitForIdle()
            message.assertIsDisplayed()
            assertTrue(message.getUnclippedBoundsInRoot().top - bounds("隱私權政策").bottom in 0.dp..12.dp)
            rule.onNodeWithText(PrivacyPolicyUrl).assertIsDisplayed()

            fold(host, "w860dp-h608dp")
            message.assertExists()

            works = true
            rule.onNodeWithText("隱私權政策").performScrollTo().performClick()
            rule.waitForIdle()
            assertEquals(listOf(PrivacyPolicyUrl), opened)
            message.assertDoesNotExist()
            close(host)
        }
    }

    @Test fun licenceListMatchesTheLibrariesOfTheApp() {
        val files = licences.list()!!.toSet()
        val listed = OpenSourceParts.map { it.file }
        assertEquals("Listed twice", listed.toSet().size, listed.size)
        assertEquals(files, listed.toSet())
        val licenceOf = mapOf(
            "androidx." to "AndroidX-Kotlin-Apache-2.0.txt",
            "org.jetbrains." to "AndroidX-Kotlin-Apache-2.0.txt",
            "top.yukonga.miuix.kmp" to "Miuix-Apache-2.0.txt",
            "io.github.kyant0" to "Backdrop-Apache-2.0.txt",
            "com.caverock" to "AndroidSVG-Apache-2.0.txt",
            "dev.rikka.shizuku" to "Shizuku-API-MIT.txt",
        )
        val groups = Regex("""\bimplementation\("([^:"]+):""").findAll(File("build.gradle.kts").readText())
            .map { it.groupValues[1] }.toSet()
        assertTrue("$groups", groups.size > 5)
        groups.forEach { group ->
            assertTrue("$group has no licence on the About page",
                licenceOf.entries.firstOrNull { group.startsWith(it.key) }?.value in files)
        }
    }

    @Test fun licenceTextsFillTheWidthWithoutChangingAWord() {
        licences.listFiles()!!.forEach { file ->
            val source = file.readText()
            assertEquals(file.name, source.filterNot(Char::isWhitespace), joinWrappedLines(source).filterNot(Char::isWhitespace))
        }
        val lines = joinWrappedLines(File(licences, "Protobuf-BSD-3-Clause.txt").readText()).lines()
        assertTrue("* Redistributions of source code must retain the above copyright notice, this list of conditions and the following disclaimer." in lines)
        val header = joinWrappedLines(File(licences, "AndroidX-Kotlin-Apache-2.0.txt").readText()).lines()
        assertTrue("Copyright The Android Open Source Project" in header)
        assertTrue("Version 2.0, January 2004" in header)
    }

    @Test fun everySentenceHasEnglishAndSimplifiedChinese() {
        AppText.install(app)
        val han = Regex("[\\u3400-\\u9FFF]")
        val sentences = Regex("\"([^\"\\n]*)\"").findAll(File("src/main/java/dev/galaxy/toolbox/ui/AboutApp.kt").readText())
            .map { it.groupValues[1] }.filter { han.containsMatchIn(it) && '$' !in it }.toSet()
        assertTrue("${sentences.size}", sentences.size > 30)
        fun keys(name: String) = JSONObject(File("src/main/assets/i18n/$name").readText()).keys().asSequence().toSet()
        val simplified = keys("zh-CN.json") + keys("zh-CN-generated.json")
        sentences.forEach { sentence ->
            assertFalse("No English: $sentence", han.containsMatchIn(AppText.translate(sentence, AppLanguage.EN)))
            assertTrue("No Simplified Chinese: $sentence", sentence in simplified)
        }
    }
}
