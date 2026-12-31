package com.pawboard.keyboard

import com.pawboard.keyboard.config.InputMode
import com.pawboard.keyboard.config.LayoutConfig
import com.pawboard.keyboard.config.MascotConfig
import com.pawboard.keyboard.engine.HangulEngine
import com.pawboard.keyboard.engine.InputComposer
import com.pawboard.keyboard.engine.JapaneseRomajiEngine
import com.pawboard.keyboard.engine.PinyinEngine
import com.pawboard.keyboard.engine.TelexEngine
import com.pawboard.keyboard.layout.KeyboardLayoutBuilder
import com.pawboard.keyboard.layout.KeyboardPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InputEnginesAndLayoutTest {
    private fun typeTelex(text: String): String {
        val engine = TelexEngine()
        text.forEach { engine.processChar(it) }
        return engine.composingText
    }

    @Test
    fun telexComposesVietnameseWordsAndTones() {
        assertEquals("tiếng", typeTelex("tieengs"))
        assertEquals("việt", typeTelex("vieetj"))
        assertEquals("đường", typeTelex("dduowngf"))
        assertEquals("mèo", typeTelex("meof"))
        assertEquals("bàn", typeTelex("banf"))
        assertEquals("phím", typeTelex("phims"))
        assertEquals("Đ", typeTelex("DD"))
        assertEquals("cas", typeTelex("cass"))
        assertEquals("ba", typeTelex("bafz"))
    }

    @Test
    fun hangulComposesSyllablesCarriesOverAndSplitsOnBackspace() {
        val h = HangulEngine()
        val out = StringBuilder()
        for (jamo in listOf('ㅎ', 'ㅏ', 'ㄴ', 'ㄱ', 'ㅡ', 'ㄹ')) {
            val step = h.processJamo(jamo)
            out.append(step.committed)
        }
        assertEquals("한글", out.toString() + h.composingText)

        // Syllable carry-over: ㅇ+ㅏ+ㄴ+ㅕ+... -> 값 + ㅏ -> 갑사
        val carry = HangulEngine()
        val carryOut = StringBuilder()
        for (jamo in listOf('ㄱ', 'ㅏ', 'ㅂ', 'ㅅ', 'ㅏ')) {
            carryOut.append(carry.processJamo(jamo).committed)
        }
        assertEquals("갑사", carryOut.toString() + carry.composingText)

        // Backspace splits compound final before deleting syllable
        val bs = HangulEngine()
        listOf('ㄱ', 'ㅏ', 'ㅂ', 'ㅅ').forEach { bs.processJamo(it) }
        assertEquals("값", bs.composingText)
        assertTrue(bs.backspace())
        assertEquals("갑", bs.composingText)
        assertTrue(bs.backspace())
        assertEquals("가", bs.composingText)
    }

    @Test
    fun japaneseRomajiConvertsKanaAndKanjiCandidates() {
        val ja = JapaneseRomajiEngine()
        "konnichiha".forEach { ja.processChar(it) }
        assertEquals("こんにちは", ja.composingText)
        assertTrue(ja.candidates().contains("今日は"))
        assertTrue(ja.candidates().contains("コンニチハ"))

        val neko = JapaneseRomajiEngine()
        "neko".forEach { neko.processChar(it) }
        assertEquals("ねこ", neko.composingText)
        assertTrue(neko.candidates().contains("猫"))
        assertTrue(neko.candidates().contains("ネコ"))

        assertEquals("きって", JapaneseRomajiEngine.toHiragana("kitte"))
    }

    @Test
    fun pinyinMatchesCommonPhrasesAndSegments() {
        val p = PinyinEngine()
        "nihao".forEach { p.processChar(it) }
        assertEquals("你好", p.candidates().first())

        val ba = PinyinEngine()
        "ba".forEach { ba.processChar(it) }
        assertTrue(ba.candidates().contains("吧"))
        assertTrue(ba.candidates().contains("八"))

        val seg = PinyinEngine()
        "woxihuan".forEach { seg.processChar(it) }
        assertTrue(seg.candidates().contains("我喜欢"))
    }

    @Test
    fun inputComposerSwitchesCleanlyAcrossFiveLanguages() {
        val c = InputComposer(InputMode.VI_TELEX)
        "meof".forEach { c.processTextKey(it.toString()) }
        val switched = c.switchMode(InputMode.ZH_PINYIN)
        assertEquals("mèo", switched.commitText)
        "nihao".forEach { c.processTextKey(it.toString()) }
        val spaceCommit = c.processSpace()
        assertEquals("你好", spaceCommit.commitText)
    }

    @Test
    fun layoutBuilderHonorsHeightBottomPaddingAndNearestHit() {
        val base = LayoutConfig(keyboardHeightDp = 260f, bottomPaddingDp = 10f)
        val tall = LayoutConfig(keyboardHeightDp = 320f, bottomPaddingDp = 44f)
        val g1 = KeyboardLayoutBuilder.build(1080f, 3f, base, MascotConfig(), KeyboardPage.ALPHA, false, InputMode.VI_TELEX)
        val g2 = KeyboardLayoutBuilder.build(1080f, 3f, tall, MascotConfig(), KeyboardPage.ALPHA, false, InputMode.VI_TELEX)

        assertTrue(g2.heightPx > g1.heightPx)
        assertTrue(g2.bottomPaddingPx > g1.bottomPaddingPx)
        val q = g1.keys.first { it.spec.id == "ch_q" }
        assertNotNull(g1.hitTestKey(q.bounds.centerX, q.bounds.centerY))
        // Hangul layout exposes Korean jamo keys
        val ko = KeyboardLayoutBuilder.build(1080f, 3f, base, MascotConfig(), KeyboardPage.ALPHA, false, InputMode.KO_HANGUL)
        assertTrue(ko.keys.any { it.spec.label == "ㅂ" })
    }
}
