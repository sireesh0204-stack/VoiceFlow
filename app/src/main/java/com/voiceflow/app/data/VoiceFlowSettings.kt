package com.voiceflow.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray

data class VoiceFlowConfig(
    val masterEnabled: Boolean = true,
    val providers: List<ApiProviderProfile> = ApiProviderProfile.defaultBuiltInProviders(),
    val activeVoiceProviderId: String = ApiProviderProfile.DEFAULT_GEMINI_ID,
    val activeVoiceModelId: String = "gemini-transcribe-live-1",
    val activeRewriteProviderId: String = ApiProviderProfile.DEFAULT_GEMINI_ID,
    val activeRewriteModelId: String = VoiceFlowSettings.DEFAULT_REWRITE_MODEL_ID,
    val useDifferentRewriteProvider: Boolean = false,
    val transcriptionMode: TranscriptionMode = TranscriptionMode.SMART,
    val autoCorrectNonSmartPhrases: Boolean = true,
    val orbitExistingTextBehavior: OrbitExistingTextBehavior = OrbitExistingTextBehavior.REWRITE_EXISTING_OR_DICTATE,
    val customVocabulary: List<String> = emptyList(),
    val languageCodes: List<String> = emptyList(),
    val bubbleRightSide: Boolean = true,
    val bubbleVerticalOffsetAboveImeDp: Int = 18,
    val bubbleRestingYFraction: Float = -1f,
    val usdToInrRate: Float = ModelPricingCatalog.DEFAULT_USD_TO_INR,
    val voiceThinkingEffort: ThinkingEffort = ThinkingEffort.AUTO,
    val rewriteThinkingEffort: ThinkingEffort = ThinkingEffort.AUTO,
    val showInBrowsers: Boolean = true,
    val appThemeMode: AppThemeMode = AppThemeMode.GRAPHITE,
    val keyboardHeightMode: KeyboardHeightMode = KeyboardHeightMode.STANDARD,
    val translateTargetLanguage: String = "English",
    val topBarPillOrder: List<KeyboardPillId> = KeyboardPillId.DEFAULT_ORDER,
    val localSyncFolderUri: String = "",
    val localSyncFolderLabel: String = "",
    val liveSyncFileUri: String = "",
    val liveSyncFileLabel: String = "",
    val googleDriveConnected: Boolean = false,
    val googleDriveAutoSync: Boolean = false,
    val lastLocalSyncEpochMs: Long = 0L,
    val lastDriveSyncEpochMs: Long = 0L,
    val lastDriveBackupEpochMs: Long = 0L,
    val stopNoteOnScreenOff: Boolean = false,
    val obsidianProjectLinksEnabled: Boolean = true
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

class VoiceFlowSettings(private val appContext: Context) {

    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _config = MutableStateFlow(loadConfig())
    val config: StateFlow<VoiceFlowConfig> = _config.asStateFlow()

    val current: VoiceFlowConfig
        get() = _config.value

    fun setMasterEnabled(enabled: Boolean) {
        update { it.copy(masterEnabled = enabled) }
        com.voiceflow.app.service.VoiceFlowTileService.requestTileSync(appContext)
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

    fun setBubblePosition(
        rightSide: Boolean,
        verticalOffsetAboveImeDp: Int,
        restingYFraction: Float? = null
    ) {
        val clamped = verticalOffsetAboveImeDp.coerceIn(6, 260)
        val clampedFraction = restingYFraction?.coerceIn(0.12f, 0.88f)
        update {
            it.copy(
                bubbleRightSide = rightSide,
                bubbleVerticalOffsetAboveImeDp = clamped,
                bubbleRestingYFraction = clampedFraction ?: it.bubbleRestingYFraction
            )
        }
    }

    fun setUsdToInrRate(rate: Float) {
        val clamped = rate.coerceIn(1f, 500f)
        update { it.copy(usdToInrRate = clamped) }
    }

    fun setVoiceThinkingEffort(effort: ThinkingEffort) {
        update { it.copy(voiceThinkingEffort = effort) }
    }

    fun setRewriteThinkingEffort(effort: ThinkingEffort) {
        update { it.copy(rewriteThinkingEffort = effort) }
    }

    fun setShowInBrowsers(enabled: Boolean) {
        update { it.copy(showInBrowsers = enabled) }
    }

    fun setAppThemeMode(mode: AppThemeMode) {
        update { it.copy(appThemeMode = mode) }
    }

    fun setKeyboardHeightMode(mode: KeyboardHeightMode) {
        update { it.copy(keyboardHeightMode = mode) }
    }

    fun setTranslateTargetLanguage(lang: String) {
        val cleaned = lang.trim().ifBlank { "English" }
        update { it.copy(translateTargetLanguage = cleaned) }
    }

    fun setTopBarPillOrder(order: List<KeyboardPillId>) {
        val normalized = KeyboardPillId.normalizeOrder(order)
        update { it.copy(topBarPillOrder = normalized) }
    }

    fun setLocalSyncFolder(uri: String, label: String) {
        update { it.copy(localSyncFolderUri = uri.trim(), localSyncFolderLabel = label.trim()) }
    }

    fun setLiveSyncFile(uri: String, label: String) {
        update { it.copy(liveSyncFileUri = uri.trim(), liveSyncFileLabel = label.trim()) }
    }

    fun setGoogleDriveConnected(connected: Boolean) {
        update {
            it.copy(
                googleDriveConnected = connected,
                googleDriveAutoSync = if (connected) it.googleDriveAutoSync else false
            )
        }
    }

    fun setGoogleDriveAutoSync(enabled: Boolean) {
        update { it.copy(googleDriveAutoSync = enabled) }
    }

    fun setLastLocalSyncEpochMs(epochMs: Long) {
        update { it.copy(lastLocalSyncEpochMs = epochMs) }
    }

    fun setLastDriveSyncEpochMs(epochMs: Long) {
        update { it.copy(lastDriveSyncEpochMs = epochMs) }
    }

    fun setLastDriveBackupEpochMs(epochMs: Long) {
        update { it.copy(lastDriveBackupEpochMs = epochMs) }
    }

    fun setStopNoteOnScreenOff(stopOnOff: Boolean) {
        update { it.copy(stopNoteOnScreenOff = stopOnOff) }
    }

    fun setObsidianProjectLinksEnabled(enabled: Boolean) {
        update { it.copy(obsidianProjectLinksEnabled = enabled) }
    }

    fun setUseDifferentRewriteProvider(enabled: Boolean) {
        update { cfg ->
            if (!enabled) {
                val voiceProvider = cfg.activeVoiceProvider()
                val canShareRewrite = voiceProvider != null && voiceProvider.rewriteModels.isNotEmpty()
                if (canShareRewrite && voiceProvider != null) {
                    val nextModel = if (cfg.activeRewriteProviderId == voiceProvider.id && cfg.activeRewriteModelId.isNotBlank()) {
                        cfg.activeRewriteModelId
                    } else {
                        voiceProvider.rewriteModels.first().id
                    }
                    cfg.copy(
                        useDifferentRewriteProvider = false,
                        activeRewriteProviderId = voiceProvider.id,
                        activeRewriteModelId = nextModel
                    )
                } else {
                    cfg.copy(useDifferentRewriteProvider = false)
                }
            } else {
                cfg.copy(useDifferentRewriteProvider = true)
            }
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
        update { cfg ->
            var nextRewriteProviderId = cfg.activeRewriteProviderId
            var nextRewriteModelId = cfg.activeRewriteModelId
            if (!cfg.useDifferentRewriteProvider) {
                val p = cfg.providers.firstOrNull { it.id == providerId }
                if (p != null && p.rewriteModels.isNotEmpty() && cfg.activeRewriteProviderId != providerId) {
                    nextRewriteProviderId = providerId
                    nextRewriteModelId = p.rewriteModels.first().id
                }
            }
            cfg.copy(
                activeVoiceProviderId = providerId,
                activeVoiceModelId = modelId.trim(),
                activeRewriteProviderId = nextRewriteProviderId,
                activeRewriteModelId = nextRewriteModelId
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
        }.ifEmpty { ApiProviderProfile.defaultBuiltInProviders() }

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

        val activeRewriteProviderId = prefs.getString(KEY_ACTIVE_REWRITE_PROVIDER, providers.first().id)
            ?: providers.first().id
        var activeRewriteModelId = prefs.getString(KEY_ACTIVE_REWRITE_MODEL, DEFAULT_REWRITE_MODEL_ID)
            ?: DEFAULT_REWRITE_MODEL_ID
        var resolvedProviders = providers

        // One-time seamless upgrade of the old default ("gemini-4-hydrogen") -> "gemini-helium"
        // without touching any user-chosen third-party or custom rewrite model.
        if (!prefs.getBoolean(KEY_MIGRATED_HELIUM_DEFAULT, false)) {
            if (activeRewriteProviderId == ApiProviderProfile.DEFAULT_GEMINI_ID &&
                (activeRewriteModelId.isBlank() || activeRewriteModelId == "gemini-4-hydrogen")
            ) {
                activeRewriteModelId = DEFAULT_REWRITE_MODEL_ID
            }
            val heliumEntry = ApiProviderProfile.defaultGeminiProfile().rewriteModels.first()
            resolvedProviders = resolvedProviders.map { p ->
                if (p.id == ApiProviderProfile.DEFAULT_GEMINI_ID &&
                    p.rewriteModels.none { it.id == DEFAULT_REWRITE_MODEL_ID }
                ) {
                    p.copy(rewriteModels = listOf(heliumEntry) + p.rewriteModels)
                } else {
                    p
                }
            }
            prefs.edit()
                .putBoolean(KEY_MIGRATED_HELIUM_DEFAULT, true)
                .putString(KEY_ACTIVE_REWRITE_MODEL, activeRewriteModelId)
                .putString(KEY_PROVIDERS, JSONArray(resolvedProviders.map { it.toJson() }).toString())
                .apply()
        }

        // Ensure all built-in providers (OpenAI, Anthropic, Groq, Mistral, NVIDIA, OpenRouter, Local) exist
        val builtIns = ApiProviderProfile.defaultBuiltInProviders()
        val existingIds = resolvedProviders.map { it.id }.toSet()
        val missingBuiltIns = builtIns.filter { it.id !in existingIds }
        if (missingBuiltIns.isNotEmpty() || resolvedProviders.any { it.id == ApiProviderProfile.LOCAL_PROVIDER_ID }) {
            val refreshedLocal = ApiProviderProfile.defaultLocalProfile()
            resolvedProviders = resolvedProviders.map { p ->
                if (p.id == ApiProviderProfile.LOCAL_PROVIDER_ID) refreshedLocal else p
            } + missingBuiltIns
            prefs.edit()
                .putString(KEY_PROVIDERS, JSONArray(resolvedProviders.map { it.toJson() }).toString())
                .apply()
        }

        val activeVoiceProviderId = prefs.getString(KEY_ACTIVE_VOICE_PROVIDER, resolvedProviders.first().id)
            ?: resolvedProviders.first().id
        val defaultUseDiff = activeRewriteProviderId != activeVoiceProviderId

        return VoiceFlowConfig(
            masterEnabled = prefs.getBoolean(KEY_MASTER_ENABLED, true),
            providers = resolvedProviders,
            activeVoiceProviderId = activeVoiceProviderId,
            activeVoiceModelId = prefs.getString(KEY_ACTIVE_VOICE_MODEL, "gemini-transcribe-live-1")
                ?: "gemini-transcribe-live-1",
            activeRewriteProviderId = activeRewriteProviderId,
            activeRewriteModelId = activeRewriteModelId,
            useDifferentRewriteProvider = prefs.getBoolean(KEY_USE_DIFFERENT_REWRITE_PROVIDER, defaultUseDiff),
            transcriptionMode = mode,
            autoCorrectNonSmartPhrases = prefs.getBoolean(KEY_AUTO_CORRECT_NON_SMART, true),
            orbitExistingTextBehavior = orbitBehavior,
            customVocabulary = vocabRaw.split("\n").map { it.trim() }.filter { it.isNotEmpty() },
            languageCodes = langsRaw.split(",").map { it.trim() }.filter { it.isNotEmpty() },
            bubbleRightSide = prefs.getBoolean(KEY_BUBBLE_RIGHT_SIDE, true),
            bubbleVerticalOffsetAboveImeDp = prefs.getInt(KEY_BUBBLE_Y_OFFSET_DP, 18),
            bubbleRestingYFraction = prefs.getFloat(KEY_BUBBLE_RESTING_Y_FRACTION, -1f),
            usdToInrRate = prefs.getFloat(KEY_USD_TO_INR_RATE, ModelPricingCatalog.DEFAULT_USD_TO_INR)
                .coerceIn(1f, 500f),
            voiceThinkingEffort = runCatching {
                ThinkingEffort.valueOf(
                    prefs.getString(KEY_VOICE_THINKING_EFFORT, ThinkingEffort.AUTO.name)!!
                )
            }.getOrDefault(ThinkingEffort.AUTO),
            rewriteThinkingEffort = runCatching {
                ThinkingEffort.valueOf(
                    prefs.getString(KEY_REWRITE_THINKING_EFFORT, ThinkingEffort.AUTO.name)!!
                )
            }.getOrDefault(ThinkingEffort.AUTO),
            showInBrowsers = prefs.getBoolean(KEY_SHOW_IN_BROWSERS, true),
            appThemeMode = runCatching {
                AppThemeMode.valueOf(
                    prefs.getString(KEY_APP_THEME_MODE, AppThemeMode.GRAPHITE.name)!!
                )
            }.getOrDefault(AppThemeMode.GRAPHITE),
            keyboardHeightMode = runCatching {
                KeyboardHeightMode.valueOf(
                    prefs.getString(KEY_KEYBOARD_HEIGHT_MODE, KeyboardHeightMode.STANDARD.name)!!
                )
            }.getOrDefault(KeyboardHeightMode.STANDARD),
            translateTargetLanguage = prefs.getString(KEY_TRANSLATE_TARGET_LANG, "English")
                ?.trim()?.ifBlank { "English" } ?: "English",
            topBarPillOrder = KeyboardPillId.normalizeOrder(
                prefs.getString(KEY_TOP_BAR_PILL_ORDER, "")
                    .orEmpty()
                    .split(",")
                    .mapNotNull { token ->
                        val cleaned = token.trim()
                        if (cleaned.isEmpty()) null else runCatching { KeyboardPillId.valueOf(cleaned) }.getOrNull()
                    }
            ),
            localSyncFolderUri = prefs.getString(KEY_LOCAL_SYNC_URI, "") ?: "",
            localSyncFolderLabel = prefs.getString(KEY_LOCAL_SYNC_LABEL, "") ?: "",
            liveSyncFileUri = prefs.getString(KEY_LIVE_SYNC_FILE_URI, "") ?: "",
            liveSyncFileLabel = prefs.getString(KEY_LIVE_SYNC_FILE_LABEL, "") ?: "",
            googleDriveConnected = prefs.getBoolean(KEY_GDRIVE_CONNECTED, false),
            googleDriveAutoSync = prefs.getBoolean(KEY_GDRIVE_AUTO_SYNC, false),
            lastLocalSyncEpochMs = prefs.getLong(KEY_LAST_LOCAL_SYNC_MS, 0L),
            lastDriveSyncEpochMs = prefs.getLong(KEY_LAST_DRIVE_SYNC_MS, 0L),
            lastDriveBackupEpochMs = prefs.getLong(KEY_LAST_DRIVE_BACKUP_MS, 0L),
            stopNoteOnScreenOff = prefs.getBoolean(KEY_STOP_NOTE_ON_SCREEN_OFF, false),
            obsidianProjectLinksEnabled = prefs.getBoolean(KEY_OBSIDIAN_PROJECT_LINKS, true)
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
            .putBoolean(KEY_USE_DIFFERENT_REWRITE_PROVIDER, config.useDifferentRewriteProvider)
            .putString(KEY_TRANSCRIPTION_MODE, config.transcriptionMode.name)
            .putBoolean(KEY_AUTO_CORRECT_NON_SMART, config.autoCorrectNonSmartPhrases)
            .putString(KEY_ORBIT_BEHAVIOR, config.orbitExistingTextBehavior.name)
            .putString(KEY_CUSTOM_VOCAB, config.customVocabulary.joinToString("\n"))
            .putString(KEY_LANGUAGE_CODES, config.languageCodes.joinToString(","))
            .putBoolean(KEY_BUBBLE_RIGHT_SIDE, config.bubbleRightSide)
            .putInt(KEY_BUBBLE_Y_OFFSET_DP, config.bubbleVerticalOffsetAboveImeDp)
            .putFloat(KEY_BUBBLE_RESTING_Y_FRACTION, config.bubbleRestingYFraction)
            .putFloat(KEY_USD_TO_INR_RATE, config.usdToInrRate)
            .putString(KEY_VOICE_THINKING_EFFORT, config.voiceThinkingEffort.name)
            .putString(KEY_REWRITE_THINKING_EFFORT, config.rewriteThinkingEffort.name)
            .putBoolean(KEY_SHOW_IN_BROWSERS, config.showInBrowsers)
            .putString(KEY_APP_THEME_MODE, config.appThemeMode.name)
            .putString(KEY_KEYBOARD_HEIGHT_MODE, config.keyboardHeightMode.name)
            .putString(KEY_TRANSLATE_TARGET_LANG, config.translateTargetLanguage)
            .putString(KEY_TOP_BAR_PILL_ORDER, config.topBarPillOrder.joinToString(",") { it.name })
            .putString(KEY_LOCAL_SYNC_URI, config.localSyncFolderUri)
            .putString(KEY_LOCAL_SYNC_LABEL, config.localSyncFolderLabel)
            .putString(KEY_LIVE_SYNC_FILE_URI, config.liveSyncFileUri)
            .putString(KEY_LIVE_SYNC_FILE_LABEL, config.liveSyncFileLabel)
            .putBoolean(KEY_GDRIVE_CONNECTED, config.googleDriveConnected)
            .putBoolean(KEY_GDRIVE_AUTO_SYNC, config.googleDriveAutoSync)
            .putLong(KEY_LAST_LOCAL_SYNC_MS, config.lastLocalSyncEpochMs)
            .putLong(KEY_LAST_DRIVE_SYNC_MS, config.lastDriveSyncEpochMs)
            .putLong(KEY_LAST_DRIVE_BACKUP_MS, config.lastDriveBackupEpochMs)
            .putBoolean(KEY_STOP_NOTE_ON_SCREEN_OFF, config.stopNoteOnScreenOff)
            .putBoolean(KEY_OBSIDIAN_PROJECT_LINKS, config.obsidianProjectLinksEnabled)
            .apply()
    }

    companion object {
        const val DEFAULT_REWRITE_MODEL_ID = "gemini-helium"
        private const val PREFS_NAME = "voiceflow_settings"
        private const val KEY_MASTER_ENABLED = "master_enabled"
        private const val KEY_PROVIDERS = "providers_json"
        private const val KEY_ACTIVE_VOICE_PROVIDER = "active_voice_provider"
        private const val KEY_ACTIVE_VOICE_MODEL = "active_voice_model"
        private const val KEY_ACTIVE_REWRITE_PROVIDER = "active_rewrite_provider"
        private const val KEY_ACTIVE_REWRITE_MODEL = "active_rewrite_model"
        private const val KEY_USE_DIFFERENT_REWRITE_PROVIDER = "use_different_rewrite_provider"
        private const val KEY_MIGRATED_HELIUM_DEFAULT = "migrated_helium_rewrite_default_v1"
        private const val KEY_TRANSCRIPTION_MODE = "transcription_mode"
        private const val KEY_AUTO_CORRECT_NON_SMART = "auto_correct_non_smart"
        private const val KEY_ORBIT_BEHAVIOR = "orbit_existing_text_behavior"
        private const val KEY_CUSTOM_VOCAB = "custom_vocabulary"
        private const val KEY_LANGUAGE_CODES = "language_codes"
        private const val KEY_BUBBLE_RIGHT_SIDE = "bubble_right_side"
        private const val KEY_BUBBLE_Y_OFFSET_DP = "bubble_y_offset_dp"
        private const val KEY_BUBBLE_RESTING_Y_FRACTION = "bubble_resting_y_fraction"
        private const val KEY_USD_TO_INR_RATE = "usd_to_inr_rate"
        private const val KEY_VOICE_THINKING_EFFORT = "voice_thinking_effort"
        private const val KEY_REWRITE_THINKING_EFFORT = "rewrite_thinking_effort"
        private const val KEY_SHOW_IN_BROWSERS = "show_in_browsers"
        private const val KEY_APP_THEME_MODE = "app_theme_mode"
        private const val KEY_KEYBOARD_HEIGHT_MODE = "keyboard_height_mode"
        private const val KEY_TRANSLATE_TARGET_LANG = "translate_target_lang"
        private const val KEY_TOP_BAR_PILL_ORDER = "top_bar_pill_order"
        private const val KEY_LOCAL_SYNC_URI = "local_sync_folder_uri"
        private const val KEY_LOCAL_SYNC_LABEL = "local_sync_folder_label"
        private const val KEY_LIVE_SYNC_FILE_URI = "live_sync_file_uri"
        private const val KEY_LIVE_SYNC_FILE_LABEL = "live_sync_file_label"
        private const val KEY_GDRIVE_CONNECTED = "gdrive_connected"
        private const val KEY_GDRIVE_AUTO_SYNC = "gdrive_auto_sync"
        private const val KEY_LAST_LOCAL_SYNC_MS = "last_local_sync_ms"
        private const val KEY_LAST_DRIVE_SYNC_MS = "last_drive_sync_ms"
        private const val KEY_LAST_DRIVE_BACKUP_MS = "last_drive_backup_ms"
        private const val KEY_STOP_NOTE_ON_SCREEN_OFF = "stop_note_on_screen_off"
        private const val KEY_OBSIDIAN_PROJECT_LINKS = "obsidian_project_links_enabled"
    }
}
