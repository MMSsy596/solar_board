package com.pawboard.keyboard.data

import android.content.Context
import android.content.SharedPreferences
import com.pawboard.keyboard.config.MinimalJson
import com.pawboard.keyboard.config.MinimalJson.Value
import java.util.Locale

data class TextShortcut(
    val trigger: String,
    val expansion: String
)

/**
 * Pure Kotlin registry for user text expansion shortcuts (e.g., "dc" -> "được").
 */
object TextShortcutCodec {
    val defaultShortcuts: List<TextShortcut> = listOf(
        TextShortcut("dc", "được"),
        TextShortcut("ko", "không"),
        TextShortcut("mk", "mình"),
        TextShortcut("bn", "bạn"),
        TextShortcut("ntn", "như thế nào"),
        TextShortcut("chuc", "chúc bạn một ngày vui vẻ!"),
        TextShortcut("omw", "On my way!"),
        TextShortcut("ty", "Thank you so much!"),
        TextShortcut("brb", "Be right back!")
    )

    internal fun toJsonArray(items: List<TextShortcut>): Value.Arr = Value.Arr(
        items.map {
            Value.Obj(linkedMapOf(
                "trigger" to Value.Str(it.trigger),
                "expansion" to Value.Str(it.expansion)
            ))
        }
    )

    internal fun fromJsonArray(node: Value?): List<TextShortcut> {
        val arr = node as? Value.Arr ?: return emptyList()
        return arr.items.mapNotNull { item ->
            val obj = item as? Value.Obj ?: return@mapNotNull null
            val t = (obj.map["trigger"] as? Value.Str)?.value?.trim().orEmpty()
            val e = (obj.map["expansion"] as? Value.Str)?.value.orEmpty()
            if (t.isNotEmpty() && e.isNotEmpty()) TextShortcut(t, e) else null
        }.distinctBy { it.trigger.lowercase(Locale.getDefault()) }
    }

    fun findExact(items: List<TextShortcut>, word: String): TextShortcut? {
        val key = word.trim().lowercase(Locale.getDefault())
        if (key.isEmpty()) return null
        return items.firstOrNull { it.trigger.lowercase(Locale.getDefault()) == key }
    }

    fun findPrefixMatches(items: List<TextShortcut>, prefix: String, limit: Int = 3): List<TextShortcut> {
        val key = prefix.trim().lowercase(Locale.getDefault())
        if (key.isEmpty()) return emptyList()
        return items
            .filter { it.trigger.lowercase(Locale.getDefault()).startsWith(key) }
            .take(limit)
    }
}

class TextShortcutStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): List<TextShortcut> {
        val raw = prefs.getString(KEY_ITEMS, null)
        if (raw.isNullOrBlank()) return TextShortcutCodec.defaultShortcuts
        return runCatching {
            TextShortcutCodec.fromJsonArray(MinimalJson.parse(raw))
        }.getOrElse { TextShortcutCodec.defaultShortcuts }
    }

    fun save(items: List<TextShortcut>): Boolean {
        val cleaned = items
            .map { TextShortcut(it.trigger.trim(), it.expansion) }
            .filter { it.trigger.isNotEmpty() && it.expansion.isNotEmpty() }
            .distinctBy { it.trigger.lowercase(Locale.getDefault()) }
        val json = MinimalJson.stringify(TextShortcutCodec.toJsonArray(cleaned), pretty = false)
        return prefs.edit().putString(KEY_ITEMS, json).commit()
    }

    fun addOrReplace(trigger: String, expansion: String): Boolean {
        val t = trigger.trim()
        if (t.isEmpty() || expansion.isEmpty()) return false
        val current = load().toMutableList()
        current.removeAll { it.trigger.equals(t, ignoreCase = true) }
        current.add(0, TextShortcut(t, expansion))
        return save(current)
    }

    fun remove(trigger: String): Boolean {
        val current = load().filterNot { it.trigger.equals(trigger, ignoreCase = true) }
        return save(current)
    }

    companion object {
        private const val PREFS_NAME = "pawboard_shortcuts"
        private const val KEY_ITEMS = "shortcuts_json"
    }
}
