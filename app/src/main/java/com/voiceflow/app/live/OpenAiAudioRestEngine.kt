package com.voiceflow.app.live

import com.voiceflow.app.audio.WavEncoder
import com.voiceflow.app.provider.EndpointSecurityPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Universal OpenAI-compatible `/audio/transcriptions` engine supporting Groq Whisper,
 * OpenAI Whisper, Mistral Voxtral, Faster-Whisper, and any custom speech API endpoint.
 */
class OpenAiAudioRestEngine(
    private val client: OkHttpClient,
    private val config: TranscriptionRequestConfig
) : TranscriptionEngine {

    override val supportsLiveInterim: Boolean = false

    @Volatile
    override var lastReportedUsage: TranscriptionUsage? = null
        private set

    private val lock = Any()
    private val pcmBuffer = ByteArrayOutputStream(160_000)
    private val cancelled = AtomicBoolean(false)
    private var listener: TranscriptionEngineListener? = null

    @Volatile
    private var inFlightCall: Call? = null

    override fun start(listener: TranscriptionEngineListener) {
        this.listener = listener
        synchronized(lock) { pcmBuffer.reset() }
        listener.onReady()
    }

    override fun sendAudioPcm16k(pcmBytes: ByteArray, length: Int) {
        if (cancelled.get() || length <= 0) return
        synchronized(lock) {
            if (pcmBuffer.size() < MAX_RECORDING_BYTES) {
                pcmBuffer.write(pcmBytes, 0, length)
            }
        }
    }

    override suspend fun finishAndAwaitFinal(timeoutMs: Long): String = withContext(Dispatchers.IO) {
        if (cancelled.get()) return@withContext ""
        val rawPcm = synchronized(lock) { pcmBuffer.toByteArray() }
        if (rawPcm.size < 1600) return@withContext ""

        val wavBytes = WavEncoder.encodePcm16MonoToWav(rawPcm, 16000)
        val base = EndpointSecurityPolicy.validateBaseUrl(config.provider.normalizedBaseUrl()).getOrThrow()
        val url = if (base.endsWith("/audio/transcriptions")) base else "$base/audio/transcriptions"

        val bodyBuilder = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
                "file",
                "dictation.wav",
                wavBytes.toRequestBody("audio/wav".toMediaType())
            )
            .addFormDataPart("model", config.modelId)
            .addFormDataPart("response_format", "json")

        if (config.customVocabulary.isNotEmpty()) {
            bodyBuilder.addFormDataPart(
                "prompt",
                config.customVocabulary.take(100).joinToString(", ")
            )
        }
        config.languageCodes.firstOrNull()?.let { code ->
            bodyBuilder.addFormDataPart("language", code.substringBefore("-"))
        }

        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer ${config.apiKey}")
            .post(bodyBuilder.build())
            .build()

        val call = client.newCall(request)
        inFlightCall = call
        try {
            withTimeout(timeoutMs.coerceAtLeast(15_000L)) {
                call.execute().use { response ->
                    val responseText = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        val msg = runCatching {
                            JSONObject(responseText).optJSONObject("error")?.optString("message")
                        }.getOrNull()?.takeIf { it.isNotBlank() } ?: "HTTP ${response.code}"
                        throw IllegalStateException("Transcription failed: $msg")
                    }
                    val parsed = runCatching { JSONObject(responseText).optString("text", "") }
                        .getOrDefault(responseText)
                        .trim()
                    listener?.onFinalTranscriptUpdated(parsed)
                    parsed
                }
            }
        } finally {
            inFlightCall = null
        }
    }

    override fun cancel() {
        cancelled.set(true)
        inFlightCall?.cancel()
        inFlightCall = null
        synchronized(lock) { pcmBuffer.reset() }
    }

    companion object {
        // Cap at ~5 minutes of 16 kHz mono PCM (~9.6 MB)
        private const val MAX_RECORDING_BYTES = 9_600_000
    }
}

/**
 * Fallback engine when the user selects a standard non-Live Gemini multimodal model
 * (e.g. `gemini-2.5-flash`) for audio transcription via `generateContent`.
 */
class GeminiAudioRestEngine(
    private val client: OkHttpClient,
    private val config: TranscriptionRequestConfig
) : TranscriptionEngine {

    override val supportsLiveInterim: Boolean = false

    @Volatile
    override var lastReportedUsage: TranscriptionUsage? = null
        private set

    private val lock = Any()
    private val pcmBuffer = ByteArrayOutputStream(160_000)
    private val cancelled = AtomicBoolean(false)
    private var listener: TranscriptionEngineListener? = null

    @Volatile
    private var inFlightCall: Call? = null

    override fun start(listener: TranscriptionEngineListener) {
        this.listener = listener
        synchronized(lock) { pcmBuffer.reset() }
        listener.onReady()
    }

    override fun sendAudioPcm16k(pcmBytes: ByteArray, length: Int) {
        if (cancelled.get() || length <= 0) return
        synchronized(lock) {
            if (pcmBuffer.size() < 9_600_000) {
                pcmBuffer.write(pcmBytes, 0, length)
            }
        }
    }

    override suspend fun finishAndAwaitFinal(timeoutMs: Long): String = withContext(Dispatchers.IO) {
        if (cancelled.get()) return@withContext ""
        val rawPcm = synchronized(lock) { pcmBuffer.toByteArray() }
        if (rawPcm.size < 1600) return@withContext ""

        val wavBase64 = Base64.getEncoder().encodeToString(
            WavEncoder.encodePcm16MonoToWav(rawPcm, 16000)
        )
        val modelPath = config.modelId.removePrefix("models/")
        val validatedBase = EndpointSecurityPolicy.validateBaseUrl(config.provider.normalizedBaseUrl()).getOrThrow()
        val url = "$validatedBase/v1beta/models/$modelPath:generateContent"

        val vocabHint = if (config.customVocabulary.isNotEmpty()) {
            " Favor these exact spellings when relevant: ${config.customVocabulary.take(100).joinToString(", ")}."
        } else {
            ""
        }
        val prompt = "Transcribe the spoken audio accurately, removing filler words (um, uh) and fixing punctuation.$vocabHint Return ONLY the final transcript text with no quotes or commentary."

        val payload = JSONObject().put(
            "contents",
            JSONArray().put(
                JSONObject().put(
                    "parts",
                    JSONArray()
                        .put(JSONObject().put("text", prompt))
                        .put(
                            JSONObject().put(
                                "inlineData",
                                JSONObject()
                                    .put("mimeType", "audio/wav")
                                    .put("data", wavBase64)
                            )
                        )
                )
            )
        )

        val request = Request.Builder()
            .url(url)
            .header("x-goog-api-key", config.apiKey)
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()

        val call = client.newCall(request)
        inFlightCall = call
        try {
            withTimeout(timeoutMs.coerceAtLeast(15_000L)) {
                call.execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        throw IllegalStateException("Gemini audio HTTP ${response.code}")
                    }
                    runCatching {
                        val usageMeta = JSONObject(body).optJSONObject("usageMetadata")
                        if (usageMeta != null) {
                            lastReportedUsage = TranscriptionUsage(
                                inputTokens = usageMeta.optLong("promptTokenCount", 0L).coerceAtLeast(0L),
                                outputTokens = (
                                    usageMeta.optLong("candidatesTokenCount", 0L) +
                                        usageMeta.optLong("thoughtsTokenCount", 0L)
                                    ).coerceAtLeast(0L)
                            )
                        }
                    }
                    val text = extractGeminiResponseText(body)
                    listener?.onFinalTranscriptUpdated(text)
                    text
                }
            }
        } finally {
            inFlightCall = null
        }
    }

    override fun cancel() {
        cancelled.set(true)
        inFlightCall?.cancel()
        inFlightCall = null
        synchronized(lock) { pcmBuffer.reset() }
    }

    companion object {
        fun extractGeminiResponseText(rawJson: String): String {
            val root = JSONObject(rawJson)
            val candidates = root.optJSONArray("candidates") ?: return ""
            val first = candidates.optJSONObject(0) ?: return ""
            val parts = first.optJSONObject("content")?.optJSONArray("parts") ?: return ""
            val sb = StringBuilder()
            for (i in 0 until parts.length()) {
                val partObj = parts.optJSONObject(i) ?: continue
                if (partObj.optBoolean("thought", false)) continue
                val p = partObj.optString("text", "")
                if (p.isNotEmpty()) sb.append(p)
            }
            return sb.toString().trim()
        }
    }
}
