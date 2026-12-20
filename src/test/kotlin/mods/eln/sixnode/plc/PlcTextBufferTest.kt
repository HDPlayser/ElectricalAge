package mods.eln.sixnode.plc

import kotlin.test.*

class PlcTextBufferTest {
    @Test fun backwardsSelectionAndUndoRestoreAnchor() {
        val b = PlcTextBuffer("abc\ndef")
        b.move(6)
        b.move(1, true)
        assertEquals("bc\nde", b.selection)
        assertTrue(b.insert("x"))
        assertEquals("axf", b.text)
        b.history(false)
        assertEquals(1, b.cursor)
        assertEquals("bc\nde", b.selection)
        b.history(true)
        assertEquals("axf", b.text)
        b.history(false)
        b.delete(true, false)
        b.history(true)
        assertEquals("af", b.text)
    }

    @Test fun doubleClickAndWordMovement() {
        val b = PlcTextBuffer("let lamp_2 = 1;")
        b.selectWord(7)
        assertEquals("lamp_2", b.selection)
        b.horizontal(false, false, false)
        assertEquals(4, b.cursor)
        b.horizontal(false, true, true)
        assertEquals("let ", b.selection)
        b.home(false, true)
        b.delete(true, true)
        assertEquals("lamp_2 = 1;", b.text)
        b.end(true, true)
        assertEquals(b.text, b.selection)
    }

    @Test fun verticalSelectionKeepsOriginalColumnAcrossShortLines() {
        val b = PlcTextBuffer("abcde\nx\n12345")
        b.move(4)
        b.vertical(1, true)
        assertEquals("e\nx", b.selection)
        b.vertical(1, true)
        assertEquals("e\nx\n1234", b.selection)
        b.vertical(-2, true)
        assertFalse(b.selected)
        b.home(true, false)
        assertEquals("abcd", b.selection)
    }

    @Test fun rejectedPastePreservesSelectionAndHistory() {
        val b = PlcTextBuffer("abc")
        b.selectAll()
        assertFalse(b.insert("x".repeat(SOURCE_LIMIT + 1)))
        assertEquals("abc", b.selection)
        b.insert("x")
        b.history(false)
        assertEquals("abc", b.selection)
        b.selectAll()
        b.insert("")
        b.home(false, false)
        b.delete(false, false)
        assertEquals("", b.text)
    }
}
