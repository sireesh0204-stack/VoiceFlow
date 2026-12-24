package com.voiceflow.app.data

import org.json.JSONArray
import org.json.JSONObject

enum class ApiProviderType(val label: String) {
    GEMINI("Google AI Studio (Gemini)"),
    OPENAI_COMPATIBLE("OpenAI-Compatible API"),
    ANTHROPIC("Anthropic Claude"),
    LOCAL_ON_DEVICE("Local (On-Device · Free)")
}

enum class VoiceTransport(val badge: String) {
    GEMINI_LIVE_WS("Live WS"),
    OPENAI_REALTIME_WS("Realtime WS"),
    OPENAI_AUDIO_REST("Audio REST"),
    GEMINI_AUDIO_REST("Gemini REST"),
    LOCAL_ON_DEVICE("On-Device")
}

enum class TranscriptionMode(val apiValue: String, val label: String) {
    SMART("SMART", "Smart (Clean + Format)"),
    VERBATIM("VERBATIM", "Verbatim (Exact)")
}

enum class OrbitExistingTextBehavior(val label: String) {
    REWRITE_EXISTING_OR_DICTATE("Smart: Rewrite existing text, or dictate if empty"),
    ALWAYS_DICTATE("Always dictate in selected style")
}

enum class ThinkingEffort(
    val label: String,
    val geminiValue: String,
    val openAiValue: String
) {
    AUTO("Auto", "", ""),
    MINIMAL("Minimal", "MINIMAL", "minimal"),
    LOW("Low", "LOW", "low"),
    MEDIUM("Medium", "MEDIUM", "medium"),
    HIGH("High", "HIGH", "high")
}

enum class AppThemeMode(
    val label: String,
    val subtitle: String
) {
    PITCH_BLACK("Pitch Black", "True AMOLED black"),
    GRAPHITE("Espresso", "3D warm espresso dot-grid"),
    TITANIUM_GLASS("Titanium Glass", "Liquid brushed silver-slate")
}

enum class KeyboardHeightMode(
    val label: String,
    val centerHeightDp: Float,
    val summary: String
) {
    COMPACT("Compact", 150f, "Slim"),
    STANDARD("Standard", 205f, "Roomy · Default"),
    TALL("Tall", 255f, "Extra tall")
}

enum class KeyboardPillId(val label: String) {
    TONES("Tones"),
    FIX("Fix"),
    SUMMARIZE("Summarize"),
    CLIPBOARD("Clipboard"),
    SNIPPETS("Snippets"),
    REPLY("Reply"),
    TRANSLATE("Translate"),
    SCRATCHPAD("Scratchpad");

    companion object {
        val DEFAULT_ORDER: List<KeyboardPillId> = entries.toList()

        fun normalizeOrder(raw: List<KeyboardPillId>): List<KeyboardPillId> {
            val unique = raw.distinct()
            val missing = DEFAULT_ORDER.filterNot { it in unique }
            return unique + missing
        }

        fun move(order: List<KeyboardPillId>, fromIndex: Int, toIndex: Int): List<KeyboardPillId> {
            val normalized = normalizeOrder(order)
            if (fromIndex !in normalized.indices || toIndex !in normalized.indices || fromIndex == toIndex) {
                return normalized
            }
            val mutable = normalized.toMutableList()
            val item = mutable.removeAt(fromIndex)
            mutable.add(toIndex, item)
            return mutable
        }
    }
}

/**
 * The 5 radial orbiting refinement styles triggered by long-holding the floating mic button,
 * plus NONE for default dictation with standard phrase correction.
 */
enum class RefinementStyle(
    val label: String,
    val shortCode: String,
    val accentColorHex: Long,
    val description: String,
    val rewriteInstruction: String
) {
    NONE(
        label = "Standard",
        shortCode = "MIC",
        accentColorHex = 0xFF38BDF8,
        description = "Real-time dictation with natural phrase correction",
        rewriteInstruction = "Fix only obvious speech recognition mistakes, filler words (um, uh, like), grammar, and punctuation. Keep the speaker's exact words, length, and tone. Do not rewrite or embellish."
    ),
    POLISH(
        label = "Polish",
        shortCode = "PLS",
        accentColorHex = 0xFF4285F4,
        description = "Crisp, natural phrasing with clean grammar",
        rewriteInstruction = "Tighten grammar, flow, and punctuation so this reads like a clear, natural human message. Keep the exact meaning and length. Never add filler phrases, formal fluff, or em-dashes."
    ),
    PROFESSIONAL(
        label = "Professional",
        shortCode = "PRO",
        accentColorHex = 0xFF6366F1,
        description = "Clear, direct, workplace-ready tone",
        rewriteInstruction = "Rewrite in a crisp, polite, direct workplace tone like a sharp colleague on Slack or email. Use clean short sentences with normal periods and commas. Avoid stiff corporate jargon and never use em-dashes."
    ),
    CASUAL(
        label = "Casual",
        shortCode = "CSL",
        accentColorHex = 0xFF34A853,
        description = "Warm, relaxed, natural chat tone",
        rewriteInstruction = "Rewrite in a natural, friendly, relaxed texting tone like messaging a friend or teammate. Keep it effortless and brief, with zero forced slang and zero em-dashes."
    ),
    COMPACT(
        label = "Compact",
        shortCode = "CMP",
        accentColorHex = 0xFFFBBC05,
        description = "Shortest, punchiest version with zero fluff",
        rewriteInstruction = "Cut this down to the shortest, clearest phrasing possible while keeping every key fact, number, time, and request. One tight sentence if possible. Zero fluff, zero em-dashes."
    ),
    ELABORATE(
        label = "Elaborate",
        shortCode = "ELB",
        accentColorHex = 0xFFEA4335,
        description = "Clearer, fuller explanation without fluff",
        rewriteInstruction = "Expand this rough note into a clear, well-articulated message with natural sentence flow and helpful clarity, without inventing facts, padding with buzzwords, or using em-dashes."
    ),
    SUMMARIZE(
        label = "Summarize",
        shortCode = "SUM",
        accentColorHex = 0xFFFBBC05,
        description = "1-line TL;DR + crisp bullet points",
        rewriteInstruction = "Summarize the text clearly for quick mobile reading. Output a 1-line TL;DR starting with 'TL;DR: ' on the first line, followed by 3 to 6 concise bullet points each starting with '• '. Preserve key facts, numbers, and takeaways. No markdown headers, no bold asterisks, no intro or outro."
    ),
    CLIPBOARD(
        label = "Clipboard",
        shortCode = "CLP",
        accentColorHex = 0xFFEA4335,
        description = "Scrollable pinned & recent clips",
        rewriteInstruction = ""
    );

    companion object {
        val ORBIT_STYLES: List<RefinementStyle> = listOf(
            POLISH,
            PROFESSIONAL,
            CASUAL,
            SUMMARIZE,
            CLIPBOARD
        )

        val TONE_STACK_STYLES: List<RefinementStyle> = listOf(
            POLISH,
            PROFESSIONAL,
            COMPACT,
            ELABORATE,
            CASUAL
        )
    }
}

enum class ProviderPreset(
    val displayName: String,
    val type: ApiProviderType,
    val defaultBaseUrl: String,
    val keyHint: String
) {
    GOOGLE_AI_STUDIO(
        displayName = "Google AI Studio",
        type = ApiProviderType.GEMINI,
        defaultBaseUrl = "https://generativelanguage.googleapis.com",
        keyHint = "AIza..."
    ),
    OPENAI(
        displayName = "OpenAI",
        type = ApiProviderType.OPENAI_COMPATIBLE,
        defaultBaseUrl = "https://api.openai.com/v1",
        keyHint = "sk-..."
    ),
    ANTHROPIC(
        displayName = "Anthropic (Claude)",
        type = ApiProviderType.ANTHROPIC,
        defaultBaseUrl = "https://api.anthropic.com",
        keyHint = "sk-ant-..."
    ),
    GROQ(
        displayName = "Groq (Ultra-Fast Whisper)",
        type = ApiProviderType.OPENAI_COMPATIBLE,
        defaultBaseUrl = "https://api.groq.com/openai/v1",
        keyHint = "gsk_..."
    ),
    MISTRAL(
        displayName = "Mistral (Voxtral)",
        type = ApiProviderType.OPENAI_COMPATIBLE,
        defaultBaseUrl = "https://api.mistral.ai/v1",
        keyHint = "Mistral API Key"
    ),
    NVIDIA(
        displayName = "NVIDIA NIM",
        type = ApiProviderType.OPENAI_COMPATIBLE,
        defaultBaseUrl = "https://integrate.api.nvidia.com/v1",
        keyHint = "nvapi-..."
    ),
    OPENROUTER(
        displayName = "OpenRouter",
        type = ApiProviderType.OPENAI_COMPATIBLE,
        defaultBaseUrl = "https://openrouter.ai/api/v1",
        keyHint = "sk-or-..."
    ),
    CUSTOM_OPENAI(
        displayName = "Custom API Endpoint",
        type = ApiProviderType.OPENAI_COMPATIBLE,
        defaultBaseUrl = "https://your-server.example.com/v1",
        keyHint = "Bearer API Key"
    )
}

data class DiscoveredModel(
    val id: String,
    val displayName: String,
    val isVoiceCapable: Boolean,
    val isRewriteCapable: Boolean,
    val voiceTransport: VoiceTransport?,
    val supportedMethods: List<String> = emptyList()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("displayName", displayName)
        put("isVoiceCapable", isVoiceCapable)
        put("isRewriteCapable", isRewriteCapable)
        if (voiceTransport != null) put("voiceTransport", voiceTransport.name)
        put("supportedMethods", JSONArray(supportedMethods))
    }

    companion object {
        fun fromJson(obj: JSONObject): DiscoveredModel {
            val methods = mutableListOf<String>()
            val arr = obj.optJSONArray("supportedMethods")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val m = arr.optString(i)
                    if (m.isNotBlank()) methods.add(m)
                }
            }
            val transportName = obj.optString("voiceTransport", "")
            val transport = runCatching { VoiceTransport.valueOf(transportName) }.getOrNull()
            return DiscoveredModel(
                id = obj.optString("id"),
                displayName = obj.optString("displayName", obj.optString("id")),
                isVoiceCapable = obj.optBoolean("isVoiceCapable", false),
                isRewriteCapable = obj.optBoolean("isRewriteCapable", false),
                voiceTransport = transport,
                supportedMethods = methods
            )
        }
    }
}

data class ApiProviderProfile(
    val id: String,
    val name: String,
    val type: ApiProviderType,
    val baseUrl: String,
    val voiceModels: List<DiscoveredModel> = emptyList(),
    val rewriteModels: List<DiscoveredModel> = emptyList(),
    val allModels: List<DiscoveredModel> = emptyList(),
    val lastFetchedEpochMs: Long = 0L
) {
    fun normalizedBaseUrl(): String = baseUrl.trim().trimEnd('/')

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("type", type.name)
        put("baseUrl", baseUrl)
        put("voiceModels", JSONArray(voiceModels.map { it.toJson() }))
        put("rewriteModels", JSONArray(rewriteModels.map { it.toJson() }))
        put("allModels", JSONArray(allModels.map { it.toJson() }))
        put("lastFetchedEpochMs", lastFetchedEpochMs)
    }

    companion object {
        const val DEFAULT_GEMINI_ID = "google_ai_studio"
        const val DEFAULT_OPENAI_ID = "openai"
        const val DEFAULT_ANTHROPIC_ID = "anthropic"
        const val DEFAULT_OPENROUTER_ID = "openrouter"
        const val DEFAULT_GROQ_ID = "groq"
        const val DEFAULT_MISTRAL_ID = "mistral"
        const val DEFAULT_NVIDIA_ID = "nvidia"
        const val LOCAL_PROVIDER_ID = "local_on_device"

        fun isBuiltInId(id: String): Boolean = id in setOf(
            DEFAULT_GEMINI_ID,
            DEFAULT_OPENAI_ID,
            DEFAULT_ANTHROPIC_ID,
            DEFAULT_OPENROUTER_ID,
            DEFAULT_GROQ_ID,
            DEFAULT_MISTRAL_ID,
            DEFAULT_NVIDIA_ID,
            LOCAL_PROVIDER_ID
        )

        fun defaultBuiltInProviders(): List<ApiProviderProfile> = listOf(
            defaultGeminiProfile(),
            defaultOpenAiProfile(),
            defaultGroqProfile(),
            defaultMistralProfile(),
            defaultNvidiaProfile(),
            defaultAnthropicProfile(),
            defaultOpenRouterProfile(),
            defaultLocalProfile()
        )

        fun defaultOpenAiProfile(): ApiProviderProfile = ApiProviderProfile(
            id = DEFAULT_OPENAI_ID,
            name = "OpenAI",
            type = ApiProviderType.OPENAI_COMPATIBLE,
            baseUrl = ProviderPreset.OPENAI.defaultBaseUrl,
            voiceModels = listOf(
                DiscoveredModel("gpt-4o-transcribe", "GPT-4o Transcribe", true, false, VoiceTransport.OPENAI_REALTIME_WS),
                DiscoveredModel("gpt-4o-mini-transcribe", "GPT-4o Mini Transcribe", true, false, VoiceTransport.OPENAI_REALTIME_WS),
                DiscoveredModel("whisper-1", "Whisper 1", true, false, VoiceTransport.OPENAI_AUDIO_REST)
            ),
            rewriteModels = listOf(
                DiscoveredModel("gpt-4.1-mini", "GPT-4.1 Mini", false, true, null),
                DiscoveredModel("gpt-4.1-nano", "GPT-4.1 Nano", false, true, null),
                DiscoveredModel("gpt-4o-mini", "GPT-4o Mini", false, true, null),
                DiscoveredModel("o4-mini", "o4-mini (Reasoning)", false, true, null)
            )
        )

        fun defaultAnthropicProfile(): ApiProviderProfile = ApiProviderProfile(
            id = DEFAULT_ANTHROPIC_ID,
            name = "Anthropic",
            type = ApiProviderType.ANTHROPIC,
            baseUrl = ProviderPreset.ANTHROPIC.defaultBaseUrl,
            voiceModels = emptyList(),
            rewriteModels = listOf(
                DiscoveredModel("claude-haiku-4-5", "Claude Haiku 4.5 (Fast)", false, true, null),
                DiscoveredModel("claude-sonnet-4-6", "Claude Sonnet 4.6", false, true, null),
                DiscoveredModel("claude-3-5-haiku-latest", "Claude 3.5 Haiku", false, true, null)
            )
        )

        fun defaultGroqProfile(): ApiProviderProfile = ApiProviderProfile(
            id = DEFAULT_GROQ_ID,
            name = "Groq",
            type = ApiProviderType.OPENAI_COMPATIBLE,
            baseUrl = ProviderPreset.GROQ.defaultBaseUrl,
            voiceModels = listOf(
                DiscoveredModel("whisper-large-v3-turbo", "Whisper Large v3 Turbo", true, false, VoiceTransport.OPENAI_AUDIO_REST),
                DiscoveredModel("whisper-large-v3", "Whisper Large v3", true, false, VoiceTransport.OPENAI_AUDIO_REST)
            ),
            rewriteModels = listOf(
                DiscoveredModel("llama-3.3-70b-versatile", "Llama 3.3 70B Versatile", false, true, null),
                DiscoveredModel("llama-3.1-8b-instant", "Llama 3.1 8B Instant", false, true, null)
            )
        )

        fun defaultMistralProfile(): ApiProviderProfile = ApiProviderProfile(
            id = DEFAULT_MISTRAL_ID,
            name = "Mistral",
            type = ApiProviderType.OPENAI_COMPATIBLE,
            baseUrl = ProviderPreset.MISTRAL.defaultBaseUrl,
            voiceModels = listOf(
                DiscoveredModel("voxtral-mini-latest", "Voxtral Mini", true, false, VoiceTransport.OPENAI_AUDIO_REST)
            ),
            rewriteModels = listOf(
                DiscoveredModel("mistral-small-latest", "Mistral Small", false, true, null),
                DiscoveredModel("ministral-8b-latest", "Ministral 8B", false, true, null)
            )
        )

        fun defaultNvidiaProfile(): ApiProviderProfile = ApiProviderProfile(
            id = DEFAULT_NVIDIA_ID,
            name = "NVIDIA NIM",
            type = ApiProviderType.OPENAI_COMPATIBLE,
            baseUrl = ProviderPreset.NVIDIA.defaultBaseUrl,
            voiceModels = listOf(
                DiscoveredModel("nvidia/parakeet-ctc-1.1b-asr", "Parakeet CTC 1.1B ASR", true, false, VoiceTransport.OPENAI_AUDIO_REST),
                DiscoveredModel("openai/whisper-large-v3", "Whisper Large v3 (NIM)", true, false, VoiceTransport.OPENAI_AUDIO_REST)
            ),
            rewriteModels = listOf(
                DiscoveredModel("meta/llama-3.3-70b-instruct", "Llama 3.3 70B (NIM)", false, true, null),
                DiscoveredModel("mistralai/mistral-small-24b-instruct", "Mistral Small 24B (NIM)", false, true, null)
            )
        )

        fun defaultOpenRouterProfile(): ApiProviderProfile = ApiProviderProfile(
            id = DEFAULT_OPENROUTER_ID,
            name = "OpenRouter",
            type = ApiProviderType.OPENAI_COMPATIBLE,
            baseUrl = ProviderPreset.OPENROUTER.defaultBaseUrl,
            voiceModels = emptyList(),
            rewriteModels = listOf(
                DiscoveredModel("google/gemini-2.5-flash-lite", "Gemini 2.5 Flash-Lite", false, true, null),
                DiscoveredModel("openai/gpt-4o-mini", "GPT-4o Mini", false, true, null),
                DiscoveredModel("anthropic/claude-3.5-haiku", "Claude 3.5 Haiku", false, true, null),
                DiscoveredModel("meta-llama/llama-3.3-70b-instruct", "Llama 3.3 70B", false, true, null)
            )
        )

        fun defaultLocalProfile(): ApiProviderProfile = ApiProviderProfile(
            id = LOCAL_PROVIDER_ID,
            name = "Local (On-Device)",
            type = ApiProviderType.LOCAL_ON_DEVICE,
            baseUrl = "local://on-device",
            voiceModels = LocalModelCatalog.VOICE_MODELS.map { it.toDiscoveredModel() },
            rewriteModels = LocalModelCatalog.REWRITE_MODELS.map { it.toDiscoveredModel() },
            allModels = LocalModelCatalog.ALL_MODELS.map { it.toDiscoveredModel() }
        )

        fun defaultGeminiProfile(): ApiProviderProfile = ApiProviderProfile(
            id = DEFAULT_GEMINI_ID,
            name = "Google AI Studio",
            type = ApiProviderType.GEMINI,
            baseUrl = ProviderPreset.GOOGLE_AI_STUDIO.defaultBaseUrl,
            voiceModels = listOf(
                DiscoveredModel(
                    id = "gemini-transcribe-live-1",
                    displayName = "Gemini Transcribe Live 1",
                    isVoiceCapable = true,
                    isRewriteCapable = false,
                    voiceTransport = VoiceTransport.GEMINI_LIVE_WS,
                    supportedMethods = listOf("bidiGenerateContent")
                ),
                DiscoveredModel(
                    id = "gemini-3.5-transcribe-live",
                    displayName = "Gemini 3.5 Transcribe Live",
                    isVoiceCapable = true,
                    isRewriteCapable = false,
                    voiceTransport = VoiceTransport.GEMINI_LIVE_WS,
                    supportedMethods = listOf("bidiGenerateContent")
                ),
                DiscoveredModel(
                    id = "gemini-transcribe-1",
                    displayName = "Gemini Transcribe 1",
                    isVoiceCapable = true,
                    isRewriteCapable = false,
                    voiceTransport = VoiceTransport.GEMINI_AUDIO_REST,
                    supportedMethods = listOf("generateContent")
                )
            ),
            rewriteModels = listOf(
                DiscoveredModel(
                    id = "gemini-helium",
                    displayName = "Gemini Helium (Fast · Low Thinking)",
                    isVoiceCapable = false,
                    isRewriteCapable = true,
                    voiceTransport = VoiceTransport.GEMINI_AUDIO_REST,
                    supportedMethods = listOf("generateContent")
                ),
                DiscoveredModel(
                    id = "gemini-4-hydrogen",
                    displayName = "Gemini 4 Hydrogen (Fast · Low Thinking)",
                    isVoiceCapable = false,
                    isRewriteCapable = true,
                    voiceTransport = VoiceTransport.GEMINI_AUDIO_REST,
                    supportedMethods = listOf("generateContent")
                ),
                DiscoveredModel(
                    id = "gemini-3.8-flash",
                    displayName = "Gemini 3.8 Flash",
                    isVoiceCapable = false,
                    isRewriteCapable = true,
                    voiceTransport = VoiceTransport.GEMINI_AUDIO_REST,
                    supportedMethods = listOf("generateContent")
                ),
                DiscoveredModel(
                    id = "gemini-3.6-flash",
                    displayName = "Gemini 3.6 Flash",
                    isVoiceCapable = false,
                    isRewriteCapable = true,
                    voiceTransport = VoiceTransport.GEMINI_AUDIO_REST,
                    supportedMethods = listOf("generateContent")
                ),
                DiscoveredModel(
                    id = "gemini-3.5-flash-lite",
                    displayName = "Gemini 3.5 Flash-Lite (Ultra-Fast)",
                    isVoiceCapable = false,
                    isRewriteCapable = true,
                    voiceTransport = VoiceTransport.GEMINI_AUDIO_REST,
                    supportedMethods = listOf("generateContent")
                ),
                DiscoveredModel(
                    id = "gemini-3.1-flash-lite",
                    displayName = "Gemini 3.1 Flash-Lite",
                    isVoiceCapable = false,
                    isRewriteCapable = true,
                    voiceTransport = VoiceTransport.GEMINI_AUDIO_REST,
                    supportedMethods = listOf("generateContent")
                )
            )
        )

        fun fromJson(obj: JSONObject): ApiProviderProfile {
            fun parseList(key: String): List<DiscoveredModel> {
                val arr = obj.optJSONArray(key) ?: return emptyList()
                return buildList {
                    for (i in 0 until arr.length()) {
                        arr.optJSONObject(i)?.let { add(DiscoveredModel.fromJson(it)) }
                    }
                }
            }

            val type = runCatching {
                ApiProviderType.valueOf(obj.optString("type", ApiProviderType.GEMINI.name))
            }.getOrDefault(ApiProviderType.GEMINI)

            return ApiProviderProfile(
                id = obj.optString("id"),
                name = obj.optString("name"),
                type = type,
                baseUrl = obj.optString("baseUrl"),
                voiceModels = parseList("voiceModels"),
                rewriteModels = parseList("rewriteModels"),
                allModels = parseList("allModels"),
                lastFetchedEpochMs = obj.optLong("lastFetchedEpochMs", 0L)
            )
        }
    }
}
