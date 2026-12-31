package com.pawboard.keyboard.engine

/**
 * Bounded per-field edit undo stack for SolarBoard's Gboard-style Undo button.
 * Each entry represents replacing [deletedText] (before the cursor) with [insertedText].
 * Undoing an entry deletes [insertedText] (only when it still matches editor text!)
 * and re-inserts [deletedText].
 */
class UndoStack(private val maxEntries: Int = 30) {
    data class Entry(
        val deletedText: String,
        val insertedText: String,
        val timestampMs: Long,
        val isSingleCharDelete: Boolean = false
    )

    private val entries = ArrayDeque<Entry>()

    val canUndo: Boolean
        get() = entries.isNotEmpty()

    val size: Int
        get() = entries.size

    fun clear() {
        entries.clear()
    }

    fun recordInsert(text: String, nowMs: Long = System.currentTimeMillis()) {
        if (text.isEmpty()) return
        push(Entry(deletedText = "", insertedText = text, timestampMs = nowMs))
    }

    fun recordReplace(deletedText: String, insertedText: String, nowMs: Long = System.currentTimeMillis()) {
        if (deletedText.isEmpty() && insertedText.isEmpty()) return
        push(Entry(deletedText = deletedText, insertedText = insertedText, timestampMs = nowMs))
    }

    /**
     * Records a single-character backspace. Consecutive backspaces within [coalesceWindowMs]
     * merge into one entry (prepending each newly erased char so "abc" deleted backwards
     * as 'c', 'b', 'a' restores cleanly as "abc").
     */
    fun recordSingleBackspace(
        deletedChar: String,
        nowMs: Long = System.currentTimeMillis(),
        coalesceWindowMs: Long = 1500L
    ) {
        if (deletedChar.isEmpty()) return
        val top = entries.lastOrNull()
        if (top != null &&
            top.isSingleCharDelete &&
            top.insertedText.isEmpty() &&
            nowMs - top.timestampMs <= coalesceWindowMs &&
            top.deletedText.length + deletedChar.length <= 120
        ) {
            entries.removeLast()
            entries.addLast(
                top.copy(
                    deletedText = deletedChar + top.deletedText,
                    timestampMs = nowMs
                )
            )
            return
        }
        push(Entry(deletedText = deletedChar, insertedText = "", timestampMs = nowMs, isSingleCharDelete = true))
    }

    fun peek(): Entry? = entries.lastOrNull()

    fun pop(): Entry? = if (entries.isEmpty()) null else entries.removeLast()

    private fun push(entry: Entry) {
        entries.addLast(entry)
        while (entries.size > maxEntries) {
            entries.removeFirst()
        }
    }
}
