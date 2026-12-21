package com.voiceflow.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray

data class VoiceFlowConfig(
    val masterEnabled: Boolean = true,
    val providers: List<ApiProviderProfile> = listOf(ApiProviderProfile.defaultGeminiProfile()),
    val activeVoiceProviderId: String = ApiProviderProfile.DEFAULT_GEMINI_ID,
    val activeVoiceModelId: String = "gemini-transcribe-live-1",
    val activeRewriteProviderId: String = ApiProviderProfile.DEFAULT_GEMINI_ID,
    val activeRewriteModelId: String = "gemini-4-hydrogen",
    val transcriptionMode: TranscriptionMode = TranscriptionMode.SMART,
    val autoCorrectNonSmartPhrases: Boolean = true,
    val orbitExistingTextBehavior: OrbitExistingTextBehavior = OrbitExistingTextBehavior.REWRITE_EXISTING_OR_DICTATE,
    val customVocabulary: List<String> = emptyList(),
    val languageCodes: List<String> = emptyList(),
    val bubbleRightSide: Boolean = true,
    val bubbleVerticalOffsetAboveImeDp: Int = 18
) {
    fun activeVoiceProvider(): ApiProviderProfile? =
        providers.firstOrNull { it.id == activeVoiceProviderId } ?: providers.firstOrNull()

    fun activeRewriteProvider(): ApiProviderProfile? =
        providers.firstOrNull { it.id == activeRewriteProviderId } ?: activeVoiceProvider()

    fun activeVoiceModel(): DiscoveredModel? {
        val provider = activeVoiceProvider() ?: return null
        return provider.voiceModels.firstOrNull { it.id == activeVoiceModelId }
            ?: provider.allModels.firstOrNull { it.id == activeVoiceModelId }
    }
}

class VoiceFlowSettings(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _config = MutableStateFlow(loadConfig())
    val config: StateFlow<VoiceFlowConfig> = _config.asStateFlow()

    val current: VoiceFlowConfig
        get() = _config.value

    fun setMasterEnabled(enabled: Boolean) {
        update { it.copy(masterEnabled = enabled) }
    }

    fun setTranscriptionMode(mode: TranscriptionMode) {
        update { it.copy(transcriptionMode = mode) }
    }

    fun setAutoCorrectNonSmartPhrases(enabled: Boolean) {
        update { it.copy(autoCorrectNonSmartPhrases = enabled) }
    }

    fun setOrbitExistingTextBehavior(behavior: OrbitExistingTextBehavior) {
        update { it.copy(orbitExistingTextBehavior = behavior) }
    }

    fun setCustomVocabulary(terms: List<String>) {
        val cleaned = terms.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(1000)
        update { it.copy(customVocabulary = cleaned) }
    }

    fun setLanguageCodes(codes: List<String>) {
        val cleaned = codes.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        update { it.copy(languageCodes = cleaned) }
    }

    fun setBubblePosition(rightSide: Boolean, verticalOffsetAboveImeDp: Int) {
        val clamped = verticalOffsetAboveImeDp.coerceIn(6, 260)
        update {
            it.copy(
                bubbleRightSide = rightSide,
                bubbleVerticalOffsetAboveImeDp = clamped
            )
        }
    }

    fun upsertProvider(profile: ApiProviderProfile, selectAsActive: Boolean = false) {
        update { cfg ->
            val existingIndex = cfg.providers.indexOfFirst { it.id == profile.id }
            val nextProviders = if (existingIndex >= 0) {
                cfg.providers.toMutableList().apply { set(existingIndex, profile) }
            } else {
                cfg.providers + profile
            }

            var nextVoiceProviderId = cfg.activeVoiceProviderId
            var nextVoiceModelId = cfg.activeVoiceModelId
            var nextRewriteProviderId = cfg.activeRewriteProviderId
            var nextRewriteModelId = cfg.activeRewriteModelId

            if (selectAsActive || cfg.activeVoiceProviderId == profile.id) {
                if (selectAsActive) nextVoiceProviderId = profile.id
                if (profile.voiceModels.isNotEmpty() &&
                    profile.voiceModels.none { it.id == nextVoiceModelId } &&
                    profile.allModels.none { it.id == nextVoiceModelId }
                ) {
                    nextVoiceModelId = profile.voiceModels.first().id
                }
            }

            if (selectAsActive || cfg.activeRewriteProviderId == profile.id) {
                if (selectAsActive && profile.rewriteModels.isNotEmpty()) {
                    nextRewriteProviderId = profile.id
                }
                if (profile.rewriteModels.isNotEmpty() &&
                    profile.rewriteModels.none { it.id == nextRewriteModelId } &&
                    profile.allModels.none { it.id == nextRewriteModelId }
                ) {
                    nextRewriteModelId = profile.rewriteModels.first().id
                }
            }

            cfg.copy(
                providers = nextProviders,
                activeVoiceProviderId = nextVoiceProviderId,
                activeVoiceModelId = nextVoiceModelId,
                activeRewriteProviderId = nextRewriteProviderId,
                activeRewriteModelId = nextRewriteModelId
            )
        }
    }

    fun removeProvider(providerId: String) {
        update { cfg ->
            val remaining = cfg.providers.filterNot { it.id == providerId }
                .ifEmpty { listOf(ApiProviderProfile.defaultGeminiProfile()) }
            val fallback = remaining.first()
            cfg.copy(
                providers = remaining,
                activeVoiceProviderId = if (cfg.activeVoiceProviderId == providerId) fallback.id else cfg.activeVoiceProviderId,
                activeVoiceModelId = if (cfg.activeVoiceProviderId == providerId) {
                    fallback.voiceModels.firstOrNull()?.id ?: ""
                } else {
                    cfg.activeVoiceModelId
                },
                activeRewriteProviderId = if (cfg.activeRewriteProviderId == providerId) fallback.id else cfg.activeRewriteProviderId,
                activeRewriteModelId = if (cfg.activeRewriteProviderId == providerId) {
                    fallback.rewriteModels.firstOrNull()?.id ?: ""
                } else {
                    cfg.activeRewriteModelId
                }
            )
        }
    }

    fun selectActiveVoiceModel(providerId: String, modelId: String) {
        update {
            it.copy(
                activeVoiceProviderId = providerId,
                activeVoiceModelId = modelId.trim()
            )
        }
    }

    fun selectActiveRewriteModel(providerId: String, modelId: String) {
        update {
            it.copy(
                activeRewriteProviderId = providerId,
                activeRewriteModelId = modelId.trim()
            )
        }
    }

    private fun update(transform: (VoiceFlowConfig) -> VoiceFlowConfig) {
        val next = transform(_config.value)
        _config.value = next
        saveConfig(next)
    }

    private fun loadConfig(): VoiceFlowConfig {
        val providersJson = prefs.getString(KEY_PROVIDERS, null)
        val providers = if (!providersJson.isNullOrBlank()) {
            runCatching {
                val arr = JSONArray(providersJson)
                buildList {
                    for (i in 0 until arr.length()) {
                        arr.optJSONObject(i)?.let { add(ApiProviderProfile.fromJson(it)) }
                    }
                }
            }.getOrNull().orEmpty()
        } else {
            emptyList()
        }.ifEmpty { listOf(ApiProviderProfile.defaultGeminiProfile()) }

        val mode = runCatching {
            TranscriptionMode.valueOf(prefs.getString(KEY_TRANSCRIPTION_MODE, TranscriptionMode.SMART.name)!!)
        }.getOrDefault(TranscriptionMode.SMART)

        val orbitBehavior = runCatching {
            OrbitExistingTextBehavior.valueOf(
                prefs.getString(KEY_ORBIT_BEHAVIOR, OrbitExistingTextBehavior.REWRITE_EXISTING_OR_DICTATE.name)!!
            )
        }.getOrDefault(OrbitExistingTextBehavior.REWRITE_EXISTING_OR_DICTATE)

        val vocabRaw = prefs.getString(KEY_CUSTOM_VOCAB, "") ?: ""
        val langsRaw = prefs.getString(KEY_LANGUAGE_CODES, "") ?: ""

        return VoiceFlowConfig(
            masterEnabled = prefs.getBoolean(KEY_MASTER_ENABLED, true),
            providers = providers,
            activeVoiceProviderId = prefs.getString(KEY_ACTIVE_VOICE_PROVIDER, providers.first().id)
                ?: providers.first().id,
            activeVoiceModelId = prefs.getString(KEY_ACTIVE_VOICE_MODEL, "gemini-transcribe-live-1")
                ?: "gemini-transcribe-live-1",
            activeRewriteProviderId = prefs.getString(KEY_ACTIVE_REWRITE_PROVIDER, providers.first().id)
                ?: providers.first().id,
            activeRewriteModelId = prefs.getString(KEY_ACTIVE_REWRITE_MODEL, "gemini-4-hydrogen")
                ?: "gemini-4-hydrogen",
            transcriptionMode = mode,
            autoCorrectNonSmartPhrases = prefs.getBoolean(KEY_AUTO_CORRECT_NON_SMART, true),
            orbitExistingTextBehavior = orbitBehavior,
            customVocabulary = vocabRaw.split("\n").map { it.trim() }.filter { it.isNotEmpty() },
            languageCodes = langsRaw.split(",").map { it.trim() }.filter { it.isNotEmpty() },
            bubbleRightSide = prefs.getBoolean(KEY_BUBBLE_RIGHT_SIDE, true),
            bubbleVerticalOffsetAboveImeDp = prefs.getInt(KEY_BUBBLE_Y_OFFSET_DP, 18)
        )
    }

    private fun saveConfig(config: VoiceFlowConfig) {
        val arr = JSONArray(config.providers.map { it.toJson() })
        prefs.edit()
            .putBoolean(KEY_MASTER_ENABLED, config.masterEnabled)
            .putString(KEY_PROVIDERS, arr.toString())
            .putString(KEY_ACTIVE_VOICE_PROVIDER, config.activeVoiceProviderId)
            .putString(KEY_ACTIVE_VOICE_MODEL, config.activeVoiceModelId)
            .putString(KEY_ACTIVE_REWRITE_PROVIDER, config.activeRewriteProviderId)
            .putString(KEY_ACTIVE_REWRITE_MODEL, config.activeRewriteModelId)
            .putString(KEY_TRANSCRIPTION_MODE, config.transcriptionMode.name)
            .putBoolean(KEY_AUTO_CORRECT_NON_SMART, config.autoCorrectNonSmartPhrases)
            .putString(KEY_ORBIT_BEHAVIOR, config.orbitExistingTextBehavior.name)
            .putString(KEY_CUSTOM_VOCAB, config.customVocabulary.joinToString("\n"))
            .putString(KEY_LANGUAGE_CODES, config.languageCodes.joinToString(","))
            .putBoolean(KEY_BUBBLE_RIGHT_SIDE, config.bubbleRightSide)
            .putInt(KEY_BUBBLE_Y_OFFSET_DP, config.bubbleVerticalOffsetAboveImeDp)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "voiceflow_settings"
        private const val KEY_MASTER_ENABLED = "master_enabled"
        private const val KEY_PROVIDERS = "providers_json"
        private const val KEY_ACTIVE_VOICE_PROVIDER = "active_voice_provider"
        private const val KEY_ACTIVE_VOICE_MODEL = "active_voice_model"
        private const val KEY_ACTIVE_REWRITE_PROVIDER = "active_rewrite_provider"
        private const val KEY_ACTIVE_REWRITE_MODEL = "active_rewrite_model"
        private const val KEY_TRANSCRIPTION_MODE = "transcription_mode"
        private const val KEY_AUTO_CORRECT_NON_SMART = "auto_correct_non_smart"
        private const val KEY_ORBIT_BEHAVIOR = "orbit_existing_text_behavior"
        private const val KEY_CUSTOM_VOCAB = "custom_vocabulary"
        private const val KEY_LANGUAGE_CODES = "language_codes"
        private const val KEY_BUBBLE_RIGHT_SIDE = "bubble_right_side"
        private const val KEY_BUBBLE_Y_OFFSET_DP = "bubble_y_offset_dp"
    }
}
