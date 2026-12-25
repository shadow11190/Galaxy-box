package dev.galaxy.toolbox.ui

import android.content.Context
import android.icu.text.Transliterator
import androidx.test.core.app.ApplicationProvider
import dev.galaxy.toolbox.model.Reading
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Reads the sources and translates every text in them. A text without an English version would appear in Chinese in the
 * middle of an English screen, and nothing else would notice it.
 */
@RunWith(RobolectricTestRunner::class)
class EveryTextTranslatedTest {
    private val han = Regex("[\\u3400-\\u4DBF\\u4E00-\\u9FFF\\uF900-\\uFAFF]")

    /** The translations themselves, and the chip tables, which have a translation of their own (see below). */
    private val leftOut = setOf("AppDisplayPreferences.kt", "CpuSpecData.kt", "ProcessorData.kt")

    /** Texts that are compared with something or written into a file, but never shown. */
    private val neverShown = setOf("每芯", "探索時間 epoch ms", "手环", "耳麦", "估計", "規格", "溫度 ·", "CPU (\\d+) (?!位元)", "本機唯讀裝置與監控快照；不含序號、網路識別與帳號資訊")

    /** Parts of a text that is only complete while the app runs. The whole ones are in [sentences]. */
    private val parts = setOf("實體相機", "最低 12", "最高 12", "平均 12", "目前 12", "最低 12 · 最高 12", "12 天", "12 小時", "聲道12", "裝置錄音格式：12", "12；來源位元率：PCM 錄音不適用壓縮碼率", "12資料", "螢幕 · 12色",
        "12返回鍵可離開 · 手勢導覽請從邊緣滑兩次 · 畫面使用目前系統亮度", "12頻率比例不是 CPU 使用率。核心休眠時，可能暫時沒有讀值。",
        "縱軸：12 · 橫軸：距今時間。失敗或停止輪詢的時段留空，不補 0。")
    private val sentences = listOf("後置相機 · ID 0", "後置實體相機 · ID 2", "方向未知實體相機 · ID 2", "最低 300 MHz", "最高 3187 MHz", "2 天 3 小時 5 分鐘", "3 小時 5 分鐘", "5 分鐘",
        "作用中麥克風：bottom · 群組 0／1 · 聲道0 直接、聲道1 處理後；back · 群組 0／2 · 聲道0 直接", "作用中麥克風：暫無讀值", "目前實際設定：系統未列出",
        "裝置錄音格式：PCM 16-bit · 48000 Hz · 2 聲道 · PCM 原始資料率 1536 kbit/s；來源位元率：PCM 錄音不適用壓縮碼率", "裝置錄音格式：需要 Android 10 以上；來源位元率：PCM 錄音不適用壓縮碼率",
        "螢幕 · 灰色", "點一下畫面可收起或叫回面板 · 返回鍵可離開 · 手勢導覽請從邊緣滑兩次 · 畫面使用目前系統亮度",
        "標示上限 3187 MHz\n頻率比例不是 CPU 使用率。核心休眠時，可能暫時沒有讀值。", "縱軸：°F · 橫軸：距今時間。失敗或停止輪詢的時段留空，不補 0。", "溫度測量 / CPU", "用途待確認 / 未辨識節點") +
        dev.galaxy.toolbox.model.HardwareCategory.entries.map { "${it.title}資料" }

    @Test fun textsPutTogetherWhileRunningHaveAnEnglishVersion() {
        AppText.install(ApplicationProvider.getApplicationContext<Context>())
        val missing = sentences.map { it to AppText.translate(it, AppLanguage.EN) }.filter { (_, english) -> han.containsMatchIn(english) }
        assertTrue(missing.joinToString("\n"), missing.isEmpty())
        // Whoever reads this in English has to know what the code does before looking at it.
        assertEquals("Factory reset: Erases data. Entering it in the dialer may run it immediately and erase data. Back up first. This dialog only shows the code and does not open the dialer.",
            AppText.translate("Factory reset：Erases data。在撥號器輸入後可能立即執行並造成資料遺失。請先備份；此處只顯示代碼，不會開啟撥號器。", AppLanguage.EN))
    }

    /** The table of characters only holds the ones the app needs. A new text with another one would stay traditional in the middle of a simplified page. */
    @Test @Config(sdk = [34]) fun simplifiedTextsHaveNoTraditionalCharacters() {
        AppText.install(ApplicationProvider.getApplicationContext<Context>())
        val simplify = Transliterator.getInstance("Hant-Hans")
        val missing = sources().flatMap { file -> texts(file.readText()) }.map { (_, text) -> text }.distinct()
            .flatMap { AppText.translate(it, AppLanguage.ZH_CN).filter { sign -> han.matches(sign.toString()) && simplify.transliterate(sign.toString()) != sign.toString() }.toList() }.toSet()
        assertTrue("not in zh-CN-chars.json: $missing", missing.isEmpty())
    }

    @Test fun chipTablesHaveAnEnglishVersion() {
        val missing = File("src/main/java").walkTopDown().filter { it.name in setOf("CpuSpecData.kt", "ProcessorData.kt") }.flatMap { file ->
            texts(file.readText()).flatMap { (line, row) ->
                // The fifth column of the processors holds the names it is found by; they are not shown.
                row.split('\t').filterIndexed { column, _ -> file.name == "CpuSpecData.kt" || column != 4 }.filter(String::isNotBlank)
                    .map { catalogReadingValue(Reading("CPU 製程（規格）", it, ""), AppLanguage.EN) }.filter(han::containsMatchIn).map { "${file.name}:$line $it" }
            }
        }.toList()
        assertTrue(missing.joinToString("\n"), missing.isEmpty())
    }

    @Test fun everyTextInTheSourcesHasAnEnglishVersion() {
        AppText.install(ApplicationProvider.getApplicationContext<Context>())
        val missing = sources().flatMap { file ->
            texts(file.readText()).filter { (_, text) -> han.containsMatchIn(text) && text !in neverShown && text !in parts }
                .filter { (_, text) -> han.containsMatchIn(AppText.translate(text, AppLanguage.EN)) }
                .map { (line, text) -> "${file.name}:$line  $text  ->  ${AppText.translate(text, AppLanguage.EN)}" }
        }
        File("build/reports").mkdirs()
        File("build/reports/untranslated.txt").writeText(missing.joinToString("\n"))
        assertTrue("${missing.size} texts without English:\n${missing.joinToString("\n")}", missing.isEmpty())
    }

    private fun sources() = File("src/main/java").walkTopDown().filter { it.extension == "kt" && it.name !in leftOut }.sortedBy { it.path }.toList()

    private val anotherText = Regex("\\s*\\+\\s*(?=\")")
    private val valueThenText = Regex("\\s*\\+\\s*(?:[\\w.!?]+(?:\\([^()\"]*\\))?|\\([^()\"]*\\))\\s*\\+\\s*(?=\")")
    private val valueAfter = Regex("\\s*\\+\\s*(?=[\\w(])")
    private val valueBefore = Regex("[\\w)\\]}]\\s*\\+\\s*$")

    /** Line and content of all string literals. Values inside a text or beside it become the number 12, texts joined by a plus become one. */
    private fun texts(source: String): List<Pair<Int, String>> {
        val found = mutableListOf<Pair<Int, String>>()
        fun lineAt(index: Int) = source.substring(0, index).count { it == '\n' } + 1

        /** Reads code from [start] up to a closing brace that belongs to a text around it, or to the end of the file. */
        fun code(start: Int, nested: Boolean): Int {
            var i = start; var depth = 0
            var open: Pair<Int, String>? = null // A text that may still be continued with a plus.
            fun finish() { open?.let(found::add); open = null }
            while (i < source.length) {
                val c = source[i]
                when {
                    source.startsWith("//", i) -> { i = source.indexOf('\n', i).let { if (it < 0) source.length else it }; continue }
                    source.startsWith("/*", i) -> { i = source.indexOf("*/", i + 2).let { if (it < 0) source.length else it + 2 }; continue }
                    c == '\'' -> { i = if (source[i + 1] == '\\') source.indexOf('\'', i + 3) + 1 else i + 3; continue }
                    c == '"' -> {
                        val at = i
                        val raw = source.startsWith("\"\"\"", i)
                        val text = StringBuilder()
                        i += if (raw) 3 else 1
                        while (true) {
                            if (raw && source.startsWith("\"\"\"", i)) { i += 3; while (i < source.length && source[i] == '"') { text.append('"'); i++ }; break }
                            if (!raw && source[i] == '"') { i++; break }
                            if (!raw && source[i] == '\\') {
                                when (val escaped = source[i + 1]) {
                                    'n' -> text.append('\n'); 't' -> text.append('\t')
                                    'u' -> { text.append(source.substring(i + 2, i + 6).toInt(16).toChar()); i += 4 }
                                    else -> text.append(escaped)
                                }
                                i += 2; continue
                            }
                            if (source[i] == '$' && source[i + 1] == '{') { i = code(i + 2, true) + 1; text.append("12"); continue }
                            if (source[i] == '$' && (source[i + 1].isLetter() || source[i + 1] == '_')) {
                                i++; while (source[i].isLetterOrDigit() || source[i] == '_') i++
                                text.append("12"); continue
                            }
                            text.append(source[i]); i++
                        }
                        val before = if (open == null && valueBefore.containsMatchIn(source.substring(maxOf(0, at - 40), at))) "12" else ""
                        val so = open?.let { it.first to it.second + text } ?: (lineAt(at) to before + text)
                        val next = anotherText.matchAt(source, i)
                        val value = valueThenText.matchAt(source, i)
                        when {
                            next != null -> { open = so; i = next.range.last + 1 }
                            value != null -> { open = so.first to so.second + "12"; i = value.range.last + 1 }
                            else -> { open = so.first to so.second + if (valueAfter.matchAt(source, i) != null) "12" else ""; finish() }
                        }
                        continue
                    }
                    c == '{' -> depth++
                    c == '}' -> { if (depth == 0 && nested) return i; depth-- }
                }
                i++
            }
            return i
        }
        code(0, false)
        return found
    }
}
