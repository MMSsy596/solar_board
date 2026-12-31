package com.pawboard.keyboard.data

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import com.pawboard.keyboard.config.MinimalJson
import com.pawboard.keyboard.config.MinimalJson.Value
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class MediaItem(
    val id: String,
    val label: String,
    val fileName: String,
    val mimeType: String,
    val isBuiltIn: Boolean
)

/**
 * Manages Emoji categories, Kaomoji, 24 built-in Love & Everyday PawBoard Stickers,
 * 12 built-in animated GIF89a files (unpacked from assets/gifs/), and custom imported media.
 */
class MediaLibrary(private val context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun stickerDir(): File = File(context.applicationContext.filesDir, "stickers").apply { if (!exists()) mkdirs() }
    fun gifDir(): File = File(context.applicationContext.filesDir, "gifs").apply { if (!exists()) mkdirs() }

    fun getMediaFile(item: MediaItem): File? {
        val dir = if (item.mimeType == "image/gif") gifDir() else stickerDir()
        if (item.fileName.contains('/') || item.fileName.contains('\\') || item.fileName.contains("..")) return null
        val f = File(dir, item.fileName)
        return f.takeIf { it.exists() && it.isFile }
    }

    // --- Recent Emoji ---
    fun getRecentEmojis(): List<String> {
        val raw = prefs.getString(KEY_RECENT_EMOJI, null) ?: return DEFAULT_RECENT_EMOJI
        return runCatching {
            val arr = MinimalJson.parse(raw) as? Value.Arr ?: return DEFAULT_RECENT_EMOJI
            arr.items.mapNotNull { (it as? Value.Str)?.value }.ifEmpty { DEFAULT_RECENT_EMOJI }
        }.getOrElse { DEFAULT_RECENT_EMOJI }
    }

    fun recordEmoji(emoji: String) {
        val list = getRecentEmojis().toMutableList()
        list.remove(emoji)
        list.add(0, emoji)
        val trimmed = list.take(24)
        val json = MinimalJson.stringify(Value.Arr(trimmed.map { Value.Str(it) }), pretty = false)
        prefs.edit().putString(KEY_RECENT_EMOJI, json).apply()
    }

    // --- Built-in (24 Love & Everyday) + Custom Stickers ---
    fun listStickers(): List<MediaItem> {
        ensureBuiltInStickers()
        val builtIn = BUILT_IN_STICKERS.map { seed ->
            MediaItem(seed.id, seed.caption, "builtin_v2_${seed.id}.png", "image/png", isBuiltIn = true)
        }
        val custom = loadCustomList(KEY_CUSTOM_STICKERS, "image/png")
        return custom + builtIn
    }

    // --- Built-in (12 animated Love & Everyday GIFs) + Custom GIFs ---
    fun listGifs(): List<MediaItem> {
        ensureBuiltInGifs()
        val custom = loadCustomList(KEY_CUSTOM_GIFS, "image/gif")
        val builtIn = BUILT_IN_GIFS.mapNotNull { (fileName, label) ->
            val f = File(gifDir(), fileName)
            if (f.exists()) MediaItem("gif_$fileName", label, fileName, "image/gif", isBuiltIn = true) else null
        }
        return custom + builtIn
    }

    private fun ensureBuiltInGifs() {
        val dir = gifDir()
        val assets = context.applicationContext.assets
        for ((fileName, _) in BUILT_IN_GIFS) {
            val target = File(dir, fileName)
            if (target.exists() && target.length() > 100) continue
            runCatching {
                assets.open("gifs/$fileName").use { input ->
                    FileOutputStream(target).use { output ->
                        input.copyTo(output)
                    }
                }
            }
        }
    }

    fun importCustomSticker(uri: Uri, label: String = "Sticker"): MediaItem? {
        return runCatching {
            val resolver = context.applicationContext.contentResolver
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
            if (opts.outWidth <= 0 || opts.outHeight <= 0) return null
            var sample = 1
            val maxDim = maxOf(opts.outWidth, opts.outHeight)
            while (maxDim / sample > 512) sample *= 2
            val decoded = resolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: return null

            val fileName = "st_${UUID.randomUUID()}.png"
            val target = File(stickerDir(), fileName)
            FileOutputStream(target).use { decoded.compress(Bitmap.CompressFormat.PNG, 95, it) }
            decoded.recycle()

            val item = MediaItem(UUID.randomUUID().toString(), label, fileName, "image/png", isBuiltIn = false)
            val next = (listOf(item) + loadCustomList(KEY_CUSTOM_STICKERS, "image/png")).take(MAX_CUSTOM_ITEMS)
            saveCustomList(KEY_CUSTOM_STICKERS, next)
            item
        }.getOrNull()
    }

    fun importCustomGif(uri: Uri, label: String = "GIF"): MediaItem? {
        return runCatching {
            val resolver = context.applicationContext.contentResolver
            val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
            if (bytes.size < 6 || bytes.size > 12 * 1024 * 1024) return null
            val header = String(bytes, 0, 6, Charsets.US_ASCII)
            if (header != "GIF87a" && header != "GIF89a") return null

            val fileName = "gif_${UUID.randomUUID()}.gif"
            val target = File(gifDir(), fileName)
            FileOutputStream(target).use { it.write(bytes) }

            val item = MediaItem(UUID.randomUUID().toString(), label, fileName, "image/gif", isBuiltIn = false)
            val next = (listOf(item) + loadCustomList(KEY_CUSTOM_GIFS, "image/gif")).take(MAX_CUSTOM_ITEMS)
            saveCustomList(KEY_CUSTOM_GIFS, next)
            item
        }.getOrNull()
    }

    fun deleteCustomMedia(item: MediaItem) {
        if (item.isBuiltIn) return
        getMediaFile(item)?.delete()
        val key = if (item.mimeType == "image/gif") KEY_CUSTOM_GIFS else KEY_CUSTOM_STICKERS
        val filtered = loadCustomList(key, item.mimeType).filterNot { it.id == item.id }
        saveCustomList(key, filtered)
    }

    private fun loadCustomList(key: String, defaultMime: String): List<MediaItem> {
        val raw = prefs.getString(key, null) ?: return emptyList()
        return runCatching {
            val arr = MinimalJson.parse(raw) as? Value.Arr ?: return emptyList()
            val dir = if (defaultMime == "image/gif") gifDir() else stickerDir()
            arr.items.mapNotNull { entry ->
                val obj = entry as? Value.Obj ?: return@mapNotNull null
                val id = (obj.map["id"] as? Value.Str)?.value ?: return@mapNotNull null
                val label = (obj.map["label"] as? Value.Str)?.value ?: "Sticker"
                val fn = (obj.map["fileName"] as? Value.Str)?.value ?: return@mapNotNull null
                val mime = (obj.map["mime"] as? Value.Str)?.value ?: defaultMime
                if (File(dir, fn).exists()) MediaItem(id, label, fn, mime, false) else null
            }
        }.getOrElse { emptyList() }
    }

    private fun saveCustomList(key: String, items: List<MediaItem>) {
        val arr = Value.Arr(items.map {
            Value.Obj(linkedMapOf(
                "id" to Value.Str(it.id),
                "label" to Value.Str(it.label),
                "fileName" to Value.Str(it.fileName),
                "mime" to Value.Str(it.mimeType)
            ))
        })
        prefs.edit().putString(key, MinimalJson.stringify(arr, pretty = false)).apply()
    }

    private fun ensureBuiltInStickers() {
        val dir = stickerDir()
        // Remove legacy v1 stickers once so tray doesn't duplicate
        dir.listFiles()?.forEach { f ->
            if (f.name.startsWith("builtin_") && !f.name.startsWith("builtin_v2_")) f.delete()
        }
        for (seed in BUILT_IN_STICKERS) {
            val f = File(dir, "builtin_v2_${seed.id}.png")
            if (f.exists() && f.length() > 100) continue
            runCatching {
                val bmp = renderStickerBitmap(seed)
                FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.PNG, 92, it) }
                bmp.recycle()
            }
        }
    }

    private fun renderStickerBitmap(seed: StickerSeed): Bitmap {
        val size = 256
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val bgColor = Color.parseColor(seed.bg)
        val catColor = Color.parseColor(seed.cat)
        val innerColor = Color.parseColor(seed.inner)

        // Soft rounded sticker badge
        p.color = bgColor
        c.drawRoundRect(RectF(12f, 12f, 244f, 244f), 54f, 54f, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 7f
        p.color = Color.WHITE
        c.drawRoundRect(RectF(16f, 16f, 240f, 240f), 50f, 50f, p)

        p.style = Paint.Style.FILL
        if (seed.species == "couple") {
            drawMiniPet(c, p, 92f, 122f, 0.72f, "cat", Color.parseColor("#1C1C22"), Color.parseColor("#FFA4BE"), seed.mood)
            drawMiniPet(c, p, 164f, 122f, 0.72f, "cat", Color.WHITE, Color.parseColor("#FFA4BE"), seed.mood)
            drawStickerHeart(c, p, 128f, 64f, 18f, Color.parseColor("#F25C78"))
        } else {
            drawMiniPet(c, p, 128f, 120f, 1.0f, seed.species, catColor, innerColor, seed.mood)
            if (seed.accentEmoji.isNotEmpty()) {
                p.textSize = 36f
                p.textAlign = Paint.Align.CENTER
                c.drawText(seed.accentEmoji, 198f, 68f, p)
            }
        }

        // Caption pill
        p.color = Color.WHITE
        c.drawRoundRect(RectF(30f, 178f, 226f, 226f), 24f, 24f, p)
        p.color = Color.parseColor(seed.labelColor)
        p.textSize = if (seed.caption.length > 6) 24f else 28f
        p.typeface = Typeface.DEFAULT_BOLD
        p.textAlign = Paint.Align.CENTER
        val base = 202f - (p.descent() + p.ascent()) * 0.5f
        c.drawText(seed.caption, 128f, base, p)
        return bmp
    }

    private fun drawMiniPet(
        c: Canvas, p: Paint, cx: Float, cy: Float, s: Float,
        species: String, body: Int, inner: Int, mood: String
    ) {
        val isLight = Color.red(body) * 0.299 + Color.green(body) * 0.587 + Color.blue(body) * 0.114 > 210
        val outlineP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f * s
            color = Color.parseColor("#CCC2CA")
        }

        p.color = body
        when (species) {
            "bunny" -> {
                for (dir in listOf(-1f, 1f)) {
                    val r = RectF(cx + dir * 22f * s - 12f * s, cy - 82f * s, cx + dir * 22f * s + 12f * s, cy - 12f * s)
                    c.drawRoundRect(r, 12f * s, 12f * s, p)
                    if (isLight) c.drawRoundRect(r, 12f * s, 12f * s, outlineP)
                    p.color = inner
                    c.drawRoundRect(RectF(r.left + 5f * s, r.top + 8f * s, r.right - 5f * s, r.bottom - 8f * s), 6f * s, 6f * s, p)
                    p.color = body
                }
            }
            "bear" -> {
                for (dir in listOf(-1f, 1f)) {
                    c.drawCircle(cx + dir * 40f * s, cy - 38f * s, 21f * s, p)
                    if (isLight) c.drawCircle(cx + dir * 40f * s, cy - 38f * s, 21f * s, outlineP)
                    p.color = inner
                    c.drawCircle(cx + dir * 40f * s, cy - 38f * s, 11f * s, p)
                    p.color = body
                }
            }
            "frog" -> {
                c.drawCircle(cx - 32f * s, cy - 36f * s, 23f * s, p)
                c.drawCircle(cx + 32f * s, cy - 36f * s, 23f * s, p)
            }
            else -> {
                val earL = Path().apply { moveTo(cx - 52f * s, cy - 4f * s); lineTo(cx - 46f * s, cy - 66f * s); lineTo(cx - 10f * s, cy - 30f * s); close() }
                val earR = Path().apply { moveTo(cx + 52f * s, cy - 4f * s); lineTo(cx + 46f * s, cy - 66f * s); lineTo(cx + 10f * s, cy - 30f * s); close() }
                c.drawPath(earL, p)
                c.drawPath(earR, p)
                p.color = inner
                val iL = Path().apply { moveTo(cx - 44f * s, cy - 12f * s); lineTo(cx - 41f * s, cy - 52f * s); lineTo(cx - 18f * s, cy - 30f * s); close() }
                val iR = Path().apply { moveTo(cx + 44f * s, cy - 12f * s); lineTo(cx + 41f * s, cy - 52f * s); lineTo(cx + 18f * s, cy - 30f * s); close() }
                c.drawPath(iL, p)
                c.drawPath(iR, p)
                p.color = body
            }
        }

        val headRect = RectF(cx - 60f * s, cy - 44f * s, cx + 60f * s, cy + 44f * s)
        c.drawOval(headRect, p)
        if (isLight) c.drawOval(headRect, outlineP)

        if (species == "shiba" || species == "bear" || species == "fox") {
            p.color = inner
            c.drawOval(RectF(cx - 28f * s, cy + 2f * s, cx + 28f * s, cy + 36f * s), p)
        }

        val ey = if (species == "frog") cy - 34f * s else cy - 4f * s
        val ex = if (species == "frog") 32f * s else 24f * s
        val eyeColor = if (body == Color.parseColor("#1C1C22") || species == "frog") Color.WHITE else Color.parseColor("#2A2024")
        val strokeP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 5f * s
            strokeCap = Paint.Cap.ROUND
            color = eyeColor
        }

        when (mood) {
            "love" -> {
                drawStickerHeart(c, p, cx - ex, ey, 11f * s, Color.parseColor("#F25C78"))
                drawStickerHeart(c, p, cx + ex, ey, 11f * s, Color.parseColor("#F25C78"))
            }
            "shy", "happy_closed" -> {
                c.drawArc(RectF(cx - ex - 12f * s, ey - 8f * s, cx - ex + 12f * s, ey + 10f * s), 190f, 160f, false, strokeP)
                c.drawArc(RectF(cx + ex - 12f * s, ey - 8f * s, cx + ex + 12f * s, ey + 10f * s), 190f, 160f, false, strokeP)
            }
            "sleep" -> {
                c.drawArc(RectF(cx - ex - 12f * s, ey - 6f * s, cx - ex + 12f * s, ey + 10f * s), 10f, 160f, false, strokeP)
                c.drawArc(RectF(cx + ex - 12f * s, ey - 6f * s, cx + ex + 12f * s, ey + 10f * s), 10f, 160f, false, strokeP)
            }
            "pout" -> {
                c.drawLine(cx - ex - 10f * s, ey - 6f * s, cx - ex + 8f * s, ey + 4f * s, strokeP)
                c.drawLine(cx + ex + 10f * s, ey - 6f * s, cx + ex - 8f * s, ey + 4f * s, strokeP)
            }
            else -> {
                for (dir in listOf(-1f, 1f)) {
                    p.color = eyeColor
                    c.drawCircle(cx + dir * ex, ey, 12f * s, p)
                    if (eyeColor == Color.WHITE) {
                        p.color = Color.parseColor("#1C1C22")
                        c.drawCircle(cx + dir * ex, ey, 6.2f * s, p)
                    }
                    p.color = Color.WHITE
                    c.drawCircle(cx + dir * ex - 3.5f * s, ey - 4f * s, 3.2f * s, p)
                }
            }
        }

        // Cheeks
        p.color = Color.parseColor("#AAFFA4BE")
        c.drawOval(RectF(cx - 48f * s, cy + 10f * s, cx - 26f * s, cy + 24f * s), p)
        c.drawOval(RectF(cx + 26f * s, cy + 10f * s, cx + 48f * s, cy + 24f * s), p)

        // Nose & mouth
        p.color = if (body == Color.parseColor("#1C1C22")) inner else Color.parseColor("#422C24")
        c.drawOval(RectF(cx - 6f * s, cy + 6f * s, cx + 6f * s, cy + 14f * s), p)
        val mouthP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f * s
            strokeCap = Paint.Cap.ROUND
            color = p.color
        }
        c.drawArc(RectF(cx - 14f * s, cy + 10f * s, cx, cy + 24f * s), 0f, 165f, false, mouthP)
        c.drawArc(RectF(cx, cy + 10f * s, cx + 14f * s, cy + 24f * s), 15f, 165f, false, mouthP)
    }

    private fun drawStickerHeart(c: Canvas, p: Paint, cx: Float, cy: Float, r: Float, color: Int) {
        p.color = color
        val hp = Path().apply {
            moveTo(cx, cy + r * 0.9f)
            cubicTo(cx - r * 1.4f, cy, cx - r * 1.1f, cy - r * 1.1f, cx, cy - r * 0.3f)
            cubicTo(cx + r * 1.1f, cy - r * 1.1f, cx + r * 1.4f, cy, cx, cy + r * 0.9f)
            close()
        }
        c.drawPath(hp, p)
    }

    companion object {
        private const val PREFS_NAME = "pawboard_media"
        private const val KEY_RECENT_EMOJI = "recent_emoji"
        private const val KEY_CUSTOM_STICKERS = "custom_stickers"
        private const val KEY_CUSTOM_GIFS = "custom_gifs"
        private const val MAX_CUSTOM_ITEMS = 40

        private val DEFAULT_RECENT_EMOJI = listOf(
            "❤️", "🥰", "😘", "🥺", "😂", "😊", "😭", "🤗",
            "💕", "💖", "🫶", "🐱", "🐾", "😴", "✨", "🔥"
        )

        val EMOJI_CATEGORIES: List<Pair<String, List<String>>> = listOf(
            "❤️" to listOf(
                "❤️", "🩷", "💕", "💖", "💗", "💓", "💞", "💘", "💝", "🫶", "💋", "😍",
                "🥰", "😘", "😚", "😙", "🤗", "🥺", "🥹", "😊", "☺️", "🤭", "😳", "✨",
                "🌹", "🌷", "💐", "💍", "💌", "🧸", "🎀", "⭐"
            ),
            "😄" to listOf(
                "😀", "😃", "😄", "😁", "😆", "😅", "😂", "🤣", "😉", "😋", "😛", "🤪",
                "🥳", "😎", "🤩", "😢", "😭", "😤", "😡", "😔", "😞", "🤔", "😴", "🤤",
                "🤧", "🤒", "🤯", "😱", "🙄", "😒", "😌", "😇"
            ),
            "🐱" to listOf(
                "🐱", "🐈", "🐈‍⬛", "😺", "😸", "😹", "😻", "😼", "😽", "😿", "🐾", "🐶",
                "🐕", "🦊", "🐻", "🐼", "🐨", "🐰", "🐸", "🐹", "🐭", "🐯", "🦁", "🐮",
                "🐷", "🐧", "🦆", "🦄", "🦋", "🌸", "🌼", "🌙"
            ),
            "🍜" to listOf(
                "🍜", "🍚", "🍣", "🍔", "🍟", "🍕", "🌭", "🥪", "🍰", "🧁", "🍩", "🍪",
                "🍫", "🍦", "🍓", "🍑", "🍉", "🍇", "🍌", "🍎", "🧋", "☕", "🍵", "🥛",
                "🍺", "🥂", "🍿", "🥐", "🍳", "🥗", "🍗", "🥟"
            )
        )

        val KAOMOJI_LIST: List<String> = listOf(
            "(づ￣ ³￣)づ", "(つ≧▽≦)つ", "(っ˘̩╭╮˘̩)っ", "(´,,•ω•,,)♡", "(♡˙︶˙♡)", "(=^･ω･^=)",
            "(•ᴗ•)", "(≧▽≦)", "(*^▽^*)", "(｡•́︿•̀｡)", "(╯°□°）╯", "(¬‿¬)",
            "ʕ•ᴥ•ʔ", "(´･ω･`)", "٩(ˊᗜˋ*)و", "✧(｡•̀ᴗ-)✧", "(╥﹏╥)", "(✿◠‿◠)"
        )

        private val BUILT_IN_GIFS = listOf(
            "love_hug.gif" to "ÔM NÀO",
            "love_kiss.gif" to "HÔN NÈ",
            "love_miss.gif" to "NHỚ EM",
            "love_heart.gif" to "YÊU LẮM",
            "love_shy.gif" to "NGẠI QUÁ",
            "love_goodnight.gif" to "NGỦ NGON",
            "daily_morning.gif" to "CHÀO SÁNG",
            "daily_eat.gif" to "ĂN CƠM?",
            "daily_date.gif" to "ĐI CHƠI?",
            "daily_cry_miss.gif" to "NHỚ QUÁ",
            "daily_cheer.gif" to "CỐ LÊN!",
            "daily_ok.gif" to "ĐƯỢC LUÔN"
        )

        private val BUILT_IN_STICKERS = listOf(
            // Love & affection (12)
            StickerSeed("om", "ÔM", "#FFE6EF", "#1C1C22", "#FFA4BE", "couple", "shy", "#E04A70", ""),
            StickerSeed("hon", "HÔN", "#FCE4EE", "#FFFFFF", "#FFA8C2", "cat", "happy_closed", "#E04A70", "💋"),
            StickerSeed("nho", "NHỚ", "#F2E9FA", "#FFFFFF", "#DFBEF5", "bunny", "open", "#8E63BD", "🥺"),
            StickerSeed("yeu", "YÊU", "#FFE4EC", "#1C1C22", "#FFA4BE", "cat", "love", "#E0456B", "❤️"),
            StickerSeed("thuong", "THƯƠNG", "#FFF0F5", "#F0A85B", "#FFE4C2", "cat", "happy_closed", "#D96080", "💕"),
            StickerSeed("me", "MÊ", "#FBF0E3", "#E07D4C", "#FFF1E3", "fox", "love", "#C96B3B", "✨"),
            StickerSeed("ngoan", "NGOAN", "#E6F4F1", "#FFFFFF", "#FFB2C9", "bunny", "happy_closed", "#3A9686", "🌸"),
            StickerSeed("cung", "CƯNG", "#FFF3E0", "#E39A50", "#FFEAD0", "shiba", "happy_closed", "#D97A35", "💖"),
            StickerSeed("gato", "GATO", "#FBE9E7", "#1C1C22", "#FFA4BE", "cat", "pout", "#D9534F", "😤"),
            StickerSeed("ngai", "NGẠI", "#FFF0E2", "#E39A50", "#FFEAD0", "shiba", "shy", "#D97A35", "💗"),
            StickerSeed("doi", "DỖI", "#E8EAF6", "#FFFFFF", "#FFB2C9", "bunny", "pout", "#5C6BC0", "💢"),
            StickerSeed("xinloi", "XIN LỖI", "#E4EEFA", "#8FA4BE", "#DCE6F2", "cat", "open", "#4A78A8", "🙏"),
            // Everyday life (12)
            StickerSeed("chao", "CHÀO", "#FFF7DF", "#FFFFFF", "#FFB4C8", "bunny", "open", "#D98A2B", "☀️"),
            StickerSeed("ngungon", "NGỦ NGON", "#E8E4F5", "#8B5F49", "#E6C8B0", "bear", "sleep", "#5D4E8C", "🌙"),
            StickerSeed("ancom", "ĂN CƠM?", "#FFEDE0", "#F0A85B", "#FFE4C2", "cat", "open", "#D96A32", "🍜"),
            StickerSeed("doi_bung", "ĐÓI", "#FFF3E0", "#8B5F49", "#E6C8B0", "bear", "open", "#9A6A52", "😭"),
            StickerSeed("buon", "BUỒN", "#E6EEF9", "#8FA4BE", "#DCE6F2", "cat", "sleep", "#4A78A8", "💧"),
            StickerSeed("vui", "VUI", "#E2F4E6", "#70BA78", "#B4E6B8", "frog", "happy_closed", "#3D7E50", "✨"),
            StickerSeed("colen", "CỐ LÊN!", "#E2F4E6", "#70BA78", "#B4E6B8", "frog", "open", "#3D7E50", "💪"),
            StickerSeed("ok", "OK!", "#E3F2FD", "#1C1C22", "#FFA4BE", "cat", "happy_closed", "#3582CE", "👍"),
            StickerSeed("denroi", "ĐẾN RỒI", "#E1F2EE", "#E07D4C", "#FFF1E3", "fox", "open", "#3A9686", "🏃"),
            StickerSeed("doixiu", "ĐỢI XÍU", "#F4EBD9", "#E39A50", "#FFEAD0", "shiba", "open", "#B06D35", "⏳"),
            StickerSeed("met", "MỆT", "#ECEFF1", "#8B5F49", "#E6C8B0", "bear", "sleep", "#607D8B", "😮‍💨"),
            StickerSeed("bye", "BYE!", "#E5F4F1", "#FFFFFF", "#FFB2C9", "cat", "happy_closed", "#3A9686", "👋")
        )

        private data class StickerSeed(
            val id: String,
            val caption: String,
            val bg: String,
            val cat: String,
            val inner: String,
            val species: String,
            val mood: String,
            val labelColor: String,
            val accentEmoji: String
        )
    }
}
