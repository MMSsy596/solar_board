package com.pawboard.keyboard

import com.pawboard.keyboard.config.ConfigJsonCodec
import com.pawboard.keyboard.config.ConfigParseResult
import com.pawboard.keyboard.config.InputMode
import com.pawboard.keyboard.config.KeyboardConfig
import com.pawboard.keyboard.config.MascotConfig
import com.pawboard.keyboard.config.OneHandedMode
import com.pawboard.keyboard.engine.GlideDecoder
import com.pawboard.keyboard.engine.HangulDictionary
import com.pawboard.keyboard.engine.JapaneseRomajiEngine
import com.pawboard.keyboard.engine.PinyinEngine
import com.pawboard.keyboard.engine.UserLanguageModel
import com.pawboard.keyboard.layout.KeyboardLayoutBuilder
import com.pawboard.keyboard.layout.KeyboardPage
import com.pawboard.keyboard.translate.InlineTranslator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SolarBoardV06FeaturesTest {
    private fun sampleGeo(oneHanded: OneHandedMode = OneHandedMode.OFF) = KeyboardLayoutBuilder.build(
        widthPx = 1080f,
        density = 3f,
        layout = KeyboardConfig().layout.copy(oneHandedMode = oneHanded),
        mascot = MascotConfig(),
        page = KeyboardPage.ALPHA,
        shifted = false,
        inputMode = InputMode.VI_TELEX
    )

    private fun buildPath(word: String, geo: com.pawboard.keyboard.layout.KeyboardGeometry): List<GlideDecoder.Point> {
        val pts = mutableListOf<GlideDecoder.Point>()
        val centers = word.map { ch ->
            val k = geo.keys.first { it.spec.id == "ch_$ch" }
            GlideDecoder.Point(k.bounds.centerX, k.bounds.centerY)
        }
        for (i in 0 until centers.size - 1) {
            val a = centers[i]
            val b = centers[i + 1]
            for (step in 0 until 5) {
                val t = step / 5f
                pts.add(GlideDecoder.Point(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t))
            }
        }
        pts.add(centers.last())
        return pts
    }

    @Test
    fun glideDecoderMatchesSwipedEnglishAndVietnameseWords() {
        val geo = sampleGeo()
        val lm = UserLanguageModel()
        val vocab = lm.glideVocabulary()

        val hello = GlideDecoder.decode(buildPath("hello", geo), geo.keys, vocab, 5)
        assertTrue("Expected 'hello' in $hello", hello.contains("hello"))

        val thank = GlideDecoder.decode(buildPath("thank", geo), geo.keys, vocab, 5)
        assertTrue("Expected 'thank' in $thank", thank.contains("thank"))

        val khong = GlideDecoder.decode(buildPath("khong", geo), geo.keys, vocab, 5)
        assertTrue("Expected 'không' in $khong", khong.contains("không"))

        // Too short trail returns empty (never hijacks single tap)
        assertTrue(GlideDecoder.decode(listOf(GlideDecoder.Point(10f, 10f)), geo.keys, vocab).isEmpty())
    }

    @Test
    fun oneHandedLayoutShrinksActiveAreaAndProvidesGutterButtons() {
        val leftGeo = sampleGeo(OneHandedMode.LEFT)
        assertNotNull(leftGeo.oneHandedGutterBounds)
        assertNotNull(leftGeo.oneHandedSwapBounds)
        assertNotNull(leftGeo.oneHandedExpandBounds)
        assertTrue(leftGeo.keys.all { it.bounds.right <= leftGeo.widthPx * 0.78f + 1f })
        assertTrue(leftGeo.oneHandedGutterBounds!!.left >= leftGeo.widthPx * 0.78f - 1f)

        val rightGeo = sampleGeo(OneHandedMode.RIGHT)
        assertNotNull(rightGeo.oneHandedGutterBounds)
        assertTrue(rightGeo.keys.all { it.bounds.left >= rightGeo.widthPx * 0.22f - 1f })
        assertTrue(rightGeo.oneHandedGutterBounds!!.right <= rightGeo.widthPx * 0.22f + 1f)
    }

    @Test
    fun multiWordNextPhrasePredictionsWorkForVietnameseAndEnglish() {
        val lm = UserLanguageModel()
        lm.learnWord("chúc")
        assertTrue("chúc -> ngủ ngon: ${lm.suggestNextWord(5)}", lm.suggestNextWord(5).contains("ngủ ngon"))

        lm.learnWord("cảm")
        assertTrue("cảm -> ơn bạn: ${lm.suggestNextWord(5)}", lm.suggestNextWord(5).contains("ơn bạn"))

        lm.learnWord("ăn")
        assertTrue("ăn -> cơm chưa: ${lm.suggestNextWord(5)}", lm.suggestNextWord(5).contains("cơm chưa"))

        lm.learnWord("thank")
        assertTrue("thank -> you so much: ${lm.suggestNextWord(5)}", lm.suggestNextWord(5).contains("you so much"))
    }

    @Test
    fun inlineTranslatorParsesGtxMultiSegmentJsonAndRejectsInvalid() {
        val sample = """[[["Xin chào ", "Hello ", null, null, 1],["bạn!", "friend!", null, null, 1]], null, "en"]"""
        val ok = InlineTranslator.parseGtxResponse(sample, "vi").getOrThrow()
        assertEquals("Xin chào bạn!", ok.translatedText)
        assertEquals("en", ok.detectedSourceLang)
        assertEquals("vi", ok.targetLang)

        assertTrue(InlineTranslator.parseGtxResponse("<html>blocked</html>", "vi").isFailure)
        assertTrue(InlineTranslator.parseGtxResponse("[]", "vi").isFailure)
    }

    @Test
    fun externalCjkDictionariesIntegrateCleanly() {
        PinyinEngine.installExternalDict(listOf(PinyinEngine.ExternalEntry("beijing", "bj", "北京")))
        val py = PinyinEngine()
        "beijing".forEach { py.processChar(it) }
        assertTrue(py.candidates().contains("北京"))
        PinyinEngine.installExternalDict(emptyList())

        JapaneseRomajiEngine.installExternalDict(mapOf("さくら" to listOf("桜")))
        val ja = JapaneseRomajiEngine()
        "sakura".forEach { ja.processChar(it) }
        assertTrue(ja.candidates().contains("桜"))
        JapaneseRomajiEngine.installExternalDict(emptyMap())

        HangulDictionary.install(listOf("사랑해", "사랑해요"))
        assertTrue(HangulDictionary.suggestPrefix("사랑", 4).contains("사랑해요"))
        HangulDictionary.install(emptyList())
    }

    @Test
    fun configCodecRoundTripsOneHandedAndGlideSettings() {
        val cfg = KeyboardConfig(
            layout = KeyboardConfig().layout.copy(oneHandedMode = OneHandedMode.LEFT),
            typing = KeyboardConfig().typing.copy(glideTypingEnabled = false)
        )
        val json = ConfigJsonCodec.encode(cfg, pretty = false)
        val decoded = ConfigJsonCodec.decode(json) as ConfigParseResult.Success
        assertEquals(OneHandedMode.LEFT, decoded.config.layout.oneHandedMode)
        assertEquals(false, decoded.config.typing.glideTypingEnabled)
    }
}
