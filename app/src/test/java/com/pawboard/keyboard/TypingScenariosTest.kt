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
}
