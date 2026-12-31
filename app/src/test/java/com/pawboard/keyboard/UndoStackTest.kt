package com.pawboard.keyboard

import com.pawboard.keyboard.config.InputMode
import com.pawboard.keyboard.config.KeyboardConfig
import com.pawboard.keyboard.config.MascotConfig
import com.pawboard.keyboard.config.OneHandedMode
import com.pawboard.keyboard.engine.UndoStack
import com.pawboard.keyboard.layout.KeyboardLayoutBuilder
import com.pawboard.keyboard.layout.KeyboardPage
import com.pawboard.keyboard.layout.ToolbarAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UndoStackTest {
    @Test
    fun recordsAndPopsInsertsAndReplacesInLifoOrder() {
        val stack = UndoStack(maxEntries = 10)
        assertFalse(stack.canUndo)
        assertNull(stack.pop())

        stack.recordInsert("xin ", nowMs = 1000L)
        stack.recordReplace("dc", "được ", nowMs = 1200L)
        stack.recordReplace(" ", ". ", nowMs = 1500L)
        assertTrue(stack.canUndo)
        assertEquals(3, stack.size)

        val e1 = stack.pop()!!
        assertEquals(" ", e1.deletedText)
        assertEquals(". ", e1.insertedText)

        val e2 = stack.pop()!!
        assertEquals("dc", e2.deletedText)
        assertEquals("được ", e2.insertedText)

        val e3 = stack.pop()!!
        assertEquals("", e3.deletedText)
        assertEquals("xin ", e3.insertedText)

        assertFalse(stack.canUndo)
    }

    @Test
    fun coalescesConsecutiveSingleBackspacesInOriginalOrder() {
        val stack = UndoStack()
        // Deleting "abc" char-by-char from right to left ('c', 'b', 'a')
        stack.recordSingleBackspace("c", nowMs = 1000L)
        stack.recordSingleBackspace("b", nowMs = 1200L)
        stack.recordSingleBackspace("a", nowMs = 1400L)
        assertEquals(1, stack.size)
        val merged = stack.pop()!!
        assertEquals("abc", merged.deletedText)
        assertEquals("", merged.insertedText)

        // Separate delete after coalesce window becomes a distinct entry
        stack.recordSingleBackspace("x", nowMs = 1000L)
        stack.recordSingleBackspace("y", nowMs = 3000L)
        assertEquals(2, stack.size)
        assertEquals("y", stack.pop()!!.deletedText)
        assertEquals("x", stack.pop()!!.deletedText)
    }

    @Test
    fun respectsMaxCapacityAndClearAndIgnoresEmptyEdits() {
        val stack = UndoStack(maxEntries = 3)
        stack.recordInsert("")
        stack.recordReplace("", "")
        stack.recordSingleBackspace("")
        assertFalse(stack.canUndo)

        stack.recordInsert("a")
        stack.recordInsert("b")
        stack.recordInsert("c")
        stack.recordInsert("d")
        assertEquals(3, stack.size)
        assertEquals("d", stack.pop()!!.insertedText)
        assertEquals("c", stack.pop()!!.insertedText)
        assertEquals("b", stack.pop()!!.insertedText)
        assertNull(stack.pop())

        stack.recordInsert("temp")
        assertTrue(stack.canUndo)
        stack.clear()
        assertFalse(stack.canUndo)
    }

    @Test
    fun undoToolbarActionAppearsInFullAndOneHandedLayouts() {
        val full = KeyboardLayoutBuilder.build(
            widthPx = 1080f,
            density = 3f,
            layout = KeyboardConfig().layout.copy(oneHandedMode = OneHandedMode.OFF),
            mascot = MascotConfig(),
            page = KeyboardPage.ALPHA,
            shifted = false,
            inputMode = InputMode.VI_TELEX
        )
        assertTrue(full.toolbarButtons.any { it.id == ToolbarAction.UNDO })

        val oneHand = KeyboardLayoutBuilder.build(
            widthPx = 1080f,
            density = 3f,
            layout = KeyboardConfig().layout.copy(oneHandedMode = OneHandedMode.LEFT),
            mascot = MascotConfig(),
            page = KeyboardPage.ALPHA,
            shifted = false,
            inputMode = InputMode.VI_TELEX
        )
        assertTrue(oneHand.toolbarButtons.any { it.id == ToolbarAction.UNDO })
    }
}
