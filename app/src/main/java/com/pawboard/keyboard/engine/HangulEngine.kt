package com.pawboard.keyboard.engine

/**
 * Full algorithmic Korean Hangul 2-beolsik (Dubeolsik) composer.
 * Handles choseong, jungseong (incl. compound vowels), jongseong (incl. compound finals),
 * syllable carry-over (연음), and step-by-step jamo deletion on Backspace.
 */
class HangulEngine {
    private var cho: Int = -1
    private var jung: Int = -1
    private var jong: Int = 0 // 0 means no final consonant

    val composingText: String
        get() = when {
            cho >= 0 && jung >= 0 -> composeSyllable(cho, jung, jong).toString()
            cho >= 0 -> CHOSEONG[cho].toString()
            jung >= 0 -> JUNGSEONG[jung].toString()
            else -> ""
        }

    val isComposing: Boolean
        get() = cho >= 0 || jung >= 0

    data class KeyStep(
        val committed: String = "",
        val composing: String = ""
    )

    fun reset() {
        cho = -1
        jung = -1
        jong = 0
    }

    fun flush(): String {
        val text = composingText
        reset()
        return text
    }

    fun backspace(): Boolean {
        if (!isComposing) return false
        when {
            jong > 0 -> {
                val split = SPLIT_JONG[jong]
                jong = split?.first ?: 0
            }
            jung >= 0 -> {
                val split = SPLIT_JUNG[jung]
                jung = split ?: -1
            }
            cho >= 0 -> {
                cho = -1
            }
        }
        return true
    }

    fun processJamo(jamo: Char): KeyStep {
        val choIdx = CHOSEONG.indexOf(jamo)
        val jungIdx = JUNGSEONG.indexOf(jamo)

        if (choIdx >= 0) {
            return handleConsonant(jamo, choIdx)
        }
        if (jungIdx >= 0) {
            return handleVowel(jungIdx)
        }
        // Non-Hangul char: flush composing and commit directly
        val prev = flush()
        return KeyStep(committed = prev + jamo, composing = "")
    }

    private fun handleConsonant(jamo: Char, nextCho: Int): KeyStep {
        // Case 1: empty
        if (cho < 0 && jung < 0) {
            cho = nextCho
            return KeyStep(composing = composingText)
        }
        // Case 2: lone vowel waiting -> flush vowel and start new syllable
        if (cho < 0 && jung >= 0) {
            val prev = flush()
            cho = nextCho
            return KeyStep(committed = prev, composing = composingText)
        }
        // Case 3: lone consonant -> flush it and start new consonant
        if (cho >= 0 && jung < 0) {
            val prev = flush()
            cho = nextCho
            return KeyStep(committed = prev, composing = composingText)
        }
        // Case 4: syllable with no final consonant yet
        val nextJong = JONGSEONG.indexOf(jamo)
        if (jong == 0) {
            if (nextJong > 0) {
                jong = nextJong
                return KeyStep(composing = composingText)
            }
            // Some consonants (ㄸ, ㅃ, ㅉ) cannot be final
            val prev = flush()
            cho = nextCho
            return KeyStep(committed = prev, composing = composingText)
        }
        // Case 5: already has final consonant -> try compound final
        val combinedJong = COMBINE_JONG[jong to nextJong]
        if (nextJong > 0 && combinedJong != null) {
            jong = combinedJong
            return KeyStep(composing = composingText)
        }
        // Otherwise commit current syllable and start next with this consonant
        val prev = flush()
        cho = nextCho
        return KeyStep(committed = prev, composing = composingText)
    }

    private fun handleVowel(nextJung: Int): KeyStep {
        // Case 1: empty
        if (cho < 0 && jung < 0) {
            jung = nextJung
            return KeyStep(composing = composingText)
        }
        // Case 2: lone consonant -> combine into syllable
        if (cho >= 0 && jung < 0) {
            jung = nextJung
            return KeyStep(composing = composingText)
        }
        // Case 3: lone vowel -> try compound vowel
        if (cho < 0 && jung >= 0) {
            val combined = COMBINE_JUNG[jung to nextJung]
            if (combined != null) {
                jung = combined
                return KeyStep(composing = composingText)
            }
            val prev = flush()
            jung = nextJung
            return KeyStep(committed = prev, composing = composingText)
        }
        // Case 4: complete syllable without final -> try compound vowel
        if (jong == 0) {
            val combined = COMBINE_JUNG[jung to nextJung]
            if (combined != null) {
                jung = combined
                return KeyStep(composing = composingText)
            }
            val prev = flush()
            jung = nextJung
            return KeyStep(committed = prev, composing = composingText)
        }
        // Case 5: syllable WITH final consonant -> carry consonant to next syllable (연음)
        val split = SPLIT_JONG[jong]
        val committed: String
        val carriedCho: Int
        if (split != null) {
            committed = composeSyllable(cho, jung, split.first).toString()
            carriedCho = JONG_TO_CHO[split.second] ?: -1
        } else {
            committed = composeSyllable(cho, jung, 0).toString()
            carriedCho = JONG_TO_CHO[jong] ?: -1
        }
        cho = carriedCho
        jung = nextJung
        jong = 0
        return KeyStep(committed = committed, composing = composingText)
    }

    companion object {
        private const val HANGUL_BASE = 0xAC00

        // Standard Unicode order
        val CHOSEONG = charArrayOf(
            'ㄱ', 'ㄲ', 'ㄴ', 'ㄷ', 'ㄸ', 'ㄹ', 'ㅁ', 'ㅂ', 'ㅃ', 'ㅅ',
            'ㅆ', 'ㅇ', 'ㅈ', 'ㅉ', 'ㅊ', 'ㅋ', 'ㅌ', 'ㅍ', 'ㅎ'
        )
        val JUNGSEONG = charArrayOf(
            'ㅏ', 'ㅐ', 'ㅑ', 'ㅒ', 'ㅓ', 'ㅔ', 'ㅕ', 'ㅖ', 'ㅗ', 'ㅘ',
            'ㅙ', 'ㅚ', 'ㅛ', 'ㅜ', 'ㅝ', 'ㅞ', 'ㅟ', 'ㅠ', 'ㅡ', 'ㅢ', 'ㅣ'
        )
        val JONGSEONG = charArrayOf(
            '\u0000', 'ㄱ', 'ㄲ', 'ㄳ', 'ㄴ', 'ㄵ', 'ㄶ', 'ㄷ', 'ㄹ', 'ㄺ',
            'ㄻ', 'ㄼ', 'ㄽ', 'ㄾ', 'ㄿ', 'ㅀ', 'ㅁ', 'ㅂ', 'ㅄ', 'ㅅ',
            'ㅆ', 'ㅇ', 'ㅈ', 'ㅊ', 'ㅋ', 'ㅌ', 'ㅍ', 'ㅎ'
        )

        private val COMBINE_JUNG = mapOf(
            (8 to 0) to 9,   // ㅗ + ㅏ = ㅘ
            (8 to 1) to 10,  // ㅗ + ㅐ = ㅙ
            (8 to 20) to 11, // ㅗ + ㅣ = ㅚ
            (13 to 4) to 14, // ㅜ + ㅓ = ㅝ
            (13 to 5) to 15, // ㅜ + ㅔ = ㅞ
            (13 to 20) to 16,// ㅜ + ㅣ = ㅟ
            (18 to 20) to 19 // ㅡ + ㅣ = ㅢ
        )

        private val SPLIT_JUNG = mapOf(
            9 to 8, 10 to 8, 11 to 8,
            14 to 13, 15 to 13, 16 to 13,
            19 to 18
        )

        private val COMBINE_JONG = mapOf(
            (1 to 19) to 3,  // ㄱ+ㅅ=ㄳ
            (4 to 22) to 5,  // ㄴ+ㅈ=ㄵ
            (4 to 27) to 6,  // ㄴ+ㅎ=ㄶ
            (8 to 1) to 9,   // ㄹ+ㄱ=ㄺ
            (8 to 16) to 10, // ㄹ+ㅁ=ㄻ
            (8 to 17) to 11, // ㄹ+ㅂ=ㄼ
            (8 to 19) to 12, // ㄹ+ㅅ=ㄽ
            (8 to 25) to 13, // ㄹ+ㅌ=ㄾ
            (8 to 26) to 14, // ㄹ+ㅍ=ㄿ
            (8 to 27) to 15, // ㄹ+ㅎ=ㅀ
            (17 to 19) to 18 // ㅂ+ㅅ=ㅄ
        )

        private val SPLIT_JONG = mapOf(
            3 to (1 to 19),
            5 to (4 to 22),
            6 to (4 to 27),
            9 to (8 to 1),
            10 to (8 to 16),
            11 to (8 to 17),
            12 to (8 to 19),
            13 to (8 to 25),
            14 to (8 to 26),
            15 to (8 to 27),
            18 to (17 to 19)
        )

        private val JONG_TO_CHO: Map<Int, Int> = buildMap {
            for (i in 1 until JONGSEONG.size) {
                val idx = CHOSEONG.indexOf(JONGSEONG[i])
                if (idx >= 0) put(i, idx)
            }
        }

        private fun composeSyllable(cho: Int, jung: Int, jong: Int): Char {
            return (HANGUL_BASE + (cho * 21 + jung) * 28 + jong).toChar()
        }
    }
}
