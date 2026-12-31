package com.pawboard.keyboard.engine

import android.content.Context
import android.content.SharedPreferences
import android.text.InputType
import com.pawboard.keyboard.config.MinimalJson
import com.pawboard.keyboard.config.MinimalJson.Value
import java.util.Locale

data class UserLanguageSnapshot(
    val unigrams: Map<String, Int> = emptyMap(),
    val bigrams: Map<String, Map<String, Int>> = emptyMap(),
    val phrases: List<String> = emptyList(),
    val totalWordsLearned: Int = 0
)

/**
 * Lightweight on-device adaptive language model.
 * Learns the user's vocabulary (unigrams) and phrasing habits (bigrams) to power
 * prefix completion and next-word prediction. Fully exportable/importable.
 */
class UserLanguageModel(initial: UserLanguageSnapshot = UserLanguageSnapshot()) {
    private val unigrams = linkedMapOf<String, Int>()
    private val bigrams = linkedMapOf<String, LinkedHashMap<String, Int>>()
    private val phrases = ArrayDeque<String>()
    private var lastWord: String? = null
    var totalWordsLearned: Int = 0
        private set

    init {
        restore(initial)
    }

    fun restore(snapshot: UserLanguageSnapshot) {
        unigrams.clear()
        bigrams.clear()
        phrases.clear()
        totalWordsLearned = snapshot.totalWordsLearned.coerceAtLeast(0)
        snapshot.unigrams.entries
            .sortedByDescending { it.value }
            .take(MAX_UNIGRAMS)
            .forEach { (k, v) -> if (k.length in 1..32 && v > 0) unigrams[k] = v.coerceAtMost(50_000) }
        snapshot.bigrams.entries
            .take(MAX_BIGRAM_KEYS)
            .forEach { (prev, nexts) ->
                val map = LinkedHashMap<String, Int>()
                nexts.entries.sortedByDescending { it.value }.take(MAX_BIGRAM_TARGETS)
                    .forEach { (w, c) -> if (w.length in 1..32 && c > 0) map[w] = c.coerceAtMost(50_000) }
                if (map.isNotEmpty()) bigrams[prev] = map
            }
        snapshot.phrases.take(MAX_PHRASES).forEach { p ->
            val clean = p.trim()
            if (clean.length in 2..80) phrases.addLast(clean)
        }
    }

    fun snapshot(): UserLanguageSnapshot = UserLanguageSnapshot(
        unigrams = LinkedHashMap(unigrams),
        bigrams = bigrams.mapValues { LinkedHashMap(it.value) },
        phrases = phrases.toList(),
        totalWordsLearned = totalWordsLearned
    )

    fun reset() {
        unigrams.clear()
        bigrams.clear()
        phrases.clear()
        lastWord = null
        totalWordsLearned = 0
    }

    fun resetContext() {
        lastWord = null
    }

    fun learnWord(rawWord: String, enabled: Boolean = true) {
        if (!enabled) return
        val clean = normalize(rawWord) ?: return
        if (clean.length < 2 || clean.length > 32) return
        if (clean.all { it.isDigit() }) return

        unigrams[clean] = (unigrams[clean] ?: 0) + 1
        totalWordsLearned++

        val prev = lastWord
        if (prev != null && prev != clean) {
            val map = bigrams.getOrPut(prev) { LinkedHashMap() }
            map[clean] = (map[clean] ?: 0) + 1
            if (map.size > MAX_BIGRAM_TARGETS) {
                val dropKey = map.entries.minByOrNull { it.value }?.key
                if (dropKey != null) map.remove(dropKey)
            }
            if (bigrams.size > MAX_BIGRAM_KEYS) {
                val dropPrev = bigrams.keys.firstOrNull()
                if (dropPrev != null && dropPrev != prev) bigrams.remove(dropPrev)
            }
        }
        if (unigrams.size > MAX_UNIGRAMS) {
            val drop = unigrams.entries.minByOrNull { it.value }?.key
            if (drop != null && drop != clean) unigrams.remove(drop)
        }
        lastWord = clean
    }

    fun learnSentence(sentence: String, enabled: Boolean = true) {
        if (!enabled) return
        val trimmed = sentence.trim()
        if (trimmed.length in 4..80 && trimmed.contains(' ')) {
            phrases.remove(trimmed)
            phrases.addFirst(trimmed)
            while (phrases.size > MAX_PHRASES) phrases.removeLast()
        }
        lastWord = null
    }

    /**
     * Suggests completions when typing a prefix, or next-word predictions when prefix is empty.
     * Heavily weights user-learned words & transitions so suggestions reflect personal style.
     */
    fun suggestForPrefix(prefix: String, limit: Int = 6): List<String> {
        val raw = prefix.trim()
        if (raw.isEmpty()) return suggestNextWord(limit)
        val lower = raw.lowercase(Locale.getDefault())
        val isCapitalized = raw.first().isUpperCase()

        val scored = linkedMapOf<String, Int>()
        // 1. User learned bigram match (strongest signal!)
        val prev = lastWord
        if (prev != null) {
            bigrams[prev]?.forEach { (word, count) ->
                if (word.startsWith(lower) && word != lower) {
                    scored[word] = (scored[word] ?: 0) + count * 18 + 25
                }
            }
        }
        // 2. User learned unigrams
        unigrams.forEach { (word, count) ->
            if (word.startsWith(lower) && word != lower) {
                scored[word] = (scored[word] ?: 0) + count * 8 + 10
            }
        }
        // 3. Built-in everyday Vietnamese + English seeds (lower priority than learned style)
        SEED_WORDS.forEachIndexed { idx, word ->
            if (word.startsWith(lower) && word != lower && !scored.containsKey(word)) {
                scored[word] = maxOf(1, 6 - idx / 25)
            }
        }

        val results = mutableListOf(raw)
        scored.entries
            .sortedByDescending { it.value }
            .take((limit - 1).coerceAtLeast(0))
            .forEach { (w, _) ->
                results.add(if (isCapitalized) w.replaceFirstChar { it.uppercaseChar() } else w)
            }
        return results
    }

    fun suggestNextWord(limit: Int = 6): List<String> {
        val prev = lastWord ?: return emptyList()
        val scored = linkedMapOf<String, Int>()
        bigrams[prev]?.forEach { (word, count) ->
            scored[word] = count * 12 + 10
        }
        SEED_BIGRAMS[prev]?.forEachIndexed { idx, word ->
            scored[word] = (scored[word] ?: 0) + maxOf(1, 5 - idx)
        }
        return scored.entries.sortedByDescending { it.value }.take(limit).map { it.key }
    }

    fun wordCount(): Int = unigrams.size
    fun bigramCount(): Int = bigrams.values.sumOf { it.size }

    private fun normalize(raw: String): String? {
        val cleaned = raw.trim().trim { !it.isLetterOrDigit() && it != '\'' && it != '-' }
        if (cleaned.isEmpty()) return null
        return cleaned.lowercase(Locale.getDefault())
    }

    internal fun toJsonObject(): Value.Obj {
        val uObj = LinkedHashMap<String, Value>()
        unigrams.entries.sortedByDescending { it.value }.take(MAX_UNIGRAMS)
            .forEach { (k, v) -> uObj[k] = Value.Num(v.toDouble()) }

        val bObj = LinkedHashMap<String, Value>()
        bigrams.forEach { (prev, nexts) ->
            val inner = LinkedHashMap<String, Value>()
            nexts.forEach { (w, c) -> inner[w] = Value.Num(c.toDouble()) }
            bObj[prev] = Value.Obj(inner)
        }

        return Value.Obj(linkedMapOf(
            "totalWordsLearned" to Value.Num(totalWordsLearned.toDouble()),
            "unigrams" to Value.Obj(uObj),
            "bigrams" to Value.Obj(bObj),
            "phrases" to Value.Arr(phrases.map { Value.Str(it) })
        ))
    }

    companion object {
        private const val MAX_UNIGRAMS = 1500
        private const val MAX_BIGRAM_KEYS = 400
        private const val MAX_BIGRAM_TARGETS = 12
        private const val MAX_PHRASES = 80

        internal fun fromJsonObject(node: Value?): UserLanguageSnapshot {
            val obj = node as? Value.Obj ?: return UserLanguageSnapshot()
            val total = (obj.map["totalWordsLearned"] as? Value.Num)?.value?.toInt() ?: 0
            val uMap = linkedMapOf<String, Int>()
            (obj.map["unigrams"] as? Value.Obj)?.map?.forEach { (k, v) ->
                if (v is Value.Num && v.value > 0) uMap[k] = v.value.toInt()
            }
            val bMap = linkedMapOf<String, Map<String, Int>>()
            (obj.map["bigrams"] as? Value.Obj)?.map?.forEach { (prev, rawNexts) ->
                val inner = linkedMapOf<String, Int>()
                (rawNexts as? Value.Obj)?.map?.forEach { (w, c) ->
                    if (c is Value.Num && c.value > 0) inner[w] = c.value.toInt()
                }
                if (inner.isNotEmpty()) bMap[prev] = inner
            }
            val phraseList = (obj.map["phrases"] as? Value.Arr)?.items
                ?.mapNotNull { (it as? Value.Str)?.value }
                ?: emptyList()
            return UserLanguageSnapshot(uMap, bMap, phraseList, total)
        }

        fun isSensitiveInputType(inputType: Int): Boolean {
            val variation = inputType and InputType.TYPE_MASK_VARIATION
            val klass = inputType and InputType.TYPE_MASK_CLASS
            if (klass == InputType.TYPE_CLASS_NUMBER || klass == InputType.TYPE_CLASS_PHONE) return true
            if (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
                variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            ) return true
            return (inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0
        }

        private val SEED_WORDS = listOf(
            // Common Vietnamese
            "bạn", "mình", "tôi", "anh", "chị", "em", "không", "có", "được", "rồi", "đang", "sẽ",
            "hôm", "nay", "mai", "qua", "giờ", "làm", "gì", "đâu", "sao", "nào", "thế", "nhé", "nha",
            "ạ", "ơi", "với", "của", "cho", "là", "và", "mà", "nhưng", "vì", "nên", "nếu", "thì",
            "cảm", "ơn", "xin", "lỗi", "chào", "ngủ", "ngon", "ăn", "cơm", "chưa", "đi", "về", "nhà",
            "học", "chơi", "thích", "yêu", "nhớ", "vui", "buồn", "đẹp", "xinh", "dễ", "thương", "quá",
            "luôn", "lắm", "rất", "hơi", "chút", "bây", "tuần", "tháng", "năm", "sáng", "trưa", "tối",
            "bàn", "phím", "điện", "thoại", "nhắn", "tin", "gửi", "ảnh", "chụp", "màn", "hình",
            "okie", "haha", "hihi", "mèo", "cún",
            // Common English
            "hello", "thanks", "thank", "please", "sorry", "happy", "today", "tomorrow", "morning",
            "night", "good", "great", "cute", "nice", "love", "like", "know", "think", "really",
            "because", "before", "after", "about", "always", "friend", "please", "would", "could",
            "should", "what", "when", "where", "which", "with", "your", "have", "just", "very"
        )

        private val SEED_BIGRAMS = mapOf(
            "hôm" to listOf("nay", "qua", "trước"),
            "cảm" to listOf("ơn"),
            "xin" to listOf("lỗi", "chào"),
            "ngủ" to listOf("ngon"),
            "ăn" to listOf("cơm", "chưa", "gì"),
            "dễ" to listOf("thương", "làm", "dùng"),
            "bàn" to listOf("phím"),
            "chụp" to listOf("màn"),
            "màn" to listOf("hình"),
            "điện" to listOf("thoại"),
            "nhắn" to listOf("tin"),
            "bạn" to listOf("ơi", "khỏe", "đang", "có"),
            "mình" to listOf("đang", "đã", "không", "muốn", "thấy"),
            "làm" to listOf("gì", "sao", "được", "xong"),
            "không" to listOf("có", "biết", "được", "sao"),
            "bây" to listOf("giờ"),
            "chào" to listOf("bạn", "anh", "chị", "em"),
            "thank" to listOf("you"),
            "good" to listOf("morning", "night", "luck"),
            "how" to listOf("are", "about", "is"),
            "i" to listOf("am", "will", "want", "think", "love")
        )
    }
}

class UserLanguageRepository(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): UserLanguageModel {
        val raw = prefs.getString(KEY_MODEL_JSON, null) ?: return UserLanguageModel()
        return runCatching {
            val parsed = MinimalJson.parse(raw)
            UserLanguageModel(UserLanguageModel.fromJsonObject(parsed))
        }.getOrElse { UserLanguageModel() }
    }

    fun save(model: UserLanguageModel): Boolean {
        val json = MinimalJson.stringify(model.toJsonObject(), pretty = false)
        return prefs.edit().putString(KEY_MODEL_JSON, json).commit()
    }

    fun saveAsync(model: UserLanguageModel) {
        val json = MinimalJson.stringify(model.toJsonObject(), pretty = false)
        prefs.edit().putString(KEY_MODEL_JSON, json).apply()
    }

    companion object {
        private const val PREFS_NAME = "pawboard_user_lm"
        private const val KEY_MODEL_JSON = "lm_json"
    }
}
