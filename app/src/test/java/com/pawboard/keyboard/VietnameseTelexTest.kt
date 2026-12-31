package com.pawboard.keyboard

import com.pawboard.keyboard.config.ConfigJsonCodec
import com.pawboard.keyboard.config.ConfigParseResult
import com.pawboard.keyboard.config.InputMode
import com.pawboard.keyboard.config.KeyboardConfig
import com.pawboard.keyboard.config.TypingConfig
import com.pawboard.keyboard.engine.InputComposer
import com.pawboard.keyboard.engine.TelexEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VietnameseTelexTest {
    private fun type(input: String): String {
        val e = TelexEngine()
        input.forEach { e.processChar(it) }
        return e.composingText
    }

    @Test
    fun everydayVietnameseWordsAndOutOfOrderTones() {
        val cases = listOf(
            "tieengs" to "tiếng",
            "tiengse" to "tiếng",
            "vieetj" to "việt",
            "viejte" to "việt",
            "dduowngf" to "đường",
            "duongwf" to "dường",
            "duongfd" to "đuongf".replace("f", "").let { "đuòng" },
            "duongwfd" to "đường",
            "duongfdw" to "đường",
            "thuowngf" to "thường",
            "thuongwf" to "thường",
            "nuowcs" to "nước",
            "nuocws" to "nước",
            "nuocsw" to "nước",
            "nguowif" to "người",
            "cuowif" to "cười",
            "tuowis" to "tưới",
            "mootj" to "một",
            "nguowcs" to "ngước",
            "truowcs" to "trước",
            "nguyeenx" to "nguyễn",
            "nghieengs" to "nghiếng",
            "hoaf" to "hòa",
            "khoer" to "khỏe",
            "thuyr" to "thủy",
            "tuyf" to "tùy",
            "xoas" to "xóa",
            "hoanf" to "hoàn",
            "huyfnh" to "huỳnh",
            "thuwong" to "thương",
            "dduwongf" to "đường",
            "nguwowif" to "người",
            "xoaif" to "xoài",
            "khoays" to "khoáy",
            "mefo" to "mèo",
            "meof" to "mèo",
            "gif" to "gì",
            "giaf" to "già",
            "giowf" to "giờ",
            "giuowngf" to "giường",
            "banj" to "bạn",
            "khong" to "khong",
            "khoong" to "không",
            "dduowcj" to "được",
            "duocwj" to "dược",
            "duocwjd" to "được",
            "suwax" to "sữa",
            "muwa" to "mưa",
            "luwar" to "lửa",
            "vuwaf" to "vừa",
            "nhuw" to "như",
            "nhw" to "như",
            "twf" to "từ",
            "swr" to "sử",
            "wf" to "ừ",
            "ws" to "ứ",
            "uowcs" to "ước",
            "ww" to "w"
        )
        val failures = mutableListOf<String>()
        for ((raw, expected) in cases) {
            val actual = type(raw)
            if (actual != expected) {
                failures.add("'$raw': expected='$expected' actual='$actual'")
            }
        }
        assertTrue("Telex mismatches:\n${failures.joinToString("\n")}", failures.isEmpty())
    }

    @Test
    fun quOnsetGlideNeverCorruptsToHornU() {
        assertEquals("quơ", type("quow"))
        assertEquals("quở", type("quowr"))
        assertEquals("quw", type("quw"))
        assertEquals("quý", type("quys"))
        assertEquals("quỳ", type("quyf"))
        assertEquals("quả", type("quar"))
        assertEquals("quáy", type("quays"))
        assertEquals("quá", type("quas"))
        assertEquals("quốc", type("quoocs"))
    }

    @Test
    fun freePositionDAndEnglishUndoWorkSmoothly() {
        assertEquals("đi", type("ddi"))
        assertEquals("đi", type("did"))
        assertEquals("did", type("didd"))
        assertEquals("đa", type("dad"))
        assertEquals("dad", type("dadd"))
        assertEquals("đang", type("dangd"))
        assertEquals("Đ", type("DD"))
        assertEquals("ĐƯỜNG", type("DDUOWNGF"))
        assertEquals("TIẾNG", type("TIEENGS"))
    }

    @Test
    fun undoModifiersAndTonesCleanly() {
        assertEquals("thuow", type("thuoww"))
        assertEquals("cas", type("cass"))
        assertEquals("ba", type("bafz"))
        assertEquals("méo", type("meofs"))
        assertEquals("bà", type("basf"))
        assertEquals("bã", type("barx"))
        assertEquals("bả", type("bajr"))
        assertEquals("aa", type("aaa"))
        assertEquals("ee", type("eee"))
        assertEquals("oo", type("ooo"))
        assertEquals("uw", type("uww"))
        assertEquals("w", type("ww"))
    }

    @Test
    fun smartTonePlacementSlidesAutomaticallyAsYouType() {
        assertEquals("hoàn", type("hofan"))
        assertEquals("hoán", type("hosan"))
        assertEquals("toán", type("tosan"))
        assertEquals("tiéng", type("tiseng"))
        assertEquals("tiếng", type("tisenge"))
        assertEquals("cười", type("cufoiw"))
        assertEquals("người", type("ngufoiw"))
        assertEquals("đường", type("ddufowng"))
        assertEquals("mèo", type("mefo"))

        // Explicit modern tone toggle (hoà, khoẻ, thuỷ)
        val modern = TelexEngine().apply { modernTonePlacement = true }
        "hoaf".forEach { modern.processChar(it) }
        assertEquals("hoà", modern.composingText)
        modern.reset()
        "khoer".forEach { modern.processChar(it) }
        assertEquals("khoẻ", modern.composingText)
        modern.reset()
        "thuyr".forEach { modern.processChar(it) }
        assertEquals("thuỷ", modern.composingText)
    }

    @Test
    fun stopsDiacriticsForNonVietnameseWordsByDefaultAndPreservesCase() {
        val nonViWords = listOf(
            "hello", "Hello", "HELLO", "code", "solar", "SolarBoard",
            "error", "sorry", "messenger", "fast", "from", "for", "fix", "file",
            "just", "java", "json", "zero", "zoom", "zalo", "start", "stop", "space", "sleep",
            "class", "click", "close", "github", "GitHub", "gitlab", "android",
            "kotlin", "love", "like", "time", "name", "home",
            "game", "email", "admin", "login", "debug", "update", "news", "view",
            "views", "main", "mail", "rain", "your", "point", "coin", "suit", "build",
            "auto", "audio", "load", "road", "goal", "saigon", "vietnam", "iphone", "youtube",
            "facebook", "tiktok", "telegram", "check"
        )
        val failures = mutableListOf<String>()
        for (w in nonViWords) {
            val actual = type(w)
            if (actual != w) {
                failures.add("'$w': actual='$actual'")
            }
        }
        assertTrue("Non-Vietnamese words were corrupted:\n${failures.joinToString("\n")}", failures.isEmpty())

        // Out-of-order Vietnamese with ua+coda+a still works
        assertEquals("tuấn", type("tuanas"))
        assertEquals("luận", type("luanaj"))
        assertEquals("xuân", type("xuana"))
        assertEquals("luật", type("luataj"))
    }

    @Test
    fun nonVietnameseGuardCanBeDisabledAndReEnablesOnNewWord() {
        // Guard ON (default) keeps "solar" raw, then after Space/reset Vietnamese works normally
        val composer = InputComposer(InputMode.VI_TELEX)
        assertTrue(composer.stopDiacriticsForNonVietnamese)
        "solar".forEach { composer.processTextKey(it.toString()) }
        assertEquals("solar", composer.composingText)
        assertEquals("solar ", composer.processSpace().commitText)
        "vieetj".forEach { composer.processTextKey(it.toString()) }
        assertEquals("việt", composer.composingText)

        // Backspace to empty clears bypass state
        composer.reset()
        "f".forEach { composer.processTextKey(it.toString()) }
        composer.processBackspace()
        "hoaf".forEach { composer.processTextKey(it.toString()) }
        assertEquals("hòa", composer.composingText)

        // Backspace inside a bypassed non-Vietnamese word stays bypassed
        composer.reset()
        "code".forEach { composer.processTextKey(it.toString()) }
        assertEquals("code", composer.composingText)
        composer.processBackspace()
        assertEquals("cod", composer.composingText)

        // Once accented, adding extra invalid letters stops new marks WITHOUT stripping old accents
        composer.reset()
        "dduowcjg".forEach { composer.processTextKey(it.toString()) }
        assertEquals("đượcg", composer.composingText)

        // restoreComposing respects validity
        val telex = TelexEngine()
        telex.restoreComposing("hello")
        assertEquals("hellos", telex.processChar('s'))
        telex.restoreComposing("â")
        assertEquals("ấ", telex.processChar('s'))

        // Guard OFF applies raw Telex unconditionally
        val rawTelex = TelexEngine().apply { stopDiacriticsForNonVietnamese = false }
        "work".forEach { rawTelex.processChar(it) }
        assertEquals("ửok", rawTelex.composingText)
        rawTelex.reset()
        "good".forEach { rawTelex.processChar(it) }
        assertEquals("gôd", rawTelex.composingText)
        rawTelex.reset()
        "fast".forEach { rawTelex.processChar(it) }
        assertEquals("fát", rawTelex.composingText)
    }

    @Test
    fun configDefaultsAndJsonCodecPersistNonVietnameseGuard() {
        assertTrue(TypingConfig().stopDiacriticsForNonVietnamese)

        // Legacy JSON missing the new field defaults cleanly to true with zero warnings
        val legacy = ConfigJsonCodec.decode("""{"schemaVersion":1,"typing":{"modernTonePlacement":true}}""")
        val legacyOk = legacy as ConfigParseResult.Success
        assertTrue(legacyOk.warnings.isEmpty())
        assertTrue(legacyOk.config.typing.stopDiacriticsForNonVietnamese)
        assertTrue(legacyOk.config.typing.modernTonePlacement)

        // Explicit false round-trips properly
        val disabled = KeyboardConfig(typing = TypingConfig(stopDiacriticsForNonVietnamese = false))
        val encoded = ConfigJsonCodec.encode(disabled, pretty = false)
        val decoded = ConfigJsonCodec.decode(encoded) as ConfigParseResult.Success
        assertFalse(decoded.config.typing.stopDiacriticsForNonVietnamese)
    }

    @Test
    fun stretchedVietnameseWordsPreserveExistingDiacritics() {
        val cases = listOf(
            "cosooooo" to "cóoooo",
            "cosoooooo" to "cóooooo",
            "COSOOOO" to "CÓOOO",
            "ddiiiii" to "điiiii",
            "nheseeeee" to "nhéeeee",
            "quasaaaa" to "quáaaa",
            "hafaaaa" to "hàaaa",
            "ddaxaaaa" to "đãaaa",
            "theeseeee" to "théeeee",
            "mefoooo" to "mèoooo",
            "ddafaaaa" to "đàaaa",
            "coosoooo" to "cóoooo",
            "rooifiii" to "rồiiii",
            "ddepjppp" to "đẹpppp",
            "suowngsgg" to "sướnggg",
            "lawmsmmm" to "lắmmmm",
            "buoonfnn" to "buồnnn",
            "chootstt" to "chốttt",
            "meetjtt" to "mệttt",
            "cowsoo" to "cớoo",
            "vowifii" to "vờiii",
            "dduwaaa" to "đưaaa",
            "dexeee" to "dẽee",
            "dduowcjg" to "đượcg",
            "dduowcjk" to "đượck",
            "pawboard" to "păboard"
        )
        val failures = mutableListOf<String>()
        for ((raw, expected) in cases) {
            val actual = type(raw)
            if (actual != expected) {
                failures.add("'$raw': expected='$expected' actual='$actual'")
            }
        }
        assertTrue("Stretched Vietnamese mismatch:\n${failures.joinToString("\n")}", failures.isEmpty())

        // Unaccented non-Vietnamese words still stay completely raw!
        assertEquals("hello", type("hello"))
        assertEquals("code", type("code"))
        assertEquals("solar", type("solar"))
        assertEquals("fast", type("fast"))
        assertEquals("error", type("error"))
        assertEquals("sorry", type("sorry"))
    }

    @Test
    fun deletingTypoImmediatelyReEnablesDiacriticsLikeLabanKey() {
        val e = TelexEngine()
        // "bal" (invalid coda 'l') -> ⌫ -> "ba" -> "nj" -> "bạn"
        "bal".forEach { e.processChar(it) }
        assertEquals("bal", e.composingText)
        e.backspace()
        "nj".forEach { e.processChar(it) }
        assertEquals("bạn", e.composingText)

        // "khog" (missing 'n') -> ⌫ -> "kho" -> "ngo" -> "không"
        e.reset()
        "khog".forEach { e.processChar(it) }
        assertEquals("khog", e.composingText)
        e.backspace()
        "ngo".forEach { e.processChar(it) }
        assertEquals("không", e.composingText)

        // "trog" -> ⌫ -> "ngf" -> "tròng"
        e.reset()
        "trog".forEach { e.processChar(it) }
        e.backspace()
        "ngf".forEach { e.processChar(it) }
        assertEquals("tròng", e.composingText)

        // "nguk" -> ⌫ -> "r" -> "ngủ"
        e.reset()
        "nguk".forEach { e.processChar(it) }
        e.backspace()
        e.processChar('r')
        assertEquals("ngủ", e.composingText)

        // "sinht" -> ⌫ -> "f" -> "sình"
        e.reset()
        "sinht".forEach { e.processChar(it) }
        e.backspace()
        e.processChar('f')
        assertEquals("sình", e.composingText)

        // Accented word + typo -> ⌫ -> tone change still works immediately!
        e.reset()
        "dduowcjg".forEach { e.processChar(it) }
        assertEquals("đượcg", e.composingText)
        e.backspace()
        assertEquals("được", e.composingText)
        e.processChar('s')
        assertEquals("đước", e.composingText)

        // Stretched word -> ⌫ back to valid syllable -> change tone works!
        e.reset()
        "cosooo".forEach { e.processChar(it) }
        assertEquals("cóoo", e.composingText)
        e.backspace()
        e.backspace()
        assertEquals("có", e.composingText)
        e.processChar('f')
        assertEquals("cò", e.composingText)

        // Backspacing out of "hello" down to "he" re-enables Telex ("hê")
        e.reset()
        "hello".forEach { e.processChar(it) }
        assertEquals("hello", e.composingText)
        repeat(3) { e.backspace() }
        assertEquals("he", e.composingText)
        e.processChar('e')
        assertEquals("hê", e.composingText)

        // Backspacing only 1 char in "code" -> "cod" stays bypassed ("code")
        e.reset()
        "code".forEach { e.processChar(it) }
        e.backspace()
        assertEquals("cod", e.composingText)
        e.processChar('e')
        assertEquals("code", e.composingText)
        repeat(2) { e.backspace() }
        assertEquals("co", e.composingText)
        e.processChar('s')
        assertEquals("có", e.composingText)

        // No stale rawBuffer leak after dd -> ⌫ -> d -> l
        e.reset()
        "dda".forEach { e.processChar(it) }
        e.backspace()
        e.processChar('d')
        assertEquals("dd", e.composingText)
        e.processChar('l')
        assertEquals("ddl", e.composingText)

        // Restoring committed "bạnp" -> ⌫ -> "s" -> "bán"
        e.restoreComposing("bạnp")
        e.backspace()
        assertEquals("bạn", e.composingText)
        e.processChar('s')
        assertEquals("bán", e.composingText)
    }
}
