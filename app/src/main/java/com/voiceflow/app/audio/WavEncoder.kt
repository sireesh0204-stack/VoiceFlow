package com.voiceflow.app.audio

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

object WavEncoder {

    /**
     * Wraps raw little-endian 16-bit PCM mono bytes in a standard 44-byte RIFF/WAVE header.
     */
    fun encodePcm16MonoToWav(pcmBytes: ByteArray, sampleRateHz: Int = 16000): ByteArray {
        val channels = 1
        val bitsPerSample = 16
        val byteRate = sampleRateHz * channels * bitsPerSample / 8
        val blockAlign = channels * bitsPerSample / 8
        val dataSize = pcmBytes.size
        val chunkSize = 36 + dataSize

        val out = ByteArrayOutputStream(44 + dataSize)
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(chunkSize)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16) // PCM subchunk size
            putShort(1) // PCM format = 1
            putShort(channels.toShort())
            putInt(sampleRateHz)
            putInt(byteRate)
            putShort(blockAlign.toShort())
            putShort(bitsPerSample.toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataSize)
        }
        out.write(header.array())
        out.write(pcmBytes)
        return out.toByteArray()
    }

    /**
     * Upsamples 16 kHz mono PCM16-LE to 24 kHz mono PCM16-LE using linear interpolation
     * (3 output samples for every 2 input samples), used by OpenAI Realtime pcm16 streams.
     */
    fun upsample16kTo24kPcm16(pcm16k: ByteArray, length: Int = pcm16k.size): ByteArray {
        val sampleCount = length / 2
        if (sampleCount <= 0) return ByteArray(0)
        val inSamples = ShortArray(sampleCount)
        ByteBuffer.wrap(pcm16k, 0, sampleCount * 2)
            .order(ByteOrder.LITTLE_ENDIAN)
            .asShortBuffer()
            .get(inSamples)

        val outCount = (sampleCount * 3) / 2
        val outBuf = ByteBuffer.allocate(outCount * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until outCount) {
            val srcPos = (i * 2.0) / 3.0
            val idx0 = srcPos.toInt().coerceIn(0, sampleCount - 1)
            val idx1 = (idx0 + 1).coerceIn(0, sampleCount - 1)
            val frac = srcPos - idx0
            val sample = (inSamples[idx0] * (1.0 - frac) + inSamples[idx1] * frac)
                .toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
            outBuf.putShort(sample)
        }
        return outBuf.array()
    }

    /**
     * Computes a normalized [0f..1f] visual speech amplitude from a PCM16-LE buffer.
     */
    fun calculateNormalizedRms(pcmBytes: ByteArray, length: Int = pcmBytes.size): Float {
        val sampleCount = length / 2
        if (sampleCount <= 0) return 0f
        var sumSquares = 0.0
        var i = 0
        while (i + 1 < sampleCount * 2) {
            val low = pcmBytes[i].toInt() and 0xFF
            val high = pcmBytes[i + 1].toInt()
            val sample = (high shl 8) or low
            sumSquares += sample.toDouble() * sample.toDouble()
            i += 2
        }
        val rms = sqrt(sumSquares / sampleCount)
        // Map typical conversational speech RMS (~300..8500) smoothly into 0f..1f
        return ((rms - 180.0) / 5500.0).toFloat().coerceIn(0f, 1f)
    }

    /**
     * Returns the maximum absolute 16-bit signed PCM sample (0..32768) in the buffer.
     * Useful for detecting OS-silenced microphones that return exact digital zeros.
     */
    fun calculatePeakAbs(pcmBytes: ByteArray, length: Int = pcmBytes.size): Int {
        val sampleCount = length / 2
        if (sampleCount <= 0) return 0
        var maxAbs = 0
        var i = 0
        val limit = sampleCount * 2
        while (i + 1 < limit) {
            val low = pcmBytes[i].toInt() and 0xFF
            val high = pcmBytes[i + 1].toInt()
            val sample = (high shl 8) or low // Int in -32768..32767 (safe to negate)
            val absSample = if (sample < 0) -sample else sample
            if (absSample > maxAbs) maxAbs = absSample
            i += 2
        }
        return maxAbs
    }
}
