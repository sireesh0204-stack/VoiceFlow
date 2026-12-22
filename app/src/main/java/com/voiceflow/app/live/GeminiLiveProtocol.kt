package com.voiceflow.app.live

import com.voiceflow.app.data.ThinkingEffort
import com.voiceflow.app.data.TranscriptionMode
import org.json.JSONArray
import org.json.JSONObject
import java.util.Base64

sealed class LiveServerEvent {
    data object SetupComplete : LiveServerEvent()
    data class InterimTranscript(val text: String) : LiveServerEvent()
    data class FinalTranscript(val text: String, val languageCode: String? = null) : LiveServerEvent()
    data class UsageMetadata(val inputTokens: Long, val outputTokens: Long) : LiveServerEvent()
    data object TurnComplete : LiveServerEvent()
    data class GoAway(val timeLeft: String?) : LiveServerEvent()
    data object Unknown : LiveServerEvent()
}

/**
 * Pure JVM-testable wire protocol serializer & parser for Gemini Live API v1beta
 * (`BidiGenerateContent`), specifically tailored for `gemini-transcribe-live-1`,
 * `gemini-3.5-transcribe-live`, and `gemini-4-live`.
 */
object GeminiLiveProtocol {

    fun buildWebSocketUrl(baseHttpUrl: String): String {
        val normalized = baseHttpUrl.trim().trimEnd('/')
        val wsBase = when {
            normalized.startsWith("https://") -> "wss://" + normalized.removePrefix("https://")
            normalized.startsWith("http://") -> "ws://" + normalized.removePrefix("http://")
            normalized.startsWith("wss://") || normalized.startsWith("ws://") -> normalized
            else -> "wss://$normalized"
        }
        return "$wsBase/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"
    }

    fun isDedicatedTranscribeModel(modelId: String): Boolean =
        modelId.lowercase().contains("transcribe")

    fun buildSetupJson(
        modelId: String,
        mode: TranscriptionMode,
        customVocabulary: List<String> = emptyList(),
        languageCodes: List<String> = emptyList(),
        thinkingEffort: ThinkingEffort = ThinkingEffort.AUTO
    ): String {
        val normalizedModel = if (modelId.startsWith("models/")) modelId else "models/$modelId"
        val dedicatedTranscribe = isDedicatedTranscribeModel(modelId)

        val generationConfig = JSONObject().apply {
            if (dedicatedTranscribe) {
                put("responseModalities", JSONArray(listOf("TEXT")))
                put("speechConfig", JSONObject().put("voiceConfig", JSONObject()))
            } else {
                // Conversational models like gemini-4-live require AUDIO response modality
                put("responseModalities", JSONArray(listOf("AUDIO")))
                if (thinkingEffort != ThinkingEffort.AUTO) {
                    put(
                        "thinkingConfig",
                        JSONObject()
                            .put("thinkingLevel", thinkingEffort.geminiValue)
                            .put("includeThoughts", false)
                    )
                }
            }
        }

        val transcriptionConfig = JSONObject().apply {
            if (dedicatedTranscribe) {
                put("mode", mode.apiValue)
                if (customVocabulary.isNotEmpty()) {
                    put("customVocabulary", JSONArray(customVocabulary.take(1000)))
                }
                if (languageCodes.isNotEmpty()) {
                    put("languageCodes", JSONArray(languageCodes))
                }
            }
        }

        val setup = JSONObject().apply {
            put("model", normalizedModel)
            put("generationConfig", generationConfig)
            put("inputAudioTranscription", transcriptionConfig)
        }

        return JSONObject().put("setup", setup).toString()
    }

    fun buildAudioChunkJson(pcmBytes: ByteArray, length: Int = pcmBytes.size, sampleRateHz: Int = 16000): String {
        val slice = if (length == pcmBytes.size) pcmBytes else pcmBytes.copyOf(length)
        val encoded = Base64.getEncoder().encodeToString(slice)
        val audio = JSONObject().apply {
            put("mimeType", "audio/pcm;rate=$sampleRateHz")
            put("data", encoded)
        }
        return JSONObject()
            .put("realtimeInput", JSONObject().put("audio", audio))
            .toString()
    }

    fun buildAudioStreamEndJson(): String {
        return JSONObject()
            .put("realtimeInput", JSONObject().put("audioStreamEnd", true))
            .toString()
    }

    /**
     * Parses a single Gemini Live server message into zero or more events.
     * Note: a single serverContent payload may contain interimInputTranscription,
     * inputTranscription, and turnComplete simultaneously — process ALL of them.
     */
    fun parseServerMessage(rawJson: String): List<LiveServerEvent> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val events = mutableListOf<LiveServerEvent>()

        if (root.has("setupComplete")) {
            events.add(LiveServerEvent.SetupComplete)
        }

        root.optJSONObject("goAway")?.let { goAway ->
            events.add(LiveServerEvent.GoAway(goAway.optString("timeLeft", "").ifBlank { null }))
        }

        root.optJSONObject("usageMetadata")?.let { usage ->
            val inputTokens = usage.optLong("promptTokenCount", 0L).coerceAtLeast(0L)
            val outputTokens = (
                usage.optLong("responseTokenCount", 0L) +
                    usage.optLong("candidatesTokenCount", 0L) +
                    usage.optLong("thoughtsTokenCount", 0L)
                ).coerceAtLeast(0L)
            if (inputTokens > 0L || outputTokens > 0L) {
                events.add(LiveServerEvent.UsageMetadata(inputTokens, outputTokens))
            }
        }

        root.optJSONObject("serverContent")?.let { sc ->
            if (sc.has("interimInputTranscription") && !sc.isNull("interimInputTranscription")) {
                val interimObj = sc.optJSONObject("interimInputTranscription")
                val text = interimObj?.optString("text", "") ?: ""
                events.add(LiveServerEvent.InterimTranscript(text))
            }

            if (sc.has("inputTranscription") && !sc.isNull("inputTranscription")) {
                val finalObj = sc.optJSONObject("inputTranscription")
                // Per Gemini Transcribe Live 1 spec: unset text clears the document buffer to ""
                val text = if (finalObj != null && finalObj.has("text") && !finalObj.isNull("text")) {
                    finalObj.optString("text", "")
                } else {
                    ""
                }
                val lang = finalObj?.optString("languageCode", "")?.ifBlank { null }
                events.add(LiveServerEvent.FinalTranscript(text, lang))
            }

            if (sc.optBoolean("generationComplete", false) || sc.optBoolean("turnComplete", false)) {
                events.add(LiveServerEvent.TurnComplete)
            }
        }

        return events
    }
}

/**
 * Maintains Gemini Transcribe Live 1 transcript buffers:
 * - `inputTranscription` is cumulative -> REPLACE, never append.
 * - `interimInputTranscription` is ephemeral -> kept separate from `finalText`.
 * - Non-dedicated conversational live models emit incremental chunks -> append mode supported.
 */
class TranscriptReducer(private val replaceOnFinal: Boolean = true) {
    var finalText: String = ""
        private set

    var interimText: String = ""
        private set

    fun onInterim(text: String) {
        interimText = text
    }

    fun onFinal(text: String) {
        finalText = if (replaceOnFinal) {
            text
        } else {
            if (finalText.isBlank()) text else "$finalText$text"
        }
        interimText = ""
    }

    fun liveDisplayText(): String = when {
        finalText.isNotBlank() && interimText.isNotBlank() ->
            if (replaceOnFinal) interimText else "$finalText $interimText".trim()
        interimText.isNotBlank() -> interimText
        else -> finalText
    }

    fun bestFinalText(): String = finalText.trim().ifBlank { interimText.trim() }

    fun reset() {
        finalText = ""
        interimText = ""
    }
}
