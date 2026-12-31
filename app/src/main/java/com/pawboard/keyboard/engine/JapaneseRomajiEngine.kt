package com.pawboard.keyboard.engine

/**
 * Offline Japanese Romaji -> Hiragana / Katakana converter with
 * common everyday Kanji/phrase candidates shown in the toolbar strip.
 */
class JapaneseRomajiEngine {
    private val rawRomaji = StringBuilder()

    val rawText: String
        get() = rawRomaji.toString()

    val composingText: String
        get() = toHiragana(rawRomaji.toString())

    val isComposing: Boolean
        get() = rawRomaji.isNotEmpty()

    fun reset() {
        rawRomaji.clear()
    }

    fun backspace(): Boolean {
        if (rawRomaji.isEmpty()) return false
        rawRomaji.deleteCharAt(rawRomaji.length - 1)
        return true
    }

    fun processChar(ch: Char): String {
        rawRomaji.append(ch.lowercaseChar())
        return composingText
    }

    fun candidates(): List<String> {
        if (rawRomaji.isEmpty()) return emptyList()
        val hira = toHiraganaFinal(rawRomaji.toString())
        val kata = hiraganaToKatakana(hira)
        val out = linkedSetOf<String>()
        out.add(hira)
        COMMON_KANJI[hira]?.forEach { out.add(it) }
        extKanjiMap[hira]?.forEach { out.add(it) }
        if (kata != hira) out.add(kata)
        if (out.size < 8 && hira.length >= 2) {
            extKanjiMap.entries
                .asSequence()
                .filter { it.key.startsWith(hira) && it.key != hira }
                .take(4)
                .forEach { it.value.firstOrNull()?.let { k -> out.add(k) } }
        }
        return out.take(12)
    }

    companion object {
        @Volatile
        private var extKanjiMap: Map<String, List<String>> = emptyMap()

        fun installExternalDict(map: Map<String, List<String>>) {
            extKanjiMap = map
        }

        fun externalDictSize(): Int = extKanjiMap.size

        private val ROMAJI_MAP: Map<String, String> = mapOf(
            // Vowels
            "a" to "あ", "i" to "い", "u" to "う", "e" to "え", "o" to "お",
            // K
            "ka" to "か", "ki" to "き", "ku" to "く", "ke" to "け", "ko" to "こ",
            "kya" to "きゃ", "kyu" to "きゅ", "kyo" to "きょ",
            // G
            "ga" to "が", "gi" to "ぎ", "gu" to "ぐ", "ge" to "げ", "go" to "ご",
            "gya" to "ぎゃ", "gyu" to "ぎゅ", "gyo" to "ぎょ",
            // S
            "sa" to "さ", "shi" to "し", "si" to "し", "su" to "す", "se" to "せ", "so" to "そ",
            "sha" to "しゃ", "sya" to "しゃ", "shu" to "しゅ", "syu" to "しゅ", "sho" to "しょ", "syo" to "しょ",
            // Z / J
            "za" to "ざ", "ji" to "じ", "zi" to "じ", "zu" to "ず", "ze" to "ぜ", "zo" to "ぞ",
            "ja" to "じゃ", "jya" to "じゃ", "ju" to "じゅ", "jyu" to "じゅ", "jo" to "じょ", "jyo" to "じょ",
            // T
            "ta" to "た", "chi" to "ち", "ti" to "ち", "tsu" to "つ", "tu" to "つ", "te" to "て", "to" to "と",
            "cha" to "ちゃ", "tya" to "ちゃ", "chu" to "ちゅ", "tyu" to "ちゅ", "cho" to "ちょ", "tyo" to "ちょ",
            // D
            "da" to "だ", "di" to "ぢ", "du" to "づ", "de" to "で", "do" to "ど",
            "dya" to "ぢゃ", "dyu" to "ぢゅ", "dyo" to "ぢょ",
            // N
            "na" to "な", "ni" to "に", "nu" to "ぬ", "ne" to "ね", "no" to "の",
            "nya" to "にゃ", "nyu" to "にゅ", "nyo" to "にょ",
            // H / F
            "ha" to "は", "hi" to "ひ", "fu" to "ふ", "hu" to "ふ", "he" to "へ", "ho" to "ほ",
            "hya" to "ひゃ", "hyu" to "ひゅ", "hyo" to "ひょ",
            "fa" to "ふぁ", "fi" to "ふぃ", "fe" to "ふぇ", "fo" to "ふぉ",
            // B
            "ba" to "ば", "bi" to "び", "bu" to "ぶ", "be" to "べ", "bo" to "ぼ",
            "bya" to "びゃ", "byu" to "びゅ", "byo" to "びょ",
            // P
            "pa" to "ぱ", "pi" to "ぴ", "pu" to "ぷ", "pe" to "ぺ", "po" to "ぽ",
            "pya" to "ぴゃ", "pyu" to "ぴゅ", "pyo" to "ぴょ",
            // M
            "ma" to "ま", "mi" to "み", "mu" to "む", "me" to "め", "mo" to "も",
            "mya" to "みゃ", "myu" to "みゅ", "myo" to "みょ",
            // Y
            "ya" to "や", "yu" to "ゆ", "yo" to "よ",
            // R
            "ra" to "ら", "ri" to "り", "ru" to "る", "re" to "れ", "ro" to "ろ",
            "rya" to "りゃ", "ryu" to "りゅ", "ryo" to "りょ",
            // W
            "wa" to "わ", "wo" to "を",
            // N special
            "nn" to "ん", "xn" to "ん",
            // Punctuation
            "-" to "ー"
        )

        private val COMMON_KANJI: Map<String, List<String>> = mapOf(
            "こんにちは" to listOf("今日は"),
            "こんばんは" to listOf("今晩は"),
            "ありがとう" to listOf("有難う", "ありがとうございます"),
            "おはよう" to listOf("お早う", "おはようございます"),
            "さようなら" to listOf("左様なら"),
            "すみません" to listOf("済みません"),
            "わたし" to listOf("私"),
            "あなた" to listOf("貴方"),
            "ねこ" to listOf("猫", "🐱"),
            "いぬ" to listOf("犬", "🐶"),
            "すき" to listOf("好き", "❤"),
            "かわいい" to listOf("可愛い", "かわいい！"),
            "きょう" to listOf("今日"),
            "あした" to listOf("明日"),
            "きのう" to listOf("昨日"),
            "にほん" to listOf("日本"),
            "にほんご" to listOf("日本語"),
            "えいご" to listOf("英語"),
            "ちゅうごく" to listOf("中国"),
            "かんこく" to listOf("韓国"),
            "ベトナム" to listOf("越"),
            "みず" to listOf("水"),
            "たべる" to listOf("食べる"),
            "のむ" to listOf("飲む"),
            "いく" to listOf("行く"),
            "くる" to listOf("来る"),
            "みる" to listOf("見る"),
            "きく" to listOf("聞く"),
            "いう" to listOf("言う"),
            "する" to listOf("為る"),
            "いい" to listOf("良い"),
            "ひと" to listOf("人"),
            "ともだち" to listOf("友達"),
            "いえ" to listOf("家"),
            "でんわ" to listOf("電話"),
            "しごと" to listOf("仕事"),
            "がっこう" to listOf("学校"),
            "じかん" to listOf("時間"),
            "おかね" to listOf("お金"),
            "あめ" to listOf("雨"),
            "ゆき" to listOf("雪"),
            "はな" to listOf("花"),
            "そら" to listOf("空"),
            "うみ" to listOf("海"),
            "やま" to listOf("山"),
            "はい" to listOf("はい！"),
            "いいえ" to listOf("いいえ"),
            "ごめん" to listOf("ごめんね", "ごめんなさい"),
            "おやすみ" to listOf("お休み", "おやすみなさい")
        )

        fun toHiragana(input: String): String {
            val s = input.lowercase()
            val out = StringBuilder()
            var i = 0
            while (i < s.length) {
                // Double consonant -> sokuon っ (except n)
                if (i + 1 < s.length && s[i] == s[i + 1] && s[i] in "kstcpgdbzjfhmyrw") {
                    out.append('っ')
                    i++
                    continue
                }
                // Handle "n" before "na/ni/nu/ne/no/nya/nyu/nyo" so "konnichiha" -> "こんにちは"
                if (s[i] == 'n' && i + 2 < s.length && s[i + 1] == 'n' && s[i + 2] in "aiueoy") {
                    out.append('ん')
                    i++
                    continue
                }
                // Try 3, 2, then 1 char match
                val m3 = if (i + 3 <= s.length) ROMAJI_MAP[s.substring(i, i + 3)] else null
                if (m3 != null) {
                    out.append(m3)
                    i += 3
                    continue
                }
                val m2 = if (i + 2 <= s.length) ROMAJI_MAP[s.substring(i, i + 2)] else null
                if (m2 != null) {
                    out.append(m2)
                    i += 2
                    continue
                }
                val m1 = ROMAJI_MAP[s.substring(i, i + 1)]
                if (m1 != null) {
                    out.append(m1)
                    i++
                    continue
                }
                // Standalone 'n' followed by consonant (not vowel/y) becomes ん
                if (s[i] == 'n' && i + 1 < s.length && s[i + 1] !in "aiueoyn") {
                    out.append('ん')
                    i++
                    continue
                }
                out.append(s[i])
                i++
            }
            return out.toString()
        }

        /**
         * Finalizes trailing single 'n' to 'ん' when committing or showing candidates
         * (e.g., "shashin" -> "しゃしん", "nihon" -> "にほん").
         */
        fun toHiraganaFinal(input: String): String {
            val hira = toHiragana(input)
            return if (hira.endsWith("n")) hira.dropLast(1) + "ん" else hira
        }

        fun hiraganaToKatakana(text: String): String {
            val out = StringBuilder(text.length)
            for (ch in text) {
                if (ch in '\u3041'..'\u3096') {
                    out.append((ch.code + 0x60).toChar())
                } else {
                    out.append(ch)
                }
            }
            return out.toString()
        }
    }
}
