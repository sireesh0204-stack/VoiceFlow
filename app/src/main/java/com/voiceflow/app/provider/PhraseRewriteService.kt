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

data class SmartReplyOption(
    val label: String,
    val text: String
)

data class FiveTonesOutcome(
    val tones: Map<RefinementStyle, String>,
    val usage: RewriteUsage = RewriteUsage()
)

data class SmartRepliesOutcome(
    val replies: List<SmartReplyOption>,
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
        effort: ThinkingEffort = ThinkingEffort.AUTO,
        obsidianProjectLinkMode: Boolean = false
    ): Result<String> = rewriteWithUsage(
        provider = provider,
        apiKey = apiKey,
        modelId = modelId,
        inputText = inputText,
        style = style,
        customVocabulary = customVocabulary,
        effort = effort,
        obsidianProjectLinkMode = obsidianProjectLinkMode
    ).map { it.text }

    suspend fun rewriteWithUsage(
        provider: ApiProviderProfile,
        apiKey: String,
        modelId: String,
        inputText: String,
        style: RefinementStyle,
        customVocabulary: List<String> = emptyList(),
        effort: ThinkingEffort = ThinkingEffort.AUTO,
        obsidianProjectLinkMode: Boolean = false
    ): Result<RewriteOutcome> = withContext(Dispatchers.IO) {
        val cleaned = inputText.trim()
        if (cleaned.isEmpty()) return@withContext Result.success(RewriteOutcome(""))
        if (modelId.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("Select a rewrite model in VoiceFlow settings.")
            )
        }
        val systemPrompt = buildSystemPrompt(style, customVocabulary, obsidianProjectLinkMode)
        return@withContext executeRawPrompt(
            provider = provider,
            apiKey = apiKey,
            modelId = modelId,
            systemPrompt = systemPrompt,
            inputText = cleaned,
            effort = effort,
            temperature = 0.2
        )
    }

    suspend fun rewriteAllFiveTones(
        provider: ApiProviderProfile,
        apiKey: String,
        modelId: String,
        inputText: String,
        customVocabulary: List<String> = emptyList(),
        effort: ThinkingEffort = ThinkingEffort.AUTO,
        onToneProgress: ((RefinementStyle, String) -> Unit)? = null
    ): Result<FiveTonesOutcome> = withContext(Dispatchers.IO) {
        val cleaned = inputText.trim()
        if (cleaned.isEmpty()) return@withContext Result.success(FiveTonesOutcome(emptyMap()))
        if (modelId.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Select a rewrite model in VoiceFlow Models."))
        }

        if (provider.type == ApiProviderType.LOCAL_ON_DEVICE) {
            val map = linkedMapOf<RefinementStyle, String>()
            for (style in RefinementStyle.TONE_STACK_STYLES) {
                try {
                    val out = LocalLlmRewriteEngine.rewrite(
                        modelId = modelId.trim(),
                        inputText = cleaned,
                        style = style,
                        customVocabulary = customVocabulary
                    )
                    val clean = cleanOutput(out)
                    if (clean.isNotEmpty()) {
                        map[style] = clean
                        onToneProgress?.invoke(style, clean)
                    }
                } catch (e: Exception) {
                    if (map.isEmpty()) {
                        return@withContext Result.failure(IllegalStateException(e.message ?: "Local tone generation failed"))
                    }
                }
            }
            return@withContext Result.success(FiveTonesOutcome(tones = map))
        }

        val vocabLine = if (customVocabulary.isNotEmpty()) {
            "\nPreserve these exact spellings/terms if applicable: ${customVocabulary.take(100).joinToString(", ")}."
        } else {
            ""
        }
        val systemPrompt = """
            You are an instant voice-dictation tone editor inside a mobile keyboard.
            Rewrite the user's message in ALL 5 styles below and return ONLY a single valid JSON object with these exact keys:
            {
              "polish": "Crisp natural phrasing with clean grammar, same length and meaning.",
              "professional": "Clear, polite, direct workplace tone with short clean sentences.",
              "compact": "Shortest, punchiest version keeping every key fact, time, and number.",
              "elaborate": "Clearer, fuller message with natural flow and zero fluff.",
              "casual": "Warm, relaxed, natural texting tone with zero forced slang."
            }$vocabLine
            Strict rules:
            - Output ONLY raw valid JSON (no markdown fences, no commentary).
            - NEVER use em-dashes (—), en-dashes (–), or double hyphens (--).
            - Sound like a real human typing on their phone. Keep the same language as the input.
        """.trimIndent()

        executeRawPrompt(
            provider = provider,
            apiKey = apiKey,
            modelId = modelId,
            systemPrompt = systemPrompt,
            inputText = cleaned,
            effort = effort,
            temperature = 0.35,
            applyOutputCleaner = false
        ).mapCatching { outcome ->
            val parsed = parseFiveTonesJson(outcome.text)
            if (parsed.isEmpty()) {
                throw IllegalStateException("Could not parse 5 tones from model response.")
            }
            parsed.forEach { (style, text) -> onToneProgress?.invoke(style, text) }
            FiveTonesOutcome(tones = parsed, usage = outcome.usage)
        }
    }

    suspend fun recreateSingleTone(
        provider: ApiProviderProfile,
        apiKey: String,
        modelId: String,
        inputText: String,
        style: RefinementStyle,
        previousVariant: String,
        customVocabulary: List<String> = emptyList(),
        effort: ThinkingEffort = ThinkingEffort.AUTO
    ): Result<RewriteOutcome> {
        val cleaned = inputText.trim()
        if (cleaned.isEmpty()) return Result.success(RewriteOutcome(""))
        val prev = previousVariant.trim().take(600)
        val freshClause = if (prev.isNotEmpty()) {
            "\nProduce a fresh, noticeably different phrasing from this previous version: \"$prev\"."
        } else {
            "\nProduce a fresh, natural phrasing."
        }
        val systemPrompt = buildSystemPrompt(style, customVocabulary) + freshClause
        return executeRawPrompt(
            provider = provider,
            apiKey = apiKey,
            modelId = modelId,
            systemPrompt = systemPrompt,
            inputText = cleaned,
            effort = effort,
            temperature = 0.55
        )
    }

    suspend fun generateSmartReplies(
        provider: ApiProviderProfile,
        apiKey: String,
        modelId: String,
        incomingMessage: String,
        customVocabulary: List<String> = emptyList(),
        effort: ThinkingEffort = ThinkingEffort.AUTO
    ): Result<SmartRepliesOutcome> {
        val cleaned = incomingMessage.trim()
        if (cleaned.isEmpty()) {
            return Result.failure(IllegalStateException("Select, type, or copy a message to reply to."))
        }
        val vocabLine = if (customVocabulary.isNotEmpty()) {
            "\nUse these terms accurately if relevant: ${customVocabulary.take(50).joinToString(", ")}."
        } else {
            ""
        }
        val systemPrompt = if (provider.type == ApiProviderType.LOCAL_ON_DEVICE) {
            """
                Write 3 short mobile chat replies to the user's message. Format strictly as 3 lines:
                1. Accept: <short positive reply>
                2. Decline: <short polite decline>
                3. Follow-up: <short follow-up question>$vocabLine
                Never use em-dashes. Output ONLY those 3 lines.
            """.trimIndent()
        } else {
            """
                You write concise, natural mobile chat replies.
                Given the incoming message, generate 3 ready-to-send replies and output ONLY a valid JSON object:
                {
                  "accept": "Warm positive yes / accept reply",
                  "decline": "Polite, clear decline without sounding cold",
                  "followup": "Short clarifying follow-up question"
                }$vocabLine
                Strict rules:
                - Sound like a real human texting on their phone (1 to 2 short sentences max each).
                - NEVER use em-dashes (—), en-dashes (–), or double hyphens (--).
                - Output ONLY raw valid JSON (no markdown fences, no commentary).
            """.trimIndent()
        }
        return executeRawPrompt(
            provider = provider,
            apiKey = apiKey,
            modelId = modelId,
            systemPrompt = systemPrompt,
            inputText = cleaned,
            effort = effort,
            temperature = 0.45,
            applyOutputCleaner = false
        ).mapCatching { outcome ->
            val parsed = parseSmartRepliesJson(outcome.text)
                .ifEmpty { parseSmartRepliesFallback(outcome.text) }
            if (parsed.isEmpty()) {
                throw IllegalStateException("Could not generate replies for this message.")
            }
            SmartRepliesOutcome(replies = parsed, usage = outcome.usage)
        }
    }

    suspend fun translateText(
        provider: ApiProviderProfile,
        apiKey: String,
        modelId: String,
        inputText: String,
        targetLanguage: String,
        effort: ThinkingEffort = ThinkingEffort.AUTO
    ): Result<RewriteOutcome> {
        val cleaned = inputText.trim()
        if (cleaned.isEmpty()) return Result.success(RewriteOutcome(""))
        val lang = targetLanguage.trim().ifBlank { "English" }
        val systemPrompt = """
            You are a natural mobile translator.
            Translate the user's text (including Hinglish, mixed scripts, or colloquial speech) into natural, fluent $lang.
            Strict rules:
            - Preserve the speaker's exact meaning, tone, names, numbers, and line breaks.
            - NEVER use em-dashes (—), en-dashes (–), or double hyphens (--).
            - Output ONLY the translated text with no quotes, labels, or notes.
        """.trimIndent()
        return executeRawPrompt(
            provider = provider,
            apiKey = apiKey,
            modelId = modelId,
            systemPrompt = systemPrompt,
            inputText = cleaned,
            effort = effort,
            temperature = 0.2
        )
    }

    suspend fun convertToChecklist(
        provider: ApiProviderProfile,
        apiKey: String,
        modelId: String,
        rawNote: String,
        effort: ThinkingEffort = ThinkingEffort.AUTO
    ): Result<RewriteOutcome> {
        val cleaned = rawNote.trim()
        if (cleaned.isEmpty()) return Result.success(RewriteOutcome(""))
        val systemPrompt = """
            Convert this rough voice note into a clean, actionable mobile checklist.
            Rules:
            - Output each task or action item on its own line starting with '☐ '.
            - Keep each item short, clear, and specific (preserve times, dates, names, and numbers).
            - NEVER use em-dashes (—), en-dashes (–), markdown bold asterisks, or intro/outro text.
        """.trimIndent()
        return executeRawPrompt(
            provider = provider,
            apiKey = apiKey,
            modelId = modelId,
            systemPrompt = systemPrompt,
            inputText = cleaned,
            effort = effort,
            temperature = 0.2
        )
    }

    private suspend fun executeRawPrompt(
        provider: ApiProviderProfile,
        apiKey: String,
        modelId: String,
        systemPrompt: String,
        inputText: String,
        effort: ThinkingEffort,
        temperature: Double = 0.2,
        applyOutputCleaner: Boolean = true
    ): Result<RewriteOutcome> = withContext(Dispatchers.IO) {
        if (modelId.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("Select a rewrite model in VoiceFlow settings.")
            )
        }
        if (provider.type == ApiProviderType.LOCAL_ON_DEVICE) {
            return@withContext try {
                val out = LocalLlmRewriteEngine.generateRaw(
                    modelId = modelId.trim(),
                    systemPrompt = systemPrompt,
                    userText = inputText
                )
                val finalOut = if (applyOutputCleaner) cleanOutput(out) else out.trim()
                Result.success(RewriteOutcome(text = finalOut))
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
            val outcome = when (provider.type) {
                ApiProviderType.GEMINI -> rewriteWithGemini(
                    baseUrl = validatedBase,
                    apiKey = apiKey.trim(),
                    modelId = modelId.trim(),
                    systemPrompt = systemPrompt,
                    inputText = inputText,
                    effort = effort,
                    temperature = temperature
                )
                ApiProviderType.ANTHROPIC -> rewriteWithAnthropic(
                    baseUrl = validatedBase,
                    apiKey = apiKey.trim(),
                    modelId = modelId.trim(),
                    systemPrompt = systemPrompt,
                    inputText = inputText,
                    temperature = temperature
                )
                ApiProviderType.OPENAI_COMPATIBLE -> rewriteWithOpenAi(
                    baseUrl = validatedBase,
                    apiKey = apiKey.trim(),
                    modelId = modelId.trim(),
                    systemPrompt = systemPrompt,
                    inputText = inputText,
                    effort = effort,
                    temperature = temperature
                )
                ApiProviderType.LOCAL_ON_DEVICE -> RewriteOutcome("")
            }
            val finalOut = if (applyOutputCleaner) cleanOutput(outcome.text) else outcome.text.trim()
            Result.success(outcome.copy(text = finalOut))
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
        effort: ThinkingEffort,
        temperature: Double = 0.2
    ): RewriteOutcome {
        val cleanModel = modelId.removePrefix("models/")
        val url = "$baseUrl/v1beta/models/$cleanModel:generateContent"

        val generationConfig = JSONObject().apply {
            put("temperature", temperature)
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
        effort: ThinkingEffort,
        temperature: Double = 0.2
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
                put("temperature", temperature)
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
        inputText: String,
        temperature: Double = 0.2
    ): RewriteOutcome {
        val url = if (baseUrl.endsWith("/v1/messages")) baseUrl else "$baseUrl/v1/messages"
        val payload = JSONObject().apply {
            put("model", modelId)
            put("max_tokens", 4096)
            put("temperature", temperature)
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

        fun buildSystemPrompt(
            style: RefinementStyle,
            customVocabulary: List<String>,
            obsidianProjectLinkMode: Boolean = false
        ): String {
            val vocabLine = if (customVocabulary.isNotEmpty()) {
                "\nPreserve these exact spellings/terms if applicable: ${customVocabulary.take(100).joinToString(", ")}."
            } else {
                ""
            }
            val obsidianClause = if (obsidianProjectLinkMode) {
                """

                Obsidian project-link rule (Notes):
                - If the speaker starts the note by stating a project name (e.g., "the project is X", "this is for X", "for project X", "project X"), extract the clean project name, place [[Project Name]] on the very first line, then a newline, then the polished note body (remove the spoken intro phrase like "the project is" or "this is for").
                - Preserve [[Project Name]] double brackets verbatim (they are Obsidian wikilinks, not markdown).
                - If the speaker does NOT mention any project name, do NOT invent or add [[...]]; output only the polished note body.
                """.trimIndent().let { "\n$it" }
            } else {
                ""
            }
            return """
                You are an instant voice-dictation editor embedded in a mobile keyboard.
                Task: ${style.rewriteInstruction}$vocabLine$obsidianClause
                Strict output rules:
                - Sound like a real human typing on their phone, never like an AI assistant.
                - NEVER use em-dashes (—), en-dashes (–), or double hyphens (--). Use normal commas, periods, or simple short sentences instead.
                - Avoid robotic clichés (e.g., "certainly", "furthermore", "additionally", "delve", "leverage", "kindly be advised").
                - Keep the same language as the input unless the input mixes languages naturally.
                - Output ONLY the final ready-to-send text: no quotes, no markdown fences, no labels, no preamble.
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

        private fun extractJsonObjectString(raw: String): String? {
            val cleaned = raw.trim()
                .replace(Regex("^```(?:json)?\\s*", RegexOption.IGNORE_CASE), "")
                .replace(Regex("\\s*```$"), "")
                .trim()
            val start = cleaned.indexOf('{')
            val end = cleaned.lastIndexOf('}')
            if (start < 0 || end <= start) return null
            return cleaned.substring(start, end + 1)
        }

        fun parseFiveTonesJson(raw: String): Map<RefinementStyle, String> {
            val jsonStr = extractJsonObjectString(raw) ?: return emptyMap()
            val obj = runCatching { JSONObject(jsonStr) }.getOrNull() ?: return emptyMap()
            val out = linkedMapOf<RefinementStyle, String>()
            val keyPairs = listOf(
                RefinementStyle.POLISH to "polish",
                RefinementStyle.PROFESSIONAL to "professional",
                RefinementStyle.COMPACT to "compact",
                RefinementStyle.ELABORATE to "elaborate",
                RefinementStyle.CASUAL to "casual"
            )
            for ((style, key) in keyPairs) {
                val value = obj.optString(key, "").ifBlank { obj.optString(key.uppercase(), "") }
                val cleaned = cleanOutput(value)
                if (cleaned.isNotEmpty()) {
                    out[style] = cleaned
                }
            }
            return out
        }

        fun parseSmartRepliesJson(raw: String): List<SmartReplyOption> {
            val jsonStr = extractJsonObjectString(raw) ?: return emptyList()
            val obj = runCatching { JSONObject(jsonStr) }.getOrNull() ?: return emptyList()
            val specs = listOf(
                "Accept" to listOf("accept", "yes"),
                "Polite Decline" to listOf("decline", "polite_decline", "no"),
                "Follow-up" to listOf("followup", "follow_up", "follow-up")
            )
            return buildList {
                for ((label, keys) in specs) {
                    val found = keys.firstNotNullOfOrNull { k ->
                        obj.optString(k, "").takeIf { it.isNotBlank() }
                    }
                    val clean = found?.let(::cleanOutput).orEmpty()
                    if (clean.isNotEmpty()) {
                        add(SmartReplyOption(label = label, text = clean))
                    }
                }
            }
        }

        fun parseSmartRepliesFallback(raw: String): List<SmartReplyOption> {
            val labels = listOf("Accept", "Polite Decline", "Follow-up")
            val lines = raw.lines()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .map { line ->
                    line.replace(Regex("^\\d+[.)\\-]\\s*"), "")
                        .replace(Regex("^[-*•]\\s*"), "")
                        .trim()
                }
            val options = mutableListOf<SmartReplyOption>()
            for ((idx, line) in lines.take(3).withIndex()) {
                val (parsedLabel, parsedBody) = if (line.contains(":")) {
                    val head = line.substringBefore(":").trim()
                    val body = line.substringAfter(":").trim()
                    val normalizedLabel = when {
                        head.contains("accept", ignoreCase = true) || head.contains("yes", ignoreCase = true) -> "Accept"
                        head.contains("decline", ignoreCase = true) || head.contains("no", ignoreCase = true) -> "Polite Decline"
                        head.contains("follow", ignoreCase = true) -> "Follow-up"
                        else -> labels.getOrElse(idx) { "Reply ${idx + 1}" }
                    }
                    normalizedLabel to body
                } else {
                    labels.getOrElse(idx) { "Reply ${idx + 1}" } to line
                }
                val clean = cleanOutput(parsedBody)
                if (clean.isNotEmpty()) {
                    options.add(SmartReplyOption(label = parsedLabel, text = clean))
                }
            }
            return options
        }
    }
}
