package com.voiceflow.app

import com.voiceflow.app.data.HistoryEntry
import com.voiceflow.app.data.HistoryReducer
import com.voiceflow.app.data.RefinementStyle
import com.voiceflow.app.overlay.RadialOrbitView
import com.voiceflow.app.service.DictationBus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CalmUxAndHistoryTest {

    @Test
    fun `idle translucency is disabled and lung breathing scales big and small only when active`() {
        assertEquals(1.0f, RadialOrbitView.IDLE_TRANSLUCENT_ALPHA, 0.0001f)
        assertEquals(3.2f, RadialOrbitView.LUNG_BREATH_CYCLE_SEC, 0.0001f)
        assertEquals(1.20f, RadialOrbitView.LUNG_MAX_SCALE, 0.0001f)
        assertEquals(0.88f, RadialOrbitView.LUNG_MIN_SCALE, 0.0001f)

        // When idle/stopped, pill stays completely steady at 1.0x at every phase
        assertEquals(1.0f, RadialOrbitView.computeLungScale(0.0f, activeAmount = 0f), 0.001f)
        assertEquals(1.0f, RadialOrbitView.computeLungScale(0.8f, activeAmount = 0f), 0.001f)
        assertEquals(1.0f, RadialOrbitView.computeLungScale(2.4f, activeAmount = 0f), 0.001f)

        // When active, lung breathing cycles smoothly: 1.0 -> 1.20 (big) -> 1.0 -> 0.88 (small) -> 1.0
        assertEquals(1.0f, RadialOrbitView.computeLungScale(0.0f, activeAmount = 1f), 0.001f)
        assertEquals(1.20f, RadialOrbitView.computeLungScale(0.8f, activeAmount = 1f), 0.001f)
        assertEquals(1.0f, RadialOrbitView.computeLungScale(1.6f, activeAmount = 1f), 0.001f)
        assertEquals(0.88f, RadialOrbitView.computeLungScale(2.4f, activeAmount = 1f), 0.001f)
        assertEquals(1.0f, RadialOrbitView.computeLungScale(3.2f, activeAmount = 1f), 0.001f)

        // Legacy breath curve helper remains consistent
        assertEquals(8.0f, RadialOrbitView.BREATH_CYCLE_SEC, 0.0001f)
        assertEquals(0.0f, RadialOrbitView.computeBreathFactor(0.0f), 0.001f)
        assertEquals(1.0f, RadialOrbitView.computeBreathFactor(4.0f), 0.001f)
        assertEquals(0.0f, RadialOrbitView.computeBreathFactor(8.0f), 0.001f)
    }

    @Test
    fun `history reducer caps at 20 entries, ignores blanks, and collapses consecutive duplicates`() {
        var list = emptyList<HistoryEntry>()
        repeat(25) { idx ->
            list = HistoryReducer.prepend(
                list,
                HistoryEntry(
                    id = "id_$idx",
                    text = "Message $idx",
                    originalText = null,
                    style = RefinementStyle.NONE,
                    timestampEpochMs = 1000L + idx,
                    wasRewrite = false
                )
            )
        }
        assertEquals(HistoryReducer.MAX_ITEMS, list.size)
        assertEquals("Message 24", list.first().text)
        assertEquals("Message 5", list.last().text)

        // Blank entries are ignored
        val afterBlank = HistoryReducer.prepend(
            list,
            HistoryEntry("blank", "   ", null, RefinementStyle.POLISH, 2000L, true)
        )
        assertEquals(list, afterBlank)

        // Consecutive duplicate with same text & style replaces top instead of duplicating
        val afterDup = HistoryReducer.prepend(
            list,
            HistoryEntry("dup_top", "  Message 24  ", null, RefinementStyle.NONE, 3000L, false)
        )
        assertEquals(HistoryReducer.MAX_ITEMS, afterDup.size)
        assertEquals("dup_top", afterDup.first().id)
        assertEquals("Message 23", afterDup[1].text)
    }

    @Test
    fun `double-tap undo window stays active for 6 seconds and clears immediately`() {
        DictationBus.clearUndoWindow()
        assertFalse(DictationBus.isUndoWindowActive(nowUptimeMs = 10_000L))

        DictationBus.armUndoWindow(nowUptimeMs = 10_000L)
        assertTrue(DictationBus.isUndoWindowActive(nowUptimeMs = 10_000L))
        assertTrue(DictationBus.isUndoWindowActive(nowUptimeMs = 15_999L))
        assertTrue(DictationBus.isUndoWindowActive(nowUptimeMs = 16_000L))
        assertFalse(DictationBus.isUndoWindowActive(nowUptimeMs = 16_001L))

        DictationBus.clearUndoWindow()
        assertFalse(DictationBus.isUndoWindowActive(nowUptimeMs = 12_000L))
    }
}
