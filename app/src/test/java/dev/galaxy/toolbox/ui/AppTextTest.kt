package dev.galaxy.toolbox.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors

/** How a text finds its words. The words themselves are looked at in [AppLanguageAssetsTest]. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppTextTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val opened = Collections.synchronizedList(mutableListOf<String>())

    private fun install(millis: Long = 0) = AppText.install { name ->
        opened += name
        Thread.sleep(millis)
        context.assets.open("i18n/$name.json")
    }
    @After fun restore() = AppText.install(context)

    @Test fun `only the files of the used language are read, and only once`() {
        install()
        assertTrue(AppText.prepare(AppLanguage.ZH_TW))
        assertEquals("目前裝置", AppText.translate("目前裝置", AppLanguage.ZH_TW))
        assertEquals(emptyList<String>(), opened)
        assertTrue(AppText.prepare(AppLanguage.EN))
        assertEquals(listOf("en-generated", "en"), opened)
        repeat(2) { assertEquals("Current device", AppText.translate("目前裝置", AppLanguage.EN)); AppText.prepare(AppLanguage.EN) }
        assertEquals(listOf("en-generated", "en"), opened)
        repeat(2) { assertTrue(AppText.prepare(AppLanguage.ZH_CN)); assertEquals("内存", AppText.translate("記憶體", AppLanguage.ZH_CN)) }
        assertEquals(listOf("en-generated", "en", "zh-CN-generated", "zh-CN", "zh-CN-chars"), opened)
    }

    /** A widget, a notification and the first screen may all be the first to need a language. */
    @Test fun `threads that come at the same time all get the right words`() {
        val pool = Executors.newFixedThreadPool(12)
        try {
            repeat(5) {
                opened.clear()
                install(millis = 15)
                val start = CountDownLatch(1)
                val answers = List(12) { index -> pool.submit<Pair<String, String>> {
                    start.await()
                    when (index % 4) {
                        0 -> "Current device" to AppText.translate("目前裝置", AppLanguage.EN)
                        1 -> "Updated 12:34:$index" to AppText.translate("更新 12:34:$index", AppLanguage.EN)
                        2 -> "内存" to AppText.translate("記憶體", AppLanguage.ZH_CN)
                        else -> "电池温度 $index °C" to AppText.translate("電池溫度 $index °C", AppLanguage.ZH_CN)
                    }
                } }
                start.countDown()
                answers.forEach { answer -> answer.get().let { (expected, shown) -> assertEquals(expected, shown) } }
                assertEquals("read once: $opened", opened.distinct(), opened.toList())
            }
        } finally { pool.shutdown() }
    }

    @Test fun `values that change all the time keep their own words`() {
        install()
        repeat(2) { round -> for (i in 0..1_300) {
            assertEquals("$round", "Updated $i", AppText.translate("更新 $i", AppLanguage.EN))
            assertEquals("$round", "电池温度 $i °C", AppText.translate("電池溫度 $i °C", AppLanguage.ZH_CN))
            assertEquals("$round", "電池溫度 $i °C", AppText.translate("電池溫度 $i °C", AppLanguage.ZH_TW))
        } }
    }

    @Test fun `new files replace everything that was known before`() {
        AppText.install { "{}".byteInputStream() }
        assertFalse(AppText.prepare(AppLanguage.EN)); assertFalse(AppText.prepare(AppLanguage.ZH_CN))
        assertEquals("目前裝置", AppText.translate("目前裝置", AppLanguage.EN))
        assertEquals("記憶體", AppText.translate("記憶體", AppLanguage.ZH_CN))
        AppText.install(context)
        assertEquals("Current device", AppText.translate("目前裝置", AppLanguage.EN))
        assertEquals("内存", AppText.translate("記憶體", AppLanguage.ZH_CN))
    }

    @Test fun `plain text is found in a pattern`() {
        for ((pattern, plain) in listOf(
            "^可用 (.+) GiB$" to " GiB", """(\d+) / (\d+) 個核心可讀""" to " 個核心可讀", "^(充電中|已充滿) · (.+)$" to " · ",
            """\[系統電池報告:(\d+) · (.+?)\] (.*)""" to "[系統電池報告:", """Android (.+?)\s+·\s+(\d+) 核心""" to "Android ",
            "ab+c" to "ab", "colou?r" to "colo", "abc*de" to "ab", "ab{2}cd" to "cd", """a[\]b]cd[^e]""" to "cd", "ab(?:cd)?" to "ab",
            // Nothing is certain here, so every text has to be compared with the whole pattern.
            "(收合|展開)(.*)" to "", "ab|cde" to "", "(?i)ab" to "", """\Qa.b\E c""" to "", "[a[b]]cd" to "",
        )) assertEquals(pattern, plain, AppText.fixedPart(pattern))
    }

    /** What stands in a pattern where anything may stand becomes a 7; of several choices the first is taken, and what may be missing is left out. */
    private fun example(pattern: String) = pattern
        .replace(Regex("""(?:\[[^\]]*]|-| )\?"""), "")
        .replace(Regex("""\\Q(.*?)\\E"""), "$1")
        .replace(Regex("""\((?:\?:)?([^()|]*)\|[^()]*\)"""), "$1")
        .replace(Regex("""(?<!\\)\[[^\]]*][+*]?|\\d\+?|\.[+*]\??"""), "7")
        .replace(Regex("""\\s\+"""), " ")
        .replace(Regex("""(?<!\\)[()^$]"""), "")
        .replace(Regex("""\\(.)"""), "$1")

    /** Texts are only compared with patterns whose plain text they contain. That must never hide a sentence. */
    @Test fun `no sentence is passed over`() {
        val sentences = AppText.sentences
        assertTrue("${sentences.size}", sentences.size > 100)
        val untranslated = mutableListOf<String>()
        for (sentence in sentences) {
            val example = example(sentence.pattern.pattern)
            assertTrue("$example does not fit ${sentence.pattern}", sentence.pattern.matches(example))
            for (other in sentences) if (other.pattern.matches(example)) assertTrue("${other.fixed} is not in $example", other.fixed in example)
            // A text without a single Chinese character stays as it is, for example a file name.
            if (example.any { it in '\u4E00'..'\u9FFF' } && AppText.translate(example, AppLanguage.EN) == example) untranslated += example
        }
        assertEquals(emptyList<String>(), untranslated)
    }

    @Test fun `a value is compared with a few patterns instead of all`() {
        for (text in listOf("更新 12:34:56", "充電中 · 85%", "電池淨功率 +3.2 W", "可用 3.4 GiB", "5.2 / 11.3 GiB 已用", "3 秒前", "電池溫度 36.5 °C",
            "GPU 溫度 41.0 °C", "CPU 3 核心頻率", "更新 12:34:56 · 每 15 秒讀取", "處理器 · 溫度趨勢")) {
            val compared = AppText.sentences.filter { it.fixed in text }
            assertTrue("$text: ${compared.map { it.pattern }}", compared.size <= 12)
        }
    }

    /** The window for the fingerprint belongs to the system, so its words do not pass through the texts of the screens. */
    @Test fun `the fingerprint window has words in every language`() {
        for (text in listOf("Galaxy Box 生物辨識檢查", "僅驗證本機辨識流程", "取消")) {
            assertFalse(text, AppText.translate(text, AppLanguage.EN).any { it in '\u4E00'..'\u9FFF' })
            if (text != "取消") assertFalse(text, AppText.translate(text, AppLanguage.ZH_CN) == text)
        }
    }
}
