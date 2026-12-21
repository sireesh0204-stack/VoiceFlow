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
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.voiceflow.app.VoiceFlowApp
import com.voiceflow.app.audio.PcmAudioRecorder
import com.voiceflow.app.data.RefinementStyle
import com.voiceflow.app.live.TranscriptionEngine
import com.voiceflow.app.live.TranscriptionEngineFactory
import com.voiceflow.app.live.TranscriptionEngineListener
import com.voiceflow.app.live.TranscriptionRequestConfig
import com.voiceflow.app.provider.PhraseRewriteService
import com.voiceflow.app.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Short-lived microphone foreground service that streams 16 kHz PCM audio,
 * pipes live words straight into the active chat/search box as you speak,
 * finalizes cleanly on stop, and guarantees feedback auto-dismissal via DictationBus.
 */
class DictationForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val recorder = PcmAudioRecorder()

    private var activeEngine: TranscriptionEngine? = null
    private var activeConfig: TranscriptionRequestConfig? = null
    private var activeStyle: RefinementStyle = RefinementStyle.NONE
    private var latestInterim: String = ""
    private var latestFinal: String = ""
    private var latestAmplitude: Float = 0f

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_DICTATION -> {
                val styleName = intent.getStringExtra(EXTRA_STYLE) ?: RefinementStyle.NONE.name
                val style = runCatching { RefinementStyle.valueOf(styleName) }.getOrDefault(RefinementStyle.NONE)
                startDictation(style)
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
        }
        return START_NOT_STICKY
    }

    private fun startDictation(style: RefinementStyle) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            DictationBus.showFeedback("Grant Microphone permission in VoiceFlow", isError = true)
            stopSelfSafely()
            return
        }

        val app = VoiceFlowApp.instance
        val cfg = app.settings.current
        val provider = cfg.activeVoiceProvider()
        val apiKey = provider?.let { app.keyStore.getApiKey(it.id) }.orEmpty()

        if (provider == null || apiKey.isBlank() || cfg.activeVoiceModelId.isBlank()) {
            DictationBus.showFeedback("Add API key & voice model in VoiceFlow", isError = true)
            stopSelfSafely()
            return
        }

        stopCurrentCaptureOnly()
        activeStyle = style
        latestInterim = ""
        latestFinal = ""
        latestAmplitude = 0f

        // Snapshot whatever is already in the chat/search box so live words stream directly at cursor
        DictationBus.emitBoxCommand(LiveBoxCommand.CaptureBaseline)

        promoteToForeground(
            title = if (style == RefinementStyle.NONE) "VoiceFlow is listening..." else "Listening (${style.label})...",
            isMicActive = true
        )

        val requestConfig = TranscriptionRequestConfig(
            provider = provider,
            apiKey = apiKey,
            modelId = cfg.activeVoiceModelId,
            discoveredModel = cfg.activeVoiceModel(),
            mode = cfg.transcriptionMode,
            customVocabulary = cfg.customVocabulary,
            languageCodes = cfg.languageCodes
        )
        activeConfig = requestConfig
        val engine = TranscriptionEngineFactory.create(app.httpClient, requestConfig)
        activeEngine = engine

        DictationBus.updateState(DictationState.Connecting(style))

        engine.start(object : TranscriptionEngineListener {
            override fun onReady() {
                emitListeningState(engine.supportsLiveInterim)
            }

            override fun onInterimTranscript(text: String) {
                latestInterim = text
                // Stream spoken words LIVE right into the target chat/search box!
                DictationBus.emitBoxCommand(LiveBoxCommand.UpdateLiveText(text))
                emitListeningState(engine.supportsLiveInterim)
            }

            override fun onFinalTranscriptUpdated(text: String) {
                latestFinal = text
                latestInterim = ""
                if (text.isNotBlank()) {
                    DictationBus.emitBoxCommand(LiveBoxCommand.UpdateLiveText(text))
                }
                emitListeningState(engine.supportsLiveInterim)
            }

            override fun onError(message: String) {
                serviceScope.launch {
                    recorder.stop()
                    DictationBus.showFeedback(message, isError = true)
                    stopSelfSafely()
                }
            }
        })

        recorder.start(
            scope = serviceScope,
            onChunk = { bytes, len, amp ->
                latestAmplitude = amp
                engine.sendAudioPcm16k(bytes, len)
                if (DictationBus.state.value is DictationState.Listening) {
                    emitListeningState(engine.supportsLiveInterim)
                }
            },
            onError = { err ->
                serviceScope.launch {
                    engine.cancel()
                    DictationBus.showFeedback(err, isError = true)
                    stopSelfSafely()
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
                streamingDirectlyInBox = DictationBus.lastLiveDirectSucceeded
            )
        )
    }

    private fun stopAndInsert(overrideStyle: RefinementStyle? = null) {
        val engine = activeEngine
        val requestConfig = activeConfig
        if (engine == null || requestConfig == null) {
            DictationBus.updateState(DictationState.Idle)
            stopSelfSafely()
            return
        }

        recorder.stop()
        if (overrideStyle != null && overrideStyle != RefinementStyle.NONE) {
            activeStyle = overrideStyle
        }
        val style = activeStyle
        val hasLiveWords = latestFinal.isNotBlank() || latestInterim.isNotBlank()
        val statusLabel = when {
            style != RefinementStyle.NONE -> "Applying ${style.label}..."
            requestConfig.usesNativeSmartMode -> "Finishing..."
            else -> "Transcribing..."
        }
        DictationBus.updateState(DictationState.Processing(style, statusLabel))

        serviceScope.launch {
            try {
                // Fast finalize: cap wait to 1.2s when we already have live words, 3.5s for REST engines
                val waitBudgetMs = if (engine.supportsLiveInterim && hasLiveWords) 1200L else 3500L
                val rawTranscript = engine.finishAndAwaitFinal(timeoutMs = waitBudgetMs)
                    .trim()
                    .ifBlank { latestFinal.trim().ifBlank { latestInterim.trim() } }

                activeEngine = null
                activeConfig = null

                if (rawTranscript.isBlank()) {
                    DictationBus.emitBoxCommand(LiveBoxCommand.RevertBaseline)
                    DictationBus.showFeedback("No speech detected", isError = false, durationMs = 1400L)
                    stopSelfSafely()
                    return@launch
                }

                val app = VoiceFlowApp.instance
                val cfg = app.settings.current
                val needsRewrite = style != RefinementStyle.NONE ||
                    (!requestConfig.usesNativeSmartMode && cfg.autoCorrectNonSmartPhrases)

                val finalOutput = if (needsRewrite) {
                    val rewriteProvider = cfg.activeRewriteProvider()
                    val rewriteKey = rewriteProvider?.let { app.keyStore.getApiKey(it.id) }.orEmpty()
                    val rewriteModel = cfg.activeRewriteModelId

                    if (rewriteProvider != null && rewriteKey.isNotBlank() && rewriteModel.isNotBlank()) {
                        DictationBus.updateState(
                            DictationState.Processing(
                                style = style,
                                statusLabel = if (style == RefinementStyle.NONE) "Polishing..." else "${style.label}..."
                            )
                        )
                        val rewriter = PhraseRewriteService(app.httpClient)
                        rewriter.rewrite(
                            provider = rewriteProvider,
                            apiKey = rewriteKey,
                            modelId = rewriteModel,
                            inputText = rawTranscript,
                            style = style,
                            customVocabulary = cfg.customVocabulary
                        ).getOrElse { rawTranscript }.ifBlank { rawTranscript }
                    } else {
                        rawTranscript
                    }
                } else {
                    rawTranscript
                }

                DictationBus.emitBoxCommand(
                    LiveBoxCommand.CommitFinalText(finalOutput, replaceWholeField = false)
                )
            } catch (e: Exception) {
                DictationBus.showFeedback(e.message ?: "Dictation failed", isError = true)
            } finally {
                stopSelfSafely()
            }
        }
    }

    private fun rewriteExistingText(existingText: String, style: RefinementStyle) {
        val trimmed = existingText.trim()
        if (trimmed.isEmpty()) {
            startDictation(style)
            return
        }

        val app = VoiceFlowApp.instance
        val cfg = app.settings.current
        val rewriteProvider = cfg.activeRewriteProvider()
        val rewriteKey = rewriteProvider?.let { app.keyStore.getApiKey(it.id) }.orEmpty()
        val rewriteModel = cfg.activeRewriteModelId

        if (rewriteProvider == null || rewriteKey.isBlank() || rewriteModel.isBlank()) {
            DictationBus.showFeedback("Configure a rewrite model in VoiceFlow", isError = true)
            stopSelfSafely()
            return
        }

        promoteToForeground(title = "Refining text (${style.label})...", isMicActive = false)
        DictationBus.updateState(DictationState.Processing(style, "${style.label}..."))

        serviceScope.launch {
            try {
                val rewriter = PhraseRewriteService(app.httpClient)
                val result = rewriter.rewrite(
                    provider = rewriteProvider,
                    apiKey = rewriteKey,
                    modelId = rewriteModel,
                    inputText = trimmed,
                    style = style,
                    customVocabulary = cfg.customVocabulary
                )
                result.onSuccess { rewritten ->
                    if (rewritten.isNotBlank()) {
                        DictationBus.emitBoxCommand(
                            LiveBoxCommand.CommitFinalText(rewritten, replaceWholeField = true)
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

    private fun cancelDictation() {
        stopCurrentCaptureOnly()
        DictationBus.emitBoxCommand(LiveBoxCommand.RevertBaseline)
        DictationBus.updateState(DictationState.Idle)
        stopSelfSafely()
    }

    private fun stopCurrentCaptureOnly() {
        recorder.stop()
        activeEngine?.cancel()
        activeEngine = null
        activeConfig = null
    }

    private fun promoteToForeground(title: String, isMicActive: Boolean) {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText("Tap floating stop button when done")
            .setSmallIcon(com.voiceflow.app.R.drawable.ic_voiceflow_sparkle)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openIntent)
            .build()

        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && isMicActive) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, serviceType)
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
        stopCurrentCaptureOnly()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "voiceflow_dictation_channel"
        private const val NOTIFICATION_ID = 4102

        const val ACTION_START_DICTATION = "com.voiceflow.app.action.START_DICTATION"
        const val ACTION_STOP_AND_INSERT = "com.voiceflow.app.action.STOP_AND_INSERT"
        const val ACTION_CANCEL = "com.voiceflow.app.action.CANCEL"
        const val ACTION_REWRITE_EXISTING = "com.voiceflow.app.action.REWRITE_EXISTING"

        const val EXTRA_STYLE = "extra_style"
        const val EXTRA_EXISTING_TEXT = "extra_existing_text"

        fun startDictation(context: Context, style: RefinementStyle = RefinementStyle.NONE) {
            val intent = Intent(context, DictationForegroundService::class.java).apply {
                action = ACTION_START_DICTATION
                putExtra(EXTRA_STYLE, style.name)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stopAndInsert(context: Context, overrideStyle: RefinementStyle? = null) {
            val intent = Intent(context, DictationForegroundService::class.java).apply {
                action = ACTION_STOP_AND_INSERT
                if (overrideStyle != null) {
                    putExtra(EXTRA_STYLE, overrideStyle.name)
                }
            }
            context.startService(intent)
        }

        fun cancel(context: Context) {
            val intent = Intent(context, DictationForegroundService::class.java).apply {
                action = ACTION_CANCEL
            }
            context.startService(intent)
        }

        fun rewriteExisting(context: Context, text: String, style: RefinementStyle) {
            val intent = Intent(context, DictationForegroundService::class.java).apply {
                action = ACTION_REWRITE_EXISTING
                putExtra(EXTRA_EXISTING_TEXT, text)
                putExtra(EXTRA_STYLE, style.name)
            }
            ContextCompat.startForegroundService(context, intent)
        }
    }
}
