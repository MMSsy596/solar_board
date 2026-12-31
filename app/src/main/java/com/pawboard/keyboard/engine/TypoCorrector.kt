package com.pawboard.keyboard.engine

import kotlin.math.abs

/**
 * Lightweight offline Vietnamese diacritic folder & QWERTY-aware typo corrector.
 * Runs in microseconds per keystroke with zero external dependencies.
 */
object TypoCorrector {
    private val VI_FOLD_MAP: Map<Char, Char> = buildMap {
        "áàảãạăắằẳẵặâấầẩẫậ".forEach { put(it, 'a') }
        "éèẻẽẹêếềểễệ".forEach { put(it, 'e') }
        "íìỉĩị".forEach { put(it, 'i') }
        "óòỏõọôốồổỗộơớờởỡợ".forEach { put(it, 'o') }
        "úùủũụưứừửữự".forEach { put(it, 'u') }
        "ýỳỷỹỵ".forEach { put(it, 'y') }
        put('đ', 'd')
    }

    private val QWERTY_NEIGHBORS: Map<Char, String> = mapOf(
        'q' to "wa",
        'w' to "qase",
        'e' to "wsdr",
        'r' to "edft",
        't' to "rfgy",
        'y' to "tghu",
        'u' to "yhji",
        'i' to "ujko",
        'o' to "iklp",
        'p' to "ol",
        'a' to "qwsz",
        's' to "qwedxza",
        'd' to "serfcx",
        'f' to "drtgvc",
        'g' to "ftyhbv",
        'h' to "gyujnb",
        'j' to "huikmn",
        'k' to "jiolm",
        'l' to "kop",
        'z' to "asx",
        'x' to "zsdc",
        'c' to "xdfv",
        'v' to "cfgb",
        'b' to "vghn",
        'n' to "bhjm",
        'm' to "njk"
    )

    fun foldVietnamese(word: String): String {
        if (word.isEmpty()) return word
        var changed = false
        val sb = StringBuilder(word.length)
        for (ch in word) {
            val lower = ch.lowercaseChar()
            val mapped = VI_FOLD_MAP[lower]
            if (mapped != null) {
                changed = true
                sb.append(mapped)
            } else {
                sb.append(lower)
            }
        }
        return if (changed) sb.toString() else word.lowercase()
    }

    fun isQwertyNeighbor(a: Char, b: Char): Boolean {
        val neighbors = QWERTY_NEIGHBORS[a.lowercaseChar()] ?: return false
        return b.lowercaseChar() in neighbors
    }

    /**
     * Computes a small typo cost between folded strings (lower = better match).
     * Returns null when the distance exceeds [maxCost].
     *
     * Handles:
     *  - Adjacent character transposition ("bna" -> "ban", "tahnk" -> "thank"): cost 0.45
     *  - QWERTY neighbor substitution ("nsy" -> "nay", "gelo" -> "hello"): cost 0.55
     *  - Single insertion / deletion ("helo" -> "hello", "thnks" -> "thanks"): cost 0.75
     *  - Generic single substitution: cost 1.0
     */
    fun typoCost(rawInputFolded: String, candidateFolded: String, maxCost: Float = 1.15f): Float? {
        val a = rawInputFolded
        val b = candidateFolded
        if (a == b) return 0f
        val la = a.length
        val lb = b.length
        if (la < 2 || lb < 2 || abs(la - lb) > 1) return null

        // Single-pass fast paths for length == length (most common typos!)
        if (la == lb) {
            val diffs = IntArray(3)
            var diffCount = 0
            for (i in 0 until la) {
                if (a[i] != b[i]) {
                    if (diffCount >= 2) return null
                    diffs[diffCount++] = i
                }
            }
            if (diffCount == 1) {
                val idx = diffs[0]
                val cost = if (isQwertyNeighbor(a[idx], b[idx])) 0.55f else 1.0f
                return if (cost <= maxCost) cost else null
            }
            if (diffCount == 2) {
                val i = diffs[0]
                val j = diffs[1]
                if (j == i + 1 && a[i] == b[j] && a[j] == b[i]) {
                    return if (0.45f <= maxCost) 0.45f else null
                }
                // Two adjacent/separate QWERTY slips allowed only for longer words (>= 5 chars)
                if (la >= 5 && isQwertyNeighbor(a[i], b[i]) && isQwertyNeighbor(a[j], b[j])) {
                    return if (1.10f <= maxCost) 1.10f else null
                }
            }
            return null
        }

        // Insertion / deletion (|la - lb| == 1)
        val shorter = if (la < lb) a else b
        val longer = if (la < lb) b else a
        var i = 0
        var j = 0
        var skipped = false
        while (i < shorter.length && j < longer.length) {
            if (shorter[i] == longer[j]) {
                i++
                j++
            } else if (!skipped) {
                skipped = true
                j++
            } else {
                return null
            }
        }
        return if (0.75f <= maxCost) 0.75f else null
    }
}
