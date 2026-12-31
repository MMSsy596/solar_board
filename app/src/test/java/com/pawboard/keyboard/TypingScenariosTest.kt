package com.pawboard.keyboard

import android.text.InputType
import com.pawboard.keyboard.config.InputMode
import com.pawboard.keyboard.config.KeyboardConfig
import com.pawboard.keyboard.config.MascotConfig
import com.pawboard.keyboard.data.TextShortcut
import com.pawboard.keyboard.engine.HangulEngine
import com.pawboard.keyboard.engine.InputComposer
import com.pawboard.keyboard.engine.JapaneseRomajiEngine
import com.pawboard.keyboard.engine.UserLanguageModel
import com.pawboard.keyboard.layout.KeyboardLayoutBuilder
import com.pawboard.keyboard.layout.KeyboardPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TypingScenariosTest {
    @Test
    fun midWordBackspaceAndRetypeProducesCorrectVietnameseWord() {
        val c = InputComposer(InputMode.VI_TELEX)
        "tieeng".forEach { c.processTextKey(it.toString()) }
        assertEquals("tiêng", c.composingText)
        c.processBackspace() // remove 'g'
        assertEquals("tiên", c.composingText)
        c.processTextKey("g")
        c.processTextKey("s")
        assertEquals("tiếng", c.composingText)
        val committed = c.processSpace().commitText
        assertEquals("tiếng ", committed)
        assertFalse(c.isComposing)
    }

    @Test
    fun punctuationFlushesComposingAndStartsCleanNextWord() {
        val c = InputComposer(InputMode.VI_TELEX)
        "meof".forEach { c.processTextKey(it.toString()) }
        val punct = c.processTextKey(",")
        assertEquals("mèo,", punct.commitText)
        assertFalse(c.isComposing)

        "xinh".forEach { c.processTextKey(it.toString()) }
        assertEquals("xinh", c.composingText)
    }

    @Test
    fun shortcutExpandsOnEnterAndSpaceWithoutStaleState() {
        val c = InputComposer(InputMode.VI_TELEX)
        c.shortcuts = listOf(TextShortcut("ko", "không"), TextShortcut("dc", "được"))

        "ko".forEach { c.processTextKey(it.toString()) }
        assertEquals("không ", c.processSpace().commitText)
        assertFalse(c.isComposing)

        "dc".forEach { c.processTextKey(it.toString()) }
        assertEquals("được", c.processEnter().commitText)
        assertFalse(c.isComposing)
    }

    @Test
    fun candidateSelectionReplacesComposingAndPreventsDuplication() {
        val c = InputComposer(InputMode.ZH_PINYIN)
        "nihao".forEach { c.processTextKey(it.toString()) }
        val picked = c.selectCandidate("你好")
        assertEquals("你好", picked.commitText)
        assertFalse(c.isComposing)
        assertEquals("", c.composingText)
    }

    @Test
    fun fullKoreanSentenceComposesProperly() {
        val h = HangulEngine()
        val jamos = listOf('ㅇ', 'ㅏ', 'ㄴ', 'ㄴ', 'ㅕ', 'ㅇ', 'ㅎ', 'ㅏ', 'ㅅ', 'ㅔ', 'ㅇ', 'ㅛ')
        val out = StringBuilder()
        for (j in jamos) {
            out.append(h.processJamo(j).committed)
        }
        out.append(h.composingText)
        assertEquals("안녕하세요", out.toString())
    }

    @Test
    fun japaneseTypingHandlesTrickyNAndDoubleConsonantSequences() {
        assertEquals("こんにちは", JapaneseRomajiEngine.toHiragana("konnichiha"))
        assertEquals("こんにちは", JapaneseRomajiEngine.toHiragana("konnnichiha"))
        assertEquals("みんな", JapaneseRomajiEngine.toHiragana("minna"))
        assertEquals("かんじ", JapaneseRomajiEngine.toHiragana("kanji"))
        assertEquals("きって", JapaneseRomajiEngine.toHiragana("kitte"))
        assertEquals("がっこう", JapaneseRomajiEngine.toHiragana("gakkou"))
        assertEquals("にゃんこ", JapaneseRomajiEngine.toHiragana("nyanko"))
        assertEquals("しゃしん", JapaneseRomajiEngine.toHiragana("shashinn"))
        assertEquals("しゃしん", JapaneseRomajiEngine.toHiraganaFinal("shashin"))
        assertEquals("にほん", JapaneseRomajiEngine.toHiraganaFinal("nihon"))
    }

    @Test
    fun switchingAcrossAllFiveLanguagesFlushesCleanly() {
        val c = InputComposer(InputMode.VI_TELEX)
        "banj".forEach { c.processTextKey(it.toString()) }
        assertEquals("bạn", c.switchMode(InputMode.EN_QWERTY).commitText)
        "hi".forEach { c.processTextKey(it.toString()) }
        assertEquals("hi", c.switchMode(InputMode.ZH_PINYIN).commitText)
        "ma".forEach { c.processTextKey(it.toString()) }
        assertEquals("吗", c.switchMode(InputMode.JA_ROMAJI).commitText)
        "neko".forEach { c.processTextKey(it.toString()) }
        assertEquals("ねこ", c.switchMode(InputMode.KO_HANGUL).commitText)
        c.processTextKey("ㅎ")
        c.processTextKey("ㅏ")
        c.processTextKey("ㄴ")
        assertEquals("한", c.flush())
    }

    @Test
    fun sensitiveFieldsNeverLearnUserWords() {
        assertTrue(UserLanguageModel.isSensitiveInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD))
        assertTrue(UserLanguageModel.isSensitiveInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD))
        assertTrue(UserLanguageModel.isSensitiveInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD))
        assertTrue(UserLanguageModel.isSensitiveInputType(InputType.TYPE_CLASS_NUMBER))
        assertTrue(UserLanguageModel.isSensitiveInputType(InputType.TYPE_CLASS_PHONE))
        assertTrue(UserLanguageModel.isSensitiveInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS))
        assertFalse(UserLanguageModel.isSensitiveInputType(InputType.TYPE_CLASS_TEXT))
    }

    @Test
    fun layoutHitTestingHasNoDeadZonesBetweenKeys() {
        val geo = KeyboardLayoutBuilder.build(
            widthPx = 1080f,
            density = 3f,
            layout = KeyboardConfig().layout,
            mascot = MascotConfig(),
            page = KeyboardPage.ALPHA,
            shifted = false,
            inputMode = InputMode.VI_TELEX
        )
        val q = geo.keys.first { it.spec.id == "ch_q" }
        val w = geo.keys.first { it.spec.id == "ch_w" }
        // Tap right inside the gap between Q and W
        val gapX = (q.bounds.right + w.bounds.left) * 0.5f
        val gapY = q.bounds.centerY
        val hit = geo.hitTestKey(gapX, gapY)
        assertNotNull("Gap between Q and W should snap to nearest key", hit)
        assertTrue(hit!!.spec.id == "ch_q" || hit.spec.id == "ch_w")
    }

    @Test
    fun chineseJianpinAndHybridPinyinAbbreviationsWork() {
        val py = com.pawboard.keyboard.engine.PinyinEngine()
        fun cands(input: String): List<String> {
            py.reset()
            input.forEach { py.processChar(it) }
            return py.candidates()
        }
        assertTrue("nh -> 你好", cands("nh").contains("你好"))
        assertTrue("nhm -> 你好吗", cands("nhm").contains("你好吗"))
        assertTrue("nhao -> 你好", cands("nhao").contains("你好"))
        assertTrue("ni'h -> 你好", cands("ni'h").contains("你好"))
        assertTrue("xi'an -> 西安", cands("xi'an").contains("西安"))
        assertTrue("xx -> 谢谢", cands("xx").contains("谢谢"))
        assertTrue("dbq -> 对不起", cands("dbq").contains("对不起"))
        assertTrue("mgx -> 没关系", cands("mgx").contains("没关系"))
        assertTrue("bkq -> 不客气", cands("bkq").contains("不客气"))
        assertTrue("wsm -> 为什么", cands("wsm").contains("为什么"))
        assertTrue("wxn -> 我想你", cands("wxn").contains("我想你"))
        assertTrue("wan -> 我爱你", cands("wan").contains("我爱你"))
        assertTrue("hjbj -> 好久不见", cands("hjbj").contains("好久不见"))
        assertTrue("heshui -> 喝水", cands("heshui").contains("喝水"))
        assertTrue("jt -> 今天", cands("jt").contains("今天"))
        assertTrue("mt -> 明天", cands("mt").contains("明天"))
        // Single-char initial candidates also appear alongside phrases (Gboard style!)
        assertTrue("nh includes single char 你", cands("nh").contains("你"))
        assertTrue("nh includes single char 那", cands("nh").contains("那"))
    }

    @Test
    fun chineseIncrementalSelectionKeepsRemainingBufferLikeGboard() {
        val c = InputComposer(InputMode.ZH_PINYIN)
        "nh".forEach { c.processTextKey(it.toString()) }
        assertTrue(c.currentCandidates().contains("你好"))
        assertTrue(c.currentCandidates().contains("你"))

        // Pick single char "你" (consumes only "n", keeps "h" composing!)
        val step1 = c.selectCandidate("你")
        assertEquals("你", step1.commitText)
        assertEquals("h", step1.composingText)
        assertTrue(c.isComposing)
        assertTrue("Remaining 'h' should offer 好", step1.candidates.contains("好"))

        // Pick single char "好" (consumes "h", finishes composing & shows next-word suggestions!)
        val step2 = c.selectCandidate("好")
        assertEquals("好", step2.commitText)
        assertEquals("", step2.composingText)
        assertFalse(c.isComposing)
        assertTrue("After 好 should predict next words", step2.candidates.isNotEmpty())

        // Also works on full Pinyin "nihao": pick "你" -> leaves "hao"
        "nihao".forEach { c.processTextKey(it.toString()) }
        val fullStep1 = c.selectCandidate("你")
        assertEquals("你", fullStep1.commitText)
        assertEquals("hao", fullStep1.composingText)
        assertTrue(fullStep1.candidates.contains("好"))
    }

    @Test
    fun numberPadPageHasDedicatedLargeDigitsAndNoAlphaRow() {
        val geo = KeyboardLayoutBuilder.build(
            widthPx = 1080f,
            density = 3f,
            layout = KeyboardConfig().layout,
            mascot = MascotConfig(),
            page = KeyboardPage.NUMBER_PAD,
            shifted = false,
            inputMode = InputMode.VI_TELEX
        )
        val ids = geo.keys.map { it.spec.id }.toSet()
        for (d in 0..9) {
            assertTrue("Missing np_$d", ids.contains("np_$d"))
        }
        assertTrue(ids.contains("backspace"))
        assertTrue(ids.contains("enter"))
        assertTrue(ids.contains("np_abc"))
        assertFalse(ids.contains("ch_q"))
    }
}
