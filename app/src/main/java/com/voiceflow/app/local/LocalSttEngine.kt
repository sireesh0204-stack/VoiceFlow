package com.voiceflow.app.local

import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineMoonshineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import com.voiceflow.app.VoiceFlowApp
import com.voiceflow.app.data.LocalModelArch
import com.voiceflow.app.data.LocalModelCatalog
import com.voiceflow.app.data.LocalModelSpec
import com.voiceflow.app.live.TranscriptionEngine
import com.voiceflow.app.live.TranscriptionEngineListener
import com.voiceflow.app.live.TranscriptionRequestConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * 100% offline on-device Speech-to-Text engine powered by `sherpa-onnx`.
 * Supports true live streaming (Zipformer) and fast quantized offline models
 * (Moonshine Tiny/Base, NVIDIA Parakeet TDT 0.6B, Whisper Base/Small).
 */
class LocalSttEngine(
    private val config: TranscriptionRequestConfig
) : TranscriptionEngine {

    private val spec: LocalModelSpec? = LocalModelCatalog.findById(config.modelId)

    override val supportsLiveInterim: Boolean
        get() = spec?.arch == LocalModelArch.ONLINE_TRANSDUCER

    private val lock = Any()
    private val pcmBuffer = ByteArrayOutputStream(160_000)
    private val cancelled = AtomicBoolean(false)
    private val sessionReleased = AtomicBoolean(false)
    private var listener: TranscriptionEngineListener? = null
    private var onlineStream: OnlineStream? = null
    private var lastLiveText: String = ""

    override fun start(listener: TranscriptionEngineListener) {
        this.listener = listener
        val modelSpec = spec
        if (modelSpec == null) {
            listener.onError("Unknown local voice model: ${config.modelId}")
            return
        }
        val manager = VoiceFlowApp.instance.localModels
        if (!manager.isDownloaded(modelSpec.id)) {
            listener.onError("Download ${modelSpec.displayName} first in Models → Local")
            return
        }

        beginSession()
        decodeExecutor.execute {
            if (cancelled.get()) return@execute
            try {
                val modelDir = manager.getModelDir(modelSpec.id)
                if (modelSpec.arch == LocalModelArch.ONLINE_TRANSDUCER) {
                    val rec = getOrLoadOnlineRecognizer(modelSpec, modelDir)
                    synchronized(lock) {
                        onlineStream?.release()
                        onlineStream = rec.createStream()
                        lastLiveText = ""
                    }
                } else {
                    getOrLoadOfflineRecognizer(modelSpec, modelDir)
                    synchronized(lock) { pcmBuffer.reset() }
                }
                if (!cancelled.get()) {
                    listener.onReady()
                }
            } catch (e: Exception) {
                if (!cancelled.get()) {
                    listener.onError("Local model load failed: ${e.message ?: "check download"}")
                }
            }
        }
    }

    override fun sendAudioPcm16k(pcmBytes: ByteArray, length: Int) {
        if (cancelled.get() || length <= 0) return
        val modelSpec = spec ?: return
        if (modelSpec.arch == LocalModelArch.ONLINE_TRANSDUCER) {
            val copy = pcmBytes.copyOf(length)
            decodeExecutor.execute {
                if (cancelled.get()) return@execute
                val rec = cachedOnlineRecognizer ?: return@execute
                val stream = synchronized(lock) { onlineStream } ?: return@execute
                val samples = pcm16LeToFloatArray(copy, copy.size)
                stream.acceptWaveform(samples, 16000)
                while (rec.isReady(stream)) {
                    rec.decode(stream)
                }
                val text = rec.getResult(stream).text.trim()
                if (text.isNotEmpty() && text != lastLiveText) {
                    lastLiveText = text
                    listener?.onInterimTranscript(text)
                }
            }
        } else {
            synchronized(lock) {
                if (pcmBuffer.size() < MAX_LOCAL_RECORDING_BYTES) {
                    pcmBuffer.write(pcmBytes, 0, length)
                }
            }
        }
    }

    override suspend fun finishAndAwaitFinal(timeoutMs: Long): String = withContext(Dispatchers.IO) {
        try {
            if (cancelled.get()) return@withContext ""
            val modelSpec = spec ?: return@withContext ""
            val manager = VoiceFlowApp.instance.localModels
            val modelDir = manager.getModelDir(modelSpec.id)

            if (modelSpec.arch == LocalModelArch.ONLINE_TRANSDUCER) {
                val rec = cachedOnlineRecognizer ?: getOrLoadOnlineRecognizer(modelSpec, modelDir)
                val stream = synchronized(lock) { onlineStream } ?: return@withContext lastLiveText
                // Pad 0.4s silence tail so transducer flushes final word cleanly
                stream.acceptWaveform(FloatArray(6400), 16000)
                stream.inputFinished()
                while (rec.isReady(stream)) {
                    rec.decode(stream)
                }
                val finalText = rec.getResult(stream).text.trim().ifBlank { lastLiveText }
                synchronized(lock) {
                    onlineStream?.release()
                    onlineStream = null
                }
                if (finalText.isNotBlank()) {
                    listener?.onFinalTranscriptUpdated(finalText)
                }
                return@withContext finalText
            }

            val rawPcm = synchronized(lock) { pcmBuffer.toByteArray() }
            if (rawPcm.size < 1600) return@withContext ""

            val rec = getOrLoadOfflineRecognizer(modelSpec, modelDir)
            val samples = pcm16LeToFloatArray(rawPcm, rawPcm.size)
            val stream = rec.createStream()
            try {
                stream.acceptWaveform(samples, 16000)
                rec.decode(stream)
                val result = rec.getResult(stream).text.trim()
                if (result.isNotBlank()) {
                    listener?.onFinalTranscriptUpdated(result)
                }
                result
            } finally {
                stream.release()
            }
        } finally {
            endSession()
        }
    }

    override fun cancel() {
        cancelled.set(true)
        synchronized(lock) {
            pcmBuffer.reset()
            onlineStream?.release()
            onlineStream = null
        }
        endSession()
    }

    private fun beginSession() {
        sessionReleased.set(false)
        cancelScheduledUnload()
        activeSessions.incrementAndGet()
    }

    private fun endSession() {
        if (sessionReleased.compareAndSet(false, true)) {
            val remaining = activeSessions.decrementAndGet().coerceAtLeast(0)
            activeSessions.set(remaining)
            if (remaining == 0) {
                scheduleIdleUnload()
            }
        }
    }

    companion object {
        // Up to ~10 minutes of 16 kHz mono PCM for local offline decoding
        private const val MAX_LOCAL_RECORDING_BYTES = 19_200_000
        private const val IDLE_UNLOAD_SECONDS = 60L
        private val cacheLock = Any()
        private val activeSessions = AtomicInteger(0)
        private var cachedOnlineModelId: String? = null
        private var cachedOnlineRecognizer: OnlineRecognizer? = null
        private var cachedOfflineModelId: String? = null
        private var cachedOfflineRecognizer: OfflineRecognizer? = null
        private var pendingUnload: ScheduledFuture<*>? = null

        private val decodeExecutor = Executors.newSingleThreadExecutor { r ->
            Thread(r, "VoiceFlow-LocalStt").apply { isDaemon = true }
        }
        private val idleExecutor = Executors.newSingleThreadScheduledExecutor { r ->
            Thread(r, "VoiceFlow-SttIdle").apply { isDaemon = true }
        }

        private fun cancelScheduledUnload() {
            synchronized(cacheLock) {
                pendingUnload?.cancel(false)
                pendingUnload = null
            }
        }

        private fun scheduleIdleUnload() {
            synchronized(cacheLock) {
                pendingUnload?.cancel(false)
                pendingUnload = idleExecutor.schedule({
                    releaseAll()
                }, IDLE_UNLOAD_SECONDS, TimeUnit.SECONDS)
            }
        }

        fun releaseAll() {
            synchronized(cacheLock) {
                if (activeSessions.get() > 0) return
                pendingUnload?.cancel(false)
                pendingUnload = null
                runCatching { cachedOnlineRecognizer?.release() }
                cachedOnlineRecognizer = null
                cachedOnlineModelId = null
                runCatching { cachedOfflineRecognizer?.release() }
                cachedOfflineRecognizer = null
                cachedOfflineModelId = null
            }
        }

        private fun getOrLoadOnlineRecognizer(spec: LocalModelSpec, rootDir: File): OnlineRecognizer =
            synchronized(cacheLock) {
                if (cachedOnlineModelId == spec.id && cachedOnlineRecognizer != null) {
                    return cachedOnlineRecognizer!!
                }
                cachedOnlineRecognizer?.release()
                cachedOnlineRecognizer = null
                cachedOnlineModelId = null

                val files = collectFiles(rootDir)
                val encoder = pickOnnx(files, "encoder") ?: error("encoder*.onnx not found")
                val decoder = pickOnnx(files, "decoder") ?: error("decoder*.onnx not found")
                val joiner = pickOnnx(files, "joiner") ?: error("joiner*.onnx not found")
                val tokens = files.firstOrNull { it.name.endsWith("tokens.txt", ignoreCase = true) }
                    ?: error("tokens.txt not found")

                val modelConfig = OnlineModelConfig().apply {
                    transducer = OnlineTransducerModelConfig().apply {
                        this.encoder = encoder.absolutePath
                        this.decoder = decoder.absolutePath
                        this.joiner = joiner.absolutePath
                    }
                    this.tokens = tokens.absolutePath
                    numThreads = 4
                    provider = "cpu"
                }
                val recConfig = OnlineRecognizerConfig().apply {
                    featConfig = FeatureConfig(sampleRate = 16000, featureDim = 80)
                    this.modelConfig = modelConfig
                    decodingMethod = "greedy_search"
                }
                val created = OnlineRecognizer(null, recConfig)
                cachedOnlineRecognizer = created
                cachedOnlineModelId = spec.id
                created
            }

        private fun getOrLoadOfflineRecognizer(spec: LocalModelSpec, rootDir: File): OfflineRecognizer =
            synchronized(cacheLock) {
                if (cachedOfflineModelId == spec.id && cachedOfflineRecognizer != null) {
                    return cachedOfflineRecognizer!!
                }
                cachedOfflineRecognizer?.release()
                cachedOfflineRecognizer = null
                cachedOfflineModelId = null

                val files = collectFiles(rootDir)
                val tokens = files.firstOrNull { it.name.endsWith("tokens.txt", ignoreCase = true) }
                    ?: error("tokens.txt not found")

                val modelConfig = OfflineModelConfig().apply {
                    this.tokens = tokens.absolutePath
                    numThreads = 4
                    provider = "cpu"
                    when (spec.arch) {
                        LocalModelArch.OFFLINE_MOONSHINE -> {
                            val preproc = pickOnnx(files, "preprocess")
                            val encoder = pickOnnx(files, "encoder") ?: error("moonshine encoder not found")
                            val uncached = pickOnnx(files, "uncached_decode")
                            val cached = pickOnnx(files, "cached_decode")
                            val merged = pickOnnx(files, "decoder_model_merged")
                                ?: pickOnnx(files, "merged")
                            moonshine = OfflineMoonshineModelConfig().apply {
                                this.preprocessor = preproc?.absolutePath ?: ""
                                this.encoder = encoder.absolutePath
                                this.uncachedDecoder = uncached?.absolutePath ?: ""
                                this.cachedDecoder = cached?.absolutePath ?: ""
                                this.mergedDecoder = merged?.absolutePath ?: ""
                            }
                        }
                        LocalModelArch.OFFLINE_PARAKEET_TDT -> {
                            val encoder = pickOnnx(files, "encoder") ?: error("parakeet encoder not found")
                            val decoder = pickOnnx(files, "decoder") ?: error("parakeet decoder not found")
                            val joiner = pickOnnx(files, "joiner") ?: error("parakeet joiner not found")
                            transducer = OfflineTransducerModelConfig().apply {
                                this.encoder = encoder.absolutePath
                                this.decoder = decoder.absolutePath
                                this.joiner = joiner.absolutePath
                            }
                            modelType = "nemo_transducer"
                        }
                        LocalModelArch.OFFLINE_WHISPER -> {
                            val encoder = pickOnnx(files, "encoder") ?: error("whisper encoder not found")
                            val decoder = pickOnnx(files, "decoder") ?: error("whisper decoder not found")
                            whisper = OfflineWhisperModelConfig().apply {
                                this.encoder = encoder.absolutePath
                                this.decoder = decoder.absolutePath
                                this.language = ""
                                this.task = "transcribe"
                            }
                        }
                        else -> error("Unsupported local STT architecture: ${spec.arch}")
                    }
                }

                val recConfig = OfflineRecognizerConfig().apply {
                    featConfig = FeatureConfig(sampleRate = 16000, featureDim = 80)
                    this.modelConfig = modelConfig
                    decodingMethod = "greedy_search"
                }
                val created = OfflineRecognizer(null, recConfig)
                cachedOfflineRecognizer = created
                cachedOfflineModelId = spec.id
                created
            }

        private fun collectFiles(dir: File): List<File> {
            val out = mutableListOf<File>()
            dir.walkTopDown().forEach { if (it.isFile) out.add(it) }
            return out
        }

        private fun pickOnnx(files: List<File>, keyword: String): File? {
            val candidates = files.filter {
                val n = it.name.lowercase()
                n.endsWith(".onnx") && n.contains(keyword.lowercase())
            }
            // Prefer int8 / quantized weights when both exist
            return candidates.firstOrNull { it.name.lowercase().contains("int8") }
                ?: candidates.firstOrNull { it.name.lowercase().contains("quant") }
                ?: candidates.firstOrNull()
        }

        private fun pcm16LeToFloatArray(bytes: ByteArray, length: Int): FloatArray {
            val count = length / 2
            val out = FloatArray(count)
            var idx = 0
            for (i in 0 until count) {
                val lo = bytes[idx++].toInt() and 0xFF
                val hi = bytes[idx++].toInt()
                val sample = (hi shl 8) or lo
                out[i] = sample / 32768.0f
            }
            return out
        }
    }
}
