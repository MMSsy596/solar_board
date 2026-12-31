package com.pawboard.keyboard

import com.pawboard.keyboard.config.InputMode
import com.pawboard.keyboard.config.KeyboardConfig
import com.pawboard.keyboard.config.MascotConfig
import com.pawboard.keyboard.engine.TelexEngine
import com.pawboard.keyboard.engine.TypoCorrector
import com.pawboard.keyboard.engine.UserLanguageModel
import com.pawboard.keyboard.layout.KeyboardLayoutBuilder
import com.pawboard.keyboard.layout.KeyboardPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TypoAndSuggestionTest {
    private fun typeTelex(input: String): String {
        val e = TelexEngine()
        input.forEach { e.processChar(it) }
        return e.composingText
    }

    @Test
    fun invalidCodaDoesNotCorruptEnglishOrSlangDoubleVowels() {
        assertEquals("mala", typeTelex("mala"))
        assertEquals("lava", typeTelex("lava"))
        assertEquals("kala", typeTelex("kala"))
        assertEquals("paba", typeTelex("paba"))
        assertEquals("lolo", typeTelex("lolo"))
        assertEquals("solo", typeTelex("solo"))
        assertEquals("bebe", typeTelex("bebe"))
        assertEquals("chưaw", typeTelex("chuwaw"))
        // Real Vietnamese free-position modifiers still work 100%
        assertEquals("cân", typeTelex("cana"))
        assertEquals("tâm", typeTelex("tama"))
        assertEquals("việt", typeTelex("vietej"))
        assertEquals("không", typeTelex("khongo"))
        assertEquals("tốt", typeTelex("tosto"))
        assertEquals("hết", typeTelex("hetse"))
    }

    @Test
    fun diacriticInsensitiveSuggestionsRestoreVietnameseWords() {
        val lm = UserLanguageModel()
        assertTrue(lm.suggestForPrefix("khong", 6).contains("không"))
        assertTrue(lm.suggestForPrefix("duoc", 6).contains("được"))
        assertTrue(lm.suggestForPrefix("nguoi", 6).contains("người"))
        assertTrue(lm.suggestForPrefix("tieng", 6).contains("tiếng"))
        assertTrue(lm.suggestForPrefix("viet", 6).contains("việt"))
        assertTrue(lm.suggestForPrefix("chua", 6).contains("chưa"))
        assertTrue(lm.suggestForPrefix("dep", 6).contains("đẹp"))
        // Raw user input always stays candidate #1
        assertEquals("khong", lm.suggestForPrefix("khong", 6).first())
        assertEquals("Khong", lm.suggestForPrefix("Khong", 6).first())
        assertTrue(lm.suggestForPrefix("Khong", 6).contains("Không"))
    }

    @Test
    fun typoCorrectorFixesTranspositionsAndQwertySlips() {
        assertEquals("duoc", TypoCorrector.foldVietnamese("được"))
        assertEquals("nguoi", TypoCorrector.foldVietnamese("người"))
        assertEquals(0.45f, TypoCorrector.typoCost("bna", "ban")!!, 0.01f)
        assertEquals(0.45f, TypoCorrector.typoCost("tahnk", "thank")!!, 0.01f)
        assertEquals(0.55f, TypoCorrector.typoCost("nsy", "nay")!!, 0.01f)
        assertEquals(0.55f, TypoCorrector.typoCost("gello", "hello")!!, 0.01f)
        assertEquals(0.75f, TypoCorrector.typoCost("helo", "hello")!!, 0.01f)
        assertNull(TypoCorrector.typoCost("abc", "xyz"))

        val lm = UserLanguageModel()
        assertTrue("Expected 'bạn' for 'bna': ${lm.suggestForPrefix("bna", 6)}", lm.suggestForPrefix("bna", 6).contains("bạn"))
        assertTrue("Expected 'hello' for 'gello': ${lm.suggestForPrefix("gello", 6)}", lm.suggestForPrefix("gello", 6).contains("hello"))
        assertTrue("Expected 'hello' for 'helo': ${lm.suggestForPrefix("helo", 6)}", lm.suggestForPrefix("helo", 6).contains("hello"))
        assertTrue("Expected 'thank' for 'tahnk': ${lm.suggestForPrefix("tahnk", 6)}", lm.suggestForPrefix("tahnk", 6).contains("thank"))
        assertTrue("Expected 'nay' for 'nsy': ${lm.suggestForPrefix("nsy", 6)}", lm.suggestForPrefix("nsy", 6).contains("nay"))
    }

    @Test
    fun bottomLetterRowGapBiasesAwayFromAccidentalSpace() {
        val geo = KeyboardLayoutBuilder.build(
            widthPx = 1080f,
            density = 3f,
            layout = KeyboardConfig().layout,
            mascot = MascotConfig(),
            page = KeyboardPage.ALPHA,
            shifted = false,
            inputMode = InputMode.VI_TELEX
        )
        val b = geo.keys.first { it.spec.id == "ch_b" }
        val v = geo.keys.first { it.spec.id == "ch_v" }
        val space = geo.keys.first { it.spec.id == "space" }
        // Tap right inside the upper 52% of the gap between V/B and Space/VI-EN -> should stay on letter!
        val gapY = v.bounds.bottom + (space.bounds.top - v.bounds.bottom) * 0.52f
        val hitV = geo.hitTestKey(v.bounds.centerX, gapY)
        assertNotNull(hitV)
        assertEquals("ch_v", hitV!!.spec.id)
        val hitB = geo.hitTestKey(b.bounds.centerX, gapY)
        assertNotNull(hitB)
        assertEquals("ch_b", hitB!!.spec.id)
        // Exact center of Space still hits Space cleanly
        assertEquals("space", geo.hitTestKey(space.bounds.centerX, space.bounds.centerY)?.spec?.id)
    }

    @Test
    fun suggestionLatencyStaysFastUnderRepeatedLookups() {
        val lm = UserLanguageModel()
        val probes = listOf("khong", "duoc", "bna", "gelo", "tahnk", "nguoi", "thich", "m", "h")
        val t0 = System.nanoTime()
        repeat(200) {
            for (p in probes) lm.suggestForPrefix(p, 6)
        }
        val elapsedMs = (System.nanoTime() - t0) / 1_000_000.0
        println("BENCHMARK: 1800 suggestion+typo lookups in ${"%.2f".format(elapsedMs)} ms")
        assertTrue("Suggestion lookups too slow: ${elapsedMs}ms", elapsedMs < 1500.0)
    }
}
