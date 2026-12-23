package com.voiceflow.app

import com.voiceflow.app.audio.WavEncoder
import com.voiceflow.app.service.DictationState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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
}
