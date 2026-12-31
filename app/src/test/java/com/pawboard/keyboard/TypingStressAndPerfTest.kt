package com.pawboard.keyboard

import com.pawboard.keyboard.config.InputMode
import com.pawboard.keyboard.config.KeyboardConfig
import com.pawboard.keyboard.config.MascotConfig
import com.pawboard.keyboard.config.MascotPose
import com.pawboard.keyboard.config.MascotSpecies
import com.pawboard.keyboard.data.MediaLibrary
import com.pawboard.keyboard.engine.InputComposer
import com.pawboard.keyboard.engine.TelexEngine
import com.pawboard.keyboard.ime.PawBoardService
import com.pawboard.keyboard.layout.KeyboardLayoutBuilder
import com.pawboard.keyboard.layout.KeyboardPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random
import kotlin.system.measureNanoTime

/**
 * Heavy typing correctness, real-world Vietnamese edge cases, layout hit-test audit,
 * emoji catalog integrity, and latency / memory-bound performance benchmarks.
 */
class TypingStressAndPerfTest {
    private fun typeVi(raw: String, modern: Boolean = false): String {
        val e = TelexEngine().apply { modernTonePlacement = modern }
        raw.forEach { e.processChar(it) }
        return e.composingText
    }

    @Test
    fun comprehensiveVietnameseDictionaryMatchesLabanAndGboard() {
        val traditionalCases = listOf(
            "hoaf" to "hòa", "toaf" to "tòa", "xoas" to "xóa", "hoaj" to "họa",
            "toar" to "tỏa", "loax" to "lõa", "nhoaf" to "nhòa", "doaj" to "dọa",
            "khoer" to "khỏe", "xoef" to "xòe", "loef" to "lòe", "toes" to "tóe",
            "thuyr" to "thủy", "tuyf" to "tùy", "huyr" to "hủy", "luyx" to "lũy",
            "tuyj" to "tụy", "hoanf" to "hoàn", "hoacwj" to "hoặc", "loanj" to "loạn",
            "khoanhr" to "khoảnh", "huyfnh" to "huỳnh", "tuyst" to "tuýt",
            "xuaats" to "xuất", "tuyeens" to "tuyến", "chuyeenj" to "chuyện",
            "khuyeens" to "khuyến", "nghieeng" to "nghiêng", "nghieems" to "nghiếm",
            "tieengs" to "tiếng", "vieetj" to "việt", "muowjn" to "mượn",
            "cuowif" to "cười", "nguowif" to "người", "tuowis" to "tưới",
            "dduowcj" to "được", "truowcs" to "trước", "phuowng" to "phương",
            "suowng" to "sương", "thuwong" to "thương", "dduwongf" to "đường",
            "nguwowif" to "người", "buwax" to "bữa", "nuwax" to "nữa", "suwax" to "sữa",
            "muwa" to "mưa", "luwar" to "lửa", "chuw" to "chư", "nhuw" to "như",
            "quar" to "quả", "quas" to "quá", "quys" to "quý", "quyf" to "quỳ",
            "quyx" to "quỹ", "quoocs" to "quốc", "quowf" to "quờ", "quowr" to "quở",
            "giuowngf" to "giường", "giuwax" to "giữa", "giaos" to "giáo",
            "gioir" to "giỏi", "giuwx" to "giữ", "gif" to "gì", "gios" to "gió",
            "xoaif" to "xoài", "ngoaf" to "ngòa", "ngoaif" to "ngoài",
            "khoays" to "khoáy", "ngoeoj" to "ngoẹo", "khuys" to "khúy",
            "ddax" to "đã", "vaanx" to "vẫn", "rawngf" to "rằng", "chawngr" to "chẳng",
            "nhuwngx" to "những", "mooix" to "mỗi", "rooif" to "rồi", "nhir" to "nhỉ",
            "nhes" to "nhé", "vaayj" to "vậy", "nayf" to "này", "ddaays" to "đấy",
            "thees" to "thế", "cungx" to "cũng", "cuar" to "của", "muaf" to "mùa",
            "duaf" to "dùa", "dduaf" to "đùa", "mefo" to "mèo"
        )
        val failures = mutableListOf<String>()
        for ((raw, expected) in traditionalCases) {
            val actual = typeVi(raw, modern = false)
            if (actual != expected) failures.add("TRAD '$raw': expected='$expected' actual='$actual'")
        }
        assertTrue("Tone placement mismatches:\n${failures.joinToString("\n")}", failures.isEmpty())

        // Modern mode parity check
        assertEquals("hoà", typeVi("hoaf", modern = true))
        assertEquals("xoá", typeVi("xoas", modern = true))
        assertEquals("khoẻ", typeVi("khoer", modern = true))
        assertEquals("thuỷ", typeVi("thuyr", modern = true))
        assertEquals("tuỳ", typeVi("tuyf", modern = true))
        assertEquals("khuý", typeVi("khuys", modern = true))
        // Even in modern mode, trailing consonant keeps tone on 2nd vowel
        assertEquals("hoàn", typeVi("hoanf", modern = true))
        assertEquals("huỳnh", typeVi("huyfnh", modern = true))
    }

    @Test
    fun spaceDeleteRecompositionWorksForCommonVietnameseSequences() {
        val cases = listOf(
            Triple("aa", "s", "ấ"),
            Triple("aa", "f", "ầ"),
            Triple("hoa", "f", "hòa"),
            Triple("khoe", "r", "khỏe"),
            Triple("ban", "j", "bạn"),
            Triple("tieng", "e", "tiêng")
        )
        for ((first, toneOrMod, expected) in cases) {
            val c = InputComposer(InputMode.VI_TELEX)
            first.forEach { c.processTextKey(it.toString()) }
            val committed = c.processSpace().commitText
            val afterDeleteSpace = committed.dropLast(1)
            val word = PawBoardService.extractTrailingComposingWord(afterDeleteSpace)
            assertEquals(afterDeleteSpace, word)
            c.restoreComposingWord(word)
            val next = c.processTextKey(toneOrMod).composingText
            assertEquals("Failed for '$first' + Space + ⌫ + '$toneOrMod'", expected, next)
        }
    }

    @Test
    fun telexEngineThroughputAndLatencyBenchmark() {
        val words = listOf(
            "tieengs", "vieetj", "dduowngf", "nguwowif", "chuyeenj", "hoanf", "khoer",
            "thuyr", "giuowngf", "quoocs", "phuowng", "thuowngf", "ngoaf", "xoaif"
        )
        val engine = TelexEngine()
        // Warmup JIT
        repeat(1000) { idx ->
            engine.reset()
            words[idx % words.size].forEach { engine.processChar(it) }
        }
        var totalChars = 0L
        val nanos = measureNanoTime {
            repeat(6000) { idx ->
                engine.reset()
                val w = words[idx % words.size]
                for (ch in w) {
                    engine.processChar(ch)
                    totalChars++
                }
            }
        }
        val totalMs = nanos / 1_000_000.0
        val usPerKey = (nanos / 1000.0) / totalChars.toDouble()
        println("PERF TelexEngine: $totalChars keystrokes in %.2f ms (%.2f us/key)".format(totalMs, usPerKey))
        // Generous upper bound for CI/shared laptops: must stay far below 1ms/key (typically 1-5 us/key!)
        assertTrue("TelexEngine too slow: $usPerKey us/key", usPerKey < 250.0)
    }

    @Test
    fun fullComposerStressTestAndMemoryBounds() {
        val composer = InputComposer(InputMode.VI_TELEX)
        val rng = Random(42)
        val alphabet = "abcdefghiklmnopqrstuwxyjz"
        val nanos = measureNanoTime {
            repeat(2000) { i ->
                if (i % 400 == 0) {
                    val modes = InputMode.entries
                    composer.switchMode(modes[(i / 400) % modes.size])
                }
                val len = rng.nextInt(2, 8)
                repeat(len) {
                    composer.processTextKey(alphabet[rng.nextInt(alphabet.length)].toString())
                }
                if (rng.nextFloat() < 0.3f) composer.processBackspace()
                if (rng.nextFloat() < 0.85f) composer.processSpace() else composer.processEnter()
            }
        }
        val ms = nanos / 1_000_000.0
        println("PERF InputComposer 2000-word multi-language stress: %.2f ms (learned=${composer.languageModel.wordCount()} words)".format(ms))
        assertTrue("Language model exceeded cap!", composer.languageModel.wordCount() <= 1500)
        assertTrue("Composer stress test too slow: $ms ms", ms < 5000.0)
    }

    @Test
    fun layoutHitTestingHasZeroDeadZonesAndNoOverlapsAcrossModes() {
        val modes = listOf(InputMode.VI_TELEX, InputMode.KO_HANGUL)
        val pages = listOf(KeyboardPage.ALPHA, KeyboardPage.SYMBOLS_1, KeyboardPage.SYMBOLS_2)
        for (showNum in listOf(false, true)) {
            for (mode in modes) {
                for (page in pages) {
                    val geo = KeyboardLayoutBuilder.build(
                        widthPx = 1080f,
                        density = 3f,
                        layout = KeyboardConfig().layout.copy(showNumberRow = showNum),
                        mascot = MascotConfig(species = MascotSpecies.SOLAR, pose = MascotPose.STANDING),
                        page = page,
                        shifted = false,
                        inputMode = mode
                    )
                    // Assert no overlapping visible keys
                    for (i in geo.keys.indices) {
                        for (j in i + 1 until geo.keys.size) {
                            val a = geo.keys[i].bounds
                            val b = geo.keys[j].bounds
                            val overlapX = minOf(a.right, b.right) - maxOf(a.left, b.left)
                            val overlapY = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
                            assertFalse(
                                "Overlapping keys ${geo.keys[i].spec.id} and ${geo.keys[j].spec.id}",
                                overlapX > 1f && overlapY > 1f
                            )
                        }
                    }
                    // Assert dense grid inside key area has ZERO dead zones
                    var hits = 0
                    for (xi in 1..20) {
                        for (yi in 1..10) {
                            val x = 35f + xi * 48f
                            val y = geo.keysAreaTopPx + (geo.keysAreaBottomPx - geo.keysAreaTopPx) * (yi / 11f)
                            assertNotNull("Dead zone at ($x, $y) for $mode/$page/num=$showNum", geo.hitTestKey(x, y))
                            hits++
                        }
                    }
                    assertTrue(hits == 200)
                }
            }
        }
    }

    @Test
    fun emojiCatalogIsRichAndClean() {
        assertEquals("Expected 7 emoji categories", 7, MediaLibrary.EMOJI_CATEGORIES.size)
        var total = 0
        for ((icon, items) in MediaLibrary.EMOJI_CATEGORIES) {
            assertTrue("Category $icon has too few emojis: ${items.size}", items.size >= 40)
            assertTrue("Category $icon contains blank emoji", items.none { it.isBlank() })
            total += items.size
        }
        assertTrue("Expected at least 350 emojis total, got $total", total >= 350)
        assertTrue("Expected at least 25 kaomoji, got ${MediaLibrary.KAOMOJI_LIST.size}", MediaLibrary.KAOMOJI_LIST.size >= 25)
    }
}
