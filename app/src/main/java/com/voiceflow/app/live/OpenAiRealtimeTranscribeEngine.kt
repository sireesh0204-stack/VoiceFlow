package com.voiceflow.app.live

import com.voiceflow.app.audio.WavEncoder
import com.voiceflow.app.provider.EndpointSecurityPolicy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONObject
import java.util.Base64
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Real-time WebSocket transcription engine for OpenAI Realtime API
 * (`gpt-4o-transcribe`, `gpt-4o-mini-transcribe`, `whisper-1`, or realtime endpoints).
 * Automatically upsamples 16 kHz PCM to 24 kHz PCM16 as expected by OpenAI Realtime.
 */
class OpenAiRealtimeTranscribeEngine(
    private val client: OkHttpClient,
    private val config: TranscriptionRequestConfig
) : TranscriptionEngine {

    override val supportsLiveInterim: Boolean = true

    private val lock = Any()
    private val completedTurns = StringBuilder()
    private val currentDelta = StringBuilder()

    @Volatile
    private var webSocket: WebSocket? = null

    @Volatile
    private var listener: TranscriptionEngineListener? = null

    @Volatile
    private var pendingFinalItemId: String? = null

    private val finishing = AtomicBoolean(false)
    private val closed = AtomicBoolean(false)
    private val finishDeferred = CompletableDeferred<String>()

    override fun start(listener: TranscriptionEngineListener) {
        this.listener = listener
        val validatedBase = EndpointSecurityPolicy.validateBaseUrl(config.provider.normalizedBaseUrl())
            .getOrElse { err ->
                listener.onError(EndpointSecurityPolicy.sanitizeErrorMessage(err.message, config.apiKey))
                return
            }
        val wsUrl = buildRealtimeUrl(validatedBase)
        val request = Request.Builder()
            .url(wsUrl)
            .header("Authorization", "Bearer ${config.apiKey}")
            .header("OpenAI-Beta", "realtime=v1")
            .build()

        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                val prompt = if (config.customVocabulary.isNotEmpty()) {
                    "Vocabulary terms: ${config.customVocabulary.take(100).joinToString(", ")}"
                } else {
                    ""
                }
                val transcription = JSONObject().apply {
                    put("model", config.modelId)
                    if (prompt.isNotBlank()) put("prompt", prompt)
                    config.languageCodes.firstOrNull()?.let { put("language", it.substringBefore("-")) }
                }
                val sessionUpdate = JSONObject().apply {
                    put("type", "transcription_session.update")
                    put(
                        "session",
                        JSONObject().apply {
                            put("input_audio_format", "pcm16")
                            put("input_audio_transcription", transcription)
                            put(
                                "turn_detection",
                                JSONObject().apply {
                                    put("type", "server_vad")
                                    put("silence_duration_ms", 500)
                                }
                            )
                        }
                    )
                }
                webSocket.send(sessionUpdate.toString())
                this@OpenAiRealtimeTranscribeEngine.listener?.onReady()
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handleEvent(text)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                handleEvent(bytes.utf8())
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (!closed.get() && !finishing.get()) {
                    this@OpenAiRealtimeTranscribeEngine.listener?.onError(
                        "Realtime session closed ($code): ${reason.ifBlank { "ended" }}"
                    )
                }
                completePending()
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (!closed.get()) {
                    val prefix = response?.let { "HTTP ${it.code}: " } ?: ""
                    this@OpenAiRealtimeTranscribeEngine.listener?.onError(
                        "$prefix${t.message ?: "Realtime WebSocket failed"}"
                    )
                }
                completePending()
            }
        })
    }

    override fun sendAudioPcm16k(pcmBytes: ByteArray, length: Int) {
        if (closed.get() || finishing.get() || length <= 0) return
        val ws = webSocket ?: return
        val pcm24k = WavEncoder.upsample16kTo24kPcm16(pcmBytes, length)
        val encoded = Base64.getEncoder().encodeToString(pcm24k)
        val msg = JSONObject().apply {
            put("type", "input_audio_buffer.append")
            put("audio", encoded)
        }
        ws.send(msg.toString())
    }

    override suspend fun finishAndAwaitFinal(timeoutMs: Long): String {
        if (finishing.compareAndSet(false, true)) {
            webSocket?.send(JSONObject().put("type", "input_audio_buffer.commit").toString())
        }
        val result = withTimeoutOrNull(timeoutMs) { finishDeferred.await() }
            ?: synchronized(lock) { bestText() }
        closeCleanly()
        return result.trim()
    }

    override fun cancel() {
        closed.set(true)
        completePending()
        closeCleanly()
    }

    private fun handleEvent(raw: String) {
        if (closed.get()) return
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return
        when (json.optString("type")) {
            "input_audio_buffer.committed" -> {
                if (finishing.get() && pendingFinalItemId == null) {
                    val committedId = json.optString("item_id", "").ifBlank { null }
                    if (committedId != null) {
                        pendingFinalItemId = committedId
                    }
                }
            }
            "conversation.item.input_audio_transcription.delta" -> {
                val delta = json.optString("delta", "")
                if (delta.isNotEmpty()) {
                    val preview = synchronized(lock) {
                        currentDelta.append(delta)
                        bestText()
                    }
                    listener?.onInterimTranscript(preview)
                }
            }
            "conversation.item.input_audio_transcription.completed" -> {
                val itemId = json.optString("item_id", "").ifBlank { null }
                val transcript = json.optString("transcript", "").trim()
                val full = synchronized(lock) {
                    if (transcript.isNotEmpty()) {
                        if (completedTurns.isNotEmpty()) completedTurns.append(" ")
                        completedTurns.append(transcript)
                    }
                    currentDelta.clear()
                    bestText()
                }
                listener?.onFinalTranscriptUpdated(full)
                if (finishing.get()) {
                    val expectedId = pendingFinalItemId
                    if (expectedId == null || itemId == expectedId) {
                        completePending()
                    }
                }
            }
            "error" -> {
                val errObj = json.optJSONObject("error")
                val code = errObj?.optString("code", "").orEmpty()
                val msg = errObj?.optString("message", "").orEmpty()
                // With server_vad, trailing audio may already have been auto-committed before Stop
                if (finishing.get() &&
                    (code == "input_audio_buffer_commit_empty" || msg.contains("buffer too small", ignoreCase = true))
                ) {
                    completePending()
                    return
                }
                listener?.onError(msg.ifBlank { "Realtime API error" })
                completePending()
            }
        }
    }

    private fun bestText(): String {
        val a = completedTurns.toString().trim()
        val b = currentDelta.toString().trim()
        return when {
            a.isNotEmpty() && b.isNotEmpty() -> "$a $b"
            a.isNotEmpty() -> a
            else -> b
        }
    }

    private fun completePending() {
        if (!finishDeferred.isCompleted) {
            finishDeferred.complete(synchronized(lock) { bestText() })
        }
    }

    private fun closeCleanly() {
        closed.set(true)
        webSocket?.close(1000, "Done")
        webSocket = null
    }

    companion object {
        fun buildRealtimeUrl(baseHttpUrl: String): String {
            val normalized = baseHttpUrl.trim().trimEnd('/')
            val wsBase = when {
                normalized.startsWith("https://") -> "wss://" + normalized.removePrefix("https://")
                normalized.startsWith("http://") -> "ws://" + normalized.removePrefix("http://")
                else -> normalized
            }
            return "$wsBase/realtime?intent=transcription"
        }
    }
}
