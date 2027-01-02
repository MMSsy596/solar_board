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
import java.util.Locale
import java.util.concurrent.Callable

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

    fun cacheBustManifestUrl(url: String, nowMs: Long): String =
        UpdateTransport.freshUrl(url, nowMs)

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

        val versionCode = (obj.map["versionCode"] as? Value.Num)?.value
            ?.takeIf { it > 0 && it <= 9_007_199_254_740_991.0 && it % 1.0 == 0.0 }?.toLong()
            ?: return Result.failure(IllegalArgumentException("versionCode không hợp lệ."))
        val versionName = (obj.map["versionName"] as? Value.Str)?.value?.trim().orEmpty()
            .ifEmpty { return Result.failure(IllegalArgumentException("Thiếu trường versionName.")) }
        val rawApkUrl = (obj.map["apkUrl"] as? Value.Str)?.value?.trim().orEmpty()
        val normalizedApk = normalizeHttpsDownloadUrl(rawApkUrl)
            ?: return Result.failure(IllegalArgumentException("apkUrl phải là liên kết HTTPS hoặc Google Drive hợp lệ."))
        val sha256 = (obj.map["sha256"] as? Value.Str)?.value?.trim()?.lowercase(Locale.US).orEmpty()
        if (!UpdateTransport.validSha(sha256)) {
            return Result.failure(IllegalArgumentException("Thiếu hoặc sai định dạng SHA-256."))
        }
        val sizeBytes = if ("sizeBytes" !in obj.map) 0L else {
            (obj.map["sizeBytes"] as? Value.Num)?.value
                ?.takeIf { it >= 0 && it <= 9_007_199_254_740_991.0 && it % 1.0 == 0.0 }?.toLong()
                ?: return Result.failure(IllegalArgumentException("sizeBytes không hợp lệ."))
        }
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

    fun isSha256Match(expected: String, actualHex: String): Boolean =
        UpdateTransport.matches(expected.trim(), actualHex.trim())

    fun pickBestResult(results: List<UpdateCheckResult>): UpdateCheckResult {
        require(results.isNotEmpty()) { "results must not be empty" }
        val offers = results.filterIsInstance<UpdateCheckResult.Available>()
        val newest = offers.maxByOrNull { it.manifest.versionCode }
        if (newest != null) {
            val a = newest.manifest
            for (offer in offers) {
                val b = offer.manifest
                if (a.versionCode != b.versionCode) continue
                if (!a.sha256.equals(b.sha256, ignoreCase = true) || a.versionName != b.versionName ||
                    (a.sizeBytes > 0 && b.sizeBytes > 0 && a.sizeBytes != b.sizeBytes)
                ) {
                    return UpdateCheckResult.Failed("Hai nguồn cập nhật mâu thuẫn ở bản ${a.versionCode}. Hãy kiểm tra lại sau.")
                }
            }
            return newest
        }
        results.firstOrNull { it is UpdateCheckResult.UpToDate }?.let { return it }
        return results.first()
    }
}

class AppUpdater(private val context: Context) {
    private val transport = UpdateTransport()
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

    // A manifest check must never delete an active transfer or a file held by the installer.
    private fun pruneOldDownloads(dir: File) {
        val cutoff = System.currentTimeMillis() - 24L * 60 * 60 * 1000
        dir.listFiles()?.forEach { file ->
            if (file.name.startsWith("solarboard-update") && file.lastModified() in 1L until cutoff) {
                file.delete()
            }
        }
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
        val target = UpdateManifestCodec.normalizeHttpsDownloadUrl(overrideUrl ?: getManifestUrl())
            ?: return UpdateCheckResult.Failed("Link cập nhật không hợp lệ.")
        val (code, name) = getCurrentVersion()
        if (code <= 0) return UpdateCheckResult.Failed("Không đọc được phiên bản đang cài.")
        val urls = manifestSources(target, overrideUrl != null)
        val tasks = urls.map { url ->
            Callable<UpdateCheckResult> {
                try {
                    val parsed = UpdateManifestCodec.parseManifest(transport.manifest(url)).getOrThrow()
                    if (parsed.versionCode > code) UpdateCheckResult.Available(parsed, code)
                    else UpdateCheckResult.UpToDate(name, code)
                } catch (e: Exception) {
                    UpdateCheckResult.Failed(e.message ?: "Không đọc được manifest.")
                }
            }
        }
        return try {
            val results = UpdateTransport.parallel(
                tasks, UpdateTransport.CHECK_MS,
                UpdateCheckResult.Failed("Hết thời gian chờ manifest.")
            )
            val best = UpdateManifestCodec.pickBestResult(results)
            // Do not start the success cooldown for a failed or partial check.
            if (overrideUrl == null && best !is UpdateCheckResult.Failed &&
                results.none { it is UpdateCheckResult.Failed }
            ) markChecked()
            best
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            UpdateCheckResult.Failed("Đã hủy kiểm tra.")
        } catch (e: Exception) {
            UpdateCheckResult.Failed(e.message ?: "Không kiểm tra được cập nhật.")
        }
    }

    fun downloadAndVerify(
        manifest: UpdateManifest,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): DownloadResult {
        val url = UpdateManifestCodec.normalizeHttpsDownloadUrl(manifest.apkUrl)
            ?: return DownloadResult.Failed("Link APK không hợp lệ.")
        val part = try {
            val dir = updatesDir()
            pruneOldDownloads(dir)
            File.createTempFile("solarboard-update-", ".part", dir)
        } catch (e: Exception) {
            return DownloadResult.Failed("Không tạo được tệp tạm: ${e.message}")
        }
        val apk = File(part.parentFile, part.nameWithoutExtension + ".apk")
        var renamed = false
        var ready = false
        return try {
            transport.apk(url, part, manifest.sizeBytes, manifest.sha256) { n, total -> onProgress(n, total) }
            if (!hasZipMagicBytes(part)) return DownloadResult.Failed("Tệp tải về không phải APK.")
            if (apk.exists() || !part.renameTo(apk)) return DownloadResult.Failed("Không lưu được APK.")
            renamed = true
            val archive = context.packageManager.getPackageArchiveInfo(apk.absolutePath, PackageManager.GET_META_DATA)
            if (archive == null || archive.packageName != context.packageName) {
                return DownloadResult.Failed("APK không đúng package '${context.packageName}'.")
            }
            val archiveCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                archive.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                archive.versionCode.toLong()
            }
            val installed = getCurrentVersion().first
            if (!matchesRelease(manifest, archiveCode, archive.versionName, installed)) {
                return DownloadResult.Failed("Phiên bản APK không khớp hoặc đã cài. Hãy kiểm tra lại.")
            }
            ready = true
            DownloadResult.Ready(apk)
        } catch (e: Exception) {
            DownloadResult.Failed("Lỗi tải APK: ${e.message}")
        } finally {
            if (renamed && !ready) apk.delete()
            part.delete()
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
        internal fun manifestSources(url: String, explicit: Boolean): List<String> {
            if (explicit || url != DEFAULT_MANIFEST_URL) return listOf(url)
            val drive = "https://drive.usercontent.google.com/download?id=$LEGACY_DRIVE_MANIFEST_ID&export=download&confirm=t"
            return listOf(url, drive)
        }

        internal fun matchesRelease(m: UpdateManifest, code: Long, name: String?, installed: Long): Boolean =
            installed > 0 && code > installed && code == m.versionCode && name == m.versionName

        private const val PREFS_NAME = "pawboard_updater"
        private const val KEY_MANIFEST_URL = "manifest_url"
        private const val KEY_LAST_CHECKED_AT_MS = "last_checked_at_ms"
        private const val KEY_SKIPPED_VERSION_CODE = "skipped_version_code"
        private const val KEY_SKIPPED_AT_MS = "skipped_at_ms"
        private const val LEGACY_DRIVE_MANIFEST_ID = "1QKnxem72_49NNlFHXC9vK3OxO8Lu4Hei"
        const val DEFAULT_MANIFEST_URL = "https://raw.githubusercontent.com/MMSsy596/solar_board/main/release/solarboard-update.json"
    }
}
