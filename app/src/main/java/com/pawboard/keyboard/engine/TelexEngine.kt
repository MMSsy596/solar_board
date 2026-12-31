package com.pawboard.keyboard.engine

/**
 * Pure Kotlin Vietnamese Telex composer.
 * Handles vowel modifiers (aa, aw, ee, oo, ow, uw, dd), tones (s, f, r, x, j, z),
 * Vietnamese syllable tone placement, case preservation, and repeat-key undo.
 */
class TelexEngine {
    private val buffer = StringBuilder()

    val composingText: String
        get() = buffer.toString()

    val isComposing: Boolean
        get() = buffer.isNotEmpty()

    fun reset() {
        buffer.clear()
    }

    fun restoreComposing(text: String) {
        buffer.clear()
        buffer.append(text)
    }

    fun backspace(): Boolean {
        if (buffer.isEmpty()) return false
        buffer.deleteCharAt(buffer.length - 1)
        return true
    }

    fun processChar(rawChar: Char): String {
        val current = buffer.toString()
        val updated = applyTelex(current, rawChar)
        buffer.clear()
        buffer.append(updated)
        return updated
    }

    companion object {
        private val TONE_KEYS = mapOf(
            's' to 1, // sắc
            'f' to 2, // huyền
            'r' to 3, // hỏi
            'x' to 4, // ngã
            'j' to 5  // nặng
        )

        // Each base vowel maps to [none, sắc, huyền, hỏi, ngã, nặng]
        private val VOWEL_TABLE: Map<Char, String> = mapOf(
            'a' to "aáàảãạ",
            'ă' to "ăắằẳẵặ",
            'â' to "âấầẩẫậ",
            'e' to "eéèẻẽẹ",
            'ê' to "êếềểễệ",
            'i' to "iíìỉĩị",
            'o' to "oóòỏõọ",
            'ô' to "ôốồổỗộ",
            'ơ' to "ơớờởỡợ",
            'u' to "uúùủũụ",
            'ư' to "ưứừửữự",
            'y' to "yýỳỷỹỵ"
        )

        private val CHAR_TO_BASE_AND_TONE: Map<Char, Pair<Char, Int>> = buildMap {
            for ((base, variants) in VOWEL_TABLE) {
                variants.forEachIndexed { tone, ch ->
                    put(ch, base to tone)
                }
            }
        }

        private val CIRCUMFLEX_OR_BREVE = setOf('ă', 'â', 'ê', 'ô', 'ơ', 'ư')

        fun applyTelex(word: String, input: Char): String {
            if (word.isEmpty()) return input.toString()
            val lower = input.lowercaseChar()

            // dd -> đ, đ + d -> dd
            if (lower == 'd') {
                val dIdx = word.indexOfLast { it.lowercaseChar() == 'd' || it.lowercaseChar() == 'đ' }
                if (dIdx >= 0 && dIdx == word.length - 1) {
                    val ch = word[dIdx]
                    if (ch.lowercaseChar() == 'd') {
                        return word.substring(0, dIdx) + applyCase('đ', ch.isUpperCase())
                    }
                    if (ch.lowercaseChar() == 'đ') {
                        return word.substring(0, dIdx) + applyCase('d', ch.isUpperCase()) + input
                    }
                }
                return word + input
            }

            // Tone removal with 'z'
            if (lower == 'z') {
                val existingTone = findExistingTone(word)
                return if (existingTone != 0) {
                    setTone(word, 0)
                } else {
                    word + input
                }
            }

            // Tone keys: s, f, r, x, j
            val requestedTone = TONE_KEYS[lower]
            if (requestedTone != null && hasVowel(word)) {
                val existingTone = findExistingTone(word)
                return if (existingTone == requestedTone) {
                    // Undo tone and append literal key (e.g., "cá" + "s" -> "cas")
                    setTone(word, 0) + input
                } else {
                    val withTone = setTone(word, requestedTone)
                    if (withTone != word) withTone else word + input
                }
            }

            // Vowel modifiers: aa, ee, oo
            if (lower == 'a' || lower == 'e' || lower == 'o') {
                val targetBase = when (lower) {
                    'a' -> 'â'
                    'e' -> 'ê'
                    else -> 'ô'
                }
                val idx = findLastVowelOf(word, lower, targetBase)
                if (idx >= 0 && shouldAllowRepeatModifier(word, idx)) {
                    val (base, tone) = decompose(word[idx])
                    val isUpper = word[idx].isUpperCase()
                    return if (base == targetBase) {
                        // Undo modifier (e.g., "â" + "a" -> "aa")
                        val plain = compose(lower, tone, isUpper)
                        reapplyTone(word.substring(0, idx) + plain + word.substring(idx + 1) + input)
                    } else {
                        val mod = compose(targetBase, tone, isUpper)
                        reapplyTone(word.substring(0, idx) + mod + word.substring(idx + 1))
                    }
                }
                return word + input
            }

            // Horn/breve modifier: w (aw -> ă, ow -> ơ, uw -> ư, uow -> ươ, standalone w -> ư)
            if (lower == 'w') {
                val last = word.last()
                val lastLower = decompose(last).first
                if (lastLower == 'ă' || lastLower == 'ơ' || lastLower == 'ư') {
                    val undoBase = when (lastLower) {
                        'ă' -> 'a'
                        'ơ' -> 'o'
                        else -> 'u'
                    }
                    val (_, tone) = decompose(last)
                    return reapplyTone(
                        word.dropLast(1) + compose(undoBase, tone, last.isUpperCase()) + input
                    )
                }

                // Special "uo" -> "ươ" anywhere in the last vowel cluster
                val uoIdx = findLastUoCluster(word)
                if (uoIdx >= 0) {
                    val uCh = word[uoIdx]
                    val oCh = word[uoIdx + 1]
                    val (_, uTone) = decompose(uCh)
                    val (_, oTone) = decompose(oCh)
                    val newU = compose('ư', uTone, uCh.isUpperCase())
                    val newO = compose('ơ', oTone, oCh.isUpperCase())
                    val replaced = word.substring(0, uoIdx) + newU + newO + word.substring(uoIdx + 2)
                    return reapplyTone(replaced)
                }

                val targetIdx = findLastHornTarget(word)
                if (targetIdx >= 0) {
                    val ch = word[targetIdx]
                    val (base, tone) = decompose(ch)
                    val nextBase = when (base) {
                        'a' -> 'ă'
                        'o' -> 'ơ'
                        'u' -> 'ư'
                        else -> base
                    }
                    if (nextBase != base) {
                        val replaced = word.substring(0, targetIdx) +
                            compose(nextBase, tone, ch.isUpperCase()) +
                            word.substring(targetIdx + 1)
                        return reapplyTone(replaced)
                    }
                }

                // Standalone w -> ư (e.g. "w" -> "ư", "tw" -> "tư")
                if (word.all { !isVowel(it) } || lastLower == 'd' || lastLower == 't' || lastLower == 'n') {
                    return word + applyCase('ư', input.isUpperCase())
                }
                return word + input
            }

            return word + input
        }

        private fun shouldAllowRepeatModifier(word: String, idx: Int): Boolean {
            // Allow modifier if the vowel is near the end (handles "tieng" + "e" -> "tiêng", "ban" + "a" -> "bân")
            val trailingConsonants = word.substring(idx + 1)
            return trailingConsonants.all { !isVowel(it) }
        }

        private fun findLastVowelOf(word: String, plainBase: Char, modBase: Char): Int {
            for (i in word.length - 1 downTo 0) {
                val base = decompose(word[i]).first
                if (base == plainBase || base == modBase) return i
            }
            return -1
        }

        private fun findLastUoCluster(word: String): Int {
            for (i in word.length - 2 downTo 0) {
                val b1 = decompose(word[i]).first
                val b2 = decompose(word[i + 1]).first
                if ((b1 == 'u' || b1 == 'ư') && (b2 == 'o' || b2 == 'ơ')) {
                    if (b1 == 'u' || b2 == 'o') return i
                }
            }
            return -1
        }

        private fun findLastHornTarget(word: String): Int {
            for (i in word.length - 1 downTo 0) {
                val base = decompose(word[i]).first
                if (base == 'a' || base == 'o' || base == 'u') return i
            }
            return -1
        }

        private fun hasVowel(word: String): Boolean = word.any { isVowel(it) }

        private fun isVowel(ch: Char): Boolean = CHAR_TO_BASE_AND_TONE.containsKey(ch.lowercaseChar())

        private fun decompose(ch: Char): Pair<Char, Int> {
            return CHAR_TO_BASE_AND_TONE[ch.lowercaseChar()] ?: (ch.lowercaseChar() to 0)
        }

        private fun compose(base: Char, tone: Int, upper: Boolean): Char {
            val variants = VOWEL_TABLE[base] ?: return applyCase(base, upper)
            val safeTone = tone.coerceIn(0, 5)
            return applyCase(variants[safeTone], upper)
        }

        private fun applyCase(ch: Char, upper: Boolean): Char = if (upper) ch.uppercaseChar() else ch

        private fun findExistingTone(word: String): Int {
            for (ch in word) {
                val tone = decompose(ch).second
                if (tone != 0) return tone
            }
            return 0
        }

        private fun reapplyTone(word: String): String {
            val tone = findExistingTone(word)
            return if (tone == 0) word else setTone(word, tone)
        }

        private fun setTone(word: String, tone: Int): String {
            val vowelIndices = mutableListOf<Int>()
            val chars = word.toCharArray()
            for (i in chars.indices) {
                if (isVowel(chars[i])) {
                    val (base, _) = decompose(chars[i])
                    chars[i] = compose(base, 0, chars[i].isUpperCase())
                    vowelIndices.add(i)
                }
            }
            if (vowelIndices.isEmpty() || tone == 0) return String(chars)

            val targetIndex = chooseToneVowelIndex(String(chars), vowelIndices)
            val (base, _) = decompose(chars[targetIndex])
            chars[targetIndex] = compose(base, tone, chars[targetIndex].isUpperCase())
            return String(chars)
        }

        private fun chooseToneVowelIndex(cleanWord: String, vowelIndices: List<Int>): Int {
            if (vowelIndices.size == 1) return vowelIndices[0]

            // Handle "qu" and "gi" initial clusters where u/i acts as a glide
            val effective = vowelIndices.filter { idx ->
                val ch = cleanWord[idx].lowercaseChar()
                if (ch == 'u' && idx > 0 && cleanWord[idx - 1].lowercaseChar() == 'q') return@filter false
                if (ch == 'i' && idx > 0 && cleanWord[idx - 1].lowercaseChar() == 'g' && vowelIndices.size > 1) {
                    val nextIsVowel = idx + 1 < cleanWord.length && isVowel(cleanWord[idx + 1])
                    if (nextIsVowel) return@filter false
                }
                true
            }.ifEmpty { vowelIndices }

            if (effective.size == 1) return effective[0]

            // Priority 1: modified vowels (ă, â, ê, ô, ơ, ư); prefer the later one for "ươ"
            val modified = effective.filter { idx ->
                CIRCUMFLEX_OR_BREVE.contains(cleanWord[idx].lowercaseChar())
            }
            if (modified.isNotEmpty()) {
                return modified.last()
            }

            // Priority 2: 3-vowel cluster takes middle vowel
            if (effective.size >= 3) {
                return effective[1]
            }

            // Priority 3: 2-vowel cluster
            val hasTrailingConsonant = effective.last() < cleanWord.length - 1
            val pair = "${cleanWord[effective[0]].lowercaseChar()}${cleanWord[effective[1]].lowercaseChar()}"
            return when {
                pair == "oa" || pair == "oe" || pair == "uy" -> effective[1]
                hasTrailingConsonant -> effective[1]
                else -> effective[0]
            }
        }
    }
}
