package com.voiceflow.app.provider

import com.voiceflow.app.data.ApiProviderProfile
import com.voiceflow.app.data.ApiProviderType
import com.voiceflow.app.data.DiscoveredModel
import com.voiceflow.app.data.VoiceTransport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder

data class ModelDiscoveryResult(
    val voiceModels: List<DiscoveredModel>,
    val rewriteModels: List<DiscoveredModel>,
    val allModels: List<DiscoveredModel>
)

/**
 * Pure JVM-testable classifier that parses model lists from Google AI Studio (/v1beta/models)
 * and OpenAI-compatible (/models) endpoints and extracts voice/STT and text-rewrite models.
 */
object ModelClassifier {

    private val VOICE_KEYWORDS = listOf(
        "transcribe",
        "whisper",
        "realtime",
        "voxtral",
        "audio",
        "speech",
        "stt",
        "nova-",
        "distil-whisper",
        "sensevoice",
        "parakeet",
        "canary",
        "-live"
    )

    private val NON_VOICE_EXCLUSIONS = listOf(
        "tts",
        "text-to-speech",
        "lyria",
        "music",
        "imagen",
        "veo",
        "embedding",
        "embed-",
        "moderation",
        "dall-e",
        "rerank"
    )

    private val NON_REWRITE_EXCLUSIONS = listOf(
        "transcribe",
        "whisper",
        "tts",
        "text-to-speech",
        "lyria",
        "music",
        "imagen",
        "veo",
        "embedding",
        "embed-",
        "moderation",
        "dall-e",
        "rerank",
        "live-translate",
        "genie"
    )

    fun parseGeminiModelsJson(rawJson: String): Pair<List<DiscoveredModel>, String?> {
        val root = JSONObject(rawJson)
        val arr = root.optJSONArray("models")
        val nextPageToken = root.optString("nextPageToken", "").ifBlank { null }
        if (arr == null) return emptyList<DiscoveredModel>() to nextPageToken

        val list = buildList {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val fullName = item.optString("name", "")
                val id = fullName.removePrefix("models/").trim()
                if (id.isEmpty()) continue

                val displayName = item.optString("displayName", id).ifBlank { id }
                val methods = mutableListOf<String>()
                val methodsArr = item.optJSONArray("supportedGenerationMethods")
                if (methodsArr != null) {
                    for (j in 0 until methodsArr.length()) {
                        val m = methodsArr.optString(j)
                        if (m.isNotBlank()) methods.add(m)
                    }
                }

                val lower = id.lowercase()
                val supportsBidi = methods.any { it.equals("bidiGenerateContent", ignoreCase = true) }
                val supportsGenerate = methods.any { it.equals("generateContent", ignoreCase = true) }
                val excludedFromVoice = NON_VOICE_EXCLUSIONS.any { lower.contains(it) }
                val isTranslateOnly = lower.contains("live-translate")

                val isVoice = !excludedFromVoice && !isTranslateOnly && (
                    supportsBidi ||
                        lower.contains("transcribe") ||
                        lower.contains("audio") ||
                        lower.contains("-live")
                    )

                val transport = when {
                    supportsBidi || lower.contains("transcribe-live") || lower.contains("-live") ->
                        VoiceTransport.GEMINI_LIVE_WS
                    supportsGenerate && !excludedFromVoice ->
                        VoiceTransport.GEMINI_AUDIO_REST
                    else -> null
                }

                val isRewrite = supportsGenerate &&
                    NON_REWRITE_EXCLUSIONS.none { lower.contains(it) } &&
                    !lower.contains("-live")

                add(
                    DiscoveredModel(
                        id = id,
                        displayName = displayName,
                        isVoiceCapable = isVoice,
                        isRewriteCapable = isRewrite,
                        voiceTransport = transport,
                        supportedMethods = methods
                    )
                )
            }
        }
        return list to nextPageToken
    }

    fun parseOpenAiModelsJson(rawJson: String, baseUrl: String): List<DiscoveredModel> {
        val root = JSONObject(rawJson)
        val arr = root.optJSONArray("data") ?: root.optJSONArray("models") ?: return emptyList()
        val isOpenAiHost = baseUrl.lowercase().contains("api.openai.com")

        return buildList {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val id = item.optString("id", item.optString("name", "")).trim()
                if (id.isEmpty()) continue

                val lower = id.lowercase()
                val excludedFromVoice = NON_VOICE_EXCLUSIONS.any { lower.contains(it) }
                val isVoice = !excludedFromVoice && VOICE_KEYWORDS.any { lower.contains(it) }

                val transport = when {
                    !isVoice -> null
                    lower.contains("realtime") || (isOpenAiHost && lower.contains("gpt-4o") && lower.contains("transcribe")) ->
                        VoiceTransport.OPENAI_REALTIME_WS
                    else -> VoiceTransport.OPENAI_AUDIO_REST
                }

                val isRewrite = NON_REWRITE_EXCLUSIONS.none { lower.contains(it) } &&
                    !lower.contains("realtime") &&
                    !lower.contains("audio-preview") &&
                    !lower.contains("voxtral")

                add(
                    DiscoveredModel(
                        id = id,
                        displayName = id,
                        isVoiceCapable = isVoice,
                        isRewriteCapable = isRewrite,
                        voiceTransport = transport
                    )
                )
            }
        }
    }

    fun buildDiscoveryResult(allModels: List<DiscoveredModel>): ModelDiscoveryResult {
        val unique = allModels.distinctBy { it.id }

        val voiceModels = unique
            .filter { it.isVoiceCapable }
            .sortedWith(compareBy<DiscoveredModel> { voicePriorityRank(it) }.thenBy { it.id })

        val rewriteModels = unique
            .filter { it.isRewriteCapable }
            .sortedWith(compareBy<DiscoveredModel> { rewritePriorityRank(it) }.thenBy { it.id })

        return ModelDiscoveryResult(
            voiceModels = voiceModels,
            rewriteModels = rewriteModels,
            allModels = unique.sortedBy { it.id }
        )
    }

    private fun voicePriorityRank(model: DiscoveredModel): Int {
        val lower = model.id.lowercase()
        return when {
            lower == "gemini-transcribe-live-1" -> 0
            lower.contains("transcribe-live") -> 1
            lower.contains("gpt-4o-transcribe") || lower.contains("gpt-4o-mini-transcribe") -> 2
            lower.contains("whisper-large-v3-turbo") -> 3
            lower.contains("realtime") -> 4
            lower.contains("gemini-4-live") -> 5
            lower.contains("transcribe") -> 6
            lower.contains("whisper") -> 7
            lower.contains("voxtral") -> 8
            lower.contains("-live") -> 9
            else -> 10
        }
    }

    private fun rewritePriorityRank(model: DiscoveredModel): Int {
        val lower = model.id.lowercase()
        return when {
            lower == "gemini-helium" -> 0
            lower.contains("helium") -> 1
            lower == "gemini-4-hydrogen" -> 2
            lower.contains("gemini-4-argon") -> 3
            lower.contains("gemini-4-neon") -> 4
            lower.contains("gemini-3.5-flash-lite") || lower.contains("gemini-3.8-flash") -> 5
            lower.contains("gemini-2.5-flash") && !lower.contains("preview") -> 6
            lower.contains("flash-lite") -> 7
            lower.contains("flash") -> 8
            lower.contains("gpt-4o-mini") || lower.contains("gpt-4.1-mini") || lower.contains("gpt-5-mini") -> 9
            lower.contains("llama-3.3") || lower.contains("llama-3.1-8b-instant") -> 10
            lower.contains("mini") || lower.contains("small") || lower.contains("instant") || lower.contains("haiku") -> 11
            else -> 15
        }
    }
}

class ModelDiscoveryService(private val client: OkHttpClient) {

    suspend fun discoverModels(
        profile: ApiProviderProfile,
        apiKey: String
    ): Result<ModelDiscoveryResult> = withContext(Dispatchers.IO) {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("API key is empty"))
        }
        val base = profile.normalizedBaseUrl()
        if (!base.startsWith("http://") && !base.startsWith("https://")) {
            return@withContext Result.failure(IllegalArgumentException("Base URL must start with https:// or http://"))
        }

        try {
            val discovered = when (profile.type) {
                ApiProviderType.GEMINI -> fetchGeminiModels(base, trimmedKey)
                ApiProviderType.OPENAI_COMPATIBLE -> fetchOpenAiModels(base, trimmedKey)
            }
            Result.success(ModelClassifier.buildDiscoveryResult(discovered))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun fetchGeminiModels(baseUrl: String, apiKey: String): List<DiscoveredModel> {
        val accumulated = mutableListOf<DiscoveredModel>()
        var pageToken: String? = null
        var pages = 0

        do {
            val urlBuilder = StringBuilder("$baseUrl/v1beta/models?pageSize=100")
            if (!pageToken.isNullOrBlank()) {
                urlBuilder.append("&pageToken=").append(URLEncoder.encode(pageToken, "UTF-8"))
            }
            val request = Request.Builder()
                .url(urlBuilder.toString())
                .header("x-goog-api-key", apiKey)
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IllegalStateException(formatHttpError(response.code, body))
                }
                val (items, nextToken) = ModelClassifier.parseGeminiModelsJson(body)
                accumulated.addAll(items)
                pageToken = nextToken
            }
            pages++
        } while (!pageToken.isNullOrBlank() && pages < 5)

        return accumulated
    }

    private fun fetchOpenAiModels(baseUrl: String, apiKey: String): List<DiscoveredModel> {
        val url = if (baseUrl.endsWith("/models")) baseUrl else "$baseUrl/models"
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $apiKey")
            .get()
            .build()

        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException(formatHttpError(response.code, body))
            }
            return ModelClassifier.parseOpenAiModelsJson(body, baseUrl)
        }
    }

    private fun formatHttpError(code: Int, body: String): String {
        val detail = runCatching {
            val json = JSONObject(body)
            json.optJSONObject("error")?.optString("message")
                ?: json.optString("message")
        }.getOrNull()?.take(140)?.takeIf { it.isNotBlank() }

        return when (code) {
            401, 403 -> "Authentication failed ($code). Check your API key.${detail?.let { " $it" } ?: ""}"
            404 -> "Models endpoint not found (404). Check the Base URL.${detail?.let { " $it" } ?: ""}"
            429 -> "Rate limited (429). Try again shortly."
            else -> "API returned HTTP $code.${detail?.let { " $it" } ?: ""}"
        }
    }
}
