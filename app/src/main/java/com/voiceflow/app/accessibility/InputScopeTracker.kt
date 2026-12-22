package com.voiceflow.app.accessibility

data class InputScopeSnapshot(
    val masterEnabled: Boolean,
    val imeVisible: Boolean,
    val imeTopPx: Int?,
    val editableFocused: Boolean,
    val isPasswordFocused: Boolean,
    val isSuppressedField: Boolean,
    val isDictationOrOrbitActive: Boolean,
    val dismissedForCurrentSession: Boolean = false,
    val hasTextSelection: Boolean = false,
    val isBrowserReadingActive: Boolean = false,
    val isPanelOpen: Boolean = false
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
        // Never tear down overlay mid-dictation, while choosing an orbit button, or while a panel is open
        if (snapshot.isDictationOrOrbitActive || snapshot.isPanelOpen) {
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

        val hasScope = snapshot.imeVisible ||
            snapshot.editableFocused ||
            snapshot.hasTextSelection ||
            snapshot.isBrowserReadingActive
        return if (hasScope) {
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

    private val KNOWN_BROWSER_PACKAGES = setOf(
        "com.android.chrome",
        "com.chrome.beta",
        "com.chrome.dev",
        "com.chrome.canary",
        "com.brave.browser",
        "com.microsoft.emmx",
        "org.mozilla.firefox",
        "org.mozilla.firefox_beta",
        "org.mozilla.fenix",
        "com.sec.android.app.sbrowser",
        "com.mi.globalbrowser",
        "com.android.browser",
        "com.opera.browser",
        "com.opera.mini.native",
        "com.vivaldi.browser",
        "com.duckduckgo.mobile.android",
        "com.kiwibrowser.browser",
        "mark.via.gp",
        "com.UCMobile.intl",
        "com.ecosia.android"
    )

    private val KNOWN_READING_APP_PACKAGES = setOf(
        "com.reddit.frontpage",
        "com.medium.reader",
        "com.substack.app",
        "com.google.android.apps.magazines",
        "com.ideashower.readitlater.pro",
        "com.instapaper.android",
        "com.devhd.feedly",
        "com.innologica.inoreader",
        "flipboard.app",
        "com.quora.android",
        "org.wikipedia",
        "com.amazon.kindle"
    )

    fun isKnownBrowserPackage(pkg: String?): Boolean {
        if (pkg.isNullOrBlank()) return false
        val lower = pkg.lowercase()
        return lower in KNOWN_BROWSER_PACKAGES ||
            lower.contains("browser") ||
            lower.contains("chrome") ||
            lower.contains("firefox")
    }

    fun isKnownReadingOrBrowserPackage(pkg: String?): Boolean {
        if (pkg.isNullOrBlank()) return false
        val lower = pkg.lowercase()
        return isKnownBrowserPackage(lower) || lower in KNOWN_READING_APP_PACKAGES
    }
}
