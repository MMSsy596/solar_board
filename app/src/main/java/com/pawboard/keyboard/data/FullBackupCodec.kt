package com.pawboard.keyboard.data

import com.pawboard.keyboard.config.ConfigJsonCodec
import com.pawboard.keyboard.config.ConfigParseResult
import com.pawboard.keyboard.config.KeyboardConfig
import com.pawboard.keyboard.config.MinimalJson
import com.pawboard.keyboard.config.MinimalJson.Value
import com.pawboard.keyboard.engine.UserLanguageModel
import com.pawboard.keyboard.engine.UserLanguageSnapshot

data class FullBackupBundle(
    val config: KeyboardConfig,
    val languageModel: UserLanguageSnapshot? = null,
    val shortcuts: List<TextShortcut>? = null,
    val pinnedClips: List<String>? = null,
    val warnings: List<String> = emptyList()
)

sealed class BackupImportResult {
    data class Success(val bundle: FullBackupBundle) : BackupImportResult()
    data class Failure(val reason: String) : BackupImportResult()
}

/**
 * Full backup codec exporting/importing:
 *  - KeyboardConfig (colors, layout, mascot, sound, behavior)
 *  - UserLanguageSnapshot (learned vocabulary, bigrams, phrases / typing style)
 *  - TextShortcuts
 *  - Pinned clipboard text clips
 * Also remains backward-compatible with legacy KeyboardConfig-only JSON exports.
 */
object FullBackupCodec {
    const val BACKUP_VERSION = 1

    fun encode(
        config: KeyboardConfig,
        languageModel: UserLanguageSnapshot,
        shortcuts: List<TextShortcut>,
        pinnedClips: List<String>
    ): String {
        val configNode = MinimalJson.parse(ConfigJsonCodec.encode(config, pretty = false))
        val root = Value.Obj(linkedMapOf(
            "backupVersion" to Value.Num(BACKUP_VERSION.toDouble()),
            "app" to Value.Str("PawBoard"),
            "config" to configNode,
            "languageModel" to UserLanguageModel(languageModel).toJsonObject(),
            "shortcuts" to TextShortcutCodec.toJsonArray(shortcuts),
            "pinnedClips" to Value.Arr(pinnedClips.take(40).map { Value.Str(it) })
        ))
        return MinimalJson.stringify(root, pretty = true)
    }

    fun decode(rawJson: String): BackupImportResult {
        if (rawJson.isBlank()) return BackupImportResult.Failure("File JSON rỗng.")
        val root = try {
            MinimalJson.parse(rawJson) as? Value.Obj
        } catch (e: MinimalJson.JsonSyntaxException) {
            return BackupImportResult.Failure("JSON không hợp lệ: ${e.message}")
        } ?: return BackupImportResult.Failure("Dữ liệu sao lưu phải là JSON object.")

        // Full backup format
        if (root.map.containsKey("backupVersion")) {
            val bv = (root.map["backupVersion"] as? Value.Num)?.value?.toInt()
                ?: return BackupImportResult.Failure("backupVersion không hợp lệ.")
            if (bv <= 0 || bv > BACKUP_VERSION) {
                return BackupImportResult.Failure("Phiên bản backup không được hỗ trợ: $bv.")
            }
            val cfgNode = root.map["config"]
                ?: return BackupImportResult.Failure("File backup thiếu mục 'config'.")
            val cfgRes = ConfigJsonCodec.decode(MinimalJson.stringify(cfgNode, pretty = false))
            if (cfgRes is ConfigParseResult.Failure) {
                return BackupImportResult.Failure("Cấu hình bên trong backup bị lỗi: ${cfgRes.reason}")
            }
            val cfgOk = cfgRes as ConfigParseResult.Success
            val lm = root.map["languageModel"]?.let { UserLanguageModel.fromJsonObject(it) }
            val sc = root.map["shortcuts"]?.let { TextShortcutCodec.fromJsonArray(it) }
            val clips = (root.map["pinnedClips"] as? Value.Arr)?.items
                ?.mapNotNull { (it as? Value.Str)?.value }
                ?.filter { it.isNotBlank() }
                ?.distinct()
                ?.take(40)

            return BackupImportResult.Success(
                FullBackupBundle(
                    config = cfgOk.config,
                    languageModel = lm,
                    shortcuts = sc,
                    pinnedClips = clips,
                    warnings = cfgOk.warnings
                )
            )
        }

        // Legacy config-only format fallback
        return when (val parsed = ConfigJsonCodec.decode(rawJson)) {
            is ConfigParseResult.Success -> BackupImportResult.Success(
                FullBackupBundle(config = parsed.config, warnings = parsed.warnings)
            )
            is ConfigParseResult.Failure -> BackupImportResult.Failure(parsed.reason)
        }
    }
}
