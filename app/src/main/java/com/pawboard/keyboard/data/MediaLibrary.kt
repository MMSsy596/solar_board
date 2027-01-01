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
    val isBuiltIn: Boolean,
    val category: String = "custom"
)

/**
 * Manages Emoji categories, Kaomoji, 60 built-in expressive visual Love, Everyday & Meme Trend
 * Stickers, 36 built-in animated GIF89a files (unpacked from assets/gifs/), and custom imported media.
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

    // --- Built-in (60 vector + 60 pack PNG = 120 stickers) + Custom Stickers ---
    fun listStickers(): List<MediaItem> {
        ensureBuiltInStickers()
        ensureBuiltInPackStickers()
        val builtInVector = BUILT_IN_STICKERS.map { seed ->
            MediaItem(seed.id, seed.label, "builtin_v4_${seed.id}.png", "image/png", isBuiltIn = true, category = seed.category)
        }
        val builtInPack = BUILT_IN_PACK_STICKERS.mapNotNull { (fileName, label, category) ->
            val targetName = "pack_$fileName"
            val f = File(stickerDir(), targetName)
            if (f.exists()) MediaItem("pk_${fileName.removeSuffix(".png")}", label, targetName, "image/png", isBuiltIn = true, category = category) else null
        }
        val custom = loadCustomList(KEY_CUSTOM_STICKERS, "image/png")
        return custom + builtInVector + builtInPack
    }

    private fun ensureBuiltInPackStickers() {
        val dir = stickerDir()
        val assets = context.applicationContext.assets
        val validNames = BUILT_IN_PACK_STICKERS.map { "pack_${it.first}" }.toSet()
        dir.listFiles()?.forEach { f ->
            if (f.name.startsWith("pack_") && f.name !in validNames) f.delete()
        }
        for ((fileName, _, _) in BUILT_IN_PACK_STICKERS) {
            val target = File(dir, "pack_$fileName")
            if (target.exists() && target.length() > 100) continue
            runCatching {
                assets.open("stickers/$fileName").use { input ->
                    FileOutputStream(target).use { output ->
                        input.copyTo(output)
                    }
                }
            }
        }
    }

    // --- Built-in (36 animated Love, Everyday & Meme GIFs) + Custom GIFs ---
    fun listGifs(): List<MediaItem> {
        ensureBuiltInGifs()
        val custom = loadCustomList(KEY_CUSTOM_GIFS, "image/gif")
        val builtIn = BUILT_IN_GIFS.mapNotNull { (fileName, label, category) ->
            val f = File(gifDir(), fileName)
            if (f.exists()) MediaItem("gif_$fileName", label, fileName, "image/gif", isBuiltIn = true, category = category) else null
        }
        return custom + builtIn
    }

    private fun ensureBuiltInGifs() {
        val dir = gifDir()
        val assets = context.applicationContext.assets
        val validNames = BUILT_IN_GIFS.map { it.first }.toSet()
        // Remove obsolete built-in GIF files while keeping custom imported gif_<uuid>.gif files
        dir.listFiles()?.forEach { f ->
            if ((f.name.startsWith("love_") || f.name.startsWith("daily_") || f.name.startsWith("meme_")) && f.name !in validNames) {
                f.delete()
            }
        }
        for ((fileName, _, _) in BUILT_IN_GIFS) {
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

            val item = MediaItem(UUID.randomUUID().toString(), label, fileName, "image/png", isBuiltIn = false, category = "custom")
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

            val item = MediaItem(UUID.randomUUID().toString(), label, fileName, "image/gif", isBuiltIn = false, category = "custom")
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
                if (File(dir, fn).exists()) MediaItem(id, label, fn, mime, false, "custom") else null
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
        // Remove legacy v1/v2/v3 stickers so tray stays clean
        dir.listFiles()?.forEach { f ->
            if (f.name.startsWith("builtin_") && !f.name.startsWith("builtin_v4_")) f.delete()
        }
        for (seed in BUILT_IN_STICKERS) {
            val f = File(dir, "builtin_v4_${seed.id}.png")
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
        val bodyColor = Color.parseColor(seed.body)
        val innerColor = Color.parseColor(seed.inner)

        // Soft rounded die-cut sticker badge filling almost the full 256x256 canvas
        p.color = bgColor
        c.drawRoundRect(RectF(8f, 8f, 248f, 248f), 54f, 54f, p)
        // Subtle decorative sparkle dots in background
        p.color = Color.argb(115, 255, 255, 255)
        c.drawCircle(44f, 44f, 10f, p)
        c.drawCircle(216f, 206f, 12f, p)
        c.drawCircle(210f, 50f, 7f, p)
        c.drawCircle(48f, 208f, 6f, p)

        // Thick crisp white sticker border
        p.style = Paint.Style.STROKE
        p.strokeWidth = 8f
        p.color = Color.WHITE
        c.drawRoundRect(RectF(12f, 12f, 244f, 244f), 50f, 50f, p)
        p.style = Paint.Style.FILL

        when (seed.pose) {
            "hug" -> {
                drawMiniPet(c, p, 86f, 146f, 0.88f, "cat", Color.parseColor("#22232B"), Color.parseColor("#FFA4BE"), "shy")
                drawMiniPet(c, p, 170f, 146f, 0.88f, "cat", Color.WHITE, Color.parseColor("#FFA4BE"), "shy")
                // Hugging arms wrapped across center
                p.color = Color.parseColor("#22232B")
                c.drawRoundRect(RectF(108f, 158f, 146f, 180f), 11f, 11f, p)
                p.color = Color.WHITE
                c.drawRoundRect(RectF(110f, 170f, 148f, 192f), 11f, 11f, p)
                drawStickerHeart(c, p, 128f, 64f, 24f, Color.parseColor("#F25C78"))
                drawStickerHeart(c, p, 64f, 66f, 11f, Color.parseColor("#FF8FAB"))
                drawStickerHeart(c, p, 194f, 68f, 12f, Color.parseColor("#FF8FAB"))
            }
            "kiss_cheek" -> {
                drawMiniPet(c, p, 166f, 146f, 0.88f, "cat", Color.WHITE, Color.parseColor("#FFA4BE"), "shy")
                drawMiniPet(c, p, 86f, 144f, 0.88f, "cat", Color.parseColor("#22232B"), Color.parseColor("#FFA4BE"), "kiss")
                drawStickerHeart(c, p, 128f, 118f, 16f, Color.parseColor("#F25C78"))
                drawStickerHeart(c, p, 128f, 62f, 22f, Color.parseColor("#FF6B8A"))
                drawStickerHeart(c, p, 190f, 70f, 11f, Color.parseColor("#FF9EB8"))
            }
            "kiss" -> {
                drawMiniPet(c, p, 108f, 142f, 1.12f, seed.species, bodyColor, innerColor, "kiss")
                drawStickerHeart(c, p, 186f, 124f, 15f, Color.parseColor("#F25C78"))
                drawStickerHeart(c, p, 212f, 84f, 22f, Color.parseColor("#FF5C82"))
                drawStickerHeart(c, p, 172f, 60f, 12f, Color.parseColor("#FF9EB8"))
            }
            "heart_hold" -> {
                drawMiniPet(c, p, 128f, 126f, 1.08f, seed.species, bodyColor, innerColor, "open")
                drawStickerHeart(c, p, 128f, 190f, 34f, Color.parseColor("#F25C78"))
                drawMiniPaws(c, p, 128f, 190f, 44f, bodyColor, innerColor)
                drawStar(c, p, 52f, 62f, 11f, Color.parseColor("#FFD166"))
                drawStar(c, p, 206f, 68f, 9f, Color.parseColor("#FF8FAB"))
            }
            "heart_eyes" -> {
                drawMiniPet(c, p, 128f, 140f, 1.16f, seed.species, bodyColor, innerColor, "love")
                drawStickerHeart(c, p, 54f, 58f, 16f, Color.parseColor("#F25C78"))
                drawStickerHeart(c, p, 204f, 56f, 19f, Color.parseColor("#FF6B8A"))
                drawStickerHeart(c, p, 128f, 40f, 12f, Color.parseColor("#FF9EB8"))
            }
            "blush_shy" -> {
                drawMiniPet(c, p, 128f, 140f, 1.15f, seed.species, bodyColor, innerColor, "shy")
                drawMiniPaws(c, p, 128f, 168f, 40f, bodyColor, innerColor)
                drawStickerHeart(c, p, 198f, 62f, 18f, Color.parseColor("#FF7A9C"))
                drawStickerHeart(c, p, 58f, 70f, 11f, Color.parseColor("#FFA4BE"))
            }
            "bouquet" -> {
                drawMiniPet(c, p, 128f, 122f, 1.0f, seed.species, bodyColor, innerColor, "happy_closed")
                // Pastel wrapping cone
                val wrap = Path().apply { moveTo(96f, 184f); lineTo(160f, 184f); lineTo(128f, 232f); close() }
                p.color = Color.parseColor("#FFE2EA")
                c.drawPath(wrap, p)
                p.color = Color.parseColor("#F25C78")
                c.drawRoundRect(RectF(112f, 198f, 144f, 210f), 6f, 6f, p)
                // Leaves & 3 roses
                p.color = Color.parseColor("#6BCB77")
                c.drawOval(RectF(88f, 162f, 118f, 186f), p)
                c.drawOval(RectF(138f, 162f, 168f, 186f), p)
                c.drawCircle(104f, 174f, 15f, p.apply { color = Color.parseColor("#FF5C82") })
                c.drawCircle(152f, 174f, 15f, p.apply { color = Color.parseColor("#FF85A6") })
                c.drawCircle(128f, 164f, 17f, p.apply { color = Color.parseColor("#F25C78") })
                drawStar(c, p, 54f, 64f, 10f, Color.parseColor("#FFD166"))
            }
            "love_letter" -> {
                drawMiniPet(c, p, 128f, 116f, 1.0f, seed.species, bodyColor, innerColor, "happy_closed")
                val env = RectF(66f, 154f, 190f, 226f)
                p.color = Color.WHITE
                c.drawRoundRect(env, 12f, 12f, p)
                p.style = Paint.Style.STROKE; p.strokeWidth = 4f; p.color = Color.parseColor("#E8BAC8")
                c.drawRoundRect(env, 12f, 12f, p)
                val flap = Path().apply { moveTo(68f, 158f); lineTo(128f, 196f); lineTo(188f, 158f) }
                c.drawPath(flap, p)
                p.style = Paint.Style.FILL
                drawStickerHeart(c, p, 128f, 190f, 16f, Color.parseColor("#F25C78"))
            }
            "gift" -> {
                drawMiniPet(c, p, 128f, 112f, 0.96f, seed.species, bodyColor, innerColor, "open")
                p.color = Color.parseColor("#FFCAD4")
                c.drawRoundRect(RectF(72f, 156f, 184f, 230f), 14f, 14f, p)
                p.color = Color.parseColor("#F25C78")
                c.drawRect(118f, 156f, 138f, 230f, p)
                c.drawRect(72f, 184f, 184f, 200f, p)
                c.drawOval(RectF(96f, 138f, 128f, 160f), p)
                c.drawOval(RectF(128f, 138f, 160f, 160f), p)
                drawStar(c, p, 204f, 64f, 11f, Color.parseColor("#FFD166"))
            }
            "blanket" -> {
                drawMiniPet(c, p, 92f, 122f, 0.78f, "cat", Color.parseColor("#22232B"), Color.parseColor("#FFA4BE"), "sleep")
                drawMiniPet(c, p, 164f, 122f, 0.78f, "bunny", Color.WHITE, Color.parseColor("#FFB2C9"), "sleep")
                p.color = Color.parseColor("#FF9EB8")
                c.drawRoundRect(RectF(34f, 142f, 222f, 230f), 32f, 32f, p)
                p.color = Color.parseColor("#FFC4D6")
                c.drawRoundRect(RectF(34f, 142f, 222f, 172f), 20f, 20f, p)
                drawStickerHeart(c, p, 128f, 62f, 20f, Color.parseColor("#F25C78"))
            }
            "head_pat" -> {
                drawMiniPet(c, p, 128f, 154f, 1.1f, seed.species, bodyColor, innerColor, "happy_closed")
                // Warm patting paw above head
                p.color = Color.parseColor("#FFE0C7")
                c.drawOval(RectF(88f, 52f, 168f, 92f), p)
                c.drawRoundRect(RectF(110f, 24f, 146f, 66f), 16f, 16f, p)
                drawStickerHeart(c, p, 198f, 82f, 14f, Color.parseColor("#F25C78"))
                drawStickerHeart(c, p, 58f, 92f, 11f, Color.parseColor("#FF8FAB"))
            }
            "wink_love" -> {
                drawMiniPet(c, p, 128f, 142f, 1.15f, seed.species, bodyColor, innerColor, "wink")
                drawStickerHeart(c, p, 198f, 88f, 20f, Color.parseColor("#F25C78"))
                drawStar(c, p, 56f, 68f, 12f, Color.parseColor("#FFD166"))
            }
            "pout_hmph" -> {
                drawMiniPet(c, p, 128f, 148f, 1.12f, seed.species, bodyColor, innerColor, "pout")
                drawAngerMark(c, p, 192f, 64f, 18f)
                // Steam puffs
                p.color = Color.WHITE
                c.drawCircle(52f, 116f, 12f, p); c.drawCircle(66f, 108f, 9f, p)
            }
            "jealous" -> {
                drawMiniPet(c, p, 128f, 146f, 1.12f, seed.species, bodyColor, innerColor, "pout")
                p.color = Color.parseColor("#88A3D98C")
                c.drawCircle(60f, 66f, 14f, p)
                c.drawCircle(198f, 66f, 14f, p)
                drawAngerMark(c, p, 128f, 54f, 16f)
            }
            "sorry_bow" -> {
                drawMiniPet(c, p, 128f, 144f, 1.08f, seed.species, bodyColor, innerColor, "sad")
                // Palms together
                p.color = bodyColor
                c.drawOval(RectF(108f, 174f, 130f, 218f), p)
                c.drawOval(RectF(126f, 174f, 148f, 218f), p)
                drawTearDrop(c, p, 200f, 64f, 14f, Color.parseColor("#65B7F3"))
            }
            "wait_heart" -> {
                drawMiniPet(c, p, 128f, 146f, 1.08f, seed.species, bodyColor, innerColor, "open")
                drawMiniPaws(c, p, 128f, 196f, 38f, bodyColor, innerColor)
                drawStickerHeart(c, p, 128f, 56f, 18f, Color.parseColor("#F25C78"))
                // Tiny glowing dots
                p.color = Color.parseColor("#F25C78")
                c.drawCircle(86f, 62f, 6f, p)
                c.drawCircle(170f, 62f, 6f, p)
            }
            "honma" -> {
                drawMiniPet(c, p, 128f, 144f, 1.14f, seed.species, bodyColor, innerColor, "shy")
                drawStickerHeart(c, p, 184f, 130f, 18f, Color.parseColor("#F25C78"))
                drawStickerHeart(c, p, 196f, 68f, 14f, Color.parseColor("#FF85A6"))
                drawStickerHeart(c, p, 58f, 66f, 13f, Color.parseColor("#FF85A6"))
            }
            "choem" -> {
                drawMiniPet(c, p, 128f, 150f, 1.06f, seed.species, bodyColor, innerColor, "open")
                // Thought bubble containing a heart
                p.color = Color.WHITE
                c.drawOval(RectF(150f, 28f, 232f, 88f), p)
                c.drawCircle(156f, 92f, 8f, p)
                drawStickerHeart(c, p, 191f, 58f, 17f, Color.parseColor("#F25C78"))
            }
            // --- Everyday & Moods (18) ---
            "sleep_moon" -> {
                // Dark cozy sky circle inside
                p.color = Color.parseColor("#2E3454")
                c.drawRoundRect(RectF(16f, 16f, 240f, 240f), 46f, 46f, p)
                // Crescent moon
                p.color = Color.parseColor("#FFE58F")
                c.drawCircle(66f, 66f, 30f, p)
                p.color = Color.parseColor("#2E3454")
                c.drawCircle(80f, 56f, 26f, p)
                drawStar(c, p, 200f, 58f, 12f, Color.parseColor("#FFE58F"))
                drawMiniPet(c, p, 128f, 158f, 1.06f, seed.species, bodyColor, innerColor, "sleep")
                p.color = Color.parseColor("#DCE2FF")
                p.typeface = Typeface.DEFAULT_BOLD; p.textAlign = Paint.Align.CENTER; p.textSize = 30f
                c.drawText("Zzz", 184f, 108f, p)
            }
            "morning_sun" -> {
                p.color = Color.parseColor("#FFD166")
                c.drawCircle(196f, 58f, 28f, p)
                p.strokeWidth = 6f; p.color = Color.parseColor("#FFC233"); p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND
                for (a in 0 until 8) {
                    val ang = Math.toRadians(a * 45.0)
                    c.drawLine(
                        (196 + Math.cos(ang) * 35).toFloat(), (58 + Math.sin(ang) * 35).toFloat(),
                        (196 + Math.cos(ang) * 44).toFloat(), (58 + Math.sin(ang) * 44).toFloat(), p
                    )
                }
                p.style = Paint.Style.FILL
                drawMiniPet(c, p, 114f, 156f, 1.08f, seed.species, bodyColor, innerColor, "happy_closed")
                drawStar(c, p, 52f, 70f, 11f, Color.parseColor("#FFD166"))
            }
            "ramen" -> {
                drawMiniPet(c, p, 128f, 116f, 1.0f, seed.species, bodyColor, innerColor, "open")
                // Steaming bowl
                p.color = Color.parseColor("#FFF4D4")
                c.drawArc(RectF(66f, 154f, 190f, 232f), 0f, -180f, true, p)
                p.color = Color.parseColor("#F47C48")
                c.drawArc(RectF(62f, 158f, 194f, 234f), 0f, 180f, true, p)
                p.color = Color.WHITE
                c.drawRect(78f, 180f, 178f, 190f, p)
                // Chopsticks
                p.strokeWidth = 5f; p.color = Color.parseColor("#6E473B"); p.style = Paint.Style.STROKE
                c.drawLine(148f, 166f, 212f, 126f, p)
                c.drawLine(158f, 172f, 216f, 140f, p)
                p.style = Paint.Style.FILL
            }
            "boba" -> {
                drawMiniPet(c, p, 120f, 126f, 1.02f, seed.species, bodyColor, innerColor, "happy_closed")
                // Pearl milk tea cup
                p.color = Color.parseColor("#F5DEC4")
                c.drawRoundRect(RectF(158f, 142f, 214f, 224f), 14f, 14f, p)
                p.color = Color.parseColor("#D8A878")
                c.drawRoundRect(RectF(162f, 162f, 210f, 220f), 10f, 10f, p)
                p.color = Color.parseColor("#4A2C20")
                for (bx in listOf(172f, 186f, 200f, 179f, 194f)) {
                    c.drawCircle(bx, if (bx in listOf(179f, 194f)) 200f else 212f, 5.5f, p)
                }
                p.color = Color.parseColor("#F25C78")
                c.drawRoundRect(RectF(154f, 134f, 218f, 146f), 6f, 6f, p)
                p.strokeWidth = 8f; p.color = Color.parseColor("#F25C78"); p.style = Paint.Style.STROKE
                c.drawLine(186f, 134f, 196f, 96f, p)
                p.style = Paint.Style.FILL
            }
            "coffee" -> {
                drawMiniPet(c, p, 118f, 130f, 1.02f, seed.species, bodyColor, innerColor, "sleep")
                p.color = Color.WHITE
                c.drawRoundRect(RectF(156f, 158f, 212f, 218f), 14f, 14f, p)
                p.style = Paint.Style.STROKE; p.strokeWidth = 7f; p.color = Color.WHITE
                c.drawArc(RectF(198f, 168f, 228f, 204f), -90f, 180f, false, p)
                p.strokeWidth = 4f; p.color = Color.parseColor("#C7B09E")
                c.drawLine(174f, 148f, 178f, 126f, p)
                c.drawLine(194f, 148f, 198f, 124f, p)
                p.style = Paint.Style.FILL
                drawStickerHeart(c, p, 184f, 186f, 10f, Color.parseColor("#D97A4A"))
            }
            "hungry" -> {
                drawMiniPet(c, p, 128f, 118f, 1.0f, seed.species, bodyColor, innerColor, "open")
                // Plate
                p.color = Color.WHITE
                c.drawOval(RectF(62f, 178f, 194f, 226f), p)
                p.style = Paint.Style.STROKE; p.strokeWidth = 4f; p.color = Color.parseColor("#DADCE0")
                c.drawOval(RectF(80f, 186f, 176f, 218f), p)
                p.style = Paint.Style.FILL
                // Drool
                drawTearDrop(c, p, 156f, 150f, 11f, Color.parseColor("#7FC8FF"))
                // Fork & Spoon silhouettes
                p.color = Color.parseColor("#9BA3B0")
                c.drawRoundRect(RectF(40f, 172f, 52f, 224f), 6f, 6f, p)
                c.drawRoundRect(RectF(204f, 172f, 216f, 224f), 6f, 6f, p)
                c.drawOval(RectF(198f, 152f, 222f, 182f), p)
            }
            "happy_spark" -> {
                drawMiniPet(c, p, 128f, 146f, 1.14f, seed.species, bodyColor, innerColor, "happy_closed")
                drawStar(c, p, 52f, 58f, 18f, Color.parseColor("#FFD166"))
                drawStar(c, p, 204f, 64f, 15f, Color.parseColor("#FF9EB8"))
                drawStar(c, p, 56f, 200f, 11f, Color.parseColor("#7ED957"))
                drawStar(c, p, 202f, 200f, 13f, Color.parseColor("#FFD166"))
            }
            "laugh" -> {
                drawMiniPet(c, p, 128f, 142f, 1.15f, seed.species, bodyColor, innerColor, "happy_closed")
                // Big open laugh mouth
                p.color = Color.parseColor("#FF758F")
                c.drawArc(RectF(104f, 148f, 152f, 188f), 0f, 180f, true, p)
                drawTearDrop(c, p, 58f, 128f, 13f, Color.parseColor("#5BB9FF"))
                drawTearDrop(c, p, 198f, 128f, 13f, Color.parseColor("#5BB9FF"))
            }
            "cheer" -> {
                drawMiniPet(c, p, 128f, 144f, 1.04f, seed.species, bodyColor, innerColor, "open")
                // Pom-poms
                p.color = Color.parseColor("#FFD166")
                c.drawCircle(52f, 116f, 22f, p)
                p.color = Color.parseColor("#FF85A6")
                c.drawCircle(204f, 116f, 22f, p)
                drawStar(c, p, 84f, 48f, 12f, Color.parseColor("#FF85A6"))
                drawStar(c, p, 174f, 48f, 12f, Color.parseColor("#FFD166"))
            }
            "ok_cool" -> {
                drawMiniPet(c, p, 128f, 146f, 1.14f, seed.species, bodyColor, innerColor, "open")
                // Cool sunglasses
                p.color = Color.parseColor("#111318")
                c.drawRoundRect(RectF(72f, 116f, 122f, 148f), 10f, 10f, p)
                c.drawRoundRect(RectF(134f, 116f, 184f, 148f), 10f, 10f, p)
                c.drawRect(118f, 124f, 138f, 134f, p)
                p.color = Color.WHITE
                c.drawLine(82f, 124f, 94f, 138f, p.apply { strokeWidth = 5f })
                c.drawLine(144f, 124f, 156f, 138f, p)
                // OK badge dot top-right
                p.color = Color.parseColor("#3582CE")
                c.drawCircle(204f, 54f, 24f, p)
                p.color = Color.WHITE; p.textSize = 22f; p.typeface = Typeface.DEFAULT_BOLD; p.textAlign = Paint.Align.CENTER
                c.drawText("OK", 204f, 62f, p)
            }
            "cry" -> {
                drawMiniPet(c, p, 128f, 140f, 1.12f, seed.species, bodyColor, innerColor, "sad")
                // Tear waterfalls
                p.color = Color.parseColor("#60B8FF")
                c.drawRoundRect(RectF(86f, 142f, 106f, 224f), 10f, 10f, p)
                c.drawRoundRect(RectF(150f, 142f, 170f, 224f), 10f, 10f, p)
                drawTearDrop(c, p, 64f, 180f, 11f, Color.parseColor("#9ED8FF"))
                drawTearDrop(c, p, 194f, 180f, 11f, Color.parseColor("#9ED8FF"))
            }
            "sad_rain" -> {
                // Blue rain cloud above
                p.color = Color.parseColor("#A8C5E8")
                c.drawCircle(96f, 58f, 24f, p)
                c.drawCircle(128f, 48f, 30f, p)
                c.drawCircle(160f, 58f, 24f, p)
                p.strokeWidth = 5f; p.color = Color.parseColor("#6BA8EA"); p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND
                for (rx in listOf(88f, 112f, 138f, 164f)) {
                    c.drawLine(rx, 84f, rx - 8f, 104f, p)
                }
                p.style = Paint.Style.FILL
                drawMiniPet(c, p, 128f, 166f, 1.0f, seed.species, bodyColor, innerColor, "sad")
            }
            "tired" -> {
                // Melting flat pet
                drawMiniPet(c, p, 128f, 176f, 1.05f, seed.species, bodyColor, innerColor, "sleep")
                p.color = Color.parseColor("#DFE6ED")
                c.drawOval(RectF(170f, 80f, 212f, 110f), p)
                c.drawCircle(162f, 114f, 10f, p)
                p.style = Paint.Style.STROKE; p.strokeWidth = 5f; p.color = Color.parseColor("#8A94A6")
                c.drawArc(RectF(42f, 58f, 82f, 98f), 0f, 300f, false, p)
                c.drawArc(RectF(52f, 68f, 72f, 88f), 90f, 240f, false, p)
                p.style = Paint.Style.FILL
            }
            "shock" -> {
                drawMiniPet(c, p, 128f, 150f, 1.1f, seed.species, bodyColor, innerColor, "open")
                p.color = Color.parseColor("#FF5C5C")
                c.drawRoundRect(RectF(186f, 36f, 204f, 84f), 9f, 9f, p)
                c.drawCircle(195f, 100f, 9f, p)
                c.drawRoundRect(RectF(54f, 44f, 70f, 84f), 8f, 8f, p)
                c.drawCircle(62f, 98f, 8f, p)
            }
            "run" -> {
                // Speed lines
                p.strokeWidth = 7f; p.color = Color.parseColor("#7FC8B8"); p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND
                c.drawLine(28f, 108f, 74f, 108f, p)
                c.drawLine(20f, 142f, 66f, 142f, p)
                c.drawLine(34f, 176f, 78f, 176f, p)
                p.style = Paint.Style.FILL
                drawMiniPet(c, p, 146f, 144f, 1.06f, seed.species, bodyColor, innerColor, "open")
                p.color = Color.WHITE
                c.drawCircle(68f, 198f, 14f, p); c.drawCircle(86f, 206f, 10f, p)
                drawStickerHeart(c, p, 206f, 62f, 15f, Color.parseColor("#F25C78"))
            }
            "music" -> {
                drawMiniPet(c, p, 128f, 150f, 1.06f, seed.species, bodyColor, innerColor, "happy_closed")
                // Pastel headphones
                p.style = Paint.Style.STROKE; p.strokeWidth = 10f; p.color = Color.parseColor("#FF7A9C")
                c.drawArc(RectF(56f, 82f, 200f, 204f), 190f, 160f, false, p)
                p.style = Paint.Style.FILL
                c.drawRoundRect(RectF(42f, 134f, 72f, 184f), 14f, 14f, p)
                c.drawRoundRect(RectF(184f, 134f, 214f, 184f), 14f, 14f, p)
                p.color = Color.parseColor("#8B5CF6"); p.textSize = 44f; p.textAlign = Paint.Align.CENTER
                c.drawText("♪", 204f, 70f, p)
                c.drawText("♫", 58f, 72f, p)
            }
            "umbrella" -> {
                drawMiniPet(c, p, 92f, 176f, 0.78f, "cat", Color.parseColor("#22232B"), Color.parseColor("#FFA4BE"), "happy_closed")
                drawMiniPet(c, p, 164f, 176f, 0.78f, "bunny", Color.WHITE, Color.parseColor("#FFB2C9"), "happy_closed")
                p.strokeWidth = 6f; p.color = Color.parseColor("#9C705A"); p.style = Paint.Style.STROKE
                c.drawLine(128f, 92f, 128f, 212f, p)
                p.style = Paint.Style.FILL
                p.color = Color.parseColor("#FF85A6")
                c.drawArc(RectF(42f, 44f, 214f, 170f), 180f, 180f, true, p)
                p.color = Color.parseColor("#6BA8EA")
                for (rx in listOf(42f, 214f, 64f, 198f)) {
                    c.drawCircle(rx, if (rx in listOf(42f, 214f)) 118f else 48f, 5f, p)
                }
            }
            "wave_bye" -> {
                drawMiniPet(c, p, 118f, 148f, 1.08f, seed.species, bodyColor, innerColor, "happy_closed")
                // Waving paw raised right
                p.color = bodyColor
                c.drawOval(RectF(176f, 96f, 216f, 152f), p)
                p.color = innerColor
                c.drawCircle(196f, 118f, 9f, p)
                p.style = Paint.Style.STROKE; p.strokeWidth = 5f; p.color = Color.parseColor("#3582CE")
                c.drawArc(RectF(166f, 70f, 224f, 130f), -80f, 60f, false, p)
                p.style = Paint.Style.FILL
            }
            "phone" -> {
                drawMiniPet(c, p, 122f, 126f, 1.02f, seed.species, bodyColor, innerColor, "happy_closed")
                p.color = Color.parseColor("#2B3040")
                c.drawRoundRect(RectF(96f, 168f, 160f, 228f), 12f, 12f, p)
                p.color = Color.parseColor("#AEE2FF")
                c.drawRoundRect(RectF(104f, 176f, 152f, 216f), 6f, 6f, p)
                drawStickerHeart(c, p, 128f, 196f, 11f, Color.parseColor("#F25C78"))
                drawStickerHeart(c, p, 200f, 64f, 16f, Color.parseColor("#F25C78"))
            }
            "star_crown" -> {
                drawMiniPet(c, p, 128f, 154f, 1.08f, seed.species, bodyColor, innerColor, "happy_closed")
                val crown = Path().apply {
                    moveTo(86f, 92f); lineTo(90f, 44f); lineTo(114f, 72f); lineTo(128f, 36f)
                    lineTo(142f, 72f); lineTo(166f, 44f); lineTo(170f, 92f); close()
                }
                p.color = Color.parseColor("#FFD166")
                c.drawPath(crown, p)
                p.color = Color.parseColor("#F25C78")
                c.drawCircle(128f, 78f, 7f, p)
                drawStar(c, p, 52f, 66f, 13f, Color.parseColor("#FFD166"))
                drawStar(c, p, 206f, 74f, 11f, Color.parseColor("#FFD166"))
            }
            // --- Viral Meme Trend poses ---
            "meme_no" -> {
                drawMiniPet(c, p, 128f, 158f, 1.06f, seed.species, bodyColor, innerColor, "pout")
                drawMemeBadge(c, p, 128f, 54f, "KHÔNG!", "#F2485B", 24f)
                drawAngerMark(c, p, 200f, 108f, 14f)
            }
            "meme_desonhe" -> {
                drawMiniPet(c, p, 128f, 152f, 1.08f, seed.species, bodyColor, innerColor, "open")
                p.color = Color.parseColor("#111318")
                c.drawRoundRect(RectF(72f, 124f, 122f, 152f), 8f, 8f, p)
                c.drawRoundRect(RectF(134f, 124f, 184f, 152f), 8f, 8f, p)
                c.drawRect(118f, 132f, 138f, 140f, p)
                drawMemeBadge(c, p, 128f, 54f, "ĐẾCH SỢ", "#2B3040", 22f)
                drawStar(c, p, 206f, 118f, 12f, Color.parseColor("#FFD166"))
            }
            "meme_votri" -> {
                drawMiniPet(c, p, 128f, 152f, 1.1f, seed.species, bodyColor, innerColor, "open")
                // Big blank wide eyes
                for (ex in listOf(102f, 154f)) {
                    p.color = Color.WHITE; c.drawCircle(ex, 144f, 16f, p)
                    p.style = Paint.Style.STROKE; p.strokeWidth = 3f; p.color = Color.parseColor("#2A2024"); c.drawCircle(ex, 144f, 16f, p); p.style = Paint.Style.FILL
                    p.color = Color.parseColor("#19171C"); c.drawCircle(ex, 144f, 5.5f, p)
                }
                for (k in 0..2) {
                    p.color = Color.parseColor("#9C8B7E")
                    c.drawCircle(104f + k * 24f, 58f, 7f, p)
                }
            }
            "meme_khinhbi" -> {
                drawMiniPet(c, p, 128f, 152f, 1.1f, seed.species, bodyColor, innerColor, "pout")
                p.color = Color.WHITE
                c.drawOval(RectF(86f, 130f, 118f, 154f), p)
                c.drawOval(RectF(138f, 130f, 170f, 154f), p)
                p.color = Color.parseColor("#19171C")
                c.drawCircle(110f, 144f, 6.5f, p)
                c.drawCircle(162f, 144f, 6.5f, p)
                p.color = bodyColor
                c.drawRect(82f, 126f, 174f, 140f, p)
                drawMemeBadge(c, p, 128f, 54f, "KHINH!", "#5D4E8C", 22f)
            }
            "meme_thea" -> {
                drawMiniPet(c, p, 120f, 156f, 1.06f, seed.species, bodyColor, innerColor, "open")
                p.color = Color.parseColor("#F25C78"); p.textSize = 54f; p.typeface = Typeface.DEFAULT_BOLD; p.textAlign = Paint.Align.CENTER
                c.drawText("?", 202f, 88f, p)
                drawMemeBadge(c, p, 110f, 54f, "THẾ Á?", "#E87A3E", 22f)
            }
            "meme_raden" -> {
                drawMiniPet(c, p, 128f, 160f, 1.04f, seed.species, bodyColor, innerColor, "happy_closed")
                val crown = Path().apply {
                    moveTo(92f, 108f); lineTo(98f, 66f); lineTo(116f, 92f); lineTo(128f, 56f)
                    lineTo(140f, 92f); lineTo(158f, 66f); lineTo(164f, 108f); close()
                }
                p.color = Color.parseColor("#FFD166"); c.drawPath(crown, p)
                drawStar(c, p, 52f, 88f, 13f, Color.parseColor("#5EC2F2"))
                drawMemeBadge(c, p, 128f, 44f, "RA DẺ", "#4D8BFF", 21f)
            }
            "meme_tinhieu" -> {
                drawMiniPet(c, p, 128f, 158f, 1.04f, seed.species, bodyColor, innerColor, "wink")
                p.style = Paint.Style.STROKE; p.strokeWidth = 6f; p.strokeCap = Paint.Cap.ROUND; p.color = Color.parseColor("#F25C78")
                c.drawArc(RectF(162f, 42f, 224f, 104f), -70f, 85f, false, p)
                c.drawArc(RectF(176f, 28f, 238f, 90f), -70f, 85f, false, p)
                p.style = Paint.Style.FILL
                drawStickerHeart(c, p, 192f, 76f, 14f, Color.parseColor("#F25C78"))
                drawMemeBadge(c, p, 96f, 54f, "TÍN HIỆU", "#F25C78", 20f)
            }
            "meme_cuutui" -> {
                drawMiniPet(c, p, 128f, 160f, 1.04f, seed.species, bodyColor, innerColor, "open")
                drawMemeBadge(c, p, 128f, 52f, "CỨU TUI!", "#E5484D", 23f)
                p.color = Color.parseColor("#F2485B"); p.textSize = 46f; p.typeface = Typeface.DEFAULT_BOLD; p.textAlign = Paint.Align.CENTER
                c.drawText("!", 48f, 132f, p); c.drawText("!", 208f, 132f, p)
            }
            "meme_quadinh" -> {
                drawMiniPet(c, p, 128f, 158f, 1.05f, seed.species, bodyColor, innerColor, "happy_closed")
                drawMemeBadge(c, p, 128f, 52f, "QUÁ ĐỈNH", "#FF5C38", 22f)
                drawStar(c, p, 52f, 108f, 14f, Color.parseColor("#FFD166"))
                drawStar(c, p, 206f, 114f, 14f, Color.parseColor("#FF7A59"))
            }
            "meme_onma" -> {
                drawMiniPet(c, p, 128f, 148f, 0.98f, seed.species, bodyColor, innerColor, "happy_closed")
                for (fx in listOf(64f, 128f, 192f)) {
                    val fp = Path().apply { moveTo(fx - 26f, 232f); lineTo(fx, 184f); lineTo(fx + 26f, 232f); close() }
                    p.color = Color.parseColor("#FF7043"); c.drawPath(fp, p)
                    val fi = Path().apply { moveTo(fx - 13f, 232f); lineTo(fx, 202f); lineTo(fx + 13f, 232f); close() }
                    p.color = Color.parseColor("#FFD54F"); c.drawPath(fi, p)
                }
                drawMemeBadge(c, p, 128f, 52f, "ỔN MÀ", "#FF7043", 22f)
            }
            "meme_oidoioi" -> {
                for (k in 0 until 8) {
                    val ang = k * Math.PI / 4
                    drawStar(c, p, (128 + Math.cos(ang) * 86).toFloat(), (148 + Math.sin(ang) * 74).toFloat(), 13f,
                        Color.parseColor(listOf("#FFD166", "#FF7597", "#7CE0C3", "#A78BFA")[k % 4]))
                }
                drawMiniPet(c, p, 128f, 158f, 1.0f, seed.species, bodyColor, innerColor, "open")
                drawMemeBadge(c, p, 128f, 50f, "ỐI DỒI ÔI", "#8B5CF6", 20f)
            }
            "meme_cuoideu" -> {
                drawMiniPet(c, p, 128f, 154f, 1.1f, seed.species, bodyColor, innerColor, "wink")
                drawStar(c, p, 54f, 70f, 12f, Color.parseColor("#FF85A6"))
                drawMemeBadge(c, p, 128f, 52f, "HEHE", "#E06D4C", 22f)
            }
            "meme_batluc" -> {
                drawMiniPet(c, p, 128f, 162f, 1.04f, seed.species, bodyColor, innerColor, "sleep")
                p.color = bodyColor; c.drawOval(RectF(66f, 124f, 126f, 180f), p)
                p.color = innerColor; c.drawCircle(96f, 152f, 13f, p)
                drawMemeBadge(c, p, 128f, 52f, "BẤT LỰC", "#607D8B", 22f)
            }
            "meme_hetcuu" -> {
                drawMiniPet(c, p, 128f, 168f, 1.06f, seed.species, bodyColor, innerColor, "sad")
                drawMemeBadge(c, p, 128f, 52f, "HẾT CỨU", "#6B7280", 22f)
                drawTearDrop(c, p, 200f, 108f, 12f, Color.parseColor("#65B7F3"))
            }
            "meme_deadline" -> {
                drawMiniPet(c, p, 128f, 134f, 0.96f, seed.species, bodyColor, innerColor, "open")
                // Laptop
                p.color = Color.parseColor("#3B4252"); c.drawRoundRect(RectF(64f, 178f, 192f, 224f), 10f, 10f, p)
                p.color = Color.parseColor("#88C0D0"); c.drawRoundRect(RectF(74f, 186f, 182f, 214f), 6f, 6f, p)
                drawMemeBadge(c, p, 128f, 50f, "DEADLINE", "#E5484D", 20f)
            }
            "meme_chaytui" -> {
                drawMiniPet(c, p, 128f, 128f, 0.9f, seed.species, bodyColor, innerColor, "sad")
                p.color = Color.parseColor("#7C533E"); c.drawRoundRect(RectF(74f, 172f, 182f, 228f), 14f, 14f, p)
                p.color = Color.parseColor("#4A3024"); c.drawRoundRect(RectF(90f, 180f, 166f, 206f), 8f, 8f, p)
                drawTearDrop(c, p, 196f, 122f, 11f, Color.parseColor("#65B7F3"))
                drawMemeBadge(c, p, 128f, 50f, "CHÁY TÚI", "#8D6E63", 21f)
            }
            "meme_lixi" -> {
                drawMiniPet(c, p, 128f, 122f, 0.88f, seed.species, bodyColor, innerColor, "happy_closed")
                p.color = Color.parseColor("#E63946"); c.drawRoundRect(RectF(80f, 162f, 176f, 232f), 12f, 12f, p)
                p.style = Paint.Style.STROKE; p.strokeWidth = 5f; p.color = Color.parseColor("#FFD166"); c.drawRoundRect(RectF(80f, 162f, 176f, 232f), 12f, 12f, p); p.style = Paint.Style.FILL
                p.color = Color.parseColor("#FFD166"); c.drawCircle(128f, 196f, 15f, p)
                drawStickerHeart(c, p, 128f, 196f, 9f, Color.parseColor("#E63946"))
                drawMemeBadge(c, p, 128f, 48f, "LÌ XÌ ĐÊ", "#D93848", 21f)
            }
            "meme_xinvia" -> {
                p.style = Paint.Style.STROKE; p.strokeWidth = 8f; p.color = Color.parseColor("#F6B73C")
                c.drawOval(RectF(86f, 54f, 170f, 78f), p); p.style = Paint.Style.FILL
                drawMiniPet(c, p, 128f, 146f, 0.98f, seed.species, bodyColor, innerColor, "happy_closed")
                p.color = bodyColor
                c.drawOval(RectF(108f, 176f, 128f, 224f), p); c.drawOval(RectF(128f, 176f, 148f, 224f), p)
                drawStar(c, p, 52f, 92f, 13f, Color.parseColor("#FFD166"))
                drawStar(c, p, 206f, 92f, 13f, Color.parseColor("#FFD166"))
                drawMemeBadge(c, p, 128f, 38f, "XIN VÍA", "#E6A222", 20f)
            }
            "meme_sus" -> {
                drawMiniPet(c, p, 128f, 158f, 1.04f, seed.species, bodyColor, innerColor, "pout")
                p.style = Paint.Style.STROKE; p.strokeWidth = 9f; p.color = Color.parseColor("#3C4658")
                c.drawLine(146f, 166f, 188f, 208f, p)
                p.style = Paint.Style.FILL; p.color = Color.argb(120, 170, 225, 255); c.drawCircle(116f, 142f, 30f, p)
                p.style = Paint.Style.STROKE; p.strokeWidth = 7f; p.color = Color.parseColor("#3C4658"); c.drawCircle(116f, 142f, 30f, p); p.style = Paint.Style.FILL
                drawMemeBadge(c, p, 128f, 52f, "ĐÁNG NGỜ", "#3C4658", 20f)
            }
            "meme_bonk" -> {
                drawMiniPet(c, p, 128f, 162f, 1.02f, seed.species, bodyColor, innerColor, "open")
                p.strokeWidth = 10f; p.color = Color.parseColor("#8B5F49"); p.style = Paint.Style.STROKE; c.drawLine(162f, 94f, 212f, 58f, p); p.style = Paint.Style.FILL
                p.color = Color.parseColor("#F25C78"); c.drawRoundRect(RectF(126f, 68f, 182f, 110f), 12f, 12f, p)
                drawStar(c, p, 72f, 92f, 15f, Color.parseColor("#FFD166"))
                drawMemeBadge(c, p, 92f, 48f, "BONK!", "#F25C78", 21f)
            }
            "meme_slay" -> {
                drawMiniPet(c, p, 128f, 160f, 1.04f, seed.species, bodyColor, innerColor, "wink")
                val crown = Path().apply {
                    moveTo(96f, 108f); lineTo(100f, 76f); lineTo(116f, 96f); lineTo(128f, 68f)
                    lineTo(140f, 96f); lineTo(156f, 76f); lineTo(160f, 108f); close()
                }
                p.color = Color.parseColor("#FF7A9C"); c.drawPath(crown, p)
                drawStar(c, p, 52f, 112f, 14f, Color.parseColor("#FFD166"))
                drawStar(c, p, 204f, 102f, 14f, Color.parseColor("#FF7A9C"))
                drawMemeBadge(c, p, 128f, 46f, "SLAY!", "#D9468F", 22f)
            }
            "meme_wait" -> {
                drawMiniPet(c, p, 128f, 160f, 1.04f, seed.species, bodyColor, innerColor, "open")
                drawMemeBadge(c, p, 128f, 52f, "KHOAN ĐÃ", "#F59E0B", 20f)
                p.color = Color.parseColor("#F59E0B"); p.textSize = 44f; p.typeface = Typeface.DEFAULT_BOLD; p.textAlign = Paint.Align.CENTER
                c.drawText("✋", 198f, 156f, p)
            }
            "meme_agree" -> {
                drawMiniPet(c, p, 128f, 160f, 1.05f, seed.species, bodyColor, innerColor, "happy_closed")
                drawMemeBadge(c, p, 128f, 52f, "CHUẨN!", "#10B981", 23f)
                drawStar(c, p, 54f, 110f, 13f, Color.parseColor("#FFD166"))
                drawStar(c, p, 204f, 110f, 13f, Color.parseColor("#10B981"))
            }
            "meme_loading" -> {
                drawMiniPet(c, p, 128f, 164f, 1.02f, seed.species, bodyColor, innerColor, "open")
                p.style = Paint.Style.STROKE; p.strokeWidth = 9f; p.color = Color.parseColor("#D5DCEB")
                c.drawCircle(128f, 70f, 26f, p)
                p.color = Color.parseColor("#6366F1")
                c.drawArc(RectF(102f, 44f, 154f, 96f), -90f, 210f, false, p)
                p.style = Paint.Style.FILL
                drawMemeBadge(c, p, 128f, 216f, "TẢI NÃO...", "#6366F1", 19f)
            }
            else -> {
                drawMiniPet(c, p, 128f, 140f, 1.15f, seed.species, bodyColor, innerColor, "open")
            }
        }
        return bmp
    }

    private fun drawMiniPaws(c: Canvas, p: Paint, cx: Float, cy: Float, spread: Float, body: Int, inner: Int) {
        val isLight = Color.red(body) * 0.299 + Color.green(body) * 0.587 + Color.blue(body) * 0.114 > 210
        val outP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 3f; color = Color.parseColor("#CCC2CA")
        }
        for (dir in listOf(-1f, 1f)) {
            val r = RectF(cx + dir * spread - 17f, cy - 14f, cx + dir * spread + 17f, cy + 16f)
            p.color = body
            c.drawOval(r, p)
            if (isLight) c.drawOval(r, outP)
            p.color = inner
            c.drawCircle(cx + dir * spread, cy + 2f, 7f, p)
        }
    }

    private fun drawTearDrop(c: Canvas, p: Paint, cx: Float, cy: Float, r: Float, color: Int) {
        p.color = color
        val path = Path().apply {
            moveTo(cx, cy - r * 1.4f)
            cubicTo(cx + r * 1.1f, cy - r * 0.1f, cx + r, cy + r, cx, cy + r)
            cubicTo(cx - r, cy + r, cx - r * 1.1f, cy - r * 0.1f, cx, cy - r * 1.4f)
            close()
        }
        c.drawPath(path, p)
    }

    private fun drawAngerMark(c: Canvas, p: Paint, cx: Float, cy: Float, r: Float) {
        val st = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 6f; strokeCap = Paint.Cap.ROUND; color = Color.parseColor("#F2485B")
        }
        val d = r * 0.55f
        c.drawArc(RectF(cx - r, cy - r, cx - r * 0.12f, cy - r * 0.12f), 10f, 80f, false, st)
        c.drawArc(RectF(cx + r * 0.12f, cy - r, cx + r, cy - r * 0.12f), 90f, 80f, false, st)
        c.drawArc(RectF(cx - r, cy + d * 0.18f, cx - r * 0.12f, cy + r), 270f, 80f, false, st)
        c.drawArc(RectF(cx + r * 0.12f, cy + d * 0.18f, cx + r, cy + r), 190f, 80f, false, st)
    }

    private fun drawStar(c: Canvas, p: Paint, cx: Float, cy: Float, outer: Float, color: Int) {
        p.color = color
        val path = Path()
        val inner = outer * 0.42f
        for (i in 0 until 10) {
            val ang = -Math.PI / 2 + i * Math.PI / 5
            val rad = if (i % 2 == 0) outer else inner
            val x = (cx + Math.cos(ang) * rad).toFloat()
            val y = (cy + Math.sin(ang) * rad).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        c.drawPath(path, p)
    }

    private fun drawMiniPet(
        c: Canvas, p: Paint, cx: Float, cy: Float, s: Float,
        species: String, body: Int, inner: Int, mood: String
    ) {
        val isLight = Color.red(body) * 0.299 + Color.green(body) * 0.587 + Color.blue(body) * 0.114 > 210
        val outlineP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f * s
            color = Color.parseColor("#CFC4CC")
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
                val tip = if (species == "fox") 72f * s else 66f * s
                val earL = Path().apply { moveTo(cx - 52f * s, cy - 4f * s); lineTo(cx - 46f * s, cy - tip); lineTo(cx - 10f * s, cy - 30f * s); close() }
                val earR = Path().apply { moveTo(cx + 52f * s, cy - 4f * s); lineTo(cx + 46f * s, cy - tip); lineTo(cx + 10f * s, cy - 30f * s); close() }
                c.drawPath(earL, p)
                c.drawPath(earR, p)
                if (isLight) { c.drawPath(earL, outlineP); c.drawPath(earR, outlineP) }
                p.color = inner
                val iL = Path().apply { moveTo(cx - 44f * s, cy - 12f * s); lineTo(cx - 41f * s, cy - tip + 14f * s); lineTo(cx - 18f * s, cy - 30f * s); close() }
                val iR = Path().apply { moveTo(cx + 44f * s, cy - 12f * s); lineTo(cx + 41f * s, cy - tip + 14f * s); lineTo(cx + 18f * s, cy - 30f * s); close() }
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
        if (species == "shiba") {
            p.color = inner
            c.drawOval(RectF(cx - 28f * s, cy - 28f * s, cx - 14f * s, cy - 19f * s), p)
            c.drawOval(RectF(cx + 14f * s, cy - 28f * s, cx + 28f * s, cy - 19f * s), p)
        }

        val ey = if (species == "frog") cy - 34f * s else cy - 4f * s
        val ex = if (species == "frog") 32f * s else 24f * s
        val isDark = Color.red(body) * 0.299 + Color.green(body) * 0.587 + Color.blue(body) * 0.114 < 80
        val eyeColor = if (isDark || species == "frog") Color.WHITE else Color.parseColor("#2A2024")
        val strokeP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 5f * s
            strokeCap = Paint.Cap.ROUND
            color = eyeColor
        }

        when (mood) {
            "love" -> {
                drawStickerHeart(c, p, cx - ex, ey, 12f * s, Color.parseColor("#F25C78"))
                drawStickerHeart(c, p, cx + ex, ey, 12f * s, Color.parseColor("#F25C78"))
            }
            "shy", "happy_closed" -> {
                c.drawArc(RectF(cx - ex - 12f * s, ey - 8f * s, cx - ex + 12f * s, ey + 10f * s), 190f, 160f, false, strokeP)
                c.drawArc(RectF(cx + ex - 12f * s, ey - 8f * s, cx + ex + 12f * s, ey + 10f * s), 190f, 160f, false, strokeP)
            }
            "kiss" -> {
                c.drawArc(RectF(cx - ex - 12f * s, ey - 6f * s, cx - ex + 12f * s, ey + 10f * s), 10f, 160f, false, strokeP)
                c.drawArc(RectF(cx + ex - 12f * s, ey - 6f * s, cx + ex + 12f * s, ey + 10f * s), 10f, 160f, false, strokeP)
            }
            "wink" -> {
                p.color = eyeColor
                c.drawCircle(cx - ex, ey, 12f * s, p)
                if (eyeColor == Color.WHITE) { p.color = Color.parseColor("#1C1C22"); c.drawCircle(cx - ex, ey, 6.2f * s, p) }
                p.color = Color.WHITE; c.drawCircle(cx - ex - 3.5f * s, ey - 4f * s, 3.2f * s, p)
                c.drawArc(RectF(cx + ex - 12f * s, ey - 8f * s, cx + ex + 12f * s, ey + 10f * s), 190f, 160f, false, strokeP)
            }
            "sleep" -> {
                c.drawArc(RectF(cx - ex - 12f * s, ey - 6f * s, cx - ex + 12f * s, ey + 10f * s), 10f, 160f, false, strokeP)
                c.drawArc(RectF(cx + ex - 12f * s, ey - 6f * s, cx + ex + 12f * s, ey + 10f * s), 10f, 160f, false, strokeP)
            }
            "sad" -> {
                c.drawLine(cx - ex - 11f * s, ey + 4f * s, cx - ex + 10f * s, ey - 5f * s, strokeP)
                c.drawLine(cx + ex + 11f * s, ey + 4f * s, cx + ex - 10f * s, ey - 5f * s, strokeP)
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
        p.color = if (mood == "shy") Color.parseColor("#D8FF89AB") else Color.parseColor("#AAFFA4BE")
        c.drawOval(RectF(cx - 48f * s, cy + 10f * s, cx - 24f * s, cy + 25f * s), p)
        c.drawOval(RectF(cx + 24f * s, cy + 10f * s, cx + 48f * s, cy + 25f * s), p)

        // Nose & mouth
        p.color = if (isDark) inner else Color.parseColor("#422C24")
        if (mood == "kiss") {
            val mp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = 3.5f * s; strokeCap = Paint.Cap.ROUND; color = Color.parseColor("#F25C78")
            }
            c.drawArc(RectF(cx - 6f * s, cy + 5f * s, cx + 6f * s, cy + 15f * s), -90f, 180f, false, mp)
            c.drawArc(RectF(cx - 6f * s, cy + 13f * s, cx + 6f * s, cy + 23f * s), -90f, 180f, false, mp)
        } else {
            c.drawOval(RectF(cx - 6f * s, cy + 6f * s, cx + 6f * s, cy + 14f * s), p)
            val mouthP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 3f * s
                strokeCap = Paint.Cap.ROUND
                color = p.color
            }
            if (mood == "sad" || mood == "pout") {
                c.drawArc(RectF(cx - 12f * s, cy + 16f * s, cx + 12f * s, cy + 30f * s), 195f, 150f, false, mouthP)
            } else {
                c.drawArc(RectF(cx - 14f * s, cy + 10f * s, cx, cy + 24f * s), 0f, 165f, false, mouthP)
                c.drawArc(RectF(cx, cy + 10f * s, cx + 14f * s, cy + 24f * s), 15f, 165f, false, mouthP)
            }
        }
    }

    private fun drawMemeBadge(c: Canvas, p: Paint, cx: Float, cy: Float, text: String, bgHex: String, textSizePx: Float) {
        p.typeface = Typeface.DEFAULT_BOLD
        p.textAlign = Paint.Align.CENTER
        p.textSize = textSizePx
        val tw = p.measureText(text)
        val padX = 18f
        val halfH = textSizePx * 0.85f
        val rect = RectF(cx - tw * 0.5f - padX, cy - halfH, cx + tw * 0.5f + padX, cy + halfH)
        p.color = Color.parseColor(bgHex)
        c.drawRoundRect(rect, halfH, halfH, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 4f; p.color = Color.WHITE
        c.drawRoundRect(rect, halfH, halfH, p)
        p.style = Paint.Style.FILL; p.color = Color.WHITE
        val base = rect.centerY() - (p.descent() + p.ascent()) * 0.5f
        c.drawText(text, rect.centerX(), base, p)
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
            "❤️", "🥰", "😘", "🥺", "😂", "🤣", "😊", "😭", "🤗", "😍", "🫶", "💕",
            "💖", "✨", "🔥", "👍", "🙏", "🐱", "🐾", "☀️", "😴", "🎉", "💯", "😢"
        )

        val EMOJI_CATEGORIES: List<Pair<String, List<String>>> = listOf(
            "❤️" to listOf(
                "❤️", "🩷", "🧡", "💛", "💚", "💙", "🩵", "💜", "🤎", "🖤", "🤍", "💔",
                "❤️‍🔥", "❤️‍🩹", "❣️", "💕", "💞", "💓", "💗", "💖", "💘", "💝", "💟", "🫶",
                "😍", "🥰", "😘", "😗", "😙", "😚", "🤗", "🥺", "🥹", "😊", "☺️", "🤭",
                "😳", "💋", "💌", "💐", "🌹", "🥀", "🌷", "🌸", "🌺", "🌻", "🌼", "💍",
                "💎", "🧸", "🎀", "🎁", "✨", "💫"
            ),
            "😄" to listOf(
                "😀", "😃", "😄", "😁", "😆", "😅", "🤣", "😂", "🙂", "🙃", "🫠", "😉",
                "😊", "😇", "😋", "😛", "😜", "🤪", "😝", "🤑", "🫣", "🤫", "🤔", "🫡",
                "🤐", "🤨", "😐", "😑", "😶", "😏", "😒", "🙄", "😬", "😌", "😔", "😪",
                "🤤", "😴", "😷", "🤒", "🤕", "🤢", "🤮", "🤧", "🥵", "🥶", "🥴", "😵",
                "🤯", "🤠", "🥳", "🥸", "😎", "🤓", "🧐", "😕", "🫤", "😟", "🙁", "😮",
                "😯", "😲", "😢", "😭", "😤", "😡"
            ),
            "👋" to listOf(
                "👋", "🤚", "🖐️", "✋", "🖖", "🫱", "🫲", "🫳", "🫴", "👌", "🤌", "🤏",
                "✌️", "🤞", "🫰", "🤟", "🤘", "🤙", "👈", "👉", "👆", "🖕", "👇", "☝️",
                "👍", "👎", "✊", "👊", "🤛", "🤜", "👏", "🙌", "👐", "🤲", "🤝", "🙏",
                "💪", "🦾", "✍️", "💅", "🤳", "🫂", "🫶", "👀", "👁️", "👅", "👄", "🧠"
            ),
            "🐱" to listOf(
                "🐱", "🐈", "🐈‍⬛", "😺", "😸", "😹", "😻", "😼", "😽", "🙀", "😿", "😾",
                "🐾", "🐶", "🐕", "🐩", "🐺", "🦊", "🦝", "🐻", "🐻‍❄️", "🐼", "🐨", "🐯",
                "🦁", "🐮", "🐷", "🐽", "🐸", "🐵", "🙈", "🙉", "🙊", "🐔", "🐧", "🐦",
                "🐥", "🦆", "🦉", "🦇", "🐴", "🦄", "🐝", "🐛", "🦋", "🐌", "🐞", "🐢",
                "🐍", "🐙", "🦑", "🐬", "🐳", "🐋", "🦈", "🐇", "🐰", "🐹", "🐭", "🐿️"
            ),
            "🍜" to listOf(
                "🍜", "🍲", "🍛", "🍚", "🍙", "🍘", "🍱", "🥟", "🍤", "🍣", "🍢", "🍡",
                "🍞", "🥐", "🥖", "🥨", "🥯", "🥞", "🧇", "🍳", "🥓", "🥩", "🍗", "🍖",
                "🌭", "🍔", "🍟", "🍕", "🥪", "🌮", "🌯", "🥗", "🍝", "🍿", "🧈", "🍰",
                "🎂", "🧁", "🥧", "🍫", "🍬", "🍭", "🍮", "🍯", "🍩", "🍪", "🍦", "🍨",
                "🍓", "🍒", "🍑", "🍉", "🍊", "🍋", "🍌", "🍍", "🥭", "🍎", "🍇", "🧋",
                "☕", "🍵", "🥛", "🧃", "🍺", "🥂"
            ),
            "🎉" to listOf(
                "🎉", "🎊", "🎈", "🎀", "🎁", "🎂", "🎄", "🎃", "🧨", "🎆", "🎇", "✨",
                "🎮", "🕹️", "🎲", "🎯", "🏆", "🥇", "🥈", "🥉", "⚽", "🏀", "🏐", "🎾",
                "🏓", "🏸", "🎸", "🎹", "🎧", "🎤", "🎵", "🎶", "🎬", "📸", "📱", "💻",
                "⌨️", "🖥️", "📚", "📖", "✏️", "📝", "📌", "💡", "🔑", "🛍️", "💰", "💵"
            ),
            "☀️" to listOf(
                "☀️", "🌤️", "⛅", "🌥️", "☁️", "🌦️", "🌧️", "⛈️", "🌩️", "🌨️", "❄️", "🌈",
                "🌙", "⭐", "🌟", "💫", "⚡", "🔥", "💧", "🌊", "🍀", "🌿", "🌱", "🌴",
                "🌵", "🍁", "🍂", "🏠", "🏡", "🏢", "🏫", "🏥", "☕", "🚗", "🚕", "🚌",
                "🏍️", "🚲", "✈️", "🚀", "🛸", "⏰", "⌛", "✅", "❌", "💯", "❗", "❓"
            )
        )

        val KAOMOJI_LIST: List<String> = listOf(
            "(づ￣ ³￣)づ", "(つ≧▽≦)つ", "(っ˘̩╭╮˘̩)っ", "(´,,•ω•,,)♡", "(♡˙︶˙♡)", "(=^･ω･^=)",
            "(•ᴗ•)", "(≧▽≦)", "(*^▽^*)", "(｡•́︿•̀｡)", "(╯°□°）╯", "(¬‿¬)",
            "ʕ•ᴥ•ʔ", "(´･ω･`)", "٩(ˊᗜˋ*)و", "✧(｡•̀ᴗ-)✧", "(╥﹏╥)", "(✿◠‿◠)",
            "(*/ω＼*)", "(｡♥‿♥｡)", "(ง •̀_•́)ง", "¯\\_(ツ)_/¯", "(¬_¬)", "(°ロ°) !",
            "(=^-ω-^=)", "(๑>◡<๑)", "(っ'-')╮=͟͟͞♡", "(づ｡◕‿‿◕｡)づ", "(*≧ω≦)", "(˘︶˘).｡*♡"
        )

        private val BUILT_IN_GIFS = listOf(
            // Viral Meme Trend GIFs (16)
            Triple("meme_no.gif", "KHÔNG!", "meme"),
            Triple("meme_sideeye.gif", "Khinh bỉ", "meme"),
            Triple("meme_stare.gif", "Vô tri", "meme"),
            Triple("meme_bonk.gif", "Bonk", "meme"),
            Triple("meme_fine.gif", "Ổn mà", "meme"),
            Triple("meme_mindblown.gif", "Ối dồi ôi", "meme"),
            Triple("meme_panic.gif", "Cứu tui", "meme"),
            Triple("meme_dealwithit.gif", "Đếch sợ", "meme"),
            Triple("meme_loading.gif", "Tải não", "meme"),
            Triple("meme_broke.gif", "Cháy túi", "meme"),
            Triple("meme_xinvia.gif", "Xin vía", "meme"),
            Triple("meme_fire.gif", "Quá đỉnh", "meme"),
            Triple("meme_sus.gif", "Đáng ngờ", "meme"),
            Triple("meme_smirk.gif", "Cười đểu", "meme"),
            Triple("meme_facepalm.gif", "Bất lực", "meme"),
            Triple("meme_lixi.gif", "Lì xì đê", "meme"),
            // Love & Affection GIFs (10)
            Triple("love_hug.gif", "Ôm chặt", "love"),
            Triple("love_kiss.gif", "Hôn gió", "love"),
            Triple("love_miss.gif", "Nhớ em", "love"),
            Triple("love_heart.gif", "Yêu lắm", "love"),
            Triple("love_shy.gif", "Ngại quá", "love"),
            Triple("love_bouquet.gif", "Tặng hoa", "love"),
            Triple("love_letter.gif", "Thư tình", "love"),
            Triple("love_pat.gif", "Xoa đầu", "love"),
            Triple("love_cuddle.gif", "Đắp chăn", "love"),
            Triple("love_goodnight.gif", "Ngủ ngon", "love"),
            // Everyday GIFs (10)
            Triple("daily_morning.gif", "Chào sáng", "daily"),
            Triple("daily_eat.gif", "Ăn cơm", "daily"),
            Triple("daily_boba.gif", "Trà sữa", "daily"),
            Triple("daily_date.gif", "Đi chơi", "daily"),
            Triple("daily_cry.gif", "Khóc nhè", "daily"),
            Triple("daily_cheer.gif", "Cố lên", "daily"),
            Triple("daily_laugh.gif", "Cười xỉu", "daily"),
            Triple("daily_angry.gif", "Dỗi rồi", "daily"),
            Triple("daily_run.gif", "Đang tới", "daily"),
            Triple("daily_ok.gif", "Ok luôn", "daily")
        )

        private val BUILT_IN_PACK_STICKERS = listOf(
            // Pack 1: cat_bua (12)
            Triple("cat_khinh.png", "Khinh đời", "cat_bua"),
            Triple("cat_scream.png", "Hét thất thanh", "cat_bua"),
            Triple("cat_judge.png", "Nhìn gì?", "cat_bua"),
            Triple("cat_nap.png", "Ngủ trương", "cat_bua"),
            Triple("cat_eat_fish.png", "Đớp cá", "cat_bua"),
            Triple("cat_box.png", "Trốn nè", "cat_bua"),
            Triple("cat_angry_hiss.png", "Xù lông", "cat_bua"),
            Triple("cat_smug_sip.png", "Húp trà", "cat_bua"),
            Triple("cat_blep.png", "Lè lưỡi", "cat_bua"),
            Triple("cat_cry_dramatic.png", "Khóc lụt", "cat_bua"),
            Triple("cat_rich.png", "Hoàng thượng", "cat_bua"),
            Triple("cat_wave.png", "Gọi boss", "cat_bua"),
            // Pack 2: office (12)
            Triple("off_ot.png", "Tăng ca", "office"),
            Triple("off_salary.png", "Về lương!", "office"),
            Triple("off_tired_laptop.png", "Gục phím", "office"),
            Triple("off_coffee_iv.png", "Cần cafe", "office"),
            Triple("off_ok_boss.png", "Dạ sếp!", "office"),
            Triple("off_meeting.png", "Đang họp", "office"),
            Triple("off_leave.png", "Xin nghỉ", "office"),
            Triple("off_done.png", "Xong việc!", "office"),
            Triple("off_deadline.png", "Deadline!", "office"),
            Triple("off_weekend.png", "Cuối tuần!", "office"),
            Triple("off_monday.png", "Thứ hai...", "office"),
            Triple("off_sleep_desk.png", "Ngủ gật", "office"),
            // Pack 3: tet (12)
            Triple("tet_lixi.png", "Lì xì đê!", "tet"),
            Triple("tet_chucmung.png", "Chúc Tết!", "tet"),
            Triple("tet_tiendao.png", "Tiền vô!", "tet"),
            Triple("tet_banhchung.png", "Bánh chưng", "tet"),
            Triple("tet_hoa_dao.png", "Hoa đào", "tet"),
            Triple("tet_hoa_mai.png", "Hoa mai", "tet"),
            Triple("tet_phao.png", "Pháo hoa", "tet"),
            Triple("tet_denlong.png", "Đèn lồng", "tet"),
            Triple("tet_xin_via.png", "Xin vía", "tet"),
            Triple("tet_sinh_nhat.png", "Sinh nhật!", "tet"),
            Triple("tet_noel.png", "Noel vui!", "tet"),
            Triple("tet_party.png", "Quẩy lên!", "tet"),
            // Pack 4: couple (12)
            Triple("cp_goodnight.png", "Ngủ ngoan", "couple"),
            Triple("cp_miss_u.png", "Nhớ quá", "couple"),
            Triple("cp_hold_hand.png", "Nắm tay", "couple"),
            Triple("cp_couple_tea.png", "Uống chung", "couple"),
            Triple("cp_hug_tight.png", "Ôm trọn", "couple"),
            Triple("cp_kiss_spam.png", "Chụt chụt", "couple"),
            Triple("cp_movie.png", "Xem phim", "couple"),
            Triple("cp_anniv.png", "Kỷ niệm!", "couple"),
            Triple("cp_promise.png", "Móc ngoéo", "couple"),
            Triple("cp_carry.png", "Chở đi chơi", "couple"),
            Triple("cp_flower_you.png", "Tặng bé", "couple"),
            Triple("cp_forever.png", "Mãi bên nhau", "couple"),
            // Pack 5: food (12)
            Triple("fd_trasua.png", "Trà sữa!", "food"),
            Triple("fd_pho.png", "Làm tô phở", "food"),
            Triple("fd_banhmi.png", "Bánh mì!", "food"),
            Triple("fd_lau.png", "Đi ăn lẩu", "food"),
            Triple("fd_nuong.png", "Đồ nướng", "food"),
            Triple("fd_ga_ran.png", "Gà rán", "food"),
            Triple("fd_pizza.png", "Pizza đê!", "food"),
            Triple("fd_kem.png", "Ăn kem", "food"),
            Triple("fd_nuoc_ngot.png", "Cụng ly!", "food"),
            Triple("fd_no_cang.png", "No căng", "food"),
            Triple("fd_them.png", "Thèm quá", "food"),
            Triple("fd_tra_da.png", "Trà đá!", "food")
        )

        private val BUILT_IN_STICKERS = listOf(
            // Viral Meme Trend Stickers (24)
            StickerSeed("m_no", "KHÔNG!", "meme", "#FFE7E7", "#FFFFFF", "#FFB0C8", "cat", "meme_no"),
            StickerSeed("m_desonhe", "Đếch sợ nhé", "meme", "#E7F0FC", "#232530", "#FFA4BE", "cat", "meme_desonhe"),
            StickerSeed("m_votri", "Vô tri", "meme", "#FFF4E6", "#E39A50", "#FFF0DC", "shiba", "meme_votri"),
            StickerSeed("m_khinhbi", "Khinh bỉ", "meme", "#F1EEF8", "#262833", "#FFA4BE", "cat", "meme_khinhbi"),
            StickerSeed("m_thea", "Thế á?", "meme", "#FFF0E2", "#E39A50", "#FFEAD0", "shiba", "meme_thea"),
            StickerSeed("m_raden", "Ra dẻ", "meme", "#E8F0FF", "#8B5F49", "#E6C8B0", "bear", "meme_raden"),
            StickerSeed("m_tinhieu", "Ra tín hiệu", "meme", "#FFE6F0", "#FFFFFF", "#FFB2C9", "bunny", "meme_tinhieu"),
            StickerSeed("m_cuutui", "Cứu tui", "meme", "#E6F8E8", "#70BA78", "#B4E6B8", "frog", "meme_cuutui"),
            StickerSeed("m_quadinh", "Quá đỉnh", "meme", "#FFEFE2", "#E07D4C", "#FFF1E3", "fox", "meme_quadinh"),
            StickerSeed("m_onma", "Ổn mà", "meme", "#FFF0D8", "#E5A055", "#FFF2DF", "shiba", "meme_onma"),
            StickerSeed("m_oidoioi", "Ối dồi ôi", "meme", "#F4EBFF", "#FFFFFF", "#FFB2C9", "bunny", "meme_oidoioi"),
            StickerSeed("m_cuoideu", "Cười đểu", "meme", "#FFF1EA", "#E07D4C", "#FFF1E3", "fox", "meme_cuoideu"),
            StickerSeed("m_batluc", "Bất lực", "meme", "#ECEFF1", "#8B5F49", "#E6C8B0", "bear", "meme_batluc"),
            StickerSeed("m_hetcuu", "Hết cứu", "meme", "#EFEFF4", "#8FA4BE", "#DCE6F2", "cat", "meme_hetcuu"),
            StickerSeed("m_deadline", "Deadline", "meme", "#FFECEC", "#22232B", "#FFA4BE", "cat", "meme_deadline"),
            StickerSeed("m_chaytui", "Cháy túi", "meme", "#F4EFEA", "#9B6F57", "#ECD0B8", "bear", "meme_chaytui"),
            StickerSeed("m_lixi", "Lì xì đê", "meme", "#FFF4DF", "#FFFFFF", "#FFB2C9", "cat", "meme_lixi"),
            StickerSeed("m_xinvia", "Xin vía", "meme", "#FFF8E0", "#FFFFFF", "#FFB2C9", "cat", "meme_xinvia"),
            StickerSeed("m_sus", "Đáng ngờ", "meme", "#E8EDF5", "#8FA4BE", "#DCE6F2", "cat", "meme_sus"),
            StickerSeed("m_bonk", "Bonk", "meme", "#FFF1DF", "#E39A50", "#FFF0DC", "shiba", "meme_bonk"),
            StickerSeed("m_slay", "Slay", "meme", "#FDE8F3", "#E07D4C", "#FFF1E3", "fox", "meme_slay"),
            StickerSeed("m_wait", "Khoan đã", "meme", "#FFF6DC", "#FFFFFF", "#FFB2C9", "bunny", "meme_wait"),
            StickerSeed("m_agree", "Chuẩn luôn", "meme", "#E3F7EF", "#70BA78", "#B4E6B8", "frog", "meme_agree"),
            StickerSeed("m_loading", "Tải não...", "meme", "#EEF2F8", "#FFFFFF", "#FFB2C9", "cat", "meme_loading"),
            // Love & affection (18)
            StickerSeed("om", "Ôm chặt", "love", "#FFE6EF", "#22232B", "#FFA4BE", "cat", "hug"),
            StickerSeed("honma", "Hôn má", "love", "#FCE4EE", "#FFFFFF", "#FFA4BE", "cat", "kiss_cheek"),
            StickerSeed("hon", "Hôn gió", "love", "#FFE1EC", "#FFFFFF", "#FFA8C2", "cat", "kiss"),
            StickerSeed("nho", "Nhớ lắm", "love", "#F2E9FA", "#FFFFFF", "#DFBEF5", "bunny", "heart_hold"),
            StickerSeed("yeu", "Yêu lắm", "love", "#FFE4EC", "#22232B", "#FFA4BE", "cat", "heart_eyes"),
            StickerSeed("thuong", "Thương", "love", "#FFF0F5", "#F0A85B", "#FFE4C2", "cat", "blush_shy"),
            StickerSeed("tanghoa", "Tặng hoa", "love", "#FBEFF5", "#E07D4C", "#FFF1E3", "fox", "bouquet"),
            StickerSeed("thutinh", "Thư tình", "love", "#FFE8EE", "#FFFFFF", "#FFB2C9", "bunny", "love_letter"),
            StickerSeed("tangqua", "Tặng quà", "love", "#FFF3E0", "#E39A50", "#FFEAD0", "shiba", "gift"),
            StickerSeed("dapchan", "Đắp chăn", "love", "#F2ECF9", "#FFFFFF", "#FFB2C9", "cat", "blanket"),
            StickerSeed("xoadau", "Xoa đầu", "love", "#FFF0E2", "#F0A85B", "#FFE4C2", "cat", "head_pat"),
            StickerSeed("thathinh", "Thả tim", "love", "#FFE7EF", "#E07D4C", "#FFF1E3", "fox", "wink_love"),
            StickerSeed("ngai", "Ngại quá", "love", "#FFF0E2", "#E39A50", "#FFEAD0", "shiba", "honma"),
            StickerSeed("gato", "Gato", "love", "#FBE9E7", "#22232B", "#FFA4BE", "cat", "jealous"),
            StickerSeed("doi", "Dỗi rồi", "love", "#E8EAF6", "#FFFFFF", "#FFB2C9", "bunny", "pout_hmph"),
            StickerSeed("xinloi", "Xin lỗi", "love", "#E4EEFA", "#8FA4BE", "#DCE6F2", "cat", "sorry_bow"),
            StickerSeed("choem", "Chờ em", "love", "#F7EBF5", "#8B5F49", "#E6C8B0", "bear", "wait_heart"),
            StickerSeed("nghidenem", "Nghĩ đến em", "love", "#FFEBF2", "#FFFFFF", "#FFB2C9", "cat", "choem"),
            // Everyday & Mood (18)
            StickerSeed("chao", "Chào sáng", "daily", "#FFF7DF", "#FFFFFF", "#FFB4C8", "bunny", "morning_sun"),
            StickerSeed("ngungon", "Ngủ ngon", "daily", "#E8E4F5", "#9B6F57", "#ECD0B8", "bear", "sleep_moon"),
            StickerSeed("ancom", "Ăn mì", "daily", "#FFEDE0", "#F0A85B", "#FFE4C2", "cat", "ramen"),
            StickerSeed("trasua", "Trà sữa", "daily", "#FFF2E2", "#E39A50", "#FFEAD0", "shiba", "boba"),
            StickerSeed("cafe", "Cà phê", "daily", "#EFE8E1", "#8B5F49", "#E6C8B0", "bear", "coffee"),
            StickerSeed("doi_bung", "Đói bụng", "daily", "#FFF3E0", "#8B5F49", "#E6C8B0", "bear", "hungry"),
            StickerSeed("vui", "Vui quá", "daily", "#E2F4E6", "#70BA78", "#B4E6B8", "frog", "happy_spark"),
            StickerSeed("cuoi", "Cười xỉu", "daily", "#FFF4E0", "#F0A85B", "#FFE4C2", "cat", "laugh"),
            StickerSeed("colen", "Cố lên", "daily", "#E2F4E6", "#70BA78", "#B4E6B8", "frog", "cheer"),
            StickerSeed("ok", "Ok luôn", "daily", "#E3F2FD", "#22232B", "#FFA4BE", "cat", "ok_cool"),
            StickerSeed("khoc", "Khóc nhè", "daily", "#E6EEF9", "#8FA4BE", "#DCE6F2", "cat", "cry"),
            StickerSeed("buon", "Buồn hiu", "daily", "#E4EDF7", "#FFFFFF", "#FFB2C9", "bunny", "sad_rain"),
            StickerSeed("met", "Mệt xỉu", "daily", "#ECEFF1", "#8B5F49", "#E6C8B0", "bear", "tired"),
            StickerSeed("shock", "Giật mình", "daily", "#FFF0E5", "#E39A50", "#FFEAD0", "shiba", "shock"),
            StickerSeed("chay", "Đang tới", "daily", "#E1F2EE", "#E07D4C", "#FFF1E3", "fox", "run"),
            StickerSeed("nghenhac", "Nghe nhạc", "daily", "#F2EAFA", "#22232B", "#FFA4BE", "cat", "music"),
            StickerSeed("mua", "Che mưa", "daily", "#E3EFFB", "#FFFFFF", "#FFB2C9", "cat", "umbrella"),
            StickerSeed("bye", "Tạm biệt", "daily", "#E5F4F1", "#FFFFFF", "#FFB2C9", "cat", "wave_bye")
        )

        private data class StickerSeed(
            val id: String,
            val label: String,
            val category: String,
            val bg: String,
            val body: String,
            val inner: String,
            val species: String,
            val pose: String
        )
    }
}
