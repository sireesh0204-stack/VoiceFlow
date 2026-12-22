package com.voiceflow.app.provider

import com.voiceflow.app.data.ApiProviderProfile
import com.voiceflow.app.data.ApiProviderType
import com.voiceflow.app.data.RefinementStyle
import com.voiceflow.app.data.ThinkingEffort
import com.voiceflow.app.live.GeminiAudioRestEngine
import com.voiceflow.app.local.LocalLlmRewriteEngine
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
data class RewriteUsage(
    val inputTokens: Long = 0L,
    val outputTokens: Long = 0L
)

data class RewriteOutcome(
    val text: String,
    val usage: RewriteUsage = RewriteUsage()
)

class PhraseRewriteService(private val client: OkHttpClient) {

    suspend fun rewrite(
        provider: ApiProviderProfile,
        apiKey: String,
        modelId: String,
        inputText: String,
        style: RefinementStyle,
        customVocabulary: List<String> = emptyList(),
        effort: ThinkingEffort = ThinkingEffort.AUTO
    ): Result<String> = rewriteWithUsage(
        provider = provider,
        apiKey = apiKey,
        modelId = modelId,
        inputText = inputText,
        style = style,
        customVocabulary = customVocabulary,
        effort = effort
    ).map { it.text }

    suspend fun rewriteWithUsage(
        provider: ApiProviderProfile,
        apiKey: String,
        modelId: String,
        inputText: String,
        style: RefinementStyle,
        customVocabulary: List<String> = emptyList(),
        effort: ThinkingEffort = ThinkingEffort.AUTO
    ): Result<RewriteOutcome> = withContext(Dispatchers.IO) {
        val cleaned = inputText.trim()
        if (cleaned.isEmpty()) return@withContext Result.success(RewriteOutcome(""))
        if (modelId.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("Select a rewrite model in VoiceFlow settings.")
            )
        }
        if (provider.type == ApiProviderType.LOCAL_ON_DEVICE) {
            return@withContext try {
                val out = LocalLlmRewriteEngine.rewrite(
                    modelId = modelId.trim(),
                    inputText = cleaned,
                    style = style,
                    customVocabulary = customVocabulary
                )
                Result.success(RewriteOutcome(text = cleanOutput(out)))
            } catch (e: Exception) {
                Result.failure(IllegalStateException(e.message ?: "Local rewrite failed"))
            }
        }
        if (apiKey.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("Add an API key for ${provider.name} in VoiceFlow Models.")
            )
        }

        try {
            val validatedBase = EndpointSecurityPolicy.validateBaseUrl(provider.normalizedBaseUrl())
                .getOrThrow()
            val systemPrompt = buildSystemPrompt(style, customVocabulary)
            val outcome = when (provider.type) {
                ApiProviderType.GEMINI -> rewriteWithGemini(
                    baseUrl = validatedBase,
                    apiKey = apiKey.trim(),
                    modelId = modelId.trim(),
                    systemPrompt = systemPrompt,
                    inputText = cleaned,
                    effort = effort
                )
                ApiProviderType.ANTHROPIC -> rewriteWithAnthropic(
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
                    inputText = cleaned,
                    effort = effort
                )
                ApiProviderType.LOCAL_ON_DEVICE -> RewriteOutcome("")
            }
            Result.success(outcome.copy(text = cleanOutput(outcome.text)))
        } catch (e: Exception) {
            Result.failure(IllegalStateException(EndpointSecurityPolicy.sanitizeErrorMessage(e.message, apiKey)))
        }
    }

    private fun rewriteWithGemini(
        baseUrl: String,
        apiKey: String,
        modelId: String,
        systemPrompt: String,
        inputText: String,
        effort: ThinkingEffort
    ): RewriteOutcome {
        val cleanModel = modelId.removePrefix("models/")
        val url = "$baseUrl/v1beta/models/$cleanModel:generateContent"

        val generationConfig = JSONObject().apply {
            put("temperature", 0.2)
            put("maxOutputTokens", 4096)
            val resolvedLevel = resolveGeminiThinkingLevel(cleanModel, effort)
            if (resolvedLevel != null) {
                put(
                    "thinkingConfig",
                    JSONObject()
                        .put("thinkingLevel", resolvedLevel)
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
            val usageMeta = root.optJSONObject("usageMetadata")
            val inputTokens = usageMeta?.optLong("promptTokenCount", 0L) ?: 0L
            val candidatesTokens = usageMeta?.optLong("candidatesTokenCount", 0L) ?: 0L
            val thoughtsTokens = usageMeta?.optLong("thoughtsTokenCount", 0L) ?: 0L
            val outputTokens = (candidatesTokens + thoughtsTokens).coerceAtLeast(0L)
            return RewriteOutcome(
                text = GeminiAudioRestEngine.extractGeminiResponseText(body),
                usage = RewriteUsage(inputTokens = inputTokens, outputTokens = outputTokens)
            )
        }
    }

    private fun rewriteWithOpenAi(
        baseUrl: String,
        apiKey: String,
        modelId: String,
        systemPrompt: String,
        inputText: String,
        effort: ThinkingEffort
    ): RewriteOutcome {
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
            } else if (effort != ThinkingEffort.AUTO) {
                put("reasoning_effort", effort.openAiValue)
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
            val usageObj = root.optJSONObject("usage")
            val usage = RewriteUsage(
                inputTokens = usageObj?.optLong("prompt_tokens", 0L) ?: 0L,
                outputTokens = usageObj?.optLong("completion_tokens", 0L) ?: 0L
            )
            val firstChoice = root.optJSONArray("choices")?.optJSONObject(0) ?: return RewriteOutcome("", usage)
            val finishReason = firstChoice.optString("finish_reason", "")
            if (finishReason.isNotBlank() && finishReason != "stop") {
                throw IllegalStateException("Rewrite incomplete ($finishReason); original text kept.")
            }
            val message = firstChoice.optJSONObject("message") ?: return RewriteOutcome("", usage)
            return RewriteOutcome(
                text = message.optString("content", "").trim(),
                usage = usage
            )
        }
    }

    private fun rewriteWithAnthropic(
        baseUrl: String,
        apiKey: String,
        modelId: String,
        systemPrompt: String,
        inputText: String
    ): RewriteOutcome {
        val url = if (baseUrl.endsWith("/v1/messages")) baseUrl else "$baseUrl/v1/messages"
        val payload = JSONObject().apply {
            put("model", modelId)
            put("max_tokens", 4096)
            put("temperature", 0.2)
            put("system", systemPrompt)
            put(
                "messages",
                JSONArray().put(JSONObject().put("role", "user").put("content", inputText))
            )
        }
        val request = Request.Builder()
            .url(url)
            .header("x-api-key", apiKey)
            .header("anthropic-version", "2023-06-01")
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
            val usageObj = root.optJSONObject("usage")
            val usage = RewriteUsage(
                inputTokens = usageObj?.optLong("input_tokens", 0L) ?: 0L,
                outputTokens = usageObj?.optLong("output_tokens", 0L) ?: 0L
            )
            val contentArr = root.optJSONArray("content")
            val sb = StringBuilder()
            if (contentArr != null) {
                for (i in 0 until contentArr.length()) {
                    val block = contentArr.optJSONObject(i) ?: continue
                    if (block.optString("type") == "text") {
                        sb.append(block.optString("text", ""))
                    }
                }
            }
            return RewriteOutcome(text = sb.toString().trim(), usage = usage)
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

        fun supportsMinimalThinking(modelId: String): Boolean {
            val lower = modelId.removePrefix("models/").lowercase()
            return lower.contains("flash-lite") ||
                lower.startsWith("gemini-3.6-flash") ||
                lower.startsWith("gemini-3-flash")
        }

        fun resolveGeminiThinkingLevel(modelId: String, effort: ThinkingEffort): String? {
            if (!supportsThinkingLevel(modelId)) return null
            return when (effort) {
                ThinkingEffort.AUTO -> if (supportsMinimalThinking(modelId)) "MINIMAL" else "LOW"
                ThinkingEffort.MINIMAL -> if (supportsMinimalThinking(modelId)) "MINIMAL" else "LOW"
                else -> effort.geminiValue
            }
        }

        fun describeEffectiveEffort(modelId: String, effort: ThinkingEffort, isVoiceModel: Boolean = false): String {
            if (isVoiceModel && modelId.lowercase().contains("transcribe")) {
                return "Dedicated speech model (effort not applicable)"
            }
            val resolved = resolveGeminiThinkingLevel(modelId, effort)
            if (resolved == null) {
                return if (effort == ThinkingEffort.AUTO) {
                    "Auto: uses model default"
                } else {
                    "Requested: ${effort.label} (if supported by provider)"
                }
            }
            return if (effort == ThinkingEffort.MINIMAL && resolved == "LOW") {
                "Using Low (Minimal not supported on this model)"
            } else {
                "Active: ${resolved.lowercase().replaceFirstChar { it.uppercase() }}"
            }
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
