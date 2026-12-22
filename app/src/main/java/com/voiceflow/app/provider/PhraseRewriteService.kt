package com.voiceflow.app.provider

import com.voiceflow.app.data.ApiProviderProfile
import com.voiceflow.app.data.ApiProviderType
import com.voiceflow.app.data.RefinementStyle
import com.voiceflow.app.live.GeminiAudioRestEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * Handles phrase correction and the 5 orbiting tone/refinement styles
 * (Polish, Professional, Casual, Compact, Elaborate) across both Gemini
 * (`generateContent`) and any OpenAI-compatible (`/chat/completions`) API.
 */
class PhraseRewriteService(private val client: OkHttpClient) {

    suspend fun rewrite(
        provider: ApiProviderProfile,
        apiKey: String,
        modelId: String,
        inputText: String,
        style: RefinementStyle,
        customVocabulary: List<String> = emptyList()
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleaned = inputText.trim()
        if (cleaned.isEmpty()) return@withContext Result.success("")
        if (apiKey.isBlank() || modelId.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("Select a rewrite model & API key in VoiceFlow settings.")
            )
        }

        try {
            val validatedBase = EndpointSecurityPolicy.validateBaseUrl(provider.normalizedBaseUrl())
                .getOrThrow()
            val systemPrompt = buildSystemPrompt(style, customVocabulary)
            val output = when (provider.type) {
                ApiProviderType.GEMINI -> rewriteWithGemini(
                    baseUrl = validatedBase,
                    apiKey = apiKey.trim(),
                    modelId = modelId.trim(),
                    systemPrompt = systemPrompt,
                    inputText = cleaned
                )
                ApiProviderType.OPENAI_COMPATIBLE -> rewriteWithOpenAi(
                    baseUrl = validatedBase,
                    apiKey = apiKey.trim(),
                    modelId = modelId.trim(),
                    systemPrompt = systemPrompt,
                    inputText = cleaned
                )
            }
            Result.success(cleanOutput(output))
        } catch (e: Exception) {
            Result.failure(IllegalStateException(EndpointSecurityPolicy.sanitizeErrorMessage(e.message, apiKey)))
        }
    }

    private fun rewriteWithGemini(
        baseUrl: String,
        apiKey: String,
        modelId: String,
        systemPrompt: String,
        inputText: String
    ): String {
        val cleanModel = modelId.removePrefix("models/")
        val url = "$baseUrl/v1beta/models/$cleanModel:generateContent"

        val generationConfig = JSONObject().apply {
            put("temperature", 0.2)
            put("maxOutputTokens", 4096)
            if (supportsThinkingLevel(cleanModel)) {
                put(
                    "thinkingConfig",
                    JSONObject()
                        .put("thinkingLevel", "LOW")
                        .put("includeThoughts", false)
                )
            }
        }

        val payload = JSONObject().apply {
            put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
            )
            put(
                "contents",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put("parts", JSONArray().put(JSONObject().put("text", inputText)))
                )
            )
            put("generationConfig", generationConfig)
        }

        val request = Request.Builder()
            .url(url)
            .header("x-goog-api-key", apiKey)
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()

        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val msg = runCatching {
                    JSONObject(body).optJSONObject("error")?.optString("message")
                }.getOrNull()?.takeIf { it.isNotBlank() } ?: "HTTP ${response.code}"
                throw IllegalStateException("Rewrite failed: $msg")
            }
            val root = JSONObject(body)
            val firstCandidate = root.optJSONArray("candidates")?.optJSONObject(0)
            val finishReason = firstCandidate?.optString("finishReason", "").orEmpty()
            if (finishReason.isNotBlank() && finishReason != "STOP") {
                throw IllegalStateException("Rewrite incomplete ($finishReason); original text kept.")
            }
            return GeminiAudioRestEngine.extractGeminiResponseText(body)
        }
    }

    private fun rewriteWithOpenAi(
        baseUrl: String,
        apiKey: String,
        modelId: String,
        systemPrompt: String,
        inputText: String
    ): String {
        val url = if (baseUrl.endsWith("/chat/completions")) baseUrl else "$baseUrl/chat/completions"

        val lowerModel = modelId.substringAfterLast('/').lowercase()
        val isReasoningOpenAi = lowerModel.startsWith("o1") ||
            lowerModel.startsWith("o3") ||
            lowerModel.startsWith("o4") ||
            lowerModel.startsWith("gpt-5")

        val payload = JSONObject().apply {
            put("model", modelId)
            if (!isReasoningOpenAi) {
                put("temperature", 0.2)
            }
            put(
                "messages",
                JSONArray()
                    .put(JSONObject().put("role", "system").put("content", systemPrompt))
                    .put(JSONObject().put("role", "user").put("content", inputText))
            )
        }

        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $apiKey")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()

        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val msg = runCatching {
                    JSONObject(body).optJSONObject("error")?.optString("message")
                }.getOrNull()?.takeIf { it.isNotBlank() } ?: "HTTP ${response.code}"
                throw IllegalStateException("Rewrite failed: $msg")
            }
            val root = JSONObject(body)
            val firstChoice = root.optJSONArray("choices")?.optJSONObject(0) ?: return ""
            val finishReason = firstChoice.optString("finish_reason", "")
            if (finishReason.isNotBlank() && finishReason != "stop") {
                throw IllegalStateException("Rewrite incomplete ($finishReason); original text kept.")
            }
            val message = firstChoice.optJSONObject("message") ?: return ""
            return message.optString("content", "").trim()
        }
    }

    companion object {
        fun supportsThinkingLevel(modelId: String): Boolean {
            val lower = modelId.removePrefix("models/").lowercase()
            return lower.startsWith("gemini-4") ||
                lower.startsWith("gemini-3") ||
                lower.contains("helium") ||
                lower.contains("hydrogen")
        }

        fun buildSystemPrompt(style: RefinementStyle, customVocabulary: List<String>): String {
            val vocabLine = if (customVocabulary.isNotEmpty()) {
                "\nPreserve these exact spellings/terms if applicable: ${customVocabulary.take(100).joinToString(", ")}."
            } else {
                ""
            }
            return """
                You are an instant voice-dictation editor embedded in a mobile keyboard.
                Task: ${style.rewriteInstruction}$vocabLine
                Strict output rules:
                - Sound like a real human typing on their phone, never like an AI assistant.
                - NEVER use em-dashes (—), en-dashes (–), or double hyphens (--). Use normal commas, periods, or simple short sentences instead.
                - Avoid robotic clichés (e.g., "certainly", "furthermore", "additionally", "delve", "leverage", "kindly be advised").
                - Keep the same language as the input unless the input mixes languages naturally.
                - Output ONLY the final ready-to-send text: no quotes, no markdown, no labels, no preamble.
            """.trimIndent()
        }

        fun cleanOutput(text: String): String {
            var cleaned = stripWrappingQuotes(text)
            // Hard-ban all Unicode dashes (figure/en/em/horizontal bar) and any --/--- runs (spaced or unspaced)
            cleaned = cleaned
                .replace(Regex("\\s*(?:[\\u2012-\\u2015]|-{2,})\\s*"), ", ")
                .replace(Regex("^,\\s*"), "")
                .replace(Regex(",\\s*,"), ",")
                .replace(Regex("\\s+([.,!?;:])"), "$1")
                .replace(Regex("[ \\t]{2,}"), " ")
                .trim()
            return cleaned
        }

        fun stripWrappingQuotes(text: String): String {
            var trimmed = text.trim()
            if (trimmed.startsWith("```") && trimmed.endsWith("```")) {
                trimmed = trimmed.removePrefix("```").removeSuffix("```").trim()
            }
            if (trimmed.length >= 2 && trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
                trimmed = trimmed.substring(1, trimmed.length - 1).trim()
            }
            return trimmed
        }
    }
}
