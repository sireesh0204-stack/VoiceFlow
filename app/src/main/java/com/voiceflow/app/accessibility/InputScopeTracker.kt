package com.voiceflow.app.accessibility

data class InputScopeSnapshot(
    val masterEnabled: Boolean,
    val imeVisible: Boolean,
    val imeTopPx: Int?,
    val editableFocused: Boolean,
    val isPasswordFocused: Boolean,
    val isSuppressedField: Boolean,
    val isDictationOrOrbitActive: Boolean,
    val dismissedForCurrentSession: Boolean = false
)

data class OverlayVisibilityDecision(
    val visible: Boolean,
    val anchorImeTopPx: Int?,
    val delayHideMs: Long = 0L
)

/**
 * Pure JVM-testable state evaluator deciding when VoiceFlow's floating mic button
 * should automatically pop up or hide based on keyboard visibility and focused text fields.
 */
object InputScopeTracker {

    const val HIDE_DEBOUNCE_MS: Long = 220L

    fun evaluate(snapshot: InputScopeSnapshot): OverlayVisibilityDecision {
        // Never tear down overlay mid-dictation or while the user is choosing an orbit button
        if (snapshot.isDictationOrOrbitActive) {
            return OverlayVisibilityDecision(
                visible = true,
                anchorImeTopPx = snapshot.imeTopPx,
                delayHideMs = 0L
            )
        }

        if (!snapshot.masterEnabled || snapshot.dismissedForCurrentSession) {
            return OverlayVisibilityDecision(visible = false, anchorImeTopPx = null, delayHideMs = 0L)
        }

        // Always hide on password inputs and VoiceFlow's own API key box
        if (snapshot.isPasswordFocused || snapshot.isSuppressedField) {
            return OverlayVisibilityDecision(visible = false, anchorImeTopPx = null, delayHideMs = 0L)
        }

        val hasTypingScope = snapshot.imeVisible || snapshot.editableFocused
        return if (hasTypingScope) {
            OverlayVisibilityDecision(
                visible = true,
                anchorImeTopPx = snapshot.imeTopPx,
                delayHideMs = 0L
            )
        } else {
            OverlayVisibilityDecision(
                visible = false,
                anchorImeTopPx = null,
                delayHideMs = HIDE_DEBOUNCE_MS
            )
        }
    }
}
