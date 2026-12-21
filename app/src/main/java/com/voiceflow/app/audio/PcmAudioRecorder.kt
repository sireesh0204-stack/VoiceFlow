package com.voiceflow.app.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Streams 16 kHz, 16-bit little-endian mono PCM chunks (~100ms = 3,200 bytes)
 * directly from Android's VOICE_RECOGNITION audio path.
 */
class PcmAudioRecorder {

    private var recordJob: Job? = null
    private var audioRecord: AudioRecord? = null

    @SuppressLint("MissingPermission")
    fun start(
        scope: CoroutineScope,
        onChunk: (pcmBytes: ByteArray, length: Int, amplitude: Float) -> Unit,
        onError: (String) -> Unit
    ) {
        stop()

        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE_HZ,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) {
            onError("Microphone buffer initialization failed")
            return
        }

        val bufferSize = maxOf(minBuf * 2, CHUNK_BYTES * 2)
        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE_HZ,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize
            )
        } catch (e: Exception) {
            onError("Could not open microphone: ${e.message}")
            return
        }

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            onError("Microphone not available (another app may be using it)")
            return
        }

        audioRecord = recorder
        recorder.startRecording()

        recordJob = scope.launch(Dispatchers.IO) {
            val chunk = ByteArray(CHUNK_BYTES)
            try {
                while (isActive) {
                    val read = recorder.read(chunk, 0, chunk.size)
                    if (read > 0) {
                        val amp = WavEncoder.calculateNormalizedRms(chunk, read)
                        onChunk(chunk, read, amp)
                    } else if (read < 0) {
                        if (isActive) {
                            onError("Audio read error ($read)")
                        }
                        break
                    }
                }
            } finally {
                runCatching {
                    if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                        recorder.stop()
                    }
                }
                runCatching { recorder.release() }
            }
        }
    }

    fun stop() {
        recordJob?.cancel()
        recordJob = null
        val rec = audioRecord
        audioRecord = null
        if (rec != null) {
            runCatching {
                if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    rec.stop()
                }
            }
            runCatching { rec.release() }
        }
    }

    companion object {
        const val SAMPLE_RATE_HZ = 16000
        // 100ms of 16 kHz * 2 bytes/sample = 3,200 bytes
        const val CHUNK_BYTES = 3200
    }
}
