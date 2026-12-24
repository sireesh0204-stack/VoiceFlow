package com.voiceflow.app

import com.voiceflow.app.audio.WavEncoder
import com.voiceflow.app.data.RefinementStyle
import com.voiceflow.app.data.ScratchpadNote
import com.voiceflow.app.data.TranscriptionMode
import com.voiceflow.app.data.VoiceFlowBackupSerializer
import com.voiceflow.app.data.VoiceFlowConfig
import com.voiceflow.app.service.DictationForegroundService
import com.voiceflow.app.service.DictationState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class AudioDiagnosticsTest {

    @Test
    fun calculatePeakAbs_handlesSilentNonZeroAndShortMinValue() {
        val silent = ByteArray(320)
        assertEquals(0, WavEncoder.calculatePeakAbs(silent))

        val buf = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(0)
        buf.putShort(1234)
        buf.putShort(-4321)
        buf.putShort(500)
        assertEquals(4321, WavEncoder.calculatePeakAbs(buf.array()))

        val minBuf = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
        minBuf.putShort(Short.MIN_VALUE)
        minBuf.putShort(100)
        assertEquals(32768, WavEncoder.calculatePeakAbs(minBuf.array()))

        // Respect length parameter
        assertEquals(1234, WavEncoder.calculatePeakAbs(buf.array(), 4))
    }

    @Test
    fun feedbackState_assignsDistinctIdsForIdenticalMessages() {
        val first = DictationState.Feedback("Mic received 0 audio", isError = true)
        val second = DictationState.Feedback("Mic received 0 audio", isError = true)
        assertNotEquals(first.id, second.id)
        assertNotEquals(first, second)
    }

    @Test
    fun notesBackupJson_roundTripsNotesOnlyWithoutSecrets() {
        val sample = listOf(
            ScratchpadNote("n1", "Send Q4 summary to Priya", 1700000000000L),
            ScratchpadNote("n2", "- [ ] Buy espresso beans", 1700000060000L)
        )
        val json = VoiceFlowBackupSerializer.serializeNotesBackupJson(sample, exportedAtEpochMs = 1700000100000L)
        assertTrue(json.contains("\"scope\": \"notes\""))
        assertFalse(json.contains("snippets"))
        assertFalse(json.contains("clips"))
        assertFalse(json.contains("apiKey"))

        val parsed = VoiceFlowBackupSerializer.parseNotesBackupJson(json).getOrThrow()
        assertEquals(2, parsed.size)
        assertEquals("Send Q4 summary to Priya", parsed[0].text)
        assertEquals("- [ ] Buy espresso beans", parsed[1].text)
    }

    @Test
    fun notesBackupParser_supportsFullBackupJsonAndMarkdownFallback() {
        val sample = listOf(ScratchpadNote("n1", "Call dentist at 4:30 PM", 1700000000000L))
        val fullJson = VoiceFlowBackupSerializer.serializeFullBackupJson(
            config = VoiceFlowConfig(),
            notes = sample,
            snippets = emptyList(),
            clips = emptyList(),
            exportedAtEpochMs = 1700000100000L
        )
        val fromFull = VoiceFlowBackupSerializer.parseNotesBackupJson(fullJson).getOrThrow()
        assertEquals(1, fromFull.size)
        assertEquals("Call dentist at 4:30 PM", fromFull[0].text)

        val md = VoiceFlowBackupSerializer.renderScratchpadMarkdown(sample)
        val fromMd = VoiceFlowBackupSerializer.parseNotesBackupJson(md).getOrThrow()
        assertEquals(1, fromMd.size)
        assertEquals("Call dentist at 4:30 PM", fromMd[0].text)
    }

    @Test
    fun shouldPostRewrite_runsForSmartModeWhenAutoPhraseCleanupEnabled() {
        assertTrue(
            DictationForegroundService.shouldPostRewrite(
                style = RefinementStyle.NONE,
                mode = TranscriptionMode.SMART,
                autoPhraseCleanup = true
            )
        )
        assertFalse(
            DictationForegroundService.shouldPostRewrite(
                style = RefinementStyle.NONE,
                mode = TranscriptionMode.SMART,
                autoPhraseCleanup = false
            )
        )
        assertFalse(
            DictationForegroundService.shouldPostRewrite(
                style = RefinementStyle.NONE,
                mode = TranscriptionMode.VERBATIM,
                autoPhraseCleanup = true
            )
        )
        assertTrue(
            DictationForegroundService.shouldPostRewrite(
                style = RefinementStyle.POLISH,
                mode = TranscriptionMode.VERBATIM,
                autoPhraseCleanup = false
            )
        )
    }
}
