package com.pawboard.keyboard.data

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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

    // --- Built-in (60 studio built-in PNG + 120 pack PNG = 180 stickers) + Custom Stickers ---
    fun listStickers(): List<MediaItem> {
        ensureBuiltInStickers()
        ensureBuiltInPackStickers()
        val builtInVector = BUILT_IN_STICKERS.mapNotNull { seed ->
            val targetName = "builtin_v5_${seed.id}.png"
            val f = File(stickerDir(), targetName)
            if (f.exists()) MediaItem(seed.id, seed.label, targetName, "image/png", isBuiltIn = true, category = seed.category) else null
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
        val forceRefresh = prefs.getInt(KEY_PACK_ASSETS_VERSION, 0) < MEDIA_ASSETS_VERSION
        var allOk = true
        for ((fileName, _, _) in BUILT_IN_PACK_STICKERS) {
            val target = File(dir, "pack_$fileName")
            if (!forceRefresh && target.exists() && target.length() > 100) continue
            val ok = runCatching {
                assets.open("stickers/$fileName").use { input ->
                    FileOutputStream(target).use { output ->
                        input.copyTo(output)
                    }
                }
            }.isSuccess
            if (!ok) allOk = false
        }
        if (forceRefresh && allOk) {
            prefs.edit().putInt(KEY_PACK_ASSETS_VERSION, MEDIA_ASSETS_VERSION).apply()
        }
    }

    // --- Built-in (48 animated Love, Everyday & Meme GIFs) + Custom GIFs ---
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
        val forceRefresh = prefs.getInt(KEY_GIF_ASSETS_VERSION, 0) < MEDIA_ASSETS_VERSION
        var allOk = true
        for ((fileName, _, _) in BUILT_IN_GIFS) {
            val target = File(dir, fileName)
            if (!forceRefresh && target.exists() && target.length() > 100) continue
            val ok = runCatching {
                assets.open("gifs/$fileName").use { input ->
                    FileOutputStream(target).use { output ->
                        input.copyTo(output)
                    }
                }
            }.isSuccess
            if (!ok) allOk = false
        }
        if (forceRefresh && allOk) {
            prefs.edit().putInt(KEY_GIF_ASSETS_VERSION, MEDIA_ASSETS_VERSION).apply()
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
        val assets = context.applicationContext.assets
        // Remove legacy v1/v2/v3/v4 stickers so tray stays clean
        dir.listFiles()?.forEach { f ->
            if (f.name.startsWith("builtin_") && !f.name.startsWith("builtin_v5_")) f.delete()
        }
        for (seed in BUILT_IN_STICKERS) {
            val target = File(dir, "builtin_v5_${seed.id}.png")
            if (target.exists() && target.length() > 100) continue
            runCatching {
                assets.open("stickers_builtin/${seed.id}.png").use { input ->
                    FileOutputStream(target).use { output ->
                        input.copyTo(output)
                    }
                }
            }
        }
    }

    companion object {
        private const val PREFS_NAME = "pawboard_media"
        private const val KEY_RECENT_EMOJI = "recent_emoji"
        private const val KEY_CUSTOM_STICKERS = "custom_stickers"
        private const val KEY_CUSTOM_GIFS = "custom_gifs"
        private const val KEY_PACK_ASSETS_VERSION = "pack_assets_version"
        private const val KEY_GIF_ASSETS_VERSION = "gif_assets_version"
        private const val MEDIA_ASSETS_VERSION = 8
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
            // New Viral Meme & Biaoqing GIFs (11)
            Triple("meme_troll.gif", "Cười đểu TQ", "meme"),
            Triple("meme_crylaugh.gif", "Cười xỉu TQ", "meme"),
            Triple("meme_rage.gif", "Tức điên!", "meme"),
            Triple("meme_soul.gif", "Bay hồn", "meme"),
            Triple("meme_huh.gif", "Hả?!", "meme"),
            Triple("meme_popcat.gif", "Pop cat!", "meme"),
            Triple("meme_buff.gif", "Mạnh mẽ", "meme"),
            Triple("meme_cheems.gif", "Cheems khóc", "meme"),
            Triple("meme_capy.gif", "Capybara chill", "meme"),
            Triple("meme_mind.gif", "Nổ não!", "meme"),
            Triple("meme_drama.gif", "Hóng drama", "meme"),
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
            Triple("daily_ok.gif", "Ok luôn", "daily"),
            Triple("daily_pho.gif", "Làm tô phở", "daily")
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
            Triple("fd_tra_da.png", "Trà đá!", "food"),
            // Pack 6: meme_cn — Chinese Biaoqing / Panda-head memes (12)
            Triple("mcn_smug.png", "Cười đểu TQ", "meme_cn"),
            Triple("mcn_crylaugh.png", "Cười xỉu", "meme_cn"),
            Triple("mcn_awkward.png", "Ngại ghê", "meme_cn"),
            Triple("mcn_rage.png", "Tức điên!", "meme_cn"),
            Triple("mcn_sideeye.png", "Liếc xéo", "meme_cn"),
            Triple("mcn_love.png", "Thả tim", "meme_cn"),
            Triple("mcn_speechless.png", "Cạn lời", "meme_cn"),
            Triple("mcn_boss.png", "Đỉnh nóc", "meme_cn"),
            Triple("mcn_beg.png", "Xin đấy", "meme_cn"),
            Triple("mcn_thumb.png", "Tuyệt vời", "meme_cn"),
            Triple("mcn_soul.png", "Bay hồn", "meme_cn"),
            Triple("mcn_shock.png", "Gì cơ?!", "meme_cn"),
            // Pack 7: meme_cat — Viral Cat memes (12)
            Triple("mcat_huh.png", "Hả?!", "meme_cat"),
            Triple("mcat_crythumb.png", "Ổn mà", "meme_cat"),
            Triple("mcat_yell.png", "Cãi nhau!", "meme_cat"),
            Triple("mcat_vibe.png", "Quẩy đi", "meme_cat"),
            Triple("mcat_pop.png", "Pop cat!", "meme_cat"),
            Triple("mcat_polite.png", "Dạ vâng", "meme_cat"),
            Triple("mcat_gasp.png", "Trời ơi!", "meme_cat"),
            Triple("mcat_loaf.png", "Ổ bánh mì", "meme_cat"),
            Triple("mcat_sideeye.png", "Khinh mèo", "meme_cat"),
            Triple("mcat_evil.png", "Hehehe", "meme_cat"),
            Triple("mcat_slam.png", "Đập bàn!", "meme_cat"),
            Triple("mcat_melt.png", "Mê quá", "meme_cat"),
            // Pack 8: meme_dog — Doge / Cheems / Husky / Corgi memes (12)
            Triple("mdog_buff.png", "Mạnh mẽ", "meme_dog"),
            Triple("mdog_cheems.png", "Huhu Cheems", "meme_dog"),
            Triple("mdog_sideeye.png", "Nghi lắm", "meme_dog"),
            Triple("mdog_polite.png", "Ngoan lắm", "meme_dog"),
            Triple("mdog_sus.png", "Thế à?", "meme_dog"),
            Triple("mdog_happy.png", "Vui quá!", "meme_dog"),
            Triple("mdog_fine.png", "Ổn áp", "meme_dog"),
            Triple("mdog_howl.png", "Aooo!", "meme_dog"),
            Triple("mdog_judge.png", "Gì vậy?", "meme_dog"),
            Triple("mdog_derp.png", "Ngáo", "meme_dog"),
            Triple("mdog_cool.png", "Ngầu lòi", "meme_dog"),
            Triple("mdog_pray.png", "Xin lỗi", "meme_dog"),
            // Pack 9: meme_bear — Bear / Panda / Capybara memes (12)
            Triple("mbear_capy.png", "Capybara chill", "meme_bear"),
            Triple("mbear_panic.png", "Hoảng!", "meme_bear"),
            Triple("mbear_sleep.png", "Ngủ tiếp", "meme_bear"),
            Triple("mbear_depress.png", "Trầm cảm", "meme_bear"),
            Triple("mbear_hug.png", "Ôm cái", "meme_bear"),
            Triple("mbear_tea.png", "Hóng drama", "meme_bear"),
            Triple("mbear_angry.png", "Đủ rồi!", "meme_bear"),
            Triple("mbear_rich.png", "Đại gia", "meme_bear"),
            Triple("mbear_cry.png", "Khóc lụt gấu", "meme_bear"),
            Triple("mbear_smirk.png", "Biết hết", "meme_bear"),
            Triple("mbear_shock.png", "Úi chà!", "meme_bear"),
            Triple("mbear_shy.png", "Xấu hổ", "meme_bear"),
            // Pack 10: meme_human — Chibi Human reaction memes (12)
            Triple("mhum_mindblown.png", "Nổ não!", "meme_human"),
            Triple("mhum_facepalm.png", "Bó tay", "meme_human"),
            Triple("mhum_crythumb.png", "Ổn mà người", "meme_human"),
            Triple("mhum_sideeye.png", "Liếc nhẹ", "meme_human"),
            Triple("mhum_ok.png", "Chuẩn!", "meme_human"),
            Triple("mhum_sweat.png", "Toang rồi", "meme_human"),
            Triple("mhum_cool.png", "Quá ngầu", "meme_human"),
            Triple("mhum_tea.png", "Uống trà", "meme_human"),
            Triple("mhum_shock.png", "Sốc quá!", "meme_human"),
            Triple("mhum_cheer.png", "Đỉnh!", "meme_human"),
            Triple("mhum_sigh.png", "Mệt xỉu", "meme_human"),
            Triple("mhum_pray.png", "Quỳ lạy", "meme_human")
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
