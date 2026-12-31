package com.pawboard.keyboard.config

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

sealed class SaveResult {
    data class Ok(val config: KeyboardConfig, val revision: Long) : SaveResult()
    data class Failed(val reason: String) : SaveResult()
}

class ConfigRepository(private val context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val listeners = linkedSetOf<(KeyboardConfig) -> Unit>()

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == KEY_CONFIG_JSON || key == KEY_REVISION) {
            val current = load().config
            listeners.toList().forEach { it(current) }
        }
    }

    init {
        prefs.registerOnSharedPreferenceChangeListener(prefListener)
    }

    fun addListener(listener: (KeyboardConfig) -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: (KeyboardConfig) -> Unit) {
        listeners.remove(listener)
    }

    fun dispose() {
        prefs.unregisterOnSharedPreferenceChangeListener(prefListener)
        listeners.clear()
    }

    data class LoadState(
        val config: KeyboardConfig,
        val revision: Long,
        val warning: String? = null
    )

    fun load(): LoadState {
        val raw = prefs.getString(KEY_CONFIG_JSON, null)
        val revision = prefs.getLong(KEY_REVISION, 0L)
        if (raw.isNullOrBlank()) {
            return LoadState(ConfigValidator.sanitize(KeyboardConfig()), revision)
        }
        return when (val parsed = ConfigJsonCodec.decode(raw)) {
            is ConfigParseResult.Success -> {
                val warning = parsed.warnings.takeIf { it.isNotEmpty() }?.joinToString("; ")
                // Ensure custom image file actually exists on disk before exposing CUSTOM_IMAGE
                val safeMascot = parsed.config.mascot.let { m ->
                    if (m.species == MascotSpecies.CUSTOM_IMAGE && !mascotFileExists(m.customImageFileName)) {
                        m.copy(species = MascotSpecies.CAT, customImageFileName = null)
                    } else {
                        m
                    }
                }
                LoadState(parsed.config.copy(mascot = safeMascot), revision, warning)
            }
            is ConfigParseResult.Failure -> {
                LoadState(
                    ConfigValidator.sanitize(KeyboardConfig()),
                    revision,
                    "Cấu hình lưu bị lỗi, đã dùng mặc định (${parsed.reason})"
                )
            }
        }
    }

    fun save(config: KeyboardConfig): SaveResult {
        val sanitized = ConfigValidator.sanitize(config)
        val encoded = ConfigJsonCodec.encode(sanitized, pretty = false)
        val nextRevision = prefs.getLong(KEY_REVISION, 0L) + 1L
        val committed = prefs.edit()
            .putString(KEY_CONFIG_JSON, encoded)
            .putLong(KEY_REVISION, nextRevision)
            .commit()
        return if (committed) {
            SaveResult.Ok(sanitized, nextRevision)
        } else {
            SaveResult.Failed("Không thể lưu cấu hình vào bộ nhớ ứng dụng.")
        }
    }

    /**
     * Non-blocking save for high-frequency slider drags (avoids main-thread disk jank).
     */
    fun saveAsync(config: KeyboardConfig): KeyboardConfig {
        val sanitized = ConfigValidator.sanitize(config)
        val encoded = ConfigJsonCodec.encode(sanitized, pretty = false)
        val nextRevision = prefs.getLong(KEY_REVISION, 0L) + 1L
        prefs.edit()
            .putString(KEY_CONFIG_JSON, encoded)
            .putLong(KEY_REVISION, nextRevision)
            .apply()
        return sanitized
    }

    fun mascotDir(): File {
        val dir = File(context.applicationContext.filesDir, "mascots")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun getMascotFile(fileName: String?): File? {
        if (fileName.isNullOrBlank() || fileName.contains('/') || fileName.contains('\\') || fileName.contains("..")) {
            return null
        }
        val file = File(mascotDir(), fileName)
        return file.takeIf { it.exists() && it.isFile }
    }

    private fun mascotFileExists(fileName: String?): Boolean = getMascotFile(fileName) != null

    /**
     * Safely decodes, downscales (max 512px), and stores a user-picked image as PNG
     * inside app-private storage. Never leaves a dangling reference on failure.
     */
    fun importCustomMascotImage(uri: Uri): Result<String> {
        return try {
            val resolver = context.applicationContext.contentResolver
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, boundsOpts) }
                ?: return Result.failure(IllegalArgumentException("Không đọc được file ảnh."))

            if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) {
                return Result.failure(IllegalArgumentException("File đã chọn không phải ảnh hợp lệ."))
            }

            var sampleSize = 1
            val maxDim = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
            while (maxDim / sampleSize > 512) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = resolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
            } ?: return Result.failure(IllegalArgumentException("Không thể giải mã ảnh."))

            val scaled = scaleDownIfNeeded(decoded, 320)
            val fileName = "mascot_${UUID.randomUUID()}.png"
            val target = File(mascotDir(), fileName)
            FileOutputStream(target).use { out ->
                val ok = scaled.compress(Bitmap.CompressFormat.PNG, 95, out)
                if (!ok) throw IllegalStateException("Không thể nén ảnh PNG.")
            }
            if (scaled !== decoded) decoded.recycle()
            scaled.recycle()
            Result.success(fileName)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun deleteCustomMascotImage(fileName: String?) {
        getMascotFile(fileName)?.delete()
    }

    private fun scaleDownIfNeeded(src: Bitmap, maxEdge: Int): Bitmap {
        val longest = maxOf(src.width, src.height)
        if (longest <= maxEdge) return src
        val ratio = maxEdge.toFloat() / longest.toFloat()
        val w = maxOf(1, (src.width * ratio).toInt())
        val h = maxOf(1, (src.height * ratio).toInt())
        return Bitmap.createScaledBitmap(src, w, h, true)
    }

    companion object {
        private const val PREFS_NAME = "pawboard_config"
        private const val KEY_CONFIG_JSON = "config_json"
        private const val KEY_REVISION = "config_revision"
    }
}
