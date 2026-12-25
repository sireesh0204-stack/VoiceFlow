package com.voiceflow.app

import com.voiceflow.app.data.ScratchpadNote
import com.voiceflow.app.data.ScratchpadReducer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScratchpadReducerTest {

    @Test
    fun `add trims text, ignores blanks, clamps length, sorts newest-first, and caps at MAX_NOTES`() {
        var list = emptyList<ScratchpadNote>()
        list = ScratchpadReducer.add(list, "   \n  ", nowEpochMs = 100L) { "blank" }
        assertTrue(list.isEmpty())

        list = ScratchpadReducer.add(list, "  First note  ", nowEpochMs = 100L) { "n1" }
        list = ScratchpadReducer.add(list, "Second note", nowEpochMs = 300L) { "n2" }
        list = ScratchpadReducer.add(list, "Middle note", nowEpochMs = 200L) { "n3" }
        assertEquals(listOf("n2", "n3", "n1"), list.map { it.id })
        assertEquals("First note", list.last().text)
        assertFalse(list.first().starred)

        val oversized = "a".repeat(ScratchpadReducer.MAX_NOTE_CHARS + 50)
        val withOversized = ScratchpadReducer.add(list, oversized, nowEpochMs = 400L) { "big" }
        assertEquals(ScratchpadReducer.MAX_NOTE_CHARS, withOversized.first().text.length)

        var capped = emptyList<ScratchpadNote>()
        repeat(ScratchpadReducer.MAX_NOTES + 5) { idx ->
            capped = ScratchpadReducer.add(capped, "Note $idx", nowEpochMs = 1000L + idx) { "id_$idx" }
        }
        assertEquals(ScratchpadReducer.MAX_NOTES, capped.size)
        assertEquals("id_${ScratchpadReducer.MAX_NOTES + 4}", capped.first().id)
        assertEquals("id_5", capped.last().id)
    }

    @Test
    fun `updateText preserves starred state, ignores blanks, and re-sorts newest-first`() {
        val initial = listOf(
            ScratchpadNote(id = "n2", text = "Newer", createdEpochMs = 200L, starred = false),
            ScratchpadNote(id = "n1", text = "Older", createdEpochMs = 100L, starred = true)
        )

        assertEquals(initial, ScratchpadReducer.updateText(initial, "n1", "   ", nowEpochMs = 500L))

        val updated = ScratchpadReducer.updateText(initial, "n1", "  Updated older  ", nowEpochMs = 500L)
        assertEquals(listOf("n1", "n2"), updated.map { it.id })
        assertEquals("Updated older", updated.first().text)
        assertEquals(500L, updated.first().createdEpochMs)
        assertTrue(updated.first().starred)
        assertFalse(updated.last().starred)
    }

    @Test
    fun `toggleStar flips only target note`() {
        val initial = listOf(
            ScratchpadNote(id = "n1", text = "One", createdEpochMs = 100L, starred = false),
            ScratchpadNote(id = "n2", text = "Two", createdEpochMs = 200L, starred = true)
        )

        val once = ScratchpadReducer.toggleStar(initial, "n1")
        assertTrue(once.first { it.id == "n1" }.starred)
        assertTrue(once.first { it.id == "n2" }.starred)

        val twice = ScratchpadReducer.toggleStar(once, "n1")
        assertFalse(twice.first { it.id == "n1" }.starred)
        assertTrue(twice.first { it.id == "n2" }.starred)
    }

    @Test
    fun `restore preserves id, text, timestamp, starred, order, and handles duplicates and blanks`() {
        val n3 = ScratchpadNote(id = "n3", text = "Newest", createdEpochMs = 300L, starred = false)
        val n2 = ScratchpadNote(id = "n2", text = "Starred middle [[VoiceFlow]]", createdEpochMs = 200L, starred = true)
        val n1 = ScratchpadNote(id = "n1", text = "Oldest", createdEpochMs = 100L, starred = false)
        val original = listOf(n3, n2, n1)

        val afterDelete = ScratchpadReducer.delete(original, "n2")
        assertEquals(listOf("n3", "n1"), afterDelete.map { it.id })

        val afterRestore = ScratchpadReducer.restore(afterDelete, n2)
        assertEquals(original, afterRestore)
        assertEquals("n2", afterRestore[1].id)
        assertEquals(200L, afterRestore[1].createdEpochMs)
        assertTrue(afterRestore[1].starred)

        // Double-tap undo must not create duplicate entries
        val afterDoubleRestore = ScratchpadReducer.restore(afterRestore, n2)
        assertEquals(3, afterDoubleRestore.size)
        assertEquals(original, afterDoubleRestore)

        // Blank restored note is ignored
        val blank = ScratchpadNote(id = "blank", text = "   ", createdEpochMs = 999L, starred = true)
        assertEquals(afterRestore, ScratchpadReducer.restore(afterRestore, blank))
    }

    @Test
    fun `restore enforces MAX_NOTES cap keeping newest notes`() {
        val full = (1..ScratchpadReducer.MAX_NOTES).map { idx ->
            ScratchpadNote(id = "id_$idx", text = "Note $idx", createdEpochMs = 1000L + idx)
        }.sortedByDescending { it.createdEpochMs }

        // Restoring an older note into a full vault drops the oldest item to stay capped
        val older = ScratchpadNote(id = "old", text = "Older note", createdEpochMs = 500L, starred = true)
        val resultOlder = ScratchpadReducer.restore(full, older)
        assertEquals(ScratchpadReducer.MAX_NOTES, resultOlder.size)
        assertFalse(resultOlder.any { it.id == "old" })

        // Restoring a newer note into a full vault keeps it at index 0 and drops id_1
        val newer = ScratchpadNote(id = "new", text = "Newer note", createdEpochMs = 9999L, starred = true)
        val resultNewer = ScratchpadReducer.restore(full, newer)
        assertEquals(ScratchpadReducer.MAX_NOTES, resultNewer.size)
        assertEquals("new", resultNewer.first().id)
        assertFalse(resultNewer.any { it.id == "id_1" })
        assertTrue(ScratchpadReducer.clearAll().isEmpty())
    }
}
