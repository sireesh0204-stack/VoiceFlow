package com.voiceflow.app.live

import com.voiceflow.app.data.TranscriptionMode
import com.voiceflow.app.provider.EndpointSecurityPolicy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.util.ArrayDeque
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Real-time WebSocket transcription engine for Gemini Transcribe Live 1
 * (`gemini-transcribe-live-1`), `gemini-3.5-transcribe-live`, and `gemini-4-live`.
 *
 * Includes a pre-connect PCM ring buffer (up to ~1.5s) so speech spoken immediately
 * after tapping the mic is never clipped during the WebSocket setup handshake.
 */
class GeminiLiveTranscribeEngine(
    private val client: OkHttpClient,
    private val config: TranscriptionRequestConfig
) : TranscriptionEngine {

    override val supportsLiveInterim: Boolean = true

    @Volatile
    override var lastReportedUsage: TranscriptionUsage? = null
        private set

    private val lock = Any()
    private val reducer = TranscriptReducer(
        replaceOnFinal = GeminiLiveProtocol.isDedicatedTranscribeModel(config.modelId)
    )
    private val preConnectBuffer = ArrayDeque<ByteArray>()
    private var preConnectBufferedBytes = 0

    @Volatile
    private var webSocket: WebSocket? = null

    @Volatile
    private var setupCompleted = false

    @Volatile
    private var listener: TranscriptionEngineListener? = null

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
        val wsUrl = GeminiLiveProtocol.buildWebSocketUrl(validatedBase)
        val request = Request.Builder()
            .url(wsUrl)
            .header("x-goog-api-key", config.apiKey)
            .build()

        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                val setupJson = GeminiLiveProtocol.buildSetupJson(
                    modelId = config.modelId,
                    mode = config.mode,
                    customVocabulary = config.customVocabulary,
                    languageCodes = config.languageCodes,
                    thinkingEffort = config.thinkingEffort
                )
                webSocket.send(setupJson)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handleServerPayload(text)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                handleServerPayload(bytes.utf8())
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
                completeFinalIfPending()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (!closed.get() && !finishing.get()) {
                    val hint = when (code) {
                        1000 -> "Live session ended by server"
                        1008 -> "Session rejected (1008): verify API key or model '${config.modelId}'."
                        1007 -> "Invalid setup (1007): ${reason.ifBlank { "check model configuration" }}"
                        else -> "Live session closed ($code): ${reason.ifBlank { "connection ended" }}"
                    }
                    this@GeminiLiveTranscribeEngine.listener?.onError(hint)
                }
                completeFinalIfPending()
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (!closed.get()) {
                    val httpInfo = response?.let { "HTTP ${it.code}: " } ?: ""
                    this@GeminiLiveTranscribeEngine.listener?.onError(
                        "${httpInfo}${t.message ?: "WebSocket connection failed"}"
                    )
                }
                completeFinalIfPending()
            }
        })
    }

    override fun sendAudioPcm16k(pcmBytes: ByteArray, length: Int) {
        if (closed.get() || finishing.get() || length <= 0) return
        val copy = pcmBytes.copyOf(length)

        synchronized(lock) {
            if (closed.get() || finishing.get()) return
            if (!setupCompleted) {
                preConnectBuffer.addLast(copy)
                preConnectBufferedBytes += copy.size
                while (preConnectBufferedBytes > MAX_PRECONNECT_BYTES && preConnectBuffer.isNotEmpty()) {
                    preConnectBufferedBytes -= preConnectBuffer.removeFirst().size
                }
                return
            }
            val ws = webSocket ?: return
            ws.send(GeminiLiveProtocol.buildAudioChunkJson(copy, copy.size, 16000))
        }
    }

    override suspend fun finishAndAwaitFinal(timeoutMs: Long): String {
        if (!finishing.compareAndSet(false, true)) {
            return withTimeoutOrNull(timeoutMs) { finishDeferred.await() }
                ?: synchronized(lock) { reducer.bestFinalText() }
        }

        synchronized(lock) {
            val ws = webSocket
            if (ws != null && setupCompleted) {
                ws.send(GeminiLiveProtocol.buildAudioStreamEndJson())
            } else if (ws == null) {
                completeFinalIfPending()
            }
        }

        val result = withTimeoutOrNull(timeoutMs) { finishDeferred.await() }
            ?: synchronized(lock) { reducer.bestFinalText() }

        closeCleanly()
        return result.trim()
    }

    override fun cancel() {
        closed.set(true)
        completeFinalIfPending()
        closeCleanly()
    }

    private fun handleServerPayload(rawJson: String) {
        if (closed.get()) return
        val events = GeminiLiveProtocol.parseServerMessage(rawJson)
        for (event in events) {
            if (closed.get()) return
            when (event) {
                is LiveServerEvent.SetupComplete -> {
                    synchronized(lock) {
                        if (closed.get()) return
                        setupCompleted = true
                        val ws = webSocket
                        if (ws != null) {
                            while (preConnectBuffer.isNotEmpty()) {
                                val chunk = preConnectBuffer.removeFirst()
                                ws.send(GeminiLiveProtocol.buildAudioChunkJson(chunk, chunk.size, 16000))
                            }
                            preConnectBufferedBytes = 0
                            if (finishing.get()) {
                                ws.send(GeminiLiveProtocol.buildAudioStreamEndJson())
                            }
                        } else {
                            preConnectBuffer.clear()
                            preConnectBufferedBytes = 0
                        }
                    }
                    listener?.onReady()
                }
                is LiveServerEvent.InterimTranscript -> {
                    val display = synchronized(lock) {
                        reducer.onInterim(event.text)
                        reducer.liveDisplayText()
                    }
                    listener?.onInterimTranscript(display)
                }
                is LiveServerEvent.FinalTranscript -> {
                    val text = synchronized(lock) {
                        reducer.onFinal(event.text)
                        reducer.finalText
                    }
                    listener?.onFinalTranscriptUpdated(text)
                    // If user already tapped Stop, complete immediately upon receiving finalized text
                    if (finishing.get() && text.isNotBlank()) {
                        completeFinalIfPending()
                    }
                }
                is LiveServerEvent.TurnComplete -> {
                    if (finishing.get()) {
                        completeFinalIfPending()
                    }
                }
                is LiveServerEvent.GoAway -> {
                    if (finishing.get()) {
                        completeFinalIfPending()
                    } else if (!closed.get()) {
                        listener?.onError("Live session expired (GoAway)")
                        completeFinalIfPending()
                    }
                }
                is LiveServerEvent.UsageMetadata -> {
                    lastReportedUsage = TranscriptionUsage(
                        inputTokens = event.inputTokens,
                        outputTokens = event.outputTokens
                    )
                }
                is LiveServerEvent.Unknown -> Unit
            }
        }
    }

    private fun completeFinalIfPending() {
        if (!finishDeferred.isCompleted) {
            val best = synchronized(lock) { reducer.bestFinalText() }
            finishDeferred.complete(best)
        }
    }

    private fun closeCleanly() {
        closed.set(true)
        webSocket?.close(1000, "Done")
        webSocket = null
    }

    companion object {
        // 1.5 seconds of 16 kHz * 2 bytes/sample = 48,000 bytes
        private const val MAX_PRECONNECT_BYTES = 48_000

        /**
         * Opens a quick handshake to verify API key + Live model setup works end-to-end.
         */
        suspend fun testLiveHandshake(
            client: OkHttpClient,
            baseUrl: String,
            apiKey: String,
            modelId: String
        ): Result<String> {
            val deferred = CompletableDeferred<Result<String>>()
            val wsUrl = GeminiLiveProtocol.buildWebSocketUrl(baseUrl)
            val request = Request.Builder()
                .url(wsUrl)
                .header("x-goog-api-key", apiKey.trim())
                .build()

            val ws = client.newWebSocket(request, object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    webSocket.send(
                        GeminiLiveProtocol.buildSetupJson(
                            modelId = modelId,
                            mode = TranscriptionMode.SMART
                        )
                    )
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    handleHandshakeMessage(webSocket, text)
                }

                override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                    handleHandshakeMessage(webSocket, bytes.utf8())
                }

                private fun handleHandshakeMessage(webSocket: WebSocket, raw: String) {
                    val events = GeminiLiveProtocol.parseServerMessage(raw)
                    if (events.any { it is LiveServerEvent.SetupComplete }) {
                        if (!deferred.isCompleted) {
                            deferred.complete(Result.success("Live WebSocket handshake OK ($modelId)"))
                        }
                        webSocket.close(1000, "Test complete")
                    }
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    if (!deferred.isCompleted) {
                        deferred.complete(
                            Result.failure(
                                IllegalStateException("Closed ($code): ${reason.ifBlank { "check key or model" }}")
                            )
                        )
                    }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    if (!deferred.isCompleted) {
                        val prefix = response?.let { "HTTP ${it.code}: " } ?: ""
                        deferred.complete(
                            Result.failure(IllegalStateException("$prefix${t.message ?: "Connection failed"}"))
                        )
                    }
                }
            })

            val outcome = withTimeoutOrNull(8000L) { deferred.await() }
                ?: Result.failure(IllegalStateException("Handshake timed out after 8s"))
            ws.close(1000, "Done")
            return outcome
        }
    }
}
