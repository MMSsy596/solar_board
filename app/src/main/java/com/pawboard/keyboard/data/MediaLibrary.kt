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
 * Manages Emoji categories, Kaomoji, built-in offline PawBoard Stickers,
 * custom imported Stickers (PNG/WEBP), and local GIF files.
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

    // --- Built-in + Custom Stickers ---
    fun listStickers(): List<MediaItem> {
        ensureBuiltInStickers()
        val builtIn = BUILT_IN_STICKERS.map { (id, caption, _, _) ->
            MediaItem(id, caption, "builtin_$id.png", "image/png", isBuiltIn = true)
        }
        val custom = loadCustomList(KEY_CUSTOM_STICKERS, "image/png")
        return custom + builtIn
    }

    fun listGifs(): List<MediaItem> = loadCustomList(KEY_CUSTOM_GIFS, "image/gif")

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
            // Basic GIF header guard ("GIF87a" / "GIF89a") and 12MB cap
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
        for ((id, caption, bgHex, bodyHex) in BUILT_IN_STICKERS) {
            val f = File(dir, "builtin_$id.png")
            if (f.exists() && f.length() > 100) continue
            runCatching {
                val bmp = renderStickerBitmap(caption, Color.parseColor(bgHex), Color.parseColor(bodyHex))
                FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.PNG, 95, it) }
                bmp.recycle()
            }
        }
    }

    private fun renderStickerBitmap(caption: String, bgColor: Int, catColor: Int): Bitmap {
        val size = 256
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        // Rounded sticker badge
        p.color = bgColor
        c.drawRoundRect(RectF(14f, 14f, 242f, 242f), 56f, 56f, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 8f
        p.color = Color.WHITE
        c.drawRoundRect(RectF(18f, 18f, 238f, 238f), 52f, 52f, p)

        // Cute cat ears + head
        p.style = Paint.Style.FILL
        p.color = catColor
        val earL = Path().apply { moveTo(74f, 118f); lineTo(80f, 54f); lineTo(116f, 88f); close() }
        val earR = Path().apply { moveTo(182f, 118f); lineTo(176f, 54f); lineTo(140f, 88f); close() }
        c.drawPath(earL, p)
        c.drawPath(earR, p)

        p.color = Color.parseColor("#FF9EC0")
        val iL = Path().apply { moveTo(82f, 108f); lineTo(86f, 68f); lineTo(108f, 90f); close() }
        val iR = Path().apply { moveTo(174f, 108f); lineTo(170f, 68f); lineTo(148f, 90f); close() }
        c.drawPath(iL, p)
        c.drawPath(iR, p)

        p.color = catColor
        c.drawOval(RectF(62f, 78f, 194f, 178f), p)

        // Bright eyes
        val eyeColor = if (catColor == Color.WHITE) Color.parseColor("#232934") else Color.WHITE
        val pupilColor = if (catColor == Color.WHITE) Color.WHITE else Color.parseColor("#1C1C22")
        p.color = eyeColor
        c.drawCircle(104f, 126f, 14f, p)
        c.drawCircle(152f, 126f, 14f, p)
        p.color = pupilColor
        c.drawCircle(106f, 126f, 7f, p)
        c.drawCircle(150f, 126f, 7f, p)

        // Cheeks
        p.color = Color.parseColor("#99FF9EB5")
        c.drawOval(RectF(72f, 138f, 94f, 152f), p)
        c.drawOval(RectF(162f, 138f, 184f, 152f), p)

        // Caption pill
        p.color = Color.WHITE
        c.drawRoundRect(RectF(48f, 178f, 208f, 224f), 23f, 23f, p)
        p.color = Color.parseColor("#2B2F38")
        p.textSize = 30f
        p.typeface = Typeface.DEFAULT_BOLD
        p.textAlign = Paint.Align.CENTER
        val base = 201f - (p.descent() + p.ascent()) * 0.5f
        c.drawText(caption, 128f, base, p)
        return bmp
    }

    companion object {
        private const val PREFS_NAME = "pawboard_media"
        private const val KEY_RECENT_EMOJI = "recent_emoji"
        private const val KEY_CUSTOM_STICKERS = "custom_stickers"
        private const val KEY_CUSTOM_GIFS = "custom_gifs"
        private const val MAX_CUSTOM_ITEMS = 40

        private val DEFAULT_RECENT_EMOJI = listOf(
            "😂", "❤️", "🥺", "😊", "😭", "👍", "🔥", "✨",
            "🐱", "🐾", "🥰", "😍", "🙏", "🎉", "😘", "😴"
        )

        val EMOJI_CATEGORIES: List<Pair<String, List<String>>> = listOf(
            "😄" to listOf(
                "😀", "😃", "😄", "😁", "😆", "😅", "😂", "🤣", "😊", "😇", "🙂", "😉",
                "😍", "🥰", "😘", "😋", "😛", "🤪", "🥳", "😎", "🤩", "🥺", "😢", "😭",
                "😤", "😡", "🤯", "😱", "😳", "🤔", "😴", "🤧"
            ),
            "❤️" to listOf(
                "❤️", "🩷", "🧡", "💛", "💚", "💙", "💜", "🖤", "🤍", "💕", "💖", "💗",
                "💓", "✨", "⭐", "🌟", "💫", "👍", "👎", "👌", "✌️", "🤞", "🫶", "🙏",
                "👏", "🙌", "🤝", "💪", "👀", "🔥", "💯", "🎉"
            ),
            "🐱" to listOf(
                "🐱", "🐈", "🐈‍⬛", "😺", "😸", "😹", "😻", "😼", "😽", "😿", "🐾", "🐶",
                "🐕", "🦊", "🐻", "🐼", "🐨", "🐰", "🐸", "🐹", "🐭", "🐯", "🦁", "🐮",
                "🐷", "🐔", "🐧", "🦆", "🦄", "🦋", "🌸", "🌼"
            ),
            "🍜" to listOf(
                "🍜", "🍚", "🍣", "🍔", "🍟", "🍕", "🌭", "🥪", "🍰", "🧁", "🍩", "🍪",
                "🍫", "🍦", "🍓", "🍑", "🍉", "🍇", "🍌", "🍎", "🧋", "☕", "🍵", "🥛",
                "🍺", "🥂", "🍿", "🥐", "🍳", "🥗", "🍗", "🥟"
            )
        )

        val KAOMOJI_LIST: List<String> = listOf(
            "(•ᴗ•)", "(≧▽≦)", "(=^･ω･^=)", "(つ≧▽≦)つ", "(*^▽^*)", "(｡•́︿•̀｡)",
            "(╯°□°）╯", "(¬‿¬)", "(づ￣ ³￣)づ", "ʕ•ᴥ•ʔ", "(´･ω･`)", "٩(ˊᗜˋ*)و",
            "✧(｡•̀ᴗ-)✧", "(╥﹏╥)", "(⊙_⊙)", "(✿◠‿◠)", "♪(๑ᴖ◡ᴖ๑)♪", "╮(╯▽╰)╭"
        )

        private val BUILT_IN_STICKERS = listOf(
            StickerSeed("hi", "HI!", "#FFE4EC", "#1C1C22"),
            StickerSeed("ok", "OK!", "#E3F2FD", "#1C1C22"),
            StickerSeed("love", "LOVE", "#FFDCE6", "#7C513D"),
            StickerSeed("lol", "LOL", "#FFF3D6", "#DF9245"),
            StickerSeed("no", "NO!", "#ECEFF1", "#1C1C22"),
            StickerSeed("thx", "THX", "#E8F5E9", "#66B36F"),
            StickerSeed("zzz", "Zzz", "#E8EAF6", "#4A5568"),
            StickerSeed("omg", "OMG", "#FFEBEE", "#1C1C22")
        )

        private data class StickerSeed(val id: String, val caption: String, val bg: String, val cat: String)
    }
}
