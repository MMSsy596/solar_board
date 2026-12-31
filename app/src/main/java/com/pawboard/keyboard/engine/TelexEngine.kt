package com.pawboard.keyboard.engine

/**
 * Pure Kotlin Vietnamese Telex composer (UniKey/EVKey-style free-position Telex).
 * Handles:
 *  - Vowel modifiers: aa -> â, aw -> ă, ee -> ê, oo -> ô, ow -> ơ, uw -> ư, uo+w -> ươ
 *  - Standalone w -> ư (and ww -> w undo)
 *  - Free-position dd -> đ (e.g., dd -> đ, ddi -> đi, did -> đi, duongd -> đương) with undo (didd -> did)
 *  - Proper onset glide handling for "qu" (quơ, quý, quả) and "gi" (giờ, gì, giường)
 *  - Tones: s (sắc), f (huyền), r (hỏi), x (ngã), j (nặng), z (remove tone) + double-key undo
 *  - Standard modern Vietnamese tone placement + case preservation
 */
class TelexEngine {
    private val buffer = StringBuilder()
    private val rawBuffer = StringBuilder()
    private var lastWasStandaloneW: Boolean = false
    private var bypassActive: Boolean = false
    /**
     * Matches Laban Key & Gboard Vietnamese default:
     *  - false (default, "Kiểu cũ"): hòa, xóa, khỏe, thủy, tùy (and hoàn, hoặc, huỳnh with trailing consonant)
     *  - true ("Kiểu mới"): hoà, xoá, khoẻ, thuỷ, tuỳ
     */
    var modernTonePlacement: Boolean = false

    /**
     * When enabled (default: true), automatically stops adding Vietnamese diacritics/tones
     * and restores the exact raw letters as soon as the composing word ceases to match a
     * valid Vietnamese syllable prefix (e.g., "hello", "wifi", "code", "work", "solar", "fast").
     */
    var stopDiacriticsForNonVietnamese: Boolean = true

    val composingText: String
        get() = buffer.toString()

    val isComposing: Boolean
        get() = buffer.isNotEmpty()

    fun reset() {
        buffer.clear()
        rawBuffer.clear()
        lastWasStandaloneW = false
        bypassActive = false
    }

    fun restoreComposing(text: String) {
        buffer.clear()
        buffer.append(text)
        rawBuffer.clear()
        rawBuffer.append(text)
        lastWasStandaloneW = false
        bypassActive = stopDiacriticsForNonVietnamese && text.isNotEmpty() && !isValidVietnamesePrefix(text)
    }

    fun backspace(): Boolean {
        if (buffer.isEmpty()) return false
        buffer.deleteCharAt(buffer.length - 1)
        if (rawBuffer.isNotEmpty()) rawBuffer.deleteCharAt(rawBuffer.length - 1)
        lastWasStandaloneW = false
        if (buffer.isEmpty()) {
            rawBuffer.clear()
            bypassActive = false
        }
        return true
    }

    fun processChar(rawChar: Char): String {
        rawBuffer.append(rawChar)
        val rawNow = rawBuffer.toString()

        if (stopDiacriticsForNonVietnamese && bypassActive) {
            buffer.append(rawChar)
            return buffer.toString()
        }

        val current = buffer.toString()
        val lower = rawChar.lowercaseChar()
        val isStandaloneWUndo = lower == 'w' && lastWasStandaloneW && current.equals("ư", ignoreCase = true)
        val updated = if (isStandaloneWUndo) {
            lastWasStandaloneW = false
            applyCase('w', current[0].isUpperCase()).toString()
        } else {
            lastWasStandaloneW = current.isEmpty() && lower == 'w'
            applyTelex(current, rawChar, modernTonePlacement)
        }

        if (stopDiacriticsForNonVietnamese) {
            val wasExplicitUndo = isStandaloneWUndo || isExplicitTelexUndo(current, rawChar, updated)
            if (!wasExplicitUndo && !isValidVietnamesePrefix(updated)) {
                bypassActive = true
                // Preserve already-applied Vietnamese accents when stretching the last letter
                // (e.g., "cóooooo", "điiiiii", "nhéeeee", "quáaaaa", "mèoooo") instead of reverting
                // to raw Telex ("cosoooo", "ddiiiii", ...).
                val prevRawLower = if (rawNow.length >= 2) rawNow[rawNow.length - 2].lowercaseChar() else null
                val isStretchedVietnamese = current.isNotEmpty() &&
                    prevRawLower == lower &&
                    hasVietnameseDiacritic(current) &&
                    decompose(current.last()).first == lower
                if (isStretchedVietnamese) {
                    buffer.clear()
                    buffer.append(current)
                    buffer.append(rawChar)
                    return buffer.toString()
                }
                // Preserve literal blocked trailing 'w' (e.g., "chuwaw" -> "chưaw", "quw" -> "quw")
                // so a single Backspace restores the valid Vietnamese word before it.
                val keepLiteralW = lower == 'w' &&
                    updated.length == current.length + 1 &&
                    updated.startsWith(current) &&
                    updated.last().lowercaseChar() == 'w'
                buffer.clear()
                if (keepLiteralW) {
                    buffer.append(updated)
                    return updated
                }
                buffer.append(rawNow)
                return rawNow
            }
        }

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
        private val STANDALONE_W_CONSONANTS = setOf('b', 'c', 'd', 'đ', 'g', 'h', 'k', 'l', 'm', 'n', 'p', 'r', 's', 't', 'v', 'x')

        private val VALID_ONSETS = setOf(
            "", "b", "c", "ch", "d", "đ", "g", "gh", "gi", "h", "k", "kh", "l", "m", "n",
            "ng", "ngh", "nh", "p", "ph", "qu", "r", "s", "t", "th", "tr", "v", "x"
        )
        private val VALID_CONSONANT_PREFIXES = setOf(
            "q", "b", "c", "ch", "d", "đ", "g", "gh", "gi", "h", "k", "kh", "l", "m", "n",
            "ng", "ngh", "nh", "p", "ph", "qu", "r", "s", "t", "th", "tr", "v", "x"
        )
        private val VALID_CODA_SET = setOf("", "c", "ch", "m", "n", "ng", "nh", "p", "t")
        private val OPEN_OR_CLOSED_VOWELS = setOf(
            "a", "ă", "â", "e", "ê", "i", "o", "ô", "ơ", "u", "ư", "y",
            "ie", "iê", "ye", "yê",
            "oa", "oă", "oe",
            "ua", "uă", "uâ", "ue", "uê", "uo", "uô", "ưo", "ươ",
            "uy", "uye", "uyê"
        )
        private val OPEN_ONLY_VOWELS = setOf(
            "ai", "ao", "au", "ay", "âu", "ây",
            "eo", "êu",
            "ia", "iu",
            "oi", "ôi", "ơi",
            "ui",
            "ưa", "ưi", "ưu",
            "iêu", "yêu", "ieu", "yeu",
            "oai", "oao", "oay", "oeo",
            "uai", "uay", "uây", "uoi", "uôi", "uyu",
            "ưoi", "ươi", "ưou", "ươu"
        )

        /**
         * Returns true if [word] is a valid Vietnamese syllable or an in-progress
         * typing prefix of one (supporting out-of-order Telex like "tieeng", "thuowng",
         * "cana", "khongo", "vietej").
         */
        fun isValidVietnamesePrefix(word: String): Boolean {
            if (word.isEmpty()) return true
            val stripped = stripTonesLower(word)
            val firstVowelIdx = stripped.indexOfFirst { isVowel(it) }
            if (firstVowelIdx < 0) {
                return stripped in VALID_CONSONANT_PREFIXES
            }
            if (stripped.startsWith("qu")) {
                return stripped.length == 2 || matchesRhymePrefix(stripped.substring(2))
            }
            if (stripped.startsWith("gi")) {
                if (stripped.length == 2) return true
                if (matchesRhymePrefix(stripped.substring(2))) return true
                return matchesRhymePrefix(stripped.substring(1))
            }
            val onset = stripped.substring(0, firstVowelIdx)
            if (onset !in VALID_ONSETS) return false
            return matchesRhymePrefix(stripped.substring(firstVowelIdx))
        }

        private fun matchesRhymePrefix(rhyme: String): Boolean {
            if (rhyme.isEmpty()) return true
            var vowelEnd = 0
            while (vowelEnd < rhyme.length && isVowel(rhyme[vowelEnd])) {
                vowelEnd++
            }
            if (vowelEnd == 0) return false
            val vowels = rhyme.substring(0, vowelEnd)
            val coda = rhyme.substring(vowelEnd)
            if (coda !in VALID_CODA_SET) return false
            return vowels in OPEN_OR_CLOSED_VOWELS || (coda.isEmpty() && vowels in OPEN_ONLY_VOWELS)
        }

        private fun hasVietnameseDiacritic(word: String): Boolean {
            for (ch in word) {
                val lower = ch.lowercaseChar()
                if (lower == 'đ') return true
                val info = CHAR_TO_BASE_AND_TONE[lower]
                if (info != null && (info.second != 0 || info.first in CIRCUMFLEX_OR_BREVE)) {
                    return true
                }
            }
            return false
        }

        private fun stripTonesLower(word: String): String {
            val sb = StringBuilder(word.length)
            for (ch in word) {
                val lower = ch.lowercaseChar()
                val mapped = CHAR_TO_BASE_AND_TONE[lower]
                sb.append(mapped?.first ?: lower)
            }
            return sb.toString()
        }

        private fun isExplicitTelexUndo(prev: String, input: Char, updated: String): Boolean {
            if (prev.isEmpty()) return false
            val lower = input.lowercaseChar()
            // z tone removal (e.g., "bà" + "z" -> "ba")
            if (lower == 'z' && updated.length == prev.length && findExistingTone(prev) != 0 && findExistingTone(updated) == 0) {
                return true
            }
            if (updated.length != prev.length + 1 || updated.last().lowercaseChar() != lower) {
                return false
            }
            // Tone double-key undo (e.g., "cá" + "s" -> "cas")
            val requestedTone = TONE_KEYS[lower]
            if (requestedTone != null && findExistingTone(prev) == requestedTone && findExistingTone(updated) == 0) {
                return true
            }
            // dd -> d undo (e.g., "đi" + "d" -> "did", "đa" + "d" -> "dad")
            if (lower == 'd' && prev.any { it.lowercaseChar() == 'đ' } &&
                updated.count { it.lowercaseChar() == 'đ' } < prev.count { it.lowercaseChar() == 'đ' }
            ) {
                return true
            }
            // Circumflex undo (e.g., "â" + "a" -> "aa", "ê" + "e" -> "ee", "ô" + "o" -> "oo")
            if (lower == 'a' || lower == 'e' || lower == 'o') {
                val targetMod = when (lower) {
                    'a' -> 'â'
                    'e' -> 'ê'
                    else -> 'ô'
                }
                if (prev.count { decompose(it).first == targetMod } > updated.count { decompose(it).first == targetMod }) {
                    return true
                }
            }
            // Horn/breve undo (e.g., "ư" + "w" -> "uw", "thươ" + "w" -> "thuow")
            if (lower == 'w') {
                val prevHorn = prev.count { val b = decompose(it).first; b == 'ă' || b == 'ơ' || b == 'ư' }
                val nextHorn = updated.count { val b = decompose(it).first; b == 'ă' || b == 'ơ' || b == 'ư' }
                if (nextHorn < prevHorn) return true
            }
            return false
        }

        fun applyTelex(word: String, input: Char, modernTone: Boolean = false): String {
            val lower = input.lowercaseChar()

            // Leading standalone w -> ư (e.g., wf -> ừ, ws -> ứ, wng -> ưng, wocs -> ước)
            if (word.isEmpty()) {
                return if (lower == 'w') applyCase('ư', input.isUpperCase()).toString() else input.toString()
            }

            // Free-position dd -> đ and đ...d -> d...d (undo for English words like "did", "dad", "dead")
            if (lower == 'd') {
                val last = word.last()
                if (last.lowercaseChar() == 'd') {
                    return word.dropLast(1) + applyCase('đ', last.isUpperCase())
                }
                if (last.lowercaseChar() == 'đ') {
                    return word.dropLast(1) + applyCase('d', last.isUpperCase()) + input
                }
                // Free-position leading d/đ when syllable has no other d after index 0
                val first = word[0]
                val hasOtherD = word.substring(1).any { it.lowercaseChar() == 'd' || it.lowercaseChar() == 'đ' }
                if (!hasOtherD && hasVowel(word)) {
                    if (first.lowercaseChar() == 'd') {
                        return applyCase('đ', first.isUpperCase()) + word.substring(1)
                    }
                    if (first.lowercaseChar() == 'đ') {
                        return applyCase('d', first.isUpperCase()) + word.substring(1) + input
                    }
                }
                return word + input
            }

            // Tone removal with 'z'
            if (lower == 'z') {
                val existingTone = findExistingTone(word)
                return if (existingTone != 0) setTone(word, 0, modernTone) else word + input
            }

            // Tone keys: s, f, r, x, j
            val requestedTone = TONE_KEYS[lower]
            if (requestedTone != null && hasEffectiveVowel(word)) {
                val existingTone = findExistingTone(word)
                return if (existingTone == requestedTone) {
                    // Undo tone and append literal key (e.g., "cá" + "s" -> "cas")
                    setTone(word, 0, modernTone) + input
                } else {
                    val withTone = setTone(word, requestedTone, modernTone)
                    if (withTone != word) withTone else word + input
                }
            }

            // Vowel modifiers: aa -> â, ee -> ê, oo -> ô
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
                        val plain = compose(lower, tone, isUpper)
                        reapplyTone(autoHornUoCluster(word.substring(0, idx) + plain + word.substring(idx + 1) + input), modernTone)
                    } else {
                        val mod = compose(targetBase, tone, isUpper)
                        reapplyTone(autoHornUoCluster(word.substring(0, idx) + mod + word.substring(idx + 1)), modernTone)
                    }
                }
                return reapplyTone(autoHornUoCluster(word + input), modernTone)
            }

            // Horn/breve modifier: w (aw -> ă, ow -> ơ, uw -> ư, uo+w -> ươ, standalone w -> ư)
            if (lower == 'w') {
                // Undo full "ươ" cluster back to "uow"
                if (word.length >= 2) {
                    val c1 = word[word.length - 2]
                    val c2 = word[word.length - 1]
                    val (b1, t1) = decompose(c1)
                    val (b2, t2) = decompose(c2)
                    if (b1 == 'ư' && b2 == 'ơ') {
                        val restored = word.dropLast(2) +
                            compose('u', t1, c1.isUpperCase()) +
                            compose('o', t2, c2.isUpperCase()) + input
                        return reapplyTone(restored, modernTone)
                    }
                }

                // Undo single ă/ơ/ư immediately at end of word
                val last = word.last()
                val (lastBase, lastTone) = decompose(last)
                if (lastBase == 'ă' || lastBase == 'ơ' || lastBase == 'ư') {
                    val undoBase = when (lastBase) {
                        'ă' -> 'a'
                        'ơ' -> 'o'
                        else -> 'u'
                    }
                    val restored = word.dropLast(1) + compose(undoBase, lastTone, last.isUpperCase()) + input
                    return reapplyTone(restored, modernTone)
                }

                // Special "uo" -> "ươ" (skips "qu" glide so "quow" -> "quơ", NOT "qươ"!)
                val uoIdx = findLastUoCluster(word)
                if (uoIdx >= 0) {
                    val uCh = word[uoIdx]
                    val oCh = word[uoIdx + 1]
                    val (_, uTone) = decompose(uCh)
                    val (_, oTone) = decompose(oCh)
                    val newU = compose('ư', uTone, uCh.isUpperCase())
                    val newO = compose('ơ', oTone, oCh.isUpperCase())
                    val replaced = word.substring(0, uoIdx) + newU + newO + word.substring(uoIdx + 2)
                    return reapplyTone(replaced, modernTone)
                }

                // Single a/o/u -> ă/ơ/ư (skips 'u' inside "qu" onset!)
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
                        return reapplyTone(autoHornUoCluster(replaced), modernTone)
                    }
                }

                // Standalone w -> ư after consonant onset (e.g., nw -> nư, tw -> tư, chư, như, trừ)
                if (!hasEffectiveVowel(word) && last.lowercaseChar() in STANDALONE_W_CONSONANTS) {
                    return word + applyCase('ư', input.isUpperCase())
                }
                return word + input
            }

            // SMART TONE PLACEMENT (Laban Key / Gboard):
            // 1. Auto-upgrade "ưo" + coda/glide -> "ươ" (e.g., thuwong -> thương, dduwongf -> đường)
            // 2. Slide existing tone automatically to the exact vowel as new letters arrive (hòa -> hoàn)
            return reapplyTone(autoHornUoCluster(word + input), modernTone)
        }

        private fun autoHornUoCluster(word: String): String {
            if (word.length < 3) return word
            val chars = word.toCharArray()
            for (i in 0 until chars.size - 2) {
                if (isQuGlideU(word, i)) continue
                val (b1, _) = decompose(chars[i])
                val (b2, t2) = decompose(chars[i + 1])
                val next = chars[i + 2].lowercaseChar()
                if (b1 == 'ư' && b2 == 'o' && next in UOW_FOLLOWERS) {
                    chars[i + 1] = compose('ơ', t2, chars[i + 1].isUpperCase())
                }
            }
            return String(chars)
        }

        private val UOW_FOLLOWERS = setOf('c', 'n', 'p', 't', 'm', 'i', 'u')
        private val VALID_VI_CODAS = setOf("c", "ch", "m", "n", "ng", "nh", "p", "t")

        private fun isQuGlideU(word: String, idx: Int): Boolean {
            return idx > 0 &&
                decompose(word[idx]).first == 'u' &&
                word[idx - 1].lowercaseChar() == 'q'
        }

        private fun shouldAllowRepeatModifier(word: String, idx: Int): Boolean {
            val tail = word.substring(idx + 1).lowercase()
            return tail.isEmpty() || tail in VALID_VI_CODAS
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
                if (isQuGlideU(word, i)) continue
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
                if (isQuGlideU(word, i)) continue
                val base = decompose(word[i]).first
                // Avoid turning 'a' into impossible 'ă' after 'ư' (e.g., "chưa" + 'w')
                if (base == 'a' && i > 0 && decompose(word[i - 1]).first == 'ư') return -1
                if (base == 'a' || base == 'o' || base == 'u') return i
            }
            return -1
        }

        private fun hasVowel(word: String): Boolean = word.any { isVowel(it) }

        private fun hasEffectiveVowel(word: String): Boolean {
            for (i in word.indices) {
                if (isVowel(word[i]) && !isQuGlideU(word, i)) return true
            }
            return false
        }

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

        private fun reapplyTone(word: String, modernTone: Boolean): String {
            val tone = findExistingTone(word)
            return if (tone == 0) word else setTone(word, tone, modernTone)
        }

        private fun setTone(word: String, tone: Int, modernTone: Boolean): String {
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

            val targetIndex = chooseToneVowelIndex(String(chars), vowelIndices, modernTone)
            val (base, _) = decompose(chars[targetIndex])
            chars[targetIndex] = compose(base, tone, chars[targetIndex].isUpperCase())
            return String(chars)
        }

        private fun chooseToneVowelIndex(cleanWord: String, vowelIndices: List<Int>, modernTone: Boolean): Int {
            if (vowelIndices.size == 1) return vowelIndices[0]

            // Exclude "qu" and "gi" onset glides when followed by real vowels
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

            // Priority 2: 3-vowel cluster takes middle vowel (xoài, khoáy, ngoào, khuỷa, ngoẹo)
            if (effective.size >= 3) {
                return effective[1]
            }

            // Priority 3: 2-vowel cluster (matches Laban Key & Gboard!)
            //  - With trailing consonant: ALWAYS second vowel (hoàn, toàn, hoặc, huỳnh, tuýt)
            //  - Without trailing consonant:
            //      * traditional (default, Gboard & Laban Key): first vowel (hòa, xóa, khỏe, thủy, tùy)
            //      * modern: second vowel for oa/oe/uy (hoà, xoá, khoẻ, thuỷ, tuỳ)
            val hasTrailingConsonant = effective.last() < cleanWord.length - 1
            val pair = "${cleanWord[effective[0]].lowercaseChar()}${cleanWord[effective[1]].lowercaseChar()}"
            return when {
                hasTrailingConsonant -> effective[1]
                modernTone && (pair == "oa" || pair == "oe" || pair == "uy") -> effective[1]
                else -> effective[0]
            }
        }
    }
}
