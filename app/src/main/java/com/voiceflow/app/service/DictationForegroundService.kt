package com.voiceflow.app.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.voiceflow.app.R
import com.voiceflow.app.VoiceFlowApp
import com.voiceflow.app.audio.PcmAudioRecorder
import com.voiceflow.app.data.ApiProviderType
import com.voiceflow.app.data.ObsidianProjectLinkFormatter
import com.voiceflow.app.data.OfflineMacroExpander
import com.voiceflow.app.data.RefinementStyle
import com.voiceflow.app.data.TranscriptionMode
import com.voiceflow.app.data.UsageCallType
import com.voiceflow.app.live.TranscriptionEngine
import com.voiceflow.app.live.TranscriptionEngineFactory
import com.voiceflow.app.live.TranscriptionEngineListener
import com.voiceflow.app.live.TranscriptionRequestConfig
import com.voiceflow.app.provider.ArticleTextExtractor
import com.voiceflow.app.provider.PhraseRewriteService
import com.voiceflow.app.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Short-lived foreground service (`microphone|shortService`) that runs ONLY while
 * actively capturing microphone audio or applying a short rewrite.
 *
 * Pre-flight permission & API-key validation happens BEFORE `startForegroundService()`
 * so `ForegroundServiceDidNotStartInTimeException` can never occur.
 */
class DictationForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val recorder = PcmAudioRecorder()

    @Volatile
    private var activeEngine: TranscriptionEngine? = null

    @Volatile
    private var activeConfig: TranscriptionRequestConfig? = null

    @Volatile
    private var activeStyle: RefinementStyle = RefinementStyle.NONE

    @Volatile
    private var activeForNotes: Boolean = false

    private var latestInterim: String = ""
    private var latestFinal: String = ""
    private var latestAmplitude: Float = 0f
    private var sessionAudioBytes: Long = 0L
    private var sessionNonZeroChunks: Int = 0
    private var sessionMaxPeak: Int = 0
    private var sessionMicSilenced: Boolean = false
    private var handshakeTimeoutJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        runningInstance = this
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        runningInstance = this
        when (intent?.action) {
            ACTION_START_DICTATION -> {
                val styleName = intent.getStringExtra(EXTRA_STYLE) ?: RefinementStyle.NONE.name
                val style = runCatching { RefinementStyle.valueOf(styleName) }.getOrDefault(RefinementStyle.NONE)
                val forNotes = intent.getBooleanExtra(EXTRA_FOR_NOTES, false)
                startDictation(style, forNotes)
            }
            ACTION_STOP_AND_INSERT -> {
                val overrideName = intent.getStringExtra(EXTRA_STYLE)
                val overrideStyle = overrideName?.let { name ->
                    runCatching { RefinementStyle.valueOf(name) }.getOrNull()
                }
                stopAndInsert(overrideStyle)
            }
            ACTION_CANCEL -> cancelDictation()
            ACTION_REWRITE_EXISTING -> {
                val text = intent.getStringExtra(EXTRA_EXISTING_TEXT).orEmpty()
                val styleName = intent.getStringExtra(EXTRA_STYLE) ?: RefinementStyle.POLISH.name
                val style = runCatching { RefinementStyle.valueOf(styleName) }.getOrDefault(RefinementStyle.POLISH)
                rewriteExistingText(text, style)
            }
            ACTION_SUMMARIZE_TEXT -> {
                val text = intent.getStringExtra(EXTRA_EXISTING_TEXT).orEmpty()
                val sourceLabel = intent.getStringExtra(EXTRA_SOURCE_LABEL).orEmpty().ifBlank { "Text" }
                val pageUrl = intent.getStringExtra(EXTRA_PAGE_URL)
                summarizeTextInternal(text, sourceLabel, pageUrl)
            }
            else -> {
                // Defensive: satisfy foreground contract if started unexpectedly via startForegroundService
                promoteToForeground("VoiceFlow", isMicActive = false)
                stopSelfSafely()
            }
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int) {
        stopCurrentCaptureOnly()
        DictationBus.showFeedback("Session timed out", isError = true)
        stopSelfSafely()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        onTimeout(startId)
    }

    private fun startDictation(style: RefinementStyle, forNotes: Boolean = false) {
        val hasMic = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        // Always satisfy startForeground() first when invoked via startForegroundService()
        val promoted = promoteToForeground(
            title = if (style == RefinementStyle.NONE) "VoiceFlow is listening..." else "Listening (${style.label})...",
            isMicActive = hasMic
        )
        if (!promoted) {
            DictationBus.showFeedback("Android blocked mic service — open VoiceFlow once & allow background", isError = true)
            stopSelfSafely()
            return
        }

        if (!hasMic) {
            DictationBus.showFeedback("Grant Microphone permission in VoiceFlow", isError = true)
            stopSelfSafely()
            return
        }

        val app = VoiceFlowApp.instance
        val cfg = app.settings.current
        val provider = cfg.activeVoiceProvider()
        val isLocalVoice = provider?.type == ApiProviderType.LOCAL_ON_DEVICE
        val apiKey = provider?.let { app.keyStore.getApiKey(it.id) }.orEmpty()

        if (provider == null || cfg.activeVoiceModelId.isBlank() || (!isLocalVoice && apiKey.isBlank())) {
            DictationBus.showFeedback("Add API key & voice model in VoiceFlow", isError = true)
            stopSelfSafely()
            return
        }
        if (isLocalVoice && !app.localModels.isDownloaded(cfg.activeVoiceModelId)) {
            DictationBus.showFeedback("Download your local voice model in Models tab first", isError = true)
            stopSelfSafely()
            return
        }

        stopCurrentCaptureOnly()
        DictationBus.clearUndoWindow()
        activeStyle = style
        activeForNotes = forNotes
        latestInterim = ""
        latestFinal = ""
        latestAmplitude = 0f
        sessionAudioBytes = 0L
        sessionNonZeroChunks = 0
        sessionMaxPeak = 0
        sessionMicSilenced = false
        DictationBus.micReceivingSignal = false
        DictationBus.micSilenced = false

        DictationBus.emitBoxCommand(LiveBoxCommand.CaptureBaseline)

        val requestConfig = TranscriptionRequestConfig(
            provider = provider,
            apiKey = apiKey,
            modelId = cfg.activeVoiceModelId,
            discoveredModel = cfg.activeVoiceModel(),
            mode = cfg.transcriptionMode,
            customVocabulary = cfg.customVocabulary,
            languageCodes = cfg.languageCodes,
            thinkingEffort = cfg.voiceThinkingEffort
        )
        activeConfig = requestConfig
        val engine = TranscriptionEngineFactory.create(app.httpClient, requestConfig)
        activeEngine = engine

        DictationBus.updateState(DictationState.Connecting(style))

        handshakeTimeoutJob = serviceScope.launch {
            delay(HANDSHAKE_TIMEOUT_MS)
            if (engine === activeEngine && DictationBus.state.value is DictationState.Connecting) {
                stopCurrentCaptureOnly()
                DictationBus.showFeedback(
                    "Model '${requestConfig.modelId}' didn't respond (10s) — check internet or API key",
                    isError = true
                )
                stopSelfSafely()
            }
        }

        engine.start(object : TranscriptionEngineListener {
            private fun isCurrentLiveSession(): Boolean {
                val st = DictationBus.state.value
                return engine === activeEngine &&
                    (st is DictationState.Connecting || st is DictationState.Listening)
            }

            override fun onReady() {
                if (!isCurrentLiveSession()) return
                handshakeTimeoutJob?.cancel()
                handshakeTimeoutJob = null
                emitListeningState(engine.supportsLiveInterim)
            }

            override fun onInterimTranscript(text: String) {
                if (!isCurrentLiveSession()) return
                handshakeTimeoutJob?.cancel()
                handshakeTimeoutJob = null
                latestInterim = text
                DictationBus.emitBoxCommand(LiveBoxCommand.UpdateLiveText(text))
                emitListeningState(engine.supportsLiveInterim)
            }

            override fun onFinalTranscriptUpdated(text: String) {
                if (!isCurrentLiveSession()) return
                handshakeTimeoutJob?.cancel()
                handshakeTimeoutJob = null
                latestFinal = text
                latestInterim = ""
                if (text.isNotBlank()) {
                    DictationBus.emitBoxCommand(LiveBoxCommand.UpdateLiveText(text))
                }
                emitListeningState(engine.supportsLiveInterim)
            }

            override fun onError(message: String) {
                serviceScope.launch {
                    if (engine !== activeEngine) return@launch
                    handshakeTimeoutJob?.cancel()
                    handshakeTimeoutJob = null
                    activeEngine = null
                    activeConfig = null
                    recorder.stop()
                    DictationBus.showFeedback(message, isError = true)
                    stopSelfSafely()
                }
            }
        })

        recorder.start(
            scope = serviceScope,
            onChunk = { bytes, len, amp, peak ->
                if (engine !== activeEngine) return@start
                latestAmplitude = amp
                DictationBus.liveAmplitude = amp
                sessionAudioBytes += len.toLong()
                if (peak > 0) {
                    sessionNonZeroChunks++
                    DictationBus.micReceivingSignal = true
                    if (peak > sessionMaxPeak) {
                        sessionMaxPeak = peak
                    }
                }
                engine.sendAudioPcm16k(bytes, len)
            },
            onError = { err ->
                serviceScope.launch {
                    if (engine !== activeEngine) return@launch
                    handshakeTimeoutJob?.cancel()
                    handshakeTimeoutJob = null
                    activeEngine = null
                    activeConfig = null
                    engine.cancel()
                    DictationBus.showFeedback(err, isError = true)
                    stopSelfSafely()
                }
            },
            onMicSilenced = { silenced ->
                if (engine !== activeEngine) return@start
                sessionMicSilenced = silenced
                DictationBus.micSilenced = silenced
                if (DictationBus.state.value is DictationState.Listening) {
                    emitListeningState(engine.supportsLiveInterim)
                }
            }
        )
    }

    private fun emitListeningState(supportsLiveInterim: Boolean) {
        DictationBus.updateState(
            DictationState.Listening(
                style = activeStyle,
                interimText = latestInterim,
                finalText = latestFinal,
                amplitude = latestAmplitude,
                supportsLiveInterim = supportsLiveInterim,
                streamingDirectlyInBox = DictationBus.lastLiveDirectSucceeded,
                micSilenced = sessionMicSilenced
            )
        )
    }

    private fun stopAndInsert(overrideStyle: RefinementStyle? = null) {
        handshakeTimeoutJob?.cancel()
        handshakeTimeoutJob = null
        val engine = activeEngine
        val requestConfig = activeConfig
        if (engine == null || requestConfig == null) {
            if (DictationBus.isSessionActive()) {
                DictationBus.updateState(DictationState.Idle)
            }
            stopSelfSafely()
            return
        }

        // Snapshot audio diagnostics BEFORE stopping the recorder
        val capturedNonZeroChunks = sessionNonZeroChunks
        val capturedMaxPeak = sessionMaxPeak

        // Clear activeEngine BEFORE awaiting so stale OkHttp callbacks can never flip state back to Listening
        activeEngine = null
        activeConfig = null

        if (overrideStyle != null && overrideStyle != RefinementStyle.NONE) {
            activeStyle = overrideStyle
        }
        val isNoteSession = activeForNotes
        val style = activeStyle
        val app = VoiceFlowApp.instance
        val cfg = app.settings.current
        // latestInterim already contains the full live display (final + current interim); fall back to latestFinal
        val liveBestText = latestInterim.trim().ifBlank { latestFinal.trim() }
        val hasLiveWords = liveBestText.isNotBlank()
        val needsRewrite = shouldPostRewrite(
            style = style,
            mode = requestConfig.mode,
            autoPhraseCleanup = cfg.autoCorrectNonSmartPhrases
        )

        // FAST PATH: Live streaming dictation with no post-rewrite -> STOP INSTANTLY (0ms delay, no checkmark!)
        if (engine.supportsLiveInterim && !needsRewrite && hasLiveWords) {
            val capturedAudioSec = sessionAudioBytes / 32_000.0
            val capturedUsage = engine.lastReportedUsage
            recorder.stop()
            engine.cancel()
            app.usageStats.recordCall(
                callType = UsageCallType.DICTATION,
                modelId = requestConfig.modelId,
                inputTokens = capturedUsage?.inputTokens ?: 0L,
                outputTokens = capturedUsage?.outputTokens ?: 0L,
                audioSeconds = capturedAudioSec,
                usdToInrRate = cfg.usdToInrRate
            )
            val macroExpanded = OfflineMacroExpander.expand(liveBestText, app.snippets.snippets.value)
            val expandedText = if (activeForNotes && cfg.obsidianProjectLinksEnabled) {
                ObsidianProjectLinkFormatter.formatNote(macroExpanded)
            } else {
                macroExpanded
            }
            app.history.record(
                text = expandedText,
                style = style,
                wasRewrite = false,
                originalText = null
            )
            // Emit CommitFinalText BEFORE transitioning to Idle so collectors save the text first
            DictationBus.emitBoxCommand(
                LiveBoxCommand.CommitFinalText(
                    text = expandedText,
                    replaceWholeField = false,
                    wasRewrite = false,
                    originalBeforeRewrite = null
                )
            )
            DictationBus.updateState(DictationState.Idle)
            stopSelfSafely()
            return
        }

        recorder.stop()

        val statusLabel = when {
            style != RefinementStyle.NONE -> "Applying ${style.label}..."
            requestConfig.usesNativeSmartMode || engine.supportsLiveInterim -> "Finishing..."
            else -> "Transcribing..."
        }
        DictationBus.updateState(DictationState.Processing(style, statusLabel))

        val capturedAudioSec = sessionAudioBytes / 32_000.0
        serviceScope.launch {
            try {
                val rawTranscript = if (engine.supportsLiveInterim && hasLiveWords) {
                    // Already have live words for a tone rewrite -> close WS immediately (0ms wait!)
                    engine.cancel()
                    liveBestText
                } else {
                    val waitBudgetMs = if (engine.supportsLiveInterim) 2200L else 3500L
                    engine.finishAndAwaitFinal(timeoutMs = waitBudgetMs)
                        .trim()
                        .ifBlank { liveBestText }
                }

                if (rawTranscript.isBlank()) {
                    DictationBus.emitBoxCommand(LiveBoxCommand.RevertBaseline)
                    when {
                        capturedNonZeroChunks == 0 ->
                            DictationBus.showFeedback(
                                "Mic received 0 audio — check mic permission or Bluetooth",
                                isError = true
                            )
                        capturedMaxPeak < 180 ->
                            DictationBus.showFeedback(
                                "No speech heard (mic active, very quiet)",
                                isError = false,
                                durationMs = 2800L
                            )
                        else ->
                            DictationBus.showFeedback(
                                "Mic heard voice, but ${requestConfig.modelId} returned no text",
                                isError = true
                            )
                    }
                    stopSelfSafely()
                    return@launch
                }

                val voiceUsage = engine.lastReportedUsage
                app.usageStats.recordCall(
                    callType = UsageCallType.DICTATION,
                    modelId = requestConfig.modelId,
                    inputTokens = voiceUsage?.inputTokens ?: 0L,
                    outputTokens = voiceUsage?.outputTokens ?: 0L,
                    audioSeconds = capturedAudioSec,
                    usdToInrRate = cfg.usdToInrRate
                )

                var rewriteFailureMsg: String? = null
                val finalOutput = if (needsRewrite) {
                    val rewriteProvider = cfg.activeRewriteProvider()
                    val isLocalRewrite = rewriteProvider?.type == ApiProviderType.LOCAL_ON_DEVICE
                    val rewriteKey = rewriteProvider?.let { app.keyStore.getApiKey(it.id) }.orEmpty()
                    val rewriteModel = cfg.activeRewriteModelId

                    val rewriteReady = rewriteProvider != null && rewriteModel.isNotBlank() &&
                        (if (isLocalRewrite) app.localModels.isDownloaded(rewriteModel) else rewriteKey.isNotBlank())
                    if (rewriteReady) {
                        val providerNonNull = rewriteProvider!!
                        DictationBus.updateState(
                            DictationState.Processing(
                                style = style,
                                statusLabel = if (style == RefinementStyle.NONE) "Polishing..." else "${style.label}..."
                            )
                        )
                        val rewriter = PhraseRewriteService(app.httpClient)
                        rewriter.rewriteWithUsage(
                            provider = providerNonNull,
                            apiKey = rewriteKey,
                            modelId = rewriteModel,
                            inputText = rawTranscript,
                            style = style,
                            customVocabulary = cfg.customVocabulary,
                            effort = cfg.rewriteThinkingEffort,
                            obsidianProjectLinkMode = isNoteSession && cfg.obsidianProjectLinksEnabled
                        ).onSuccess { outcome ->
                            app.usageStats.recordCall(
                                callType = UsageCallType.REWRITE,
                                modelId = rewriteModel,
                                inputTokens = outcome.usage.inputTokens,
                                outputTokens = outcome.usage.outputTokens,
                                audioSeconds = 0.0,
                                usdToInrRate = cfg.usdToInrRate
                            )
                        }.onFailure { err ->
                            rewriteFailureMsg = err.message ?: "Rewrite failed"
                        }.getOrNull()?.text?.ifBlank { rawTranscript } ?: rawTranscript
                    } else {
                        rawTranscript
                    }
                } else {
                    rawTranscript
                }

                val didRewrite = style != RefinementStyle.NONE ||
                    (needsRewrite && finalOutput != rawTranscript)
                val macroExpanded = OfflineMacroExpander.expand(finalOutput, app.snippets.snippets.value)
                val expandedFinal = if (isNoteSession && cfg.obsidianProjectLinksEnabled) {
                    ObsidianProjectLinkFormatter.formatNote(macroExpanded)
                } else {
                    macroExpanded
                }
                app.history.record(
                    text = expandedFinal,
                    style = style,
                    wasRewrite = didRewrite,
                    originalText = if (didRewrite) rawTranscript else null
                )

                DictationBus.emitBoxCommand(
                    LiveBoxCommand.CommitFinalText(
                        text = expandedFinal,
                        replaceWholeField = false,
                        wasRewrite = didRewrite,
                        originalBeforeRewrite = if (didRewrite) rawTranscript else null
                    )
                )
                if (rewriteFailureMsg != null) {
                    DictationBus.showFeedback(
                        "Saved raw text (rewrite error: $rewriteFailureMsg)",
                        isError = true,
                        durationMs = 3500L
                    )
                } else {
                    DictationBus.updateState(DictationState.Idle)
                }
            } catch (e: Exception) {
                DictationBus.showFeedback(e.message ?: "Dictation failed", isError = true)
            } finally {
                stopSelfSafely()
            }
        }
    }

    private fun rewriteExistingText(existingText: String, style: RefinementStyle) {
        // Always satisfy startForeground() first using SHORT_SERVICE on API 34+ (never type 0!)
        promoteToForeground(title = "Refining text (${style.label})...", isMicActive = false)

        val trimmed = existingText.trim()
        if (trimmed.isEmpty()) {
            startDictation(style)
            return
        }

        val app = VoiceFlowApp.instance
        val cfg = app.settings.current
        val rewriteProvider = cfg.activeRewriteProvider()
        val isLocalRewrite = rewriteProvider?.type == ApiProviderType.LOCAL_ON_DEVICE
        val rewriteKey = rewriteProvider?.let { app.keyStore.getApiKey(it.id) }.orEmpty()
        val rewriteModel = cfg.activeRewriteModelId

        if (rewriteProvider == null || rewriteModel.isBlank() || (!isLocalRewrite && rewriteKey.isBlank())) {
            DictationBus.showFeedback("Configure a rewrite model in VoiceFlow", isError = true)
            stopSelfSafely()
            return
        }
        if (isLocalRewrite && !app.localModels.isDownloaded(rewriteModel)) {
            DictationBus.showFeedback("Download your local rewrite model in Models tab first", isError = true)
            stopSelfSafely()
            return
        }

        DictationBus.emitBoxCommand(LiveBoxCommand.CaptureBaseline)
        DictationBus.updateState(DictationState.Processing(style, "${style.label}..."))

        serviceScope.launch {
            try {
                val rewriter = PhraseRewriteService(app.httpClient)
                val result = rewriter.rewriteWithUsage(
                    provider = rewriteProvider,
                    apiKey = rewriteKey,
                    modelId = rewriteModel,
                    inputText = trimmed,
                    style = style,
                    customVocabulary = cfg.customVocabulary,
                    effort = cfg.rewriteThinkingEffort
                )
                result.onSuccess { outcome ->
                    app.usageStats.recordCall(
                        callType = UsageCallType.REWRITE,
                        modelId = rewriteModel,
                        inputTokens = outcome.usage.inputTokens,
                        outputTokens = outcome.usage.outputTokens,
                        audioSeconds = 0.0,
                        usdToInrRate = cfg.usdToInrRate
                    )
                    val rewritten = outcome.text
                    if (rewritten.isNotBlank()) {
                        app.history.record(
                            text = rewritten,
                            style = style,
                            wasRewrite = true,
                            originalText = trimmed
                        )
                        DictationBus.emitBoxCommand(
                            LiveBoxCommand.CommitFinalText(
                                text = rewritten,
                                replaceWholeField = true,
                                wasRewrite = true,
                                originalBeforeRewrite = trimmed
                            )
                        )
                    } else {
                        DictationBus.showFeedback("Empty rewrite returned", isError = true)
                    }
                }.onFailure { err ->
                    DictationBus.showFeedback(err.message ?: "Rewrite failed", isError = true)
                }
            } finally {
                stopSelfSafely()
            }
        }
    }

    private fun summarizeTextInternal(rawText: String, sourceLabel: String, pageUrl: String? = null) {
        promoteToForeground(title = "Summarizing ($sourceLabel)...", isMicActive = false)
        val fallbackTrimmed = rawText.trim().take(ArticleTextExtractor.MAX_ARTICLE_CHARS)
        val cleanUrl = pageUrl?.trim()?.takeIf { it.isNotEmpty() }
        if (fallbackTrimmed.isEmpty() && cleanUrl == null) {
            DictationBus.emitSummaryEvent(SummaryEvent.Error("No readable text found to summarize."))
            stopSelfSafely()
            return
        }

        val app = VoiceFlowApp.instance
        val cfg = app.settings.current
        val rewriteProvider = cfg.activeRewriteProvider()
        val isLocalRewrite = rewriteProvider?.type == ApiProviderType.LOCAL_ON_DEVICE
        val rewriteKey = rewriteProvider?.let { app.keyStore.getApiKey(it.id) }.orEmpty()
        val rewriteModel = cfg.activeRewriteModelId

        if (rewriteProvider == null || rewriteModel.isBlank() || (!isLocalRewrite && rewriteKey.isBlank())) {
            DictationBus.emitSummaryEvent(SummaryEvent.Error("Configure a rewrite model & API key (or download a local model) in VoiceFlow Models."))
            stopSelfSafely()
            return
        }
        if (isLocalRewrite && !app.localModels.isDownloaded(rewriteModel)) {
            DictationBus.emitSummaryEvent(SummaryEvent.Error("Download your local rewrite model in VoiceFlow Models first."))
            stopSelfSafely()
            return
        }

        DictationBus.emitSummaryEvent(SummaryEvent.Loading(sourceLabel))
        DictationBus.updateState(DictationState.Processing(RefinementStyle.SUMMARIZE, "Summarizing..."))

        serviceScope.launch {
            try {
                // Layer 1: Direct HTTPS full-article fetch (captures everything scrolled below the fold!)
                val fetchedArticle = if (cleanUrl != null) {
                    ArticleTextExtractor.fetchArticleText(cleanUrl)
                } else {
                    null
                }
                val maxChars = if (isLocalRewrite) 3_200 else ArticleTextExtractor.MAX_ARTICLE_CHARS
                val resolvedText = (fetchedArticle ?: fallbackTrimmed).trim().take(maxChars)
                val effectiveLabel = if (!fetchedArticle.isNullOrBlank()) "Full Article" else sourceLabel

                if (resolvedText.isEmpty()) {
                    DictationBus.emitSummaryEvent(SummaryEvent.Error("Could not read article text from this page."))
                    DictationBus.updateState(DictationState.Idle)
                    return@launch
                }

                val rewriter = PhraseRewriteService(app.httpClient)
                val result = rewriter.rewriteWithUsage(
                    provider = rewriteProvider,
                    apiKey = rewriteKey,
                    modelId = rewriteModel,
                    inputText = resolvedText,
                    style = RefinementStyle.SUMMARIZE,
                    customVocabulary = cfg.customVocabulary,
                    effort = cfg.rewriteThinkingEffort
                )
                result.onSuccess { outcome ->
                    app.usageStats.recordCall(
                        callType = UsageCallType.REWRITE,
                        modelId = rewriteModel,
                        inputTokens = outcome.usage.inputTokens,
                        outputTokens = outcome.usage.outputTokens,
                        audioSeconds = 0.0,
                        usdToInrRate = cfg.usdToInrRate
                    )
                    val summary = outcome.text.trim()
                    if (summary.isNotEmpty()) {
                        DictationBus.emitSummaryEvent(SummaryEvent.Result(summary, effectiveLabel))
                    } else {
                        DictationBus.emitSummaryEvent(SummaryEvent.Error("Empty summary returned."))
                    }
                    DictationBus.updateState(DictationState.Idle)
                }.onFailure { err ->
                    DictationBus.emitSummaryEvent(SummaryEvent.Error(err.message ?: "Summary failed"))
                    DictationBus.updateState(DictationState.Idle)
                }
            } finally {
                stopSelfSafely()
            }
        }
    }

    private fun cancelDictation() {
        stopCurrentCaptureOnly()
        DictationBus.emitBoxCommand(LiveBoxCommand.RevertBaseline)
        DictationBus.updateState(DictationState.Idle)
        stopSelfSafely()
    }

    private fun stopCurrentCaptureOnly() {
        handshakeTimeoutJob?.cancel()
        handshakeTimeoutJob = null
        sessionNonZeroChunks = 0
        sessionMaxPeak = 0
        sessionMicSilenced = false
        activeForNotes = false
        recorder.stop()
        val eng = activeEngine
        activeEngine = null
        activeConfig = null
        eng?.cancel()
    }

    private fun promoteToForeground(title: String, isMicActive: Boolean): Boolean {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText("Tap mic to finish")
            .setSmallIcon(R.drawable.ic_voiceflow_sparkle)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openIntent)
            .build()

        val serviceType = when {
            isMicActive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ->
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            !isMicActive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE ->
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE
            else -> 0
        }
        val primary = runCatching {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, serviceType)
        }
        if (primary.isSuccess) return true

        val err = primary.exceptionOrNull()
        if (err is SecurityException &&
            isMicActive &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        ) {
            val fallback = runCatching {
                ServiceCompat.startForeground(
                    this,
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE
                )
            }
            if (fallback.isSuccess) return true
        }
        return false
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                "VoiceFlow Dictation",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Active while VoiceFlow streams audio or refines text"
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun stopSelfSafely() {
        runCatching {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
        stopSelf()
    }

    override fun onDestroy() {
        if (runningInstance === this) {
            runningInstance = null
        }
        stopCurrentCaptureOnly()
        if (DictationBus.isSessionActive()) {
            DictationBus.updateState(DictationState.Idle)
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        @Volatile
        private var runningInstance: DictationForegroundService? = null

        private const val CHANNEL_ID = "voiceflow_dictation_channel"
        private const val NOTIFICATION_ID = 4102
        private const val HANDSHAKE_TIMEOUT_MS = 10_000L

        internal fun shouldPostRewrite(
            style: RefinementStyle,
            mode: TranscriptionMode,
            autoPhraseCleanup: Boolean
        ): Boolean = style != RefinementStyle.NONE ||
            (mode == TranscriptionMode.SMART && autoPhraseCleanup)

        const val ACTION_START_DICTATION = "com.voiceflow.app.action.START_DICTATION"
        const val ACTION_STOP_AND_INSERT = "com.voiceflow.app.action.STOP_AND_INSERT"
        const val ACTION_CANCEL = "com.voiceflow.app.action.CANCEL"
        const val ACTION_REWRITE_EXISTING = "com.voiceflow.app.action.REWRITE_EXISTING"
        const val ACTION_SUMMARIZE_TEXT = "com.voiceflow.app.action.SUMMARIZE_TEXT"

        const val EXTRA_STYLE = "extra_style"
        const val EXTRA_FOR_NOTES = "extra_for_notes"
        const val EXTRA_EXISTING_TEXT = "extra_existing_text"
        const val EXTRA_SOURCE_LABEL = "extra_source_label"
        const val EXTRA_PAGE_URL = "extra_page_url"

        /**
         * Validates mic permission & API config BEFORE calling `startForegroundService()`
         * to prevent `ForegroundServiceDidNotStartInTimeException` crashes on unconfigured devices.
         * Returns `true` if the capture service was dispatched, `false` if pre-flight or start failed.
         */
        fun startDictation(
            context: Context,
            style: RefinementStyle = RefinementStyle.NONE,
            forNotes: Boolean = false
        ): Boolean {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                DictationBus.showFeedback("Grant Microphone permission in VoiceFlow", isError = true)
                return false
            }
            val app = VoiceFlowApp.instance
            val cfg = app.settings.current
            val provider = cfg.activeVoiceProvider()
            val isLocalVoice = provider?.type == ApiProviderType.LOCAL_ON_DEVICE
            val apiKey = provider?.let { app.keyStore.getApiKey(it.id) }.orEmpty()
            if (provider == null || cfg.activeVoiceModelId.isBlank() || (!isLocalVoice && apiKey.isBlank())) {
                DictationBus.showFeedback("Add API key & voice model in VoiceFlow", isError = true)
                return false
            }
            if (isLocalVoice && !app.localModels.isDownloaded(cfg.activeVoiceModelId)) {
                DictationBus.showFeedback("Download your local voice model in Models tab first", isError = true)
                return false
            }

            val intent = Intent(context, DictationForegroundService::class.java).apply {
                action = ACTION_START_DICTATION
                putExtra(EXTRA_STYLE, style.name)
                if (forNotes) putExtra(EXTRA_FOR_NOTES, true)
            }
            val fgResult = runCatching { ContextCompat.startForegroundService(context, intent) }
            if (fgResult.isSuccess) return true

            val fallbackResult = runCatching { context.startService(intent) }
            if (fallbackResult.isSuccess) return true

            val err = fallbackResult.exceptionOrNull() ?: fgResult.exceptionOrNull()
            val errType = err?.javaClass?.simpleName ?: "UnknownError"
            DictationBus.showFeedback(
                "Mic service blocked ($errType) — disable battery restriction for VoiceFlow",
                isError = true
            )
            return false
        }

        fun stopAndInsert(context: Context, overrideStyle: RefinementStyle? = null) {
            // Fast in-process Main-thread dispatch (0ms AMS binder lag)
            val instance = runningInstance
            if (instance != null && Looper.myLooper() == Looper.getMainLooper()) {
                instance.stopAndInsert(overrideStyle)
                return
            }
            val intent = Intent(context, DictationForegroundService::class.java).apply {
                action = ACTION_STOP_AND_INSERT
                if (overrideStyle != null) {
                    putExtra(EXTRA_STYLE, overrideStyle.name)
                }
            }
            runCatching { context.startService(intent) }
        }

        fun cancel(context: Context) {
            if (!DictationBus.isSessionActive()) return
            val instance = runningInstance
            if (instance != null && Looper.myLooper() == Looper.getMainLooper()) {
                instance.cancelDictation()
                return
            }
            val intent = Intent(context, DictationForegroundService::class.java).apply {
                action = ACTION_CANCEL
            }
            runCatching { context.startService(intent) }
        }

        fun rewriteExisting(context: Context, text: String, style: RefinementStyle) {
            if (text.trim().isEmpty()) {
                startDictation(context, style)
                return
            }
            val app = VoiceFlowApp.instance
            val cfg = app.settings.current
            val provider = cfg.activeRewriteProvider()
            val isLocalRewrite = provider?.type == ApiProviderType.LOCAL_ON_DEVICE
            val apiKey = provider?.let { app.keyStore.getApiKey(it.id) }.orEmpty()
            if (provider == null || cfg.activeRewriteModelId.isBlank() || (!isLocalRewrite && apiKey.isBlank())) {
                DictationBus.showFeedback("Configure a rewrite model in VoiceFlow", isError = true)
                return
            }
            if (isLocalRewrite && !app.localModels.isDownloaded(cfg.activeRewriteModelId)) {
                DictationBus.showFeedback("Download your local rewrite model in Models tab first", isError = true)
                return
            }

            val intent = Intent(context, DictationForegroundService::class.java).apply {
                action = ACTION_REWRITE_EXISTING
                putExtra(EXTRA_EXISTING_TEXT, text)
                putExtra(EXTRA_STYLE, style.name)
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
                .onFailure { DictationBus.showFeedback("Could not start rewrite service", isError = true) }
        }

        fun summarizeText(context: Context, text: String, sourceLabel: String, pageUrl: String? = null) {
            val trimmed = text.trim()
            val cleanUrl = pageUrl?.trim()?.takeIf { it.isNotEmpty() }
            if (trimmed.isEmpty() && cleanUrl == null) {
                DictationBus.emitSummaryEvent(SummaryEvent.Error("No readable text found to summarize."))
                return
            }
            val intent = Intent(context, DictationForegroundService::class.java).apply {
                action = ACTION_SUMMARIZE_TEXT
                putExtra(EXTRA_EXISTING_TEXT, trimmed.take(ArticleTextExtractor.MAX_ARTICLE_CHARS))
                putExtra(EXTRA_SOURCE_LABEL, sourceLabel)
                if (cleanUrl != null) {
                    putExtra(EXTRA_PAGE_URL, cleanUrl)
                }
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
                .onFailure { DictationBus.emitSummaryEvent(SummaryEvent.Error("Could not start summary service")) }
        }
    }
}
