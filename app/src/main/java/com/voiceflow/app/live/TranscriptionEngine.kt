package com.voiceflow.app.live

import com.voiceflow.app.data.ApiProviderProfile
import com.voiceflow.app.data.ApiProviderType
import com.voiceflow.app.data.DiscoveredModel
import com.voiceflow.app.data.TranscriptionMode
import com.voiceflow.app.data.VoiceTransport
import okhttp3.OkHttpClient

data class TranscriptionRequestConfig(
    val provider: ApiProviderProfile,
    val apiKey: String,
    val modelId: String,
    val discoveredModel: DiscoveredModel?,
    val mode: TranscriptionMode,
    val customVocabulary: List<String>,
    val languageCodes: List<String>
) {
    val usesNativeSmartMode: Boolean
        get() = provider.type == ApiProviderType.GEMINI &&
            GeminiLiveProtocol.isDedicatedTranscribeModel(modelId) &&
            mode == TranscriptionMode.SMART
}

interface TranscriptionEngineListener {
    fun onReady()
    fun onInterimTranscript(text: String)
    fun onFinalTranscriptUpdated(text: String)
    fun onError(message: String)
}

interface TranscriptionEngine {
    val supportsLiveInterim: Boolean
    fun start(listener: TranscriptionEngineListener)
    fun sendAudioPcm16k(pcmBytes: ByteArray, length: Int)
    suspend fun finishAndAwaitFinal(timeoutMs: Long = 2600L): String
    fun cancel()
}

object TranscriptionEngineFactory {

    fun create(client: OkHttpClient, config: TranscriptionRequestConfig): TranscriptionEngine {
        val transport = resolveTransport(config)
        return when (transport) {
            VoiceTransport.GEMINI_LIVE_WS -> GeminiLiveTranscribeEngine(client, config)
            VoiceTransport.OPENAI_REALTIME_WS -> OpenAiRealtimeTranscribeEngine(client, config)
            VoiceTransport.OPENAI_AUDIO_REST -> OpenAiAudioRestEngine(client, config)
            VoiceTransport.GEMINI_AUDIO_REST -> GeminiAudioRestEngine(client, config)
        }
    }

    fun resolveTransport(config: TranscriptionRequestConfig): VoiceTransport {
        config.discoveredModel?.voiceTransport?.let { return it }

        val lower = config.modelId.lowercase()
        return when (config.provider.type) {
            ApiProviderType.GEMINI -> {
                if (lower.contains("live") || lower.contains("transcribe-live")) {
                    VoiceTransport.GEMINI_LIVE_WS
                } else {
                    VoiceTransport.GEMINI_AUDIO_REST
                }
            }
            ApiProviderType.OPENAI_COMPATIBLE -> {
                val isOpenAi = config.provider.normalizedBaseUrl().lowercase().contains("api.openai.com")
                if (lower.contains("realtime") || (isOpenAi && lower.contains("gpt-4o") && lower.contains("transcribe"))) {
                    VoiceTransport.OPENAI_REALTIME_WS
                } else {
                    VoiceTransport.OPENAI_AUDIO_REST
                }
            }
        }
    }
}
