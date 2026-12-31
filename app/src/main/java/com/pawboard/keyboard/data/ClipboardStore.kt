package com.pawboard.keyboard.data

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.pawboard.keyboard.config.MinimalJson
import com.pawboard.keyboard.config.MinimalJson.Value
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class TextClip(
    val id: String,
    val text: String,
    val pinned: Boolean,
    val timestampMs: Long
)

data class ImageClip(
    val id: String,
    val fileName: String,
    val mimeType: String,
    val timestampMs: Long,
    val label: String = "Ảnh",
    val sourceKey: String = ""
)

sealed class ScreenshotFetchResult {
    data class Saved(val clip: ImageClip, val alreadyExists: Boolean = false) : ScreenshotFetchResult()
    data object NoPermission : ScreenshotFetchResult()
    data object PartialAccessEmpty : ScreenshotFetchResult()
    data object EmptyGallery : ScreenshotFetchResult()
    data class Failed(val reason: String) : ScreenshotFetchResult()
}

class ClipboardStore(private val context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadTextClips(): List<TextClip> {
        val raw = prefs.getString(KEY_TEXT_CLIPS, null) ?: return emptyList()
        return runCatching {
            val arr = MinimalJson.parse(raw) as? Value.Arr ?: return emptyList()
            arr.items.mapNotNull { item ->
                val obj = item as? Value.Obj ?: return@mapNotNull null
                val id = (obj.map["id"] as? Value.Str)?.value ?: return@mapNotNull null
                val text = (obj.map["text"] as? Value.Str)?.value ?: return@mapNotNull null
                val pinned = (obj.map["pinned"] as? Value.Bool)?.value ?: false
                val ts = (obj.map["ts"] as? Value.Num)?.value?.toLong() ?: 0L
                if (text.isBlank()) null else TextClip(id, text, pinned, ts)
            }
        }.getOrElse { emptyList() }
    }

    fun saveTextClips(items: List<TextClip>): Boolean {
        val arr = Value.Arr(items.map {
            Value.Obj(linkedMapOf(
                "id" to Value.Str(it.id),
                "text" to Value.Str(it.text),
                "pinned" to Value.Bool(it.pinned),
                "ts" to Value.Num(it.timestampMs.toDouble())
            ))
        })
        return prefs.edit().putString(KEY_TEXT_CLIPS, MinimalJson.stringify(arr, pretty = false)).commit()
    }

    fun addTextClip(rawText: String): Boolean {
        val text = rawText.trimEnd()
        if (text.isBlank() || text.length > 4000) return false
        val current = loadTextClips().toMutableList()
        val existingIdx = current.indexOfFirst { it.text == text }
        val pinned = if (existingIdx >= 0) current.removeAt(existingIdx).pinned else false
        current.add(0, TextClip(UUID.randomUUID().toString(), text, pinned, System.currentTimeMillis()))

        val pinnedItems = current.filter { it.pinned }.take(MAX_PINNED)
        val unpinnedItems = current.filterNot { it.pinned }.take(MAX_UNPINNED)
        val merged = (pinnedItems + unpinnedItems).sortedWith(
            compareByDescending<TextClip> { it.pinned }.thenByDescending { it.timestampMs }
        )
        return saveTextClips(merged)
    }

    fun togglePin(id: String): Boolean {
        val updated = loadTextClips().map {
            if (it.id == id) it.copy(pinned = !it.pinned) else it
        }.sortedWith(compareByDescending<TextClip> { it.pinned }.thenByDescending { it.timestampMs })
        return saveTextClips(updated)
    }

    fun deleteTextClip(id: String): Boolean {
        return saveTextClips(loadTextClips().filterNot { it.id == id })
    }

    fun clearUnpinned(): Boolean {
        return saveTextClips(loadTextClips().filter { it.pinned })
    }

    fun exportPinnedTexts(): List<String> = loadTextClips().filter { it.pinned }.map { it.text }

    fun importPinnedTexts(texts: List<String>) {
        val current = loadTextClips().toMutableList()
        val existing = current.map { it.text }.toMutableSet()
        for (t in texts.reversed()) {
            if (t.isNotBlank() && existing.add(t)) {
                current.add(0, TextClip(UUID.randomUUID().toString(), t, true, System.currentTimeMillis()))
            }
        }
        saveTextClips(current.sortedWith(compareByDescending<TextClip> { it.pinned }.thenByDescending { it.timestampMs }).take(MAX_PINNED + MAX_UNPINNED))
    }

    // --- Image & Screenshot Clips ---
    fun imageDir(): File {
        val dir = File(context.applicationContext.filesDir, "clipboard_images")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun getImageFile(fileName: String): File? {
        if (fileName.contains('/') || fileName.contains('\\') || fileName.contains("..")) return null
        val f = File(imageDir(), fileName)
        return f.takeIf { it.exists() && it.isFile }
    }

    fun loadImageClips(): List<ImageClip> {
        val raw = prefs.getString(KEY_IMAGE_CLIPS, null) ?: return emptyList()
        return runCatching {
            val arr = MinimalJson.parse(raw) as? Value.Arr ?: return emptyList()
            arr.items.mapNotNull { item ->
                val obj = item as? Value.Obj ?: return@mapNotNull null
                val id = (obj.map["id"] as? Value.Str)?.value ?: return@mapNotNull null
                val fn = (obj.map["fileName"] as? Value.Str)?.value ?: return@mapNotNull null
                val mime = (obj.map["mime"] as? Value.Str)?.value ?: "image/png"
                val ts = (obj.map["ts"] as? Value.Num)?.value?.toLong() ?: 0L
                val label = (obj.map["label"] as? Value.Str)?.value ?: "Ảnh"
                val srcKey = (obj.map["sourceKey"] as? Value.Str)?.value.orEmpty()
                if (getImageFile(fn) != null) ImageClip(id, fn, mime, ts, label, srcKey) else null
            }
        }.getOrElse { emptyList() }
    }

    private fun saveImageClips(items: List<ImageClip>): Boolean {
        val arr = Value.Arr(items.map {
            Value.Obj(linkedMapOf(
                "id" to Value.Str(it.id),
                "fileName" to Value.Str(it.fileName),
                "mime" to Value.Str(it.mimeType),
                "ts" to Value.Num(it.timestampMs.toDouble()),
                "label" to Value.Str(it.label),
                "sourceKey" to Value.Str(it.sourceKey)
            ))
        })
        return prefs.edit().putString(KEY_IMAGE_CLIPS, MinimalJson.stringify(arr, pretty = false)).commit()
    }

    fun captureFromPrimaryClip(cm: ClipboardManager): Boolean {
        val clip: ClipData = runCatching { cm.primaryClip }.getOrNull() ?: return false
        val desc: ClipDescription = clip.description
        var changed = false
        for (i in 0 until clip.itemCount) {
            val item = clip.getItemAt(i)
            val uri = item.uri
            if (uri != null && isImageUri(desc, uri)) {
                val res = saveImageFromUri(uri, label = "Ảnh đã copy", sourceKey = "clip:${uri}")
                if (res != null) changed = true
                continue
            }
            val text = runCatching { item.coerceToText(context)?.toString() }.getOrNull()
            if (!text.isNullOrBlank()) {
                val trimmed = text.trim()
                if (trimmed.startsWith("content://") && isImageUri(desc, Uri.parse(trimmed))) {
                    val res = saveImageFromUri(Uri.parse(trimmed), label = "Ảnh đã copy", sourceKey = "clip:$trimmed")
                    if (res != null) changed = true
                } else if (addTextClip(text)) {
                    changed = true
                }
            }
        }
        return changed
    }

    private fun isImageUri(desc: ClipDescription, uri: Uri): Boolean {
        val type = runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty()
        if (type.startsWith("image/", ignoreCase = true)) return true
        for (m in 0 until desc.mimeTypeCount) {
            val mt = desc.getMimeType(m)
            if (mt.startsWith("image/", ignoreCase = true)) return true
        }
        val lower = uri.toString().lowercase()
        if (lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".webp") || lower.endsWith(".gif")) {
            return true
        }
        // Probe image bounds directly if ContentProvider didn't report MIME type cleanly
        return runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            opts.outWidth > 0 && opts.outHeight > 0
        }.getOrDefault(false)
    }

    fun saveImageFromUri(uri: Uri, label: String = "Ảnh", sourceKey: String = ""): ImageClip? {
        val existingList = loadImageClips()
        if (sourceKey.isNotEmpty()) {
            existingList.firstOrNull { it.sourceKey == sourceKey }?.let { return it }
        }
        return runCatching {
            val resolver = context.applicationContext.contentResolver
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                ?: return null
            if (opts.outWidth <= 0 || opts.outHeight <= 0) return null

            var sample = 1
            val maxEdge = maxOf(opts.outWidth, opts.outHeight)
            while (maxEdge / sample > 1280) sample *= 2

            val decoded = resolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: return null

            val fileName = "clip_${UUID.randomUUID()}.png"
            val target = File(imageDir(), fileName)
            FileOutputStream(target).use { out ->
                decoded.compress(Bitmap.CompressFormat.PNG, 92, out)
            }
            decoded.recycle()

            val entry = ImageClip(
                id = UUID.randomUUID().toString(),
                fileName = fileName,
                mimeType = "image/png",
                timestampMs = System.currentTimeMillis(),
                label = label,
                sourceKey = sourceKey
            )
            val next = (listOf(entry) + existingList.filterNot { sourceKey.isNotEmpty() && it.sourceKey == sourceKey })
                .take(MAX_IMAGES)
            val keptFiles = next.map { it.fileName }.toSet()
            imageDir().listFiles()?.forEach { f ->
                if (f.name !in keptFiles) f.delete()
            }
            saveImageClips(next)
            entry
        }.getOrNull()
    }

    fun deleteImageClip(id: String): Boolean {
        val all = loadImageClips()
        val victim = all.firstOrNull { it.id == id }
        val kept = all.filterNot { it.id == id }
        victim?.let { getImageFile(it.fileName)?.delete() }
        return saveImageClips(kept)
    }

    fun hasImageAccessPermission(): Boolean {
        val ctx = context.applicationContext
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ctx.checkSelfPermission(android.Manifest.permission.READ_MEDIA_IMAGES) == android.content.pm.PackageManager.PERMISSION_GRANTED ||
                ctx.checkSelfPermission(android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == android.content.pm.PackageManager.PERMISSION_GRANTED
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ctx.checkSelfPermission(android.Manifest.permission.READ_MEDIA_IMAGES) == android.content.pm.PackageManager.PERMISSION_GRANTED
        } else {
            ctx.checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) == android.content.pm.PackageManager.PERMISSION_GRANTED
        }
    }

    fun hasFullImageAccessPermission(): Boolean {
        val ctx = context.applicationContext
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ctx.checkSelfPermission(android.Manifest.permission.READ_MEDIA_IMAGES) == android.content.pm.PackageManager.PERMISSION_GRANTED
        } else {
            ctx.checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) == android.content.pm.PackageManager.PERMISSION_GRANTED
        }
    }

    fun hasPartialImageAccessOnly(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return false
        val ctx = context.applicationContext
        return !hasFullImageAccessPermission() &&
            ctx.checkSelfPermission(android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    /**
     * Reads the latest screenshot from MediaStore with exact diagnostics for Android 14-15
     * partial photo access vs full access vs empty gallery vs provider errors.
     */
    fun fetchLatestScreenshotDetailed(): ScreenshotFetchResult {
        if (!hasImageAccessPermission()) return ScreenshotFetchResult.NoPermission
        return runCatching {
            val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            val projection = buildList {
                add(MediaStore.Images.Media._ID)
                add(MediaStore.Images.Media.DISPLAY_NAME)
                add(MediaStore.Images.Media.DATE_ADDED)
                add(MediaStore.Images.Media.DATE_MODIFIED)
                add(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    add(MediaStore.Images.Media.RELATIVE_PATH)
                }
            }.toTypedArray()

            val sortOrder = "${MediaStore.Images.Media._ID} DESC"
            var bestScreenshotUri: Uri? = null
            var bestScreenshotName = "Screenshot"
            var bestScreenshotKey = ""
            var newestFallbackUri: Uri? = null
            var newestFallbackName = "Ảnh mới"
            var newestFallbackKey = ""

            var scanned = 0
            context.contentResolver.query(collection, projection, null, null, sortOrder)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                val modCol = cursor.getColumnIndex(MediaStore.Images.Media.DATE_MODIFIED)
                val bucketCol = cursor.getColumnIndex(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
                val pathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Images.Media.RELATIVE_PATH)
                } else -1

                while (cursor.moveToNext() && scanned < 25) {
                    scanned++
                    val id = cursor.getLong(idCol)
                    val mod = if (modCol >= 0) cursor.getLong(modCol) else 0L
                    val name = cursor.getString(nameCol) ?: "Ảnh"
                    val bucket = if (bucketCol >= 0) cursor.getString(bucketCol).orEmpty() else ""
                    val relPath = if (pathCol >= 0) cursor.getString(pathCol).orEmpty() else ""
                    val uri = ContentUris.withAppendedId(collection, id)
                    val key = "ms:$id:$mod"

                    if (newestFallbackUri == null) {
                        newestFallbackUri = uri
                        newestFallbackName = name.take(18)
                        newestFallbackKey = key
                    }
                    val haystack = "$name $bucket $relPath".lowercase()
                    val isScreenshot = haystack.contains("screenshot") ||
                        haystack.contains("screen_shot") ||
                        haystack.contains("chụp") ||
                        haystack.contains("chup") ||
                        haystack.contains("截屏") ||
                        haystack.contains("screen")
                    if (isScreenshot) {
                        bestScreenshotUri = uri
                        bestScreenshotName = name.take(18)
                        bestScreenshotKey = key
                        break
                    }
                }
            }

            val chosenUri = bestScreenshotUri ?: newestFallbackUri
            if (chosenUri == null) {
                return@runCatching if (hasPartialImageAccessOnly()) {
                    ScreenshotFetchResult.PartialAccessEmpty
                } else {
                    ScreenshotFetchResult.EmptyGallery
                }
            }
            val chosenName = if (bestScreenshotUri != null) bestScreenshotName else newestFallbackName
            val chosenKey = if (bestScreenshotUri != null) bestScreenshotKey else newestFallbackKey
            val existed = loadImageClips().any { it.sourceKey == chosenKey }
            val saved = saveImageFromUri(chosenUri, label = chosenName, sourceKey = chosenKey)
            if (saved != null) {
                ScreenshotFetchResult.Saved(saved, alreadyExists = existed)
            } else {
                ScreenshotFetchResult.Failed("Không đọc được file ảnh ($chosenName). Hãy thử chọn 'Cho phép tất cả ảnh' trong Cài đặt quyền ứng dụng.")
            }
        }.getOrElse { err ->
            ScreenshotFetchResult.Failed("Lỗi đọc kho ảnh: ${err.message ?: err.javaClass.simpleName}")
        }
    }

    fun fetchLatestScreenshot(): ImageClip? {
        return (fetchLatestScreenshotDetailed() as? ScreenshotFetchResult.Saved)?.clip
    }

    companion object {
        private const val PREFS_NAME = "pawboard_clipboard"
        private const val KEY_TEXT_CLIPS = "text_clips"
        private const val KEY_IMAGE_CLIPS = "image_clips"
        private const val MAX_PINNED = 40
        private const val MAX_UNPINNED = 40
        private const val MAX_IMAGES = 12
    }
}
