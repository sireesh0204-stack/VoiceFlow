package com.voiceflow.app.service

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.voiceflow.app.data.RefinementStyle
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

sealed class DictationState {
    data object Idle : DictationState()

    data class Connecting(
        val style: RefinementStyle = RefinementStyle.NONE
    ) : DictationState()

    data class Listening(
        val style: RefinementStyle = RefinementStyle.NONE,
        val interimText: String = "",
        val finalText: String = "",
        val amplitude: Float = 0f,
        val supportsLiveInterim: Boolean = true,
        val streamingDirectlyInBox: Boolean = false,
        val micSilenced: Boolean = false
    ) : DictationState() {
        val displayPreview: String
            get() = interimText.ifBlank { finalText }
    }

    data class Processing(
        val style: RefinementStyle = RefinementStyle.NONE,
        val statusLabel: String = "Refining..."
    ) : DictationState()

    data class Feedback(
        val message: String,
        val isError: Boolean = false,
        val id: Long = nextFeedbackId()
    ) : DictationState() {
        companion object {
            private val seq = AtomicLong(1L)
            fun nextFeedbackId(): Long = seq.getAndIncrement()
        }
    }
}

sealed class LiveBoxCommand {
    data object CaptureBaseline : LiveBoxCommand()
    data class UpdateLiveText(val text: String) : LiveBoxCommand()
    data class CommitFinalText(
        val text: String,
        val replaceWholeField: Boolean,
        val wasRewrite: Boolean = false,
        val originalBeforeRewrite: String? = null
    ) : LiveBoxCommand()
    data object RevertBaseline : LiveBoxCommand()
    data object UndoLastRewrite : LiveBoxCommand()
}

sealed class SummaryEvent {
    data class Loading(val sourceLabel: String) : SummaryEvent()
    data class Result(val summaryText: String, val sourceLabel: String) : SummaryEvent()
    data class Error(val message: String) : SummaryEvent()
}

/**
 * Process-lifetime reactive bridge connecting DictationForegroundService,
 * VoiceFlowAccessibilityService, FloatingOverlayManager, and MainActivity.
 *
 * Feedback auto-dismiss timers live here (on the main Looper) so stopping
 * DictationForegroundService can NEVER leave a stuck toast/feedback pill behind.
 */
object DictationBus {
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
    private var feedbackClearRunnable: Runnable? = null

    private val _state = MutableStateFlow<DictationState>(DictationState.Idle)
    val state: StateFlow<DictationState> = _state.asStateFlow()

    private val _boxCommands = MutableSharedFlow<LiveBoxCommand>(extraBufferCapacity = 32)
    val boxCommands: SharedFlow<LiveBoxCommand> = _boxCommands.asSharedFlow()

    private val _summaryEvents = MutableSharedFlow<SummaryEvent>(extraBufferCapacity = 16)
    val summaryEvents: SharedFlow<SummaryEvent> = _summaryEvents.asSharedFlow()

    private val _accessibilityConnected = MutableStateFlow(false)
    val accessibilityConnected: StateFlow<Boolean> = _accessibilityConnected.asStateFlow()

    const val UNDO_WINDOW_MS = 6_000L

    @Volatile
    var lastLiveDirectSucceeded: Boolean = false

    /**
     * Set true while an in-app screen (e.g. QuickScratchpadActivity) owns the active
     * dictation session so VoiceFlowImeService does not swallow or misroute box commands.
     */
    @Volatile
    var externalCaptureActive: Boolean = false

    /**
     * Lock-free live mic amplitude (0f..1f) read directly by RadialOrbitView's 120Hz
     * Choreographer loop so audio chunks never spam StateFlow allocations on the UI thread.
     */
    @Volatile
    var liveAmplitude: Float = 0f

    @Volatile
    var micReceivingSignal: Boolean = false

    @Volatile
    var micSilenced: Boolean = false

    @Volatile
    var undoAvailableUntilUptimeMs: Long = 0L

    fun armUndoWindow(
        nowUptimeMs: Long = SystemClock.uptimeMillis(),
        windowMs: Long = UNDO_WINDOW_MS
    ) {
        undoAvailableUntilUptimeMs = nowUptimeMs + windowMs
    }

    fun clearUndoWindow() {
        undoAvailableUntilUptimeMs = 0L
    }

    fun isUndoWindowActive(nowUptimeMs: Long = SystemClock.uptimeMillis()): Boolean {
        val until = undoAvailableUntilUptimeMs
        return until > 0L && nowUptimeMs <= until
    }

    fun updateState(newState: DictationState) {
        if (newState !is DictationState.Feedback) {
            cancelPendingFeedbackClear()
        }
        if (newState !is DictationState.Listening) {
            liveAmplitude = 0f
        }
        if (newState !is DictationState.Listening && newState !is DictationState.Connecting) {
            micReceivingSignal = false
            micSilenced = false
        }
        _state.value = newState
    }

    fun showFeedback(message: String, isError: Boolean = false, durationMs: Long = if (isError) 4500L else 1200L) {
        cancelPendingFeedbackClear()
        micReceivingSignal = false
        micSilenced = false
        liveAmplitude = 0f
        _state.value = DictationState.Feedback(message, isError)
        val runnable = Runnable {
            feedbackClearRunnable = null
            if (_state.value is DictationState.Feedback) {
                _state.value = DictationState.Idle
            }
        }
        feedbackClearRunnable = runnable
        runCatching { mainHandler.postDelayed(runnable, durationMs) }
    }

    fun dismissFeedbackNow() {
        cancelPendingFeedbackClear()
        if (_state.value is DictationState.Feedback) {
            _state.value = DictationState.Idle
        }
    }

    fun isSessionActive(): Boolean {
        return when (_state.value) {
            is DictationState.Connecting,
            is DictationState.Listening,
            is DictationState.Processing -> true
            else -> false
        }
    }

    fun emitBoxCommand(command: LiveBoxCommand) {
        _boxCommands.tryEmit(command)
    }

    fun emitSummaryEvent(event: SummaryEvent) {
        _summaryEvents.tryEmit(event)
    }

    fun setAccessibilityConnected(connected: Boolean) {
        _accessibilityConnected.value = connected
    }

    private fun cancelPendingFeedbackClear() {
        feedbackClearRunnable?.let { r ->
            runCatching { mainHandler.removeCallbacks(r) }
        }
        feedbackClearRunnable = null
    }
}
