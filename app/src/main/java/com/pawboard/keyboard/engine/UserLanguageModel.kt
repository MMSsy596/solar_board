package com.pawboard.keyboard.engine

import android.content.Context
import android.content.SharedPreferences
import android.text.InputType
import com.pawboard.keyboard.config.MinimalJson
import com.pawboard.keyboard.config.MinimalJson.Value
import java.util.Locale
import kotlin.math.abs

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
     * Suggests completions, diacritic-restored Vietnamese words ("khong" -> "không",
     * "duoc" -> "được"), and QWERTY/transposition typo fixes ("bna" -> "bạn", "gelo" -> "hello").
     * Always keeps the user's raw input as candidate #1 so nothing is hijacked silently.
     */
    fun suggestForPrefix(prefix: String, limit: Int = 6): List<String> {
        val raw = prefix.trim()
        if (raw.isEmpty()) return suggestNextWord(limit)
        val lower = raw.lowercase(Locale.getDefault())
        val folded = TypoCorrector.foldVietnamese(lower)
        val isCapitalized = raw.first().isUpperCase()
        val hasRawDiacritics = folded != lower

        val scored = linkedMapOf<String, Int>()
        val prev = lastWord

        fun addScore(word: String, bonus: Int) {
            if (word == lower) return
            val existing = scored[word] ?: 0
            if (bonus > existing || existing == 0) {
                scored[word] = existing + bonus
            }
        }

        // 1. User learned bigram match (strongest signal!)
        if (prev != null) {
            bigrams[prev]?.forEach { (word, count) ->
                val wf = TypoCorrector.foldVietnamese(word)
                when {
                    word.startsWith(lower) -> addScore(word, count * 20 + 45)
                    !hasRawDiacritics && wf == folded -> addScore(word, count * 20 + 42)
                    !hasRawDiacritics && wf.startsWith(folded) -> addScore(word, count * 14 + 30)
                }
            }
        }

        // 2. User learned unigrams (exact prefix + diacritic-folded match + typo fix!)
        unigrams.forEach { (word, count) ->
            val wf = TypoCorrector.foldVietnamese(word)
            when {
                word.startsWith(lower) -> addScore(word, count * 8 + 22)
                !hasRawDiacritics && wf == folded -> addScore(word, count * 8 + 28)
                !hasRawDiacritics && wf.startsWith(folded) -> addScore(word, count * 6 + 16)
                lower.length >= 2 -> {
                    val cost = TypoCorrector.typoCost(folded, wf)
                    if (cost != null) {
                        val typoBonus = ((1.2f - cost) * 18f).toInt() + count * 4
                        addScore(word, typoBonus)
                    }
                }
            }
        }

        // 3. Built-in everyday Vietnamese + English frequency dictionary
        //    (diacritic-restored exact matches rank ahead of generic completions!)
        SEED_EXACT_FOLDED[folded]?.forEachIndexed { idx, word ->
            if (word != lower) {
                val base = if (!hasRawDiacritics) 34 else 20
                addScore(word, maxOf(8, base - idx * 3))
            }
        }
        SEED_WORDS.forEachIndexed { idx, word ->
            if (word == lower || scored.containsKey(word)) return@forEachIndexed
            val wf = SEED_FOLDED[idx]
            val freqRank = maxOf(1, 10 - idx / 45)
            when {
                word.startsWith(lower) -> addScore(word, freqRank + 6)
                !hasRawDiacritics && wf.startsWith(folded) -> addScore(word, freqRank + 3)
            }
        }

        // 4. Typo fallback across built-in dictionary when few strong matches exist
        if (lower.length in 2..14 && scored.size < limit * 2) {
            val maxCost = if (lower.length <= 3) 0.60f else 1.15f
            SEED_WORDS.forEachIndexed { idx, word ->
                if (word == lower || scored.containsKey(word)) return@forEachIndexed
                val wf = SEED_FOLDED[idx]
                if (abs(wf.length - folded.length) > 1) return@forEachIndexed
                val cost = TypoCorrector.typoCost(folded, wf, maxCost)
                if (cost != null) {
                    val rank = ((1.25f - cost) * 16f).toInt() + maxOf(1, 6 - idx / 80)
                    addScore(word, rank)
                }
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
            // Core everyday Vietnamese (ordered roughly by daily chat frequency)
            "bạn", "mình", "anh", "em", "không", "có", "được", "rồi", "đang", "sẽ", "là", "và",
            "của", "cho", "với", "tôi", "chị", "nhà", "đi", "về", "làm", "gì", "đâu", "sao", "nào",
            "thế", "nhé", "nha", "ơi", "mà", "nhưng", "vì", "nên", "nếu", "thì", "đã", "chưa", "cũng",
            "nhiều", "ít", "hôm", "nay", "mai", "qua", "giờ", "bây", "lúc", "này", "kia", "đó", "đây",
            "yêu", "nhớ", "thích", "vui", "buồn", "đẹp", "xinh", "dễ", "thương", "ngoan", "giỏi", "khỏe",
            "ăn", "cơm", "uống", "nước", "ngủ", "ngon", "chào", "cảm", "ơn", "xin", "lỗi", "tạm", "biệt",
            "rất", "quá", "lắm", "luôn", "hơi", "chút", "tí", "nhanh", "chậm", "lâu", "mới", "cũ", "tốt",
            "xấu", "đúng", "sai", "hay", "dở", "khó", "thật", "thực", "tự", "nói", "chuyện", "nhắn", "tin",
            "gọi", "gặp", "chơi", "học", "nghe", "nhìn", "thấy", "biết", "hiểu", "nghĩ", "muốn", "cần",
            "phải", "nên", "thử", "chờ", "đợi", "lấy", "đưa", "cho", "gửi", "nhận", "mở", "đóng", "tắt",
            "bật", "xem", "đọc", "viết", "gõ", "xóa", "sửa", "tìm", "mua", "bán", "trả", "tiền", "tặng",
            "chúc", "mừng", "sinh", "nhật", "sáng", "trưa", "chiều", "tối", "đêm", "tuần", "tháng", "năm",
            "mùa", "mưa", "nắng", "gió", "lạnh", "nóng", "ấm", "mát", "mệt", "đau", "bận", "rảnh", "về",
            "người", "ta", "ai", "mọi", "tất", "cả", "một", "hai", "ba", "bốn", "năm", "sáu", "bảy",
            "tám", "chín", "mười", "trăm", "nghìn", "lần", "cái", "chiếc", "con", "bộ", "tấm", "bức",
            "cuộc", "đời", "ngày", "tình", "cậu", "tớ", "chúng", "bọn", "họ", "nó", "ông", "bà", "bố",
            "mẹ", "ba", "má", "vợ", "chồng", "bàn", "phím", "điện", "thoại", "máy", "tính", "ảnh", "chụp",
            "màn", "hình", "tiếng", "việt", "cập", "nhật", "bản", "phiên", "lỗi", "chậm", "mượt", "ổn",
            "hạnh", "phúc", "bình", "an", "may", "mắn", "cố", "gắng", "lên", "xuống", "trong", "ngoài",
            "trên", "dưới", "trước", "sau", "giữa", "bên", "cạnh", "gần", "xa", "đến", "tới", "ra", "vào",
            "lại", "nữa", "thêm", "bớt", "hết", "đầy", "vừa", "đủ", "thiếu", "quên", "chắc", "hình", "như",
            "đâu", "lẽ", "chỉ", "mỗi", "vẫn", "còn", "từng", "khi", "lúc", "nãy", "sớm", "muộn", "trễ",
            "liền", "ngay", "tới", "luôn", "thôi", "để", "giúp", "nhờ", "hỏi", "trả", "lời", "dậy", "nghỉ",
            "tắm", "đi", "chạy", "bước", "đứng", "ngồi", "nằm", "ôm", "hôn", "cười", "khóc", "giận", "dỗi",
            "sợ", "lo", "yên", "tâm", "thương", "quý", "trân", "trọng", "kỷ", "niệm", "thời", "gian", "việc",
            "học", "bài", "thi", "điểm", "sách", "nhạc", "phim", "trà", "sữa", "cà", "phê", "bánh", "mì",
            "phở", "bún", "lẩu", "gà", "bò", "cá", "rau", "trái", "cây", "hoa", "quà", "xe", "đường", "phố",
            "quán", "trường", "lớp", "công", "ty", "phòng", "giường", "áo", "quần", "giày", "mũ", "túi", "kính",
            "mèo", "cún", "chó", "bé", "cưng", "nhỏ", "lớn", "cao", "thấp", "gầy", "mập", "trắng", "đen",
            "đỏ", "xanh", "vàng", "hồng", "tím", "cam", "nâu", "xám", "sáng", "tối", "lạ", "quen", "rõ",
            "nhầm", "vậy", "đấy", "đấy", "chứ", "nhỉ", "ha", "hả", "à", "ừ", "ừm", "vâng", "dạ", "kệ",
            "đừng", "hãy", "cứ", "mang", "theo", "cùng", "riêng", "chung", "hôm", "nay", "thật", "sự",
            "okie", "haha", "hihi", "hehe", "iu",
            // Core everyday English
            "the", "you", "and", "that", "have", "for", "not", "with", "this", "but", "his", "from",
            "they", "say", "her", "she", "will", "one", "all", "would", "there", "their", "what", "about",
            "which", "when", "make", "can", "like", "time", "just", "know", "take", "people", "into",
            "year", "your", "good", "some", "could", "them", "see", "other", "than", "then", "now", "look",
            "only", "come", "its", "over", "think", "also", "back", "after", "use", "two", "how", "our",
            "work", "first", "well", "way", "even", "new", "want", "because", "any", "these", "give",
            "day", "most", "hello", "hey", "thanks", "thank", "please", "sorry", "happy", "today",
            "tomorrow", "morning", "night", "afternoon", "evening", "great", "cute", "nice", "love",
            "miss", "always", "never", "really", "very", "pretty", "sweet", "sleep", "home", "food",
            "wait", "sure", "okay", "yeah", "right", "wrong", "better", "best", "feel", "need", "call",
            "send", "photo", "text", "message", "friend", "family", "update", "version", "keyboard",
            "phone", "screen", "check", "later", "soon", "again", "maybe", "still", "already", "together"
        ).distinct()

        private val SEED_FOLDED: List<String> = SEED_WORDS.map { TypoCorrector.foldVietnamese(it) }

        private val SEED_EXACT_FOLDED: Map<String, List<String>> = buildMap<String, MutableList<String>> {
            SEED_WORDS.forEachIndexed { idx, word ->
                val f = SEED_FOLDED[idx]
                getOrPut(f) { mutableListOf() }.add(word)
            }
        }

        private val SEED_BIGRAMS = mapOf(
            "anh" to listOf("yêu", "ơi", "đang", "cũng", "nhớ", "biết"),
            "em" to listOf("ơi", "yêu", "đang", "có", "nhớ", "ngủ"),
            "mình" to listOf("đang", "đã", "không", "muốn", "thấy", "cũng"),
            "bạn" to listOf("ơi", "khỏe", "đang", "có", "muốn", "ăn"),
            "tôi" to listOf("đang", "muốn", "không", "nghĩ", "biết"),
            "hôm" to listOf("nay", "qua", "kia", "trước"),
            "ngày" to listOf("mai", "nào", "mới", "vui"),
            "cảm" to listOf("ơn"),
            "xin" to listOf("lỗi", "chào"),
            "ngủ" to listOf("ngon", "chưa", "sớm"),
            "ăn" to listOf("cơm", "chưa", "gì", "sáng"),
            "uống" to listOf("nước", "gì", "trà", "cà"),
            "dễ" to listOf("thương", "làm", "dùng", "hiểu"),
            "đang" to listOf("làm", "ở", "đi", "ăn", "nghĩ"),
            "đi" to listOf("chơi", "làm", "ăn", "ngủ", "về"),
            "về" to listOf("nhà", "rồi", "chưa", "sớm"),
            "chưa" to listOf("có", "biết", "xong", "về", "ăn"),
            "muốn" to listOf("đi", "ăn", "nói", "gặp", "ôm"),
            "cũng" to listOf("được", "vui", "nhớ", "muốn", "có"),
            "làm" to listOf("gì", "sao", "được", "xong", "việc"),
            "không" to listOf("có", "biết", "được", "sao", "phải"),
            "có" to listOf("thể", "gì", "không", "chuyện", "mới"),
            "sao" to listOf("vậy", "thế", "không", "rồi", "lại"),
            "nhớ" to listOf("em", "anh", "bạn", "nhà", "nhiều"),
            "yêu" to listOf("em", "anh", "nhiều", "thương"),
            "thích" to listOf("em", "anh", "lắm", "quá"),
            "chúc" to listOf("bạn", "em", "anh", "ngủ", "mừng"),
            "trà" to listOf("sữa"),
            "cà" to listOf("phê"),
            "bàn" to listOf("phím"),
            "chụp" to listOf("màn"),
            "màn" to listOf("hình"),
            "điện" to listOf("thoại"),
            "nhắn" to listOf("tin"),
            "tiếng" to listOf("việt"),
            "cập" to listOf("nhật"),
            "phiên" to listOf("bản"),
            "bây" to listOf("giờ"),
            "chào" to listOf("bạn", "anh", "chị", "em", "buổi"),
            "tối" to listOf("nay", "qua", "vui"),
            "sáng" to listOf("nay", "mai", "vui"),
            "thank" to listOf("you", "so"),
            "thanks" to listOf("for", "so", "a"),
            "good" to listOf("morning", "night", "luck", "job"),
            "happy" to listOf("day", "birthday", "to"),
            "how" to listOf("are", "about", "is"),
            "love" to listOf("you", "it", "this"),
            "miss" to listOf("you", "so"),
            "see" to listOf("you", "soon"),
            "i" to listOf("am", "will", "want", "think", "love", "miss")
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
