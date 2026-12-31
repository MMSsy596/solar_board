package com.pawboard.keyboard.engine

import android.content.Context
import java.io.BufferedReader
import java.io.InputStreamReader

/**
 * Lazily loads the bundled open-source CJK dictionaries from assets/dict/:
 *  - zh_dict.tsv (CC-CEDICT ranked by spoken frequency)
 *  - ja_dict.tsv (Google Mozc common kana -> kanji entries)
 *  - ko_dict.tsv (spoken-frequency Hangul words)
 */
object CjkDictionaryLoader {
    @Volatile
    private var loaded = false

    fun ensureLoadedAsync(context: Context, onLoaded: (() -> Unit)? = null) {
        if (loaded) {
            onLoaded?.invoke()
            return
        }
        val appCtx = context.applicationContext
        Thread({
            loadAll(appCtx)
            onLoaded?.invoke()
        }, "SolarBoard-CjkDict").apply { isDaemon = true }.start()
    }

    @Synchronized
    fun loadAll(context: Context) {
        if (loaded) return
        runCatching {
            val zhEntries = ArrayList<PinyinEngine.ExternalEntry>(13000)
            context.assets.open("dict/zh_dict.tsv").use { ins ->
                BufferedReader(InputStreamReader(ins, Charsets.UTF_8)).useLines { lines ->
                    for (line in lines) {
                        val parts = line.split('\t')
                        if (parts.size == 3 && parts[0].isNotEmpty() && parts[2].isNotEmpty()) {
                            zhEntries.add(PinyinEngine.ExternalEntry(parts[0], parts[1], parts[2]))
                        }
                    }
                }
            }
            PinyinEngine.installExternalDict(zhEntries)
        }
        runCatching {
            val jaMap = HashMap<String, List<String>>(9000)
            context.assets.open("dict/ja_dict.tsv").use { ins ->
                BufferedReader(InputStreamReader(ins, Charsets.UTF_8)).useLines { lines ->
                    for (line in lines) {
                        val parts = line.split('\t')
                        if (parts.size == 2 && parts[0].isNotEmpty() && parts[1].isNotEmpty()) {
                            jaMap[parts[0]] = parts[1].split('|')
                        }
                    }
                }
            }
            JapaneseRomajiEngine.installExternalDict(jaMap)
        }
        runCatching {
            val koWords = ArrayList<String>(6500)
            context.assets.open("dict/ko_dict.tsv").use { ins ->
                BufferedReader(InputStreamReader(ins, Charsets.UTF_8)).useLines { lines ->
                    for (line in lines) {
                        val w = line.trim()
                        if (w.isNotEmpty()) koWords.add(w)
                    }
                }
            }
            HangulDictionary.install(koWords)
        }
        loaded = true
    }
}

object HangulDictionary {
    @Volatile
    private var words: List<String> = emptyList()

    fun install(loadedWords: List<String>) {
        words = loadedWords
    }

    fun size(): Int = words.size

    fun suggestPrefix(prefix: String, limit: Int = 6): List<String> {
        if (prefix.isEmpty() || words.isEmpty()) return emptyList()
        val out = ArrayList<String>(limit)
        out.add(prefix)
        for (w in words) {
            if (w.startsWith(prefix) && w != prefix) {
                out.add(w)
                if (out.size >= limit) break
            }
        }
        return out
    }
}
