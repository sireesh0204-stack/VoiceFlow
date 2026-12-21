package com.voiceflow.app

import com.voiceflow.app.accessibility.InputScopeSnapshot
import com.voiceflow.app.accessibility.InputScopeTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InputScopeTrackerTest {

    @Test
    fun `shows immediately when keyboard opens or editable field is focused`() {
        val imeOpen = InputScopeTracker.evaluate(
            InputScopeSnapshot(
                masterEnabled = true,
                imeVisible = true,
                imeTopPx = 1400,
                editableFocused = false,
                isPasswordFocused = false,
                isSuppressedField = false,
                isDictationOrOrbitActive = false
            )
        )
        assertTrue(imeOpen.visible)
        assertEquals(1400, imeOpen.anchorImeTopPx)
        assertEquals(0L, imeOpen.delayHideMs)
    }

    @Test
    fun `suppresses on password fields and VoiceFlow API key field`() {
        val password = InputScopeTracker.evaluate(
            InputScopeSnapshot(
                masterEnabled = true,
                imeVisible = true,
                imeTopPx = 1400,
                editableFocused = true,
                isPasswordFocused = true,
                isSuppressedField = false,
                isDictationOrOrbitActive = false
            )
        )
        assertFalse(password.visible)
        assertEquals(0L, password.delayHideMs)

        val apiKeyField = InputScopeTracker.evaluate(
            InputScopeSnapshot(
                masterEnabled = true,
                imeVisible = true,
                imeTopPx = 1400,
                editableFocused = true,
                isPasswordFocused = false,
                isSuppressedField = true,
                isDictationOrOrbitActive = false
            )
        )
        assertFalse(apiKeyField.visible)
    }

    @Test
    fun `debounces hide on keyboard close but stays alive during active dictation`() {
        val closedIdle = InputScopeTracker.evaluate(
            InputScopeSnapshot(
                masterEnabled = true,
                imeVisible = false,
                imeTopPx = null,
                editableFocused = false,
                isPasswordFocused = false,
                isSuppressedField = false,
                isDictationOrOrbitActive = false
            )
        )
        assertFalse(closedIdle.visible)
        assertEquals(InputScopeTracker.HIDE_DEBOUNCE_MS, closedIdle.delayHideMs)

        val closedWhileListening = InputScopeTracker.evaluate(
            InputScopeSnapshot(
                masterEnabled = true,
                imeVisible = false,
                imeTopPx = null,
                editableFocused = false,
                isPasswordFocused = false,
                isSuppressedField = false,
                isDictationOrOrbitActive = true
            )
        )
        assertTrue(closedWhileListening.visible)
    }

    @Test
    fun `hides immediately when dismissed to X for current session while master stays enabled`() {
        val dismissed = InputScopeTracker.evaluate(
            InputScopeSnapshot(
                masterEnabled = true,
                imeVisible = true,
                imeTopPx = 1400,
                editableFocused = true,
                isPasswordFocused = false,
                isSuppressedField = false,
                isDictationOrOrbitActive = false,
                dismissedForCurrentSession = true
            )
        )
        assertFalse(dismissed.visible)
        assertEquals(0L, dismissed.delayHideMs)
    }
}
