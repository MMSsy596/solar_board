package com.pawboard.keyboard.translate

import com.pawboard.keyboard.config.MinimalJson
import com.pawboard.keyboard.config.MinimalJson.Value
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

enum class TranslateTarget(val code: String, val label: String) {
    VI("vi", "VI"),
    EN("en", "EN"),
    ZH("zh-CN", "中"),
    JA("ja", "日"),
    KO("ko", "한")
}

data class TranslationResult(
    val translatedText: String,
    val detectedSourceLang: String,
    val targetLang: String
)

/**
 * Lightweight HTTPS direct translator using Google's public gtx endpoint.
 * Zero API keys bundled; gracefully reports real network/offline errors without inventing output.
 */
object InlineTranslator {
    fun translate(text: String, target: TranslateTarget, sourceCode: String = "auto"): Result<TranslationResult> {
        val clean = text.trim()
        if (clean.isEmpty()) {
            return Result.failure(IllegalArgumentException("Chưa có chữ để dịch. Hãy gõ hoặc chọn đoạn văn trước!"))
        }
        if (clean.length > 600) {
            return Result.failure(IllegalArgumentException("Đoạn văn quá dài (tối đa 600 ký tự)."))
        }

        return runCatching {
            val q = URLEncoder.encode(clean, "UTF-8")
            val sl = URLEncoder.encode(sourceCode, "UTF-8")
            val tl = URLEncoder.encode(target.code, "UTF-8")
            val url = URL("https://translate.googleapis.com/translate_a/single?client=gtx&sl=$sl&tl=$tl&dt=t&q=$q")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 6_000
                readTimeout = 8_000
                requestMethod = "GET"
                useCaches = false
                setRequestProperty("User-Agent", "SolarBoard-Translate/1.0")
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    throw IllegalStateException("Dịch thất bại (HTTP $code).")
                }
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                parseGtxResponse(body, target.code).getOrThrow()
            } finally {
                conn.disconnect()
            }
        }
    }

    internal fun parseGtxResponse(rawJson: String, targetLang: String): Result<TranslationResult> {
        return runCatching {
            val root = MinimalJson.parse(rawJson) as? Value.Arr
                ?: throw IllegalArgumentException("Phản hồi dịch không hợp lệ.")
            val segments = root.items.firstOrNull() as? Value.Arr
                ?: throw IllegalArgumentException("Không có dữ liệu bản dịch.")
            val sb = StringBuilder()
            for (seg in segments.items) {
                val arr = seg as? Value.Arr ?: continue
                val piece = (arr.items.firstOrNull() as? Value.Str)?.value ?: continue
                sb.append(piece)
            }
            val translated = sb.toString().trim()
            if (translated.isEmpty()) {
                throw IllegalStateException("Không nhận được bản dịch.")
            }
            val detected = (root.items.getOrNull(2) as? Value.Str)?.value.orEmpty()
            TranslationResult(translated, detected, targetLang)
        }
    }
}
