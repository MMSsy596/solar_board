package com.pawboard.keyboard.engine

import com.pawboard.keyboard.config.InputMode
import com.pawboard.keyboard.data.TextShortcut
import com.pawboard.keyboard.data.TextShortcutCodec

/**
 * Unified input composer dispatching across VI Telex, EN QWERTY, ZH Pinyin,
 * JA Romaji, and KO Hangul 2-beolsik — enhanced with adaptive user style learning,
 * next-word predictions, and text shortcut expansion.
 */
class InputComposer(
    initialMode: InputMode = InputMode.VI_TELEX,
    val languageModel: UserLanguageModel = UserLanguageModel()
) {
    var mode: InputMode = initialMode
        private set

    var learningEnabled: Boolean = true
    var autoExpandShortcuts: Boolean = true
    var modernTonePlacement: Boolean
        get() = telex.modernTonePlacement
        set(value) { telex.modernTonePlacement = value }
    var stopDiacriticsForNonVietnamese: Boolean
        get() = telex.stopDiacriticsForNonVietnamese
        set(value) { telex.stopDiacriticsForNonVietnamese = value }
    var shortcuts: List<TextShortcut> = TextShortcutCodec.defaultShortcuts

    private val telex = TelexEngine()
    private val pinyin = PinyinEngine()
    private val japanese = JapaneseRomajiEngine()
    private val hangul = HangulEngine()
    private val englishWord = StringBuilder()
    private val sentenceBuffer = StringBuilder()

    data class OutputAction(
        val commitText: String = "",
        val composingText: String = "",
        val deleteSurrounding: Boolean = false,
        val candidates: List<String> = emptyList(),
        val previewLabel: String = ""
    )

    val composingText: String
        get() = when (mode) {
            InputMode.VI_TELEX -> telex.composingText
            InputMode.EN_QWERTY -> englishWord.toString()
            InputMode.ZH_PINYIN -> pinyin.composingText
            InputMode.JA_ROMAJI -> japanese.composingText
            InputMode.KO_HANGUL -> hangul.composingText
        }

    val isComposing: Boolean
        get() = when (mode) {
            InputMode.VI_TELEX -> telex.isComposing
            InputMode.EN_QWERTY -> englishWord.isNotEmpty()
            InputMode.ZH_PINYIN -> pinyin.isComposing
            InputMode.JA_ROMAJI -> japanese.isComposing
            InputMode.KO_HANGUL -> hangul.isComposing
        }

    fun switchMode(newMode: InputMode): OutputAction {
        if (newMode == mode) return currentSnapshot()
        val flushed = flush(learn = true)
        mode = newMode
        return OutputAction(commitText = flushed)
    }

    fun reset() {
        telex.reset()
        pinyin.reset()
        japanese.reset()
        hangul.reset()
        englishWord.clear()
        sentenceBuffer.clear()
        languageModel.resetContext()
    }

    /**
     * Re-opens an already committed Vietnamese word (e.g., after deleting the trailing space
     * in "â " -> "â") so tone/diacritic keys immediately modify it again.
     */
    fun restoreComposingWord(word: String): OutputAction {
        if (word.isEmpty() || mode != InputMode.VI_TELEX) return currentSnapshot()
        telex.restoreComposing(word)
        return currentSnapshot()
    }

    fun flush(learn: Boolean = false): String {
        val text = when (mode) {
            InputMode.VI_TELEX -> telex.composingText.also { telex.reset() }
            InputMode.EN_QWERTY -> englishWord.toString().also { englishWord.clear() }
            InputMode.ZH_PINYIN -> {
                val top = pinyin.candidates().firstOrNull() ?: pinyin.composingText
                pinyin.reset()
                top
            }
            InputMode.JA_ROMAJI -> {
                val top = japanese.candidates().firstOrNull() ?: japanese.composingText
                japanese.reset()
                top
            }
            InputMode.KO_HANGUL -> hangul.flush()
        }
        if (learn && text.isNotEmpty() && (mode == InputMode.VI_TELEX || mode == InputMode.EN_QWERTY)) {
            languageModel.learnWord(text, learningEnabled)
            if (sentenceBuffer.isNotEmpty()) sentenceBuffer.append(' ')
            sentenceBuffer.append(text)
        }
        return text
    }

    fun processTextKey(text: String): OutputAction {
        if (text.isEmpty()) return currentSnapshot()
        val ch = text[0]
        return when (mode) {
            InputMode.VI_TELEX -> {
                if (text.length == 1 && ch.isLetter()) {
                    val comp = telex.processChar(ch)
                    OutputAction(
                        composingText = comp,
                        candidates = buildSmartCandidates(comp),
                        previewLabel = comp
                    )
                } else {
                    val flushed = maybeExpandShortcut(flush(learn = true))
                    if (ch in ".!?") finishSentence()
                    OutputAction(
                        commitText = flushed + text,
                        candidates = if (ch == ',') languageModel.suggestNextWord(5) else emptyList()
                    )
                }
            }
            InputMode.EN_QWERTY -> {
                if (text.length == 1 && ch.isLetter()) {
                    englishWord.append(ch)
                    val word = englishWord.toString()
                    OutputAction(
                        composingText = word,
                        candidates = buildSmartCandidates(word),
                        previewLabel = word
                    )
                } else {
                    val flushed = maybeExpandShortcut(flush(learn = true))
                    if (ch in ".!?") finishSentence()
                    OutputAction(commitText = flushed + text)
                }
            }
            InputMode.ZH_PINYIN -> {
                if (text.length == 1 && (ch in 'a'..'z' || ch in 'A'..'Z' || (ch == '\'' && pinyin.isComposing))) {
                    val raw = pinyin.processChar(ch)
                    OutputAction(
                        composingText = raw,
                        candidates = pinyin.candidates(),
                        previewLabel = raw
                    )
                } else {
                    val flushed = flush(learn = false)
                    OutputAction(commitText = flushed + text)
                }
            }
            InputMode.JA_ROMAJI -> {
                if (text.length == 1 && (ch in 'a'..'z' || ch in 'A'..'Z' || ch == '-')) {
                    val hira = japanese.processChar(ch)
                    OutputAction(
                        composingText = hira,
                        candidates = japanese.candidates(),
                        previewLabel = japanese.rawText
                    )
                } else {
                    val flushed = flush(learn = false)
                    OutputAction(commitText = flushed + text)
                }
            }
            InputMode.KO_HANGUL -> {
                if (text.length == 1 && isHangulJamo(ch)) {
                    val step = hangul.processJamo(ch)
                    OutputAction(
                        commitText = step.committed,
                        composingText = step.composing,
                        candidates = if (step.composing.isNotEmpty()) {
                            HangulDictionary.suggestPrefix(step.composing, 6).ifEmpty { listOf(step.composing) }
                        } else emptyList(),
                        previewLabel = step.composing
                    )
                } else {
                    val flushed = flush(learn = false)
                    OutputAction(commitText = flushed + text)
                }
            }
        }
    }

    fun processSpace(): OutputAction {
        if (!isComposing) {
            return OutputAction(
                commitText = " ",
                candidates = nextWordSuggestions()
            )
        }
        return when (mode) {
            InputMode.ZH_PINYIN -> {
                val top = pinyin.candidates().firstOrNull() ?: pinyin.composingText
                pinyin.reset()
                OutputAction(commitText = top)
            }
            InputMode.JA_ROMAJI -> {
                val top = japanese.candidates().firstOrNull() ?: japanese.composingText
                japanese.reset()
                OutputAction(commitText = top)
            }
            else -> {
                val raw = flush(learn = false)
                val expanded = maybeExpandShortcut(raw)
                // Learn final expanded or typed word
                if (mode == InputMode.VI_TELEX || mode == InputMode.EN_QWERTY) {
                    if (expanded == raw) {
                        languageModel.learnWord(raw, learningEnabled)
                    } else {
                        expanded.split(' ').forEach { languageModel.learnWord(it, learningEnabled) }
                    }
                    if (sentenceBuffer.isNotEmpty()) sentenceBuffer.append(' ')
                    sentenceBuffer.append(expanded)
                }
                OutputAction(
                    commitText = "$expanded ",
                    candidates = nextWordSuggestions()
                )
            }
        }
    }

    fun processEnter(): OutputAction {
        val raw = flush(learn = false)
        val expanded = maybeExpandShortcut(raw)
        if (expanded.isNotEmpty() && (mode == InputMode.VI_TELEX || mode == InputMode.EN_QWERTY)) {
            if (expanded == raw) {
                languageModel.learnWord(raw, learningEnabled)
            }
            if (sentenceBuffer.isNotEmpty()) sentenceBuffer.append(' ')
            sentenceBuffer.append(expanded)
        }
        finishSentence()
        return OutputAction(commitText = expanded)
    }

    fun processBackspace(): OutputAction {
        val consumed = when (mode) {
            InputMode.VI_TELEX -> telex.backspace()
            InputMode.EN_QWERTY -> if (englishWord.isNotEmpty()) {
                englishWord.deleteCharAt(englishWord.length - 1)
                true
            } else false
            InputMode.ZH_PINYIN -> pinyin.backspace()
            InputMode.JA_ROMAJI -> japanese.backspace()
            InputMode.KO_HANGUL -> hangul.backspace()
        }
        return if (consumed) {
            currentSnapshot()
        } else {
            OutputAction(deleteSurrounding = true)
        }
    }

    fun selectCandidate(candidate: String): OutputAction {
        if (mode == InputMode.ZH_PINYIN) {
            val (committed, hasRemaining) = pinyin.selectCandidate(candidate)
            return if (hasRemaining) {
                OutputAction(
                    commitText = committed,
                    composingText = pinyin.composingText,
                    candidates = pinyin.candidates(),
                    previewLabel = pinyin.composingText
                )
            } else {
                OutputAction(
                    commitText = committed,
                    candidates = pinyin.nextWordSuggestions()
                )
            }
        }
        val wasComposing = isComposing
        // Clear buffers cleanly without double-learning
        telex.reset()
        pinyin.reset()
        japanese.reset()
        hangul.reset()
        englishWord.clear()

        if (mode == InputMode.VI_TELEX || mode == InputMode.EN_QWERTY) {
            val parts = candidate.split(' ').filter { it.isNotEmpty() }
            if (parts.isNotEmpty()) {
                parts.forEach { languageModel.learnWord(it, learningEnabled) }
            } else {
                languageModel.learnWord(candidate, learningEnabled)
            }
            if (sentenceBuffer.isNotEmpty()) sentenceBuffer.append(' ')
            sentenceBuffer.append(candidate)
            val suffix = " "
            return OutputAction(
                commitText = "$candidate$suffix",
                candidates = nextWordSuggestions()
            )
        }
        return OutputAction(commitText = candidate)
    }

    fun currentCandidates(): List<String> = when (mode) {
        InputMode.VI_TELEX -> if (telex.isComposing) buildSmartCandidates(telex.composingText) else nextWordSuggestions()
        InputMode.EN_QWERTY -> if (englishWord.isNotEmpty()) buildSmartCandidates(englishWord.toString()) else nextWordSuggestions()
        InputMode.ZH_PINYIN -> if (pinyin.isComposing) pinyin.candidates() else pinyin.nextWordSuggestions()
        InputMode.JA_ROMAJI -> japanese.candidates()
        InputMode.KO_HANGUL -> if (hangul.isComposing) listOf(hangul.composingText) else emptyList()
    }

    private fun buildSmartCandidates(word: String): List<String> {
        val list = linkedSetOf<String>()
        list.add(word)
        if (autoExpandShortcuts) {
            TextShortcutCodec.findExact(shortcuts, word)?.let { list.add(it.expansion) }
            TextShortcutCodec.findPrefixMatches(shortcuts, word, limit = 2).forEach { list.add(it.expansion) }
        }
        languageModel.suggestForPrefix(word, limit = 6).forEach { list.add(it) }
        return list.take(7)
    }

    private fun nextWordSuggestions(): List<String> {
        if (mode != InputMode.VI_TELEX && mode != InputMode.EN_QWERTY) return emptyList()
        return languageModel.suggestNextWord(5)
    }

    private fun maybeExpandShortcut(word: String): String {
        if (!autoExpandShortcuts || word.isEmpty()) return word
        if (mode != InputMode.VI_TELEX && mode != InputMode.EN_QWERTY) return word
        return TextShortcutCodec.findExact(shortcuts, word)?.expansion ?: word
    }

    private fun finishSentence() {
        if (sentenceBuffer.isNotEmpty()) {
            languageModel.learnSentence(sentenceBuffer.toString(), learningEnabled)
            sentenceBuffer.clear()
        }
    }

    private fun currentSnapshot(): OutputAction = OutputAction(
        composingText = composingText,
        candidates = currentCandidates(),
        previewLabel = if (mode == InputMode.JA_ROMAJI) japanese.rawText else composingText
    )

    private fun isHangulJamo(ch: Char): Boolean = ch in '\u3131'..'\u3163'
}
