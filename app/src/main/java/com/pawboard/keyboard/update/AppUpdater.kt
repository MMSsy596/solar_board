package com.pawboard.keyboard.update

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.pawboard.keyboard.config.MinimalJson
import com.pawboard.keyboard.config.MinimalJson.Value
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

data class UpdateManifest(
    val versionCode: Long,
    val versionName: String,
    val apkUrl: String,
    val sha256: String = "",
    val sizeBytes: Long = 0L,
    val changelog: String = ""
)

sealed class UpdateCheckResult {
    data class Available(val manifest: UpdateManifest, val currentVersionCode: Long) : UpdateCheckResult()
    data class UpToDate(val currentVersionName: String, val currentVersionCode: Long) : UpdateCheckResult()
    data class Failed(val reason: String) : UpdateCheckResult()
}

sealed class DownloadResult {
    data class Ready(val apkFile: File) : DownloadResult()
    data class Failed(val reason: String) : DownloadResult()
}

/**
 * Pure Kotlin policy deciding when to auto-check and when to show the update prompt.
 */
object UpdatePromptPolicy {
    const val AUTO_CHECK_COOLDOWN_MS: Long = 10L * 60L * 1000L
    const val SKIP_VERSION_COOLDOWN_MS: Long = 6L * 60L * 60L * 1000L

    fun shouldAutoCheck(lastCheckedAtMs: Long, nowMs: Long): Boolean {
        if (lastCheckedAtMs <= 0L) return true
        return (nowMs - lastCheckedAtMs) >= AUTO_CHECK_COOLDOWN_MS
    }

    fun shouldAutoPrompt(
        availableVersionCode: Long,
        currentVersionCode: Long,
        skippedVersionCode: Long,
        skippedAtMs: Long,
        nowMs: Long
    ): Boolean {
        if (availableVersionCode <= currentVersionCode) return false
        if (skippedVersionCode == availableVersionCode && skippedAtMs > 0L) {
            if ((nowMs - skippedAtMs) < SKIP_VERSION_COOLDOWN_MS) return false
        }
        return true
    }
}

/**
 * Pure Kotlin URL normalizer + manifest parser (unit-testable without Android runtime).
 */
object UpdateManifestCodec {
    private val DRIVE_FILE_PATH_REGEX = Regex("""drive\.google\.com/file/d/([a-zA-Z0-9_-]{10,})""")
    private val DRIVE_ID_PARAM_REGEX = Regex("""[?&]id=([a-zA-Z0-9_-]{10,})""")

    fun cacheBustManifestUrl(url: String, nowMs: Long): String {
        if (!url.contains("raw.githubusercontent.com", ignoreCase = true)) return url
        val sep = if (url.contains('?')) '&' else '?'
        return "${url}${sep}t=$nowMs"
    }

    fun extractDriveFileId(raw: String): String? {
        val trimmed = raw.trim()
        DRIVE_FILE_PATH_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.let { return it }
        if (trimmed.contains("drive.google.com") || trimmed.contains("drive.usercontent.google.com")) {
            DRIVE_ID_PARAM_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.let { return it }
        }
        // Raw bare Drive file ID
        if (trimmed.matches(Regex("""[a-zA-Z0-9_-]{20,64}"""))) return trimmed
        return null
    }

    fun normalizeHttpsDownloadUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val driveId = extractDriveFileId(trimmed)
        if (driveId != null) {
            return "https://drive.usercontent.google.com/download?id=$driveId&export=download&confirm=t"
        }
        return if (trimmed.startsWith("https://", ignoreCase = true)) trimmed else null
    }

    fun parseManifest(rawJson: String): Result<UpdateManifest> {
        val trimmed = rawJson.trim()
        if (trimmed.startsWith("<")) {
            return Result.failure(
                IllegalStateException("Link manifest đang trả về trang HTML thay vì JSON. Hãy kiểm tra link GitHub raw hoặc quyền chia sẻ Drive.")
            )
        }
        val obj = try {
            MinimalJson.parse(trimmed) as? Value.Obj
        } catch (e: MinimalJson.JsonSyntaxException) {
            return Result.failure(IllegalArgumentException("Manifest JSON không hợp lệ: ${e.message}"))
        } ?: return Result.failure(IllegalArgumentException("Manifest phải là JSON object."))

        val versionCode = (obj.map["versionCode"] as? Value.Num)?.value?.toLong()
            ?: return Result.failure(IllegalArgumentException("Thiếu trường versionCode."))
        val versionName = (obj.map["versionName"] as? Value.Str)?.value?.trim().orEmpty()
            .ifEmpty { return Result.failure(IllegalArgumentException("Thiếu trường versionName.")) }
        val rawApkUrl = (obj.map["apkUrl"] as? Value.Str)?.value?.trim().orEmpty()
        val normalizedApk = normalizeHttpsDownloadUrl(rawApkUrl)
            ?: return Result.failure(IllegalArgumentException("apkUrl phải là liên kết HTTPS hoặc Google Drive hợp lệ."))
        val sha256 = (obj.map["sha256"] as? Value.Str)?.value?.trim()?.lowercase(Locale.US).orEmpty()
        val sizeBytes = (obj.map["sizeBytes"] as? Value.Num)?.value?.toLong()?.coerceAtLeast(0L) ?: 0L
        val changelog = (obj.map["changelog"] as? Value.Str)?.value?.trim().orEmpty()

        return Result.success(
            UpdateManifest(
                versionCode = versionCode,
                versionName = versionName,
                apkUrl = normalizedApk,
                sha256 = sha256,
                sizeBytes = sizeBytes,
                changelog = changelog
            )
        )
    }

    fun isSha256Match(expected: String, actualHex: String): Boolean {
        val cleanExpected = expected.trim().lowercase(Locale.US)
        if (cleanExpected.isEmpty()) return true
        return cleanExpected == actualHex.trim().lowercase(Locale.US)
    }

    /**
     * Merges results from multiple manifest mirrors (e.g., GitHub raw CDN + Google Drive)
     * and always picks the highest available versionCode so a stale CDN cache can never
     * hide a newer release.
     */
    fun pickBestResult(results: List<UpdateCheckResult>): UpdateCheckResult {
        require(results.isNotEmpty()) { "results must not be empty" }
        val newestAvailable = results
            .filterIsInstance<UpdateCheckResult.Available>()
            .maxByOrNull { it.manifest.versionCode }
        if (newestAvailable != null) return newestAvailable
        results.firstOrNull { it is UpdateCheckResult.UpToDate }?.let { return it }
        return results.first()
    }
}

class AppUpdater(private val context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getManifestUrl(): String {
        val stored = prefs.getString(KEY_MANIFEST_URL, null).orEmpty()
        // Smooth one-time migration from legacy temporary Drive manifest to GitHub repo manifest
        if (stored.isBlank() || stored.contains(LEGACY_DRIVE_MANIFEST_ID)) {
            if (stored.contains(LEGACY_DRIVE_MANIFEST_ID)) {
                prefs.edit().putString(KEY_MANIFEST_URL, DEFAULT_MANIFEST_URL).apply()
            }
            return DEFAULT_MANIFEST_URL
        }
        return stored
    }

    fun setManifestUrl(raw: String): Boolean {
        val normalized = UpdateManifestCodec.normalizeHttpsDownloadUrl(raw) ?: return false
        return prefs.edit().putString(KEY_MANIFEST_URL, normalized).commit()
    }

    fun getCurrentVersion(): Pair<Long, String> {
        return runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
            code to (info.versionName ?: "?")
        }.getOrElse { 0L to "?" }
    }

    fun canInstallPackages(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else true
    }

    fun openInstallPermissionSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    fun updatesDir(): File = File(context.applicationContext.cacheDir, "updates").apply { if (!exists()) mkdirs() }

    fun clearCachedApks() {
        updatesDir().listFiles()?.forEach { it.delete() }
    }

    fun shouldAutoCheck(nowMs: Long = System.currentTimeMillis()): Boolean {
        return UpdatePromptPolicy.shouldAutoCheck(prefs.getLong(KEY_LAST_CHECKED_AT_MS, 0L), nowMs)
    }

    fun markChecked(nowMs: Long = System.currentTimeMillis()) {
        prefs.edit().putLong(KEY_LAST_CHECKED_AT_MS, nowMs).apply()
    }

    fun deferVersion(versionCode: Long, nowMs: Long = System.currentTimeMillis()) {
        prefs.edit()
            .putLong(KEY_SKIPPED_VERSION_CODE, versionCode)
            .putLong(KEY_SKIPPED_AT_MS, nowMs)
            .apply()
    }

    fun shouldAutoPrompt(availableVersionCode: Long, currentVersionCode: Long, nowMs: Long = System.currentTimeMillis()): Boolean {
        return UpdatePromptPolicy.shouldAutoPrompt(
            availableVersionCode = availableVersionCode,
            currentVersionCode = currentVersionCode,
            skippedVersionCode = prefs.getLong(KEY_SKIPPED_VERSION_CODE, -1L),
            skippedAtMs = prefs.getLong(KEY_SKIPPED_AT_MS, 0L),
            nowMs = nowMs
        )
    }

    fun checkForUpdate(overrideUrl: String? = null): UpdateCheckResult {
        val targetUrl = UpdateManifestCodec.normalizeHttpsDownloadUrl(overrideUrl ?: getManifestUrl())
            ?: return UpdateCheckResult.Failed("Link cập nhật không hợp lệ (chỉ hỗ trợ HTTPS / Google Drive).")
        val (currentCode, currentName) = getCurrentVersion()
        val nowMs = System.currentTimeMillis()
        markChecked(nowMs)

        val primary = fetchManifest(UpdateManifestCodec.cacheBustManifestUrl(targetUrl, nowMs), currentCode, currentName)
        if (overrideUrl != null || targetUrl != DEFAULT_MANIFEST_URL) {
            return primary
        }
        // Always compare GitHub raw (Fastly CDN caches up to 5 min) against the permanent Drive
        // mirror and pick the highest versionCode so stale CDN cache never hides a new release.
        val fallbackUrl = "https://drive.usercontent.google.com/download?id=$LEGACY_DRIVE_MANIFEST_ID&export=download&confirm=t"
        val fallback = fetchManifest(fallbackUrl, currentCode, currentName)
        return UpdateManifestCodec.pickBestResult(listOf(primary, fallback))
    }

    private fun fetchManifest(url: String, currentCode: Long, currentName: String): UpdateCheckResult {
        return try {
            val conn = openWithRedirects(url)
            val code = conn.responseCode
            if (code !in 200..299) {
                conn.disconnect()
                return UpdateCheckResult.Failed("Máy chủ trả về mã lỗi HTTP $code.")
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            conn.disconnect()

            val parsed = UpdateManifestCodec.parseManifest(body).getOrElse {
                return UpdateCheckResult.Failed(it.message ?: "Không đọc được manifest cập nhật.")
            }
            if (parsed.versionCode > currentCode) {
                UpdateCheckResult.Available(parsed, currentCode)
            } else {
                clearCachedApks()
                UpdateCheckResult.UpToDate(currentName, currentCode)
            }
        } catch (e: Exception) {
            UpdateCheckResult.Failed("Không kiểm tra được cập nhật: ${e.message}")
        }
    }

    fun downloadAndVerify(
        manifest: UpdateManifest,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): DownloadResult {
        val apkUrl = UpdateManifestCodec.normalizeHttpsDownloadUrl(manifest.apkUrl)
            ?: return DownloadResult.Failed("Link APK không hợp lệ.")
        clearCachedApks()
        val partFile = File(updatesDir(), "solarboard-update.apk.part")
        val finalFile = File(updatesDir(), "solarboard-update.apk")

        return try {
            val conn = openWithRedirects(apkUrl)
            val code = conn.responseCode
            if (code !in 200..299) {
                conn.disconnect()
                return DownloadResult.Failed("Tải APK thất bại (HTTP $code).")
            }
            val contentType = conn.contentType.orEmpty().lowercase(Locale.US)
            if (contentType.contains("text/html")) {
                conn.disconnect()
                return DownloadResult.Failed("Link tải trả về trang HTML thay vì file APK. Hãy kiểm tra link GitHub Release hoặc quyền chia sẻ Drive.")
            }
            val total = conn.contentLengthLong.takeIf { it > 0L } ?: manifest.sizeBytes
            val digest = MessageDigest.getInstance("SHA-256")
            var downloaded = 0L

            conn.inputStream.use { input ->
                FileOutputStream(partFile).use { output ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        output.write(buf, 0, read)
                        digest.update(buf, 0, read)
                        downloaded += read
                        onProgress(downloaded, total)
                    }
                    output.flush()
                }
            }
            conn.disconnect()

            if (!hasZipMagicBytes(partFile)) {
                partFile.delete()
                return DownloadResult.Failed("Tệp tải về không phải APK hợp lệ (có thể Drive trả về trang HTML riêng tư).")
            }
            val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
            if (!UpdateManifestCodec.isSha256Match(manifest.sha256, actualSha)) {
                partFile.delete()
                return DownloadResult.Failed("Kiểm tra SHA-256 thất bại — tệp có thể bị lỗi hoặc thay đổi.")
            }

            // Validate archive package name matches ours before launching system installer
            val archiveInfo = context.packageManager.getPackageArchiveInfo(partFile.absolutePath, PackageManager.GET_META_DATA)
            if (archiveInfo == null || archiveInfo.packageName != context.packageName) {
                partFile.delete()
                return DownloadResult.Failed("APK không đúng package '${context.packageName}'.")
            }

            if (finalFile.exists()) finalFile.delete()
            if (!partFile.renameTo(finalFile)) {
                partFile.copyTo(finalFile, overwrite = true)
                partFile.delete()
            }
            DownloadResult.Ready(finalFile)
        } catch (e: Exception) {
            partFile.delete()
            DownloadResult.Failed("Lỗi tải APK: ${e.message}")
        }
    }

    fun launchInstaller(apkFile: File): Result<Unit> {
        return runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
        }
    }

    private fun openWithRedirects(startUrl: String): HttpURLConnection {
        var current = startUrl
        repeat(6) {
            require(current.startsWith("https://", ignoreCase = true)) { "Chỉ hỗ trợ kết nối HTTPS an toàn." }
            val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 25_000
                requestMethod = "GET"
                useCaches = false
                setRequestProperty("Cache-Control", "no-cache")
                setRequestProperty("User-Agent", "SolarBoard-Updater/1.0")
            }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val loc = conn.getHeaderField("Location") ?: return conn
                conn.disconnect()
                current = if (loc.startsWith("http", ignoreCase = true)) loc else URL(URL(current), loc).toString()
            } else {
                return conn
            }
        }
        throw IllegalStateException("Quá nhiều lần chuyển hướng HTTP.")
    }

    private fun hasZipMagicBytes(file: File): Boolean {
        if (!file.exists() || file.length() < 64) return false
        return runCatching {
            file.inputStream().use { ins ->
                val b = ByteArray(4)
                ins.read(b) == 4 && b[0] == 0x50.toByte() && b[1] == 0x4B.toByte() && b[2] == 0x03.toByte() && b[3] == 0x04.toByte()
            }
        }.getOrDefault(false)
    }

    companion object {
        private const val PREFS_NAME = "pawboard_updater"
        private const val KEY_MANIFEST_URL = "manifest_url"
        private const val KEY_LAST_CHECKED_AT_MS = "last_checked_at_ms"
        private const val KEY_SKIPPED_VERSION_CODE = "skipped_version_code"
        private const val KEY_SKIPPED_AT_MS = "skipped_at_ms"
        private const val LEGACY_DRIVE_MANIFEST_ID = "1QKnxem72_49NNlFHXC9vK3OxO8Lu4Hei"
        const val DEFAULT_MANIFEST_URL = "https://raw.githubusercontent.com/MMSsy596/solar_board/main/release/solarboard-update.json"
    }
}
