package com.voiceflow.app.service

import android.os.Handler
import android.os.Looper
import com.voiceflow.app.data.RefinementStyle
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
        val streamingDirectlyInBox: Boolean = false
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
        val isError: Boolean = false
    ) : DictationState()
}

sealed class LiveBoxCommand {
    data object CaptureBaseline : LiveBoxCommand()
    data class UpdateLiveText(val text: String) : LiveBoxCommand()
    data class CommitFinalText(val text: String, val replaceWholeField: Boolean) : LiveBoxCommand()
    data object RevertBaseline : LiveBoxCommand()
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

    private val _accessibilityConnected = MutableStateFlow(false)
    val accessibilityConnected: StateFlow<Boolean> = _accessibilityConnected.asStateFlow()

    @Volatile
    var lastLiveDirectSucceeded: Boolean = false

    fun updateState(newState: DictationState) {
        if (newState !is DictationState.Feedback) {
            cancelPendingFeedbackClear()
        }
        _state.value = newState
    }

    fun showFeedback(message: String, isError: Boolean = false, durationMs: Long = if (isError) 2400L else 1200L) {
        cancelPendingFeedbackClear()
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
