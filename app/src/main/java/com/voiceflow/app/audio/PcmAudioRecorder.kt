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
import java.util.concurrent.Executors

/**
 * Streams 16 kHz, 16-bit little-endian mono PCM chunks (~100ms = 3,200 bytes)
 * directly from Android's VOICE_RECOGNITION audio path, automatically falling back
 * to MediaRecorder.AudioSource.MIC if VOICE_RECOGNITION fails to initialize or
 * emits ~1.5s of exact digital zeros (common on HyperOS / Android 15 with Bluetooth).
 *
 * All AudioRecord open/stop/release calls happen off the Main thread and are
 * strictly serialized via `prevJob?.join()`, so tapping stop returns in < 0.1ms
 * with zero AudioFlinger main-thread stall and zero native release races.
 */
class PcmAudioRecorder {

    private var recordJob: Job? = null

    @Volatile
    private var audioRecord: AudioRecord? = null

    @SuppressLint("MissingPermission")
    fun start(
        scope: CoroutineScope,
        onChunk: (pcmBytes: ByteArray, length: Int, amplitude: Float, peakAbs: Int) -> Unit,
        onError: (String) -> Unit,
        onMicSilenced: (Boolean) -> Unit = {}
    ) {
        val previousJob = stopAndReturnJob() ?: lastRecordJob

        val newJob = scope.launch(Dispatchers.IO) {
            // Wait for any previous AudioRecord release (even from a prior service instance) to finish
            runCatching { previousJob?.join() }
            if (!isActive) return@launch

            val minBuf = AudioRecord.getMinBufferSize(
                SAMPLE_RATE_HZ,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuf <= 0) {
                onError("Microphone buffer initialization failed")
                return@launch
            }

            val bufferSize = maxOf(minBuf * 2, CHUNK_BYTES * 2)
            var currentSource = MediaRecorder.AudioSource.VOICE_RECOGNITION
            var recorder = openRecorder(currentSource, bufferSize)
            if (recorder == null) {
                currentSource = MediaRecorder.AudioSource.MIC
                recorder = openRecorder(currentSource, bufferSize)
            }

            if (recorder == null) {
                onError("Microphone not available (another app may be using it)")
                return@launch
            }

            if (!isActive) {
                runCatching { recorder.release() }
                return@launch
            }

            audioRecord = recorder
            val chunk = ByteArray(CHUNK_BYTES)
            var consecutiveZeroChunks = 0
            var sawNonZeroAudio = false
            var reportedSilenced = false

            try {
                recorder.startRecording()
                while (isActive) {
                    val activeRec = recorder ?: break
                    val read = activeRec.read(chunk, 0, chunk.size)
                    if (read > 0) {
                        val peak = WavEncoder.calculatePeakAbs(chunk, read)
                        val amp = WavEncoder.calculateNormalizedRms(chunk, read)

                        if (peak > 0) {
                            sawNonZeroAudio = true
                            consecutiveZeroChunks = 0
                            if (reportedSilenced) {
                                reportedSilenced = false
                                onMicSilenced(false)
                            }
                        } else {
                            consecutiveZeroChunks++
                            if (!sawNonZeroAudio &&
                                currentSource == MediaRecorder.AudioSource.VOICE_RECOGNITION &&
                                consecutiveZeroChunks == FALLBACK_SILENCE_CHUNKS
                            ) {
                                val fallbackRec = openRecorder(MediaRecorder.AudioSource.MIC, bufferSize)
                                currentSource = MediaRecorder.AudioSource.MIC
                                if (fallbackRec != null && isActive) {
                                    // Stop & release VOICE_RECOGNITION before switching to MIC
                                    releaseRecorderQuietly(activeRec)
                                    recorder = fallbackRec
                                    audioRecord = fallbackRec
                                    consecutiveZeroChunks = 0
                                    try {
                                        fallbackRec.startRecording()
                                        continue
                                    } catch (_: Exception) {
                                        releaseRecorderQuietly(fallbackRec)
                                        recorder = null
                                        if (audioRecord === fallbackRec) audioRecord = null
                                        if (isActive) {
                                            onError("Microphone fallback failed (another app may be using it)")
                                        }
                                        break
                                    }
                                } else if (fallbackRec != null) {
                                    releaseRecorderQuietly(fallbackRec)
                                }
                            } else if (consecutiveZeroChunks == SILENCED_WARNING_CHUNKS && !reportedSilenced) {
                                reportedSilenced = true
                                onMicSilenced(true)
                            }
                        }

                        onChunk(chunk, read, amp, peak)
                    } else if (read < 0) {
                        if (isActive) {
                            onError("Audio read error ($read)")
                        }
                        break
                    }
                }
            } catch (e: Exception) {
                if (isActive) {
                    onError("Microphone error: ${e.message}")
                }
            } finally {
                val activeRec = recorder
                if (activeRec != null) {
                    if (audioRecord === activeRec) {
                        audioRecord = null
                    }
                    releaseRecorderQuietly(activeRec)
                }
            }
        }
        recordJob = newJob
        lastRecordJob = newJob
    }

    @SuppressLint("MissingPermission")
    private fun openRecorder(source: Int, bufferSize: Int): AudioRecord? {
        return try {
            val rec = AudioRecord(
                source,
                SAMPLE_RATE_HZ,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize
            )
            if (rec.state == AudioRecord.STATE_INITIALIZED) {
                rec
            } else {
                runCatching { rec.release() }
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun releaseRecorderQuietly(rec: AudioRecord) {
        runCatching {
            if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                rec.stop()
            }
        }
        runCatching { rec.release() }
    }

    fun stop() {
        stopAndReturnJob()
    }

    private fun stopAndReturnJob(): Job? {
        val job = recordJob
        recordJob = null
        val rec = audioRecord
        audioRecord = null
        job?.cancel()
        if (rec != null) {
            // Wake a blocking AudioRecord.read() off the Main thread; recordJob's finally handles release()
            stopExecutor.execute {
                runCatching {
                    if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                        rec.stop()
                    }
                }
            }
        }
        return job
    }

    companion object {
        const val SAMPLE_RATE_HZ = 16000
        // 100ms of 16 kHz * 2 bytes/sample = 3,200 bytes
        const val CHUNK_BYTES = 3200
        private const val FALLBACK_SILENCE_CHUNKS = 15 // ~1.5s of exact digital zeros
        private const val SILENCED_WARNING_CHUNKS = 20 // ~2.0s of exact digital zeros

        @Volatile
        private var lastRecordJob: Job? = null

        private val stopExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "VoiceFlow-AudioStop").apply { isDaemon = true }
        }
    }
}
