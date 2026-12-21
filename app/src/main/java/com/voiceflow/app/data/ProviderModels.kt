package com.voiceflow.app.data

import org.json.JSONArray
import org.json.JSONObject

enum class ApiProviderType(val label: String) {
    GEMINI("Google AI Studio (Gemini)"),
    OPENAI_COMPATIBLE("OpenAI-Compatible API")
}

enum class VoiceTransport(val badge: String) {
    GEMINI_LIVE_WS("Live WS"),
    OPENAI_REALTIME_WS("Realtime WS"),
    OPENAI_AUDIO_REST("Audio REST"),
    GEMINI_AUDIO_REST("Gemini REST")
}

enum class TranscriptionMode(val apiValue: String, val label: String) {
    SMART("SMART", "Smart (Clean + Format)"),
    VERBATIM("VERBATIM", "Verbatim (Exact)")
}

enum class OrbitExistingTextBehavior(val label: String) {
    REWRITE_EXISTING_OR_DICTATE("Smart: Rewrite existing text, or dictate if empty"),
    ALWAYS_DICTATE("Always dictate in selected style")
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
    );

    companion object {
        val ORBIT_STYLES: List<RefinementStyle> = listOf(
            POLISH,
            PROFESSIONAL,
            CASUAL,
            COMPACT,
            ELABORATE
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
                    id = "gemini-4-live",
                    displayName = "Gemini 4 Live",
                    isVoiceCapable = true,
                    isRewriteCapable = false,
                    voiceTransport = VoiceTransport.GEMINI_LIVE_WS,
                    supportedMethods = listOf("bidiGenerateContent")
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
                    displayName = "Gemini 4 Hydrogen (Low Thinking)",
                    isVoiceCapable = false,
                    isRewriteCapable = true,
                    voiceTransport = VoiceTransport.GEMINI_AUDIO_REST,
                    supportedMethods = listOf("generateContent")
                ),
                DiscoveredModel(
                    id = "gemini-4-argon",
                    displayName = "Gemini 4 Argon (Efficient Reasoning)",
                    isVoiceCapable = false,
                    isRewriteCapable = true,
                    voiceTransport = VoiceTransport.GEMINI_AUDIO_REST,
                    supportedMethods = listOf("generateContent")
                ),
                DiscoveredModel(
                    id = "gemini-4-neon",
                    displayName = "Gemini 4 Neon",
                    isVoiceCapable = false,
                    isRewriteCapable = true,
                    voiceTransport = VoiceTransport.GEMINI_AUDIO_REST,
                    supportedMethods = listOf("generateContent")
                ),
                DiscoveredModel(
                    id = "gemini-4-carbon",
                    displayName = "Gemini 4 Carbon",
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
                ),
                DiscoveredModel(
                    id = "gemini-3.1-pro-preview",
                    displayName = "Gemini 3.1 Pro Preview",
                    isVoiceCapable = false,
                    isRewriteCapable = true,
                    voiceTransport = VoiceTransport.GEMINI_AUDIO_REST,
                    supportedMethods = listOf("generateContent")
                ),
                DiscoveredModel(
                    id = "gemini-3-flash-preview",
                    displayName = "Gemini 3 Flash Preview",
                    isVoiceCapable = false,
                    isRewriteCapable = true,
                    voiceTransport = VoiceTransport.GEMINI_AUDIO_REST,
                    supportedMethods = listOf("generateContent")
                ),
                DiscoveredModel(
                    id = "gemini-2.5-flash-lite",
                    displayName = "Gemini 2.5 Flash-Lite (Legacy)",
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
