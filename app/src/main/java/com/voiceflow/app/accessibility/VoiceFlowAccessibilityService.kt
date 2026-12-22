package com.voiceflow.app.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.voiceflow.app.VoiceFlowApp
import com.voiceflow.app.data.OrbitExistingTextBehavior
import com.voiceflow.app.data.RefinementStyle
import com.voiceflow.app.overlay.FloatingOverlayManager
import com.voiceflow.app.overlay.FloatingPanelOverlay
import com.voiceflow.app.overlay.OverlayAnchorCalculator
import com.voiceflow.app.provider.ArticleTextExtractor
import com.voiceflow.app.service.DictationBus
import com.voiceflow.app.service.DictationForegroundService
import com.voiceflow.app.service.DictationState
import com.voiceflow.app.service.LiveBoxCommand
import com.voiceflow.app.service.SummaryEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Watches system windows (soft keyboard `TYPE_INPUT_METHOD`) and focused editable text fields
 * (`FOCUS_INPUT`), popping up VoiceFlow's floating mic button automatically whenever there is
 * scope for typing text, streaming spoken words LIVE directly into the active chat/search box,
 * and applying 5-orbit refinements cleanly.
 */
class VoiceFlowAccessibilityService : AccessibilityService() {

    private data class LiveBoxBaseline(
        val pinnedNode: AccessibilityNodeInfo?,
        val pinnedWindowId: Int,
        val pinnedViewId: String?,
        val text: String,
        val selStart: Int,
        val selEnd: Int,
        var directStreamingWorks: Boolean = true,
        var lastWrittenText: String? = null
    )

    private data class RewriteUndoSnapshot(
        val pinnedNode: AccessibilityNodeInfo?,
        val pinnedWindowId: Int,
        val pinnedViewId: String?,
        val restoreText: String,
        val restoreCursorPos: Int,
        val expiresAtUptimeMs: Long
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private var serviceScope: CoroutineScope? = null
    private var overlayManager: FloatingOverlayManager? = null
    private var panelOverlay: FloatingPanelOverlay? = null
    private var textInjector: TextInjector? = null

    private var lastEditableNode: AccessibilityNodeInfo? = null
    private var lastForegroundAppPackage: String? = null
    private var lastImeVisible: Boolean = false
    private var lastReadingAppActive: Boolean = false
    private var lastSelectedText: String = ""
    private var lastSelectionUptimeMs: Long = 0L
    private var lastSelectionSourceNode: AccessibilityNodeInfo? = null
    private var dismissedForCurrentSession: Boolean = false
    private var dismissedPackageName: String? = null
    private var dismissedWindowId: Int = -1
    private var dismissedFieldKey: String? = null
    private var activeBaseline: LiveBoxBaseline? = null
    private var lastUndoSnapshot: RewriteUndoSnapshot? = null
    private var lastLiveWriteMs: Long = 0L
    private var pendingHideRunnable: Runnable? = null
    private var pendingScopeEvalRunnable: Runnable? = null
    private var lastScopeEvalUptimeMs: Long = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        DictationBus.setAccessibilityConnected(true)

        val app = VoiceFlowApp.instance
        textInjector = TextInjector(this)
        panelOverlay = FloatingPanelOverlay(
            context = this,
            clipboardVault = app.clipboardVault,
            onCopySelection = { copyCurrentSelectionAndSave() },
            onSummarizeSelection = { triggerSummarizeFlow() },
            onInsertTextIntoField = { text, replaceWhole ->
                val target = resolveEditableTargetNode()
                val inj = textInjector
                if (inj != null && target != null && !inj.isPasswordField(target)) {
                    inj.commitFinal(
                        targetNode = target,
                        baselineText = null,
                        baselineSelStart = -1,
                        baselineSelEnd = -1,
                        text = text,
                        replaceWholeField = replaceWhole
                    )
                }
            },
            onPanelVisibilityChanged = { open ->
                if (!open) {
                    scheduleTypingScopeEvaluation(delayMs = 40L)
                }
            }
        )
        overlayManager = FloatingOverlayManager(
            context = this,
            settings = app.settings,
            onTapStartDictation = { style ->
                panelOverlay?.hideAll()
                handleSmartSingleTap(style)
            },
            onTapStopDictation = { overrideStyle ->
                DictationForegroundService.stopAndInsert(this, overrideStyle)
            },
            onTapCancelDictation = {
                DictationForegroundService.cancel(this)
            },
            onOrbitStyleSelected = { style ->
                handleOrbitStyleSelection(style)
            },
            onDoubleTapUndo = {
                DictationBus.emitBoxCommand(LiveBoxCommand.UndoLastRewrite)
            },
            onKillFloatingButton = {
                // Dismiss ONLY for the current typing session (never permanently turn off masterEnabled!).
                // The pill automatically returns when switching apps, opening a new text field, or reopening the keyboard.
                panelOverlay?.hideAll()
                clearTextSelection()
                dismissedForCurrentSession = true
                dismissedPackageName = lastForegroundAppPackage
                dismissedWindowId = lastEditableNode?.windowId ?: -1
                dismissedFieldKey = nodeFieldKey(lastEditableNode)
                cancelPendingHide()
            },
            hasExistingFieldText = {
                currentFocusedFieldText().isNotBlank() || activeSelectedText().isNotBlank()
            },
            onOrbitOrDragStarted = {
                panelOverlay?.hideAll()
            }
        )

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        serviceScope = scope

        scope.launch {
            DictationBus.state.collect { state ->
                overlayManager?.onDictationStateChanged(state)
                if (state is DictationState.Idle) {
                    evaluateTypingScope()
                }
            }
        }

        scope.launch {
            DictationBus.boxCommands.collect { cmd ->
                handleBoxCommand(cmd)
            }
        }

        scope.launch {
            DictationBus.summaryEvents.collect { evt ->
                val orb = overlayManager
                when (evt) {
                    is SummaryEvent.Loading -> {
                        panelOverlay?.showSummaryLoading(
                            sourceLabel = evt.sourceLabel,
                            anchorCenterY = orb?.currentOrbCenterY ?: (resources.displayMetrics.heightPixels * 0.5f),
                            orbOnRightSide = orb?.isOrbOnRightSide ?: true,
                            editableAvailable = resolveEditableTargetNode() != null
                        )
                    }
                    is SummaryEvent.Result -> {
                        panelOverlay?.showSummaryResult(evt.summaryText, evt.sourceLabel)
                    }
                    is SummaryEvent.Error -> {
                        panelOverlay?.showSummaryError(evt.message)
                    }
                }
            }
        }

        scope.launch {
            app.settings.config.collect { cfg ->
                if (cfg.masterEnabled) {
                    clearSessionDismiss()
                }
                evaluateTypingScope()
            }
        }

        evaluateTypingScope()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val type = event.eventType

        // While actively dictating, opening the orbit, or dragging the pill, never stall the
        // main UI thread with Accessibility Binder IPCs on noisy window-content ticks.
        val sessionBusy = DictationBus.isSessionActive() ||
            overlayManager?.isOrbitOpen == true ||
            overlayManager?.isUserDragging == true

        if (type == AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED) {
            handleTextSelectionEvent(event)
            if (!sessionBusy) {
                scheduleTypingScopeEvaluation(delayMs = 24L)
            }
            return
        }

        if (type == AccessibilityEvent.TYPE_VIEW_FOCUSED ||
            type == AccessibilityEvent.TYPE_VIEW_CLICKED
        ) {
            val src = event.source
            if (src != null) {
                findEditableWithin(src)?.let { editable ->
                    val newKey = nodeFieldKey(editable)
                    val newPkg = editable.packageName?.toString()
                    if (dismissedForCurrentSession &&
                        (newPkg != dismissedPackageName ||
                            editable.windowId != dismissedWindowId ||
                            (newKey != null && newKey != dismissedFieldKey))
                    ) {
                        clearSessionDismiss()
                    }
                    lastEditableNode = editable
                    if (!newPkg.isNullOrBlank() && newPkg != packageName) {
                        lastForegroundAppPackage = newPkg
                    }
                }
            }
            if (!sessionBusy) {
                scheduleTypingScopeEvaluation(delayMs = 28L)
            }
            return
        }

        when (type) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                val eventPkg = event.packageName?.toString()
                if (!eventPkg.isNullOrBlank() &&
                    eventPkg != packageName &&
                    !isSystemOrImePackage(eventPkg) &&
                    eventPkg != lastForegroundAppPackage
                ) {
                    // User switched to another app: drop stale node from the previous app and restore pill!
                    lastForegroundAppPackage = eventPkg
                    lastEditableNode = null
                    clearTextSelection()
                    panelOverlay?.hideAll()
                    clearSessionDismiss()
                }
                if (!sessionBusy) {
                    scheduleTypingScopeEvaluation(delayMs = 45L)
                }
            }
            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> {
                if (!sessionBusy) {
                    scheduleTypingScopeEvaluation(delayMs = 45L)
                }
            }
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> {
                // Content-change fires 30-60x/sec during scrolling, animations, and blinking carets.
                // Coalesce aggressively so it never competes with 120Hz rendering.
                if (!sessionBusy) {
                    scheduleTypingScopeEvaluation(delayMs = 180L)
                }
            }
        }
    }

    override fun onInterrupt() {
        // Keep active dictation alive on transient accessibility interrupts
        if (!DictationBus.isSessionActive()) {
            panelOverlay?.hideAll()
            overlayManager?.hide()
        }
    }

    override fun onDestroy() {
        DictationBus.setAccessibilityConnected(false)
        cancelPendingScopeEval()
        cancelPendingHide()
        panelOverlay?.hideAll()
        overlayManager?.hide()
        serviceScope?.cancel()
        serviceScope = null
        lastEditableNode = null
        lastForegroundAppPackage = null
        clearSessionDismiss()
        activeBaseline = null
        lastUndoSnapshot = null
        DictationBus.clearUndoWindow()
        super.onDestroy()
    }

    private fun handleBoxCommand(cmd: LiveBoxCommand) {
        val injector = textInjector ?: return
        when (cmd) {
            is LiveBoxCommand.CaptureBaseline -> {
                lastUndoSnapshot = null
                DictationBus.clearUndoWindow()
                val target = resolveEditableTargetNode()
                val safeTarget = target?.takeUnless { injector.isPasswordField(it) }
                val text = injector.readNodeText(safeTarget)
                val s = safeTarget?.textSelectionStart ?: text.length
                val e = safeTarget?.textSelectionEnd ?: s
                activeBaseline = LiveBoxBaseline(
                    pinnedNode = safeTarget,
                    pinnedWindowId = safeTarget?.windowId ?: -1,
                    pinnedViewId = safeTarget?.viewIdResourceName,
                    text = text,
                    selStart = if (s >= 0) s else text.length,
                    selEnd = if (e >= s && e >= 0) e else (if (s >= 0) s else text.length),
                    directStreamingWorks = safeTarget != null
                )
                DictationBus.lastLiveDirectSucceeded = false
                if (com.voiceflow.app.BuildConfig.DEBUG) {
                    Log.d(TAG, "Captured pinned baseline len=${text.length}, targetFound=${safeTarget != null}")
                }
            }

            is LiveBoxCommand.UpdateLiveText -> {
                val baseline = activeBaseline ?: return
                if (!baseline.directStreamingWorks) return
                val live = cmd.text.trim()
                if (live.isEmpty()) return

                val now = System.currentTimeMillis()
                if (now - lastLiveWriteMs < 85L) return

                // Only write into the originally pinned target field (never overwrite another field/password!)
                val target = resolvePinnedNode(baseline)
                if (target == null || injector.isPasswordField(target)) {
                    baseline.directStreamingWorks = false
                    DictationBus.lastLiveDirectSucceeded = false
                    return
                }
                val spliced = TextSpliceHelper.splice(
                    existingText = baseline.text,
                    selectionStart = baseline.selStart,
                    selectionEnd = baseline.selEnd,
                    insertion = live,
                    replaceWholeField = false
                )
                if (spliced.newText == baseline.lastWrittenText) return

                val ok = injector.setTextDirect(target, spliced.newText, spliced.newCursorPos)
                if (ok) {
                    lastLiveWriteMs = now
                    baseline.lastWrittenText = spliced.newText
                    DictationBus.lastLiveDirectSucceeded = true
                } else {
                    baseline.directStreamingWorks = false
                    DictationBus.lastLiveDirectSucceeded = false
                    if (com.voiceflow.app.BuildConfig.DEBUG) {
                        Log.d(TAG, "Direct live ACTION_SET_TEXT unsupported by this box; will paste on stop")
                    }
                }
            }

            is LiveBoxCommand.CommitFinalText -> {
                val baseline = activeBaseline
                activeBaseline = null
                val target = if (baseline != null) {
                    resolvePinnedNode(baseline)
                } else {
                    resolveEditableTargetNode()?.takeUnless { injector.isPasswordField(it) }
                }

                // Compute pre-rewrite restore snapshot BEFORE modifying the field (never for password fields!)
                val restoreCandidate: Pair<String, Int>? = if (
                    cmd.wasRewrite && target != null && !injector.isPasswordField(target)
                ) {
                    if (cmd.replaceWholeField) {
                        val orig = baseline?.text?.takeIf { it.isNotEmpty() }
                            ?: cmd.originalBeforeRewrite.orEmpty()
                        val cursor = baseline?.selEnd ?: orig.length
                        orig to cursor
                    } else if (!cmd.originalBeforeRewrite.isNullOrBlank()) {
                        val splicedOrig = TextSpliceHelper.splice(
                            existingText = baseline?.text.orEmpty(),
                            selectionStart = baseline?.selStart ?: -1,
                            selectionEnd = baseline?.selEnd ?: -1,
                            insertion = cmd.originalBeforeRewrite,
                            replaceWholeField = false
                        )
                        splicedOrig.newText to splicedOrig.newCursorPos
                    } else {
                        null
                    }
                } else {
                    null
                }

                // Skip redundant ACTION_SET_TEXT if live streaming already wrote the exact final text
                val alreadyInBox = baseline != null &&
                    baseline.directStreamingWorks &&
                    !cmd.replaceWholeField &&
                    target != null &&
                    TextSpliceHelper.splice(
                        existingText = baseline.text,
                        selectionStart = baseline.selStart,
                        selectionEnd = baseline.selEnd,
                        insertion = cmd.text,
                        replaceWholeField = false
                    ).newText == baseline.lastWrittenText

                val outcome = if (alreadyInBox) {
                    InjectionOutcome.DIRECT_SET_TEXT
                } else {
                    injector.commitFinal(
                        targetNode = target,
                        baselineText = if (cmd.replaceWholeField) null else baseline?.text,
                        baselineSelStart = baseline?.selStart ?: -1,
                        baselineSelEnd = baseline?.selEnd ?: -1,
                        text = cmd.text,
                        replaceWholeField = cmd.replaceWholeField
                    )
                }
                if (com.voiceflow.app.BuildConfig.DEBUG) {
                    Log.d(TAG, "CommitFinalText outcome=$outcome alreadyInBox=$alreadyInBox len=${cmd.text.length}")
                }

                val armedUndo = restoreCandidate != null &&
                    restoreCandidate.first.isNotBlank() &&
                    restoreCandidate.first != cmd.text &&
                    (outcome == InjectionOutcome.DIRECT_SET_TEXT || outcome == InjectionOutcome.CLIPBOARD_PASTE)

                if (armedUndo && target != null) {
                    val nowUp = SystemClock.uptimeMillis()
                    lastUndoSnapshot = RewriteUndoSnapshot(
                        pinnedNode = baseline?.pinnedNode ?: target,
                        pinnedWindowId = baseline?.pinnedWindowId ?: target.windowId,
                        pinnedViewId = baseline?.pinnedViewId ?: target.viewIdResourceName,
                        restoreText = restoreCandidate!!.first,
                        restoreCursorPos = restoreCandidate.second.coerceIn(0, restoreCandidate.first.length),
                        expiresAtUptimeMs = nowUp + DictationBus.UNDO_WINDOW_MS
                    )
                    DictationBus.armUndoWindow(nowUp)
                } else {
                    lastUndoSnapshot = null
                    DictationBus.clearUndoWindow()
                }

                // Return straight to calm Idle with ZERO green checkmark flash
                DictationBus.updateState(DictationState.Idle)
            }

            is LiveBoxCommand.RevertBaseline -> {
                val baseline = activeBaseline
                activeBaseline = null
                DictationBus.lastLiveDirectSucceeded = false
                if (baseline != null && baseline.lastWrittenText != null) {
                    val target = resolvePinnedNode(baseline)
                    if (target != null && !injector.isPasswordField(target)) {
                        injector.setTextDirect(target, baseline.text, baseline.selEnd)
                    }
                }
            }

            is LiveBoxCommand.UndoLastRewrite -> {
                val snap = lastUndoSnapshot
                lastUndoSnapshot = null
                DictationBus.clearUndoWindow()
                if (snap == null || SystemClock.uptimeMillis() > snap.expiresAtUptimeMs) return

                val target = resolvePinnedNode(snap.pinnedNode, snap.pinnedWindowId, snap.pinnedViewId)
                if (target != null && !injector.isPasswordField(target)) {
                    val directOk = injector.setTextDirect(target, snap.restoreText, snap.restoreCursorPos)
                    if (!directOk) {
                        injector.commitFinal(
                            targetNode = target,
                            baselineText = null,
                            baselineSelStart = -1,
                            baselineSelEnd = -1,
                            text = snap.restoreText,
                            replaceWholeField = true
                        )
                    }
                } else {
                    injector.commitFinal(
                        targetNode = null,
                        baselineText = null,
                        baselineSelStart = -1,
                        baselineSelEnd = -1,
                        text = snap.restoreText,
                        replaceWholeField = true
                    )
                }
                DictationBus.updateState(DictationState.Idle)
            }
        }
    }

    private fun handleOrbitStyleSelection(style: RefinementStyle) {
        if (style == RefinementStyle.CLIPBOARD) {
            val orb = overlayManager
            panelOverlay?.showClipboardPanel(
                anchorCenterY = orb?.currentOrbCenterY ?: (resources.displayMetrics.heightPixels * 0.5f),
                orbOnRightSide = orb?.isOrbOnRightSide ?: true,
                editableAvailable = resolveEditableTargetNode() != null,
                currentSelection = activeSelectedText()
            )
            return
        }

        if (style == RefinementStyle.SUMMARIZE) {
            triggerSummarizeFlow()
            return
        }

        val cfg = VoiceFlowApp.instance.settings.current
        val existingText = activeSelectedText().ifBlank { currentFocusedFieldText() }
        val shouldRewriteExisting =
            cfg.orbitExistingTextBehavior == OrbitExistingTextBehavior.REWRITE_EXISTING_OR_DICTATE &&
                existingText.isNotBlank()

        if (shouldRewriteExisting) {
            DictationForegroundService.rewriteExisting(this, existingText, style)
        } else {
            DictationForegroundService.startDictation(this, style)
        }
    }

    private fun handleTextSelectionEvent(event: AccessibilityEvent) {
        val src = event.source
        if (src != null && (textInjector?.isPasswordField(src) == true || isSuppressedVoiceFlowField(src))) {
            clearTextSelection()
            return
        }
        val from = event.fromIndex
        val to = event.toIndex
        val nodeText = src?.text?.toString()
            ?: event.text.firstOrNull()?.toString()
            ?: ""

        val selected = when {
            src != null && src.textSelectionStart >= 0 && src.textSelectionEnd > src.textSelectionStart &&
                src.textSelectionEnd <= nodeText.length ->
                nodeText.substring(src.textSelectionStart, src.textSelectionEnd).trim()
            from >= 0 && to > from && to <= nodeText.length ->
                nodeText.substring(from, to).trim()
            else -> ""
        }

        if (selected.length >= 2) {
            lastSelectedText = selected
            lastSelectionUptimeMs = SystemClock.uptimeMillis()
            lastSelectionSourceNode = src
            clearSessionDismiss()
        } else {
            clearTextSelection()
        }
    }

    private fun activeSelectedText(): String {
        if (lastSelectedText.isBlank()) return ""
        // Expire stale selection after 25s if user moved on without another selection event
        if (SystemClock.uptimeMillis() - lastSelectionUptimeMs > 25_000L) {
            clearTextSelection()
            return ""
        }
        return lastSelectedText
    }

    private fun clearTextSelection() {
        lastSelectedText = ""
        lastSelectionUptimeMs = 0L
        lastSelectionSourceNode = null
        panelOverlay?.hideSelectionChips()
    }

    private fun copyCurrentSelectionAndSave() {
        val text = activeSelectedText()
        if (text.isBlank()) {
            // Best-effort accessibility COPY fallback
            runCatching { lastSelectionSourceNode?.performAction(AccessibilityNodeInfo.ACTION_COPY) }
            DictationBus.showFeedback("Copied", isError = false, durationMs = 900L)
            return
        }
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        if (cm != null) {
            val clip = ClipData.newPlainText("VoiceFlow", text)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                clip.description.extras = PersistableBundle().apply {
                    putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                }
            }
            cm.setPrimaryClip(clip)
        }
        VoiceFlowApp.instance.clipboardVault.saveClip(text, pinned = false, source = "Selection")
        clearTextSelection()
        DictationBus.showFeedback("Copied & saved", isError = false, durationMs = 1000L)
    }

    private fun handleSmartSingleTap(style: RefinementStyle) {
        if (style != RefinementStyle.NONE) {
            DictationForegroundService.startDictation(this, style)
            return
        }
        // When the soft keyboard is open, single-tap ALWAYS starts voice dictation (zero conflict with URL/search bars!)
        if (lastImeVisible) {
            DictationForegroundService.startDictation(this, RefinementStyle.NONE)
            return
        }
        // Keyboard closed + text highlighted -> summarize ONLY the selected text
        if (activeSelectedText().isNotBlank()) {
            triggerSummarizeFlow(preferFullPage = false)
            return
        }
        // Keyboard closed + reading an article in Browser / Reddit / Medium / Substack -> summarize ENTIRE article
        if (lastReadingAppActive) {
            triggerSummarizeFlow(preferFullPage = true)
            return
        }
        // Default: normal voice dictation
        DictationForegroundService.startDictation(this, RefinementStyle.NONE)
    }

    private fun triggerSummarizeFlow(preferFullPage: Boolean = false) {
        val selected = activeSelectedText()
        val editableText = if (!preferFullPage && lastImeVisible) currentFocusedFieldText() else ""
        val browserUrl = if (selected.isBlank() && editableText.isBlank()) extractBrowserUrl() else null

        val (textToSummarize, sourceLabel, pageUrl) = when {
            selected.isNotBlank() -> Triple(selected, "Selection", null)
            editableText.isNotBlank() -> Triple(editableText, "Draft", null)
            else -> Triple(extractReadablePageText(), if (browserUrl != null) "Full Article" else "Page", browserUrl)
        }

        val orb = overlayManager
        if (textToSummarize.isBlank() && pageUrl.isNullOrBlank()) {
            panelOverlay?.showSummaryLoading(
                sourceLabel = sourceLabel,
                anchorCenterY = orb?.currentOrbCenterY ?: (resources.displayMetrics.heightPixels * 0.5f),
                orbOnRightSide = orb?.isOrbOnRightSide ?: true,
                editableAvailable = lastImeVisible && resolveEditableTargetNode() != null
            )
            panelOverlay?.showSummaryError("No readable article or text found on this screen. Highlight text or open an article to summarize.")
            return
        }

        panelOverlay?.showSummaryLoading(
            sourceLabel = sourceLabel,
            anchorCenterY = orb?.currentOrbCenterY ?: (resources.displayMetrics.heightPixels * 0.5f),
            orbOnRightSide = orb?.isOrbOnRightSide ?: true,
            editableAvailable = lastImeVisible && resolveEditableTargetNode() != null
        )
        DictationForegroundService.summarizeText(this, textToSummarize, sourceLabel, pageUrl)
    }

    private fun extractBrowserUrl(): String? {
        val activeWindows = runCatching { windows }.getOrNull().orEmpty()
        val root = selectForegroundAppWindow(activeWindows)?.root ?: rootInActiveWindow ?: return null
        val pkg = root.packageName?.toString()
        if (!InputScopeTracker.isKnownBrowserPackage(pkg)) return null

        val urlBarKeywords = listOf(
            "url_bar",
            "location_bar",
            "toolbar_url",
            "address_bar",
            "url_field",
            "omnibox",
            "search_box_text"
        )
        var found: String? = null
        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 14 || found != null) return
            val viewId = node.viewIdResourceName?.lowercase().orEmpty()
            if (urlBarKeywords.any { viewId.contains(it) }) {
                val candidate = node.text?.toString() ?: node.contentDescription?.toString()
                ArticleTextExtractor.normalizeBrowserUrl(candidate)?.let {
                    found = it
                    return
                }
            }
            for (i in 0 until node.childCount) {
                if (found != null) break
                walk(node.getChild(i), depth + 1)
            }
        }
        walk(root, 0)
        return found
    }

    private fun extractReadablePageText(): String {
        val activeWindows = runCatching { windows }.getOrNull().orEmpty()
        val root = selectForegroundAppWindow(activeWindows)?.root ?: rootInActiveWindow ?: return ""
        val chunks = LinkedHashSet<String>()
        var totalChars = 0
        val maxChars = ArticleTextExtractor.MAX_ARTICLE_CHARS

        fun isUrlOrSearchChrome(node: AccessibilityNodeInfo): Boolean {
            if (node.isEditable) return true
            val cls = node.className?.toString()?.lowercase().orEmpty()
            if (cls.contains("edittext")) return true
            val id = node.viewIdResourceName?.lowercase().orEmpty()
            return id.contains("url_bar") ||
                id.contains("location_bar") ||
                id.contains("search_box") ||
                id.contains("toolbar") ||
                id.contains("tab_switcher")
        }

        // Walk the FULL accessibility tree (including off-screen paragraphs below the fold!),
        // while strictly skipping password fields, URL/search bars, and tiny UI chrome.
        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 42 || totalChars >= maxChars) return
            if (textInjector?.isPasswordField(node) == true) return
            if (isUrlOrSearchChrome(node)) return

            val txt = node.text?.toString()?.trim().orEmpty()
            if (txt.length >= 16 && !chunks.contains(txt)) {
                chunks.add(txt)
                totalChars += txt.length + 1
            }
            for (i in 0 until node.childCount) {
                if (totalChars >= maxChars) break
                walk(node.getChild(i), depth + 1)
            }
        }
        walk(root, 0)
        return chunks.joinToString("\n").take(maxChars)
    }

    private fun currentFocusedFieldText(): String {
        val node = resolveEditableTargetNode()
        return textInjector?.readNodeText(node)?.trim().orEmpty()
    }

    private fun resolvePinnedNode(baseline: LiveBoxBaseline): AccessibilityNodeInfo? =
        resolvePinnedNode(baseline.pinnedNode, baseline.pinnedWindowId, baseline.pinnedViewId)

    private fun resolvePinnedNode(
        pinned: AccessibilityNodeInfo?,
        pinnedWindowId: Int,
        pinnedViewId: String?
    ): AccessibilityNodeInfo? {
        val injector = textInjector ?: return null
        if (pinned != null && pinned.refresh() && injector.isEditableTextTarget(pinned)) {
            return pinned
        }
        // Fallback only if currently focused node belongs to the exact same window & explicit non-null viewId
        val focused = findFocusedEditableNode()
        if (focused != null &&
            pinnedWindowId >= 0 &&
            pinnedViewId != null &&
            focused.windowId == pinnedWindowId &&
            focused.viewIdResourceName == pinnedViewId
        ) {
            return focused
        }
        return null
    }

    private fun resolveEditableTargetNode(): AccessibilityNodeInfo? {
        val activeWindows = runCatching { windows }.getOrNull().orEmpty()
        val topAppWindow = selectForegroundAppWindow(activeWindows)
        val topAppWindowId = topAppWindow?.id ?: -1
        val topAppPkg = topAppWindow?.root?.packageName?.toString()
            ?: rootInActiveWindow?.packageName?.toString()

        // 1. Live focused editable node in the CURRENT foreground app window first (never a background app!)
        findFocusedInputNodes(activeWindows).second?.let { editable ->
            lastEditableNode = editable
            return editable
        }

        // 2. Cached node ONLY if refresh() actually succeeds AND it still belongs to the active foreground window/app
        val cached = lastEditableNode
        if (cached != null) {
            val stillValid = runCatching { cached.refresh() }.getOrDefault(false)
            val cachedPkg = cached.packageName?.toString()
            val matchesForegroundWindow = (topAppWindowId < 0 || cached.windowId == topAppWindowId) &&
                (topAppPkg == null || cachedPkg == topAppPkg)
            if (stillValid &&
                (cached.isVisibleToUser || cached.isFocused) &&
                matchesForegroundWindow &&
                textInjector?.isEditableTextTarget(cached) == true
            ) {
                return cached
            } else {
                // Drop stale node from a previous app immediately so App 2 gets discovered cleanly
                lastEditableNode = null
            }
        }

        // 3. Fallback: scan the active foreground application window (up to depth 18 for WebView/Compose/chat apps)
        findFirstEditableInTopAppWindow(activeWindows)?.let { editable ->
            lastEditableNode = editable
            return editable
        }
        return null
    }

    private fun scheduleTypingScopeEvaluation(delayMs: Long) {
        val now = SystemClock.uptimeMillis()
        // If a sooner evaluation is already queued, keep it; if enough time passed, coalesce cleanly
        if (pendingScopeEvalRunnable != null) {
            if (delayMs <= 45L) {
                cancelPendingScopeEval()
            } else {
                return
            }
        }
        val effectiveDelay = if (delayMs >= 150L && (now - lastScopeEvalUptimeMs) < 150L) {
            delayMs
        } else {
            delayMs
        }
        val runnable = Runnable {
            pendingScopeEvalRunnable = null
            lastScopeEvalUptimeMs = SystemClock.uptimeMillis()
            evaluateTypingScope()
        }
        pendingScopeEvalRunnable = runnable
        mainHandler.postDelayed(runnable, effectiveDelay)
    }

    private fun cancelPendingScopeEval() {
        pendingScopeEvalRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingScopeEvalRunnable = null
    }

    private fun evaluateTypingScope() {
        val app = VoiceFlowApp.instance
        val cfg = app.settings.current

        var imeVisible = false
        var imeTopPx: Int? = null
        val rect = Rect()

        val activeWindows = runCatching { windows }.getOrNull().orEmpty()
        val screenH = resources.displayMetrics.heightPixels
        for (w in activeWindows) {
            if (w.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
                w.getBoundsInScreen(rect)
                if (OverlayAnchorCalculator.isMeaningfulImeHeight(rect.height(), screenH)) {
                    imeVisible = true
                    imeTopPx = rect.top
                }
            }
        }

        val topAppWindow = selectForegroundAppWindow(activeWindows)
        val topAppPkg = topAppWindow?.root?.packageName?.toString()
            ?: rootInActiveWindow?.packageName?.toString()
        if (!topAppPkg.isNullOrBlank() &&
            topAppPkg != packageName &&
            !isSystemOrImePackage(topAppPkg) &&
            topAppPkg != lastForegroundAppPackage
        ) {
            lastForegroundAppPackage = topAppPkg
            lastEditableNode = null
            clearSessionDismiss()
        }

        // Single IPC pass over application windows (foreground window strictly prioritized)
        val (focusedRaw, focusedEditable) = findFocusedInputNodes(activeWindows)
        val isPassword = textInjector?.isPasswordField(focusedRaw) == true ||
            textInjector?.isPasswordField(focusedEditable) == true
        val editableFocused = focusedEditable != null && !isPassword
        if (editableFocused) {
            val focusedKey = nodeFieldKey(focusedEditable)
            if (dismissedForCurrentSession &&
                (focusedEditable?.windowId != dismissedWindowId ||
                    (focusedKey != null && focusedKey != dismissedFieldKey))
            ) {
                clearSessionDismiss()
            }
            lastEditableNode = focusedEditable
        }
        // Automatically clear session-dismiss as soon as the keyboard closes & no editable field is focused
        if (dismissedForCurrentSession && !imeVisible && !editableFocused) {
            clearSessionDismiss()
        }

        val isSuppressedField = isSuppressedVoiceFlowField(focusedEditable ?: focusedRaw)
        val isActive = DictationBus.isSessionActive() || (overlayManager?.isOrbitOpen == true)
        val hasSelection = activeSelectedText().isNotBlank() && !isPassword && !isSuppressedField
        val isBrowserReading = cfg.showInBrowsers &&
            !isPassword &&
            !isSuppressedField &&
            topAppPkg != packageName &&
            InputScopeTracker.isKnownReadingOrBrowserPackage(topAppPkg)
        val isPanelOpen = panelOverlay?.isPanelOpen == true
        lastImeVisible = imeVisible
        lastReadingAppActive = isBrowserReading

        val decision = InputScopeTracker.evaluate(
            InputScopeSnapshot(
                masterEnabled = cfg.masterEnabled,
                imeVisible = imeVisible,
                imeTopPx = imeTopPx,
                editableFocused = editableFocused,
                isPasswordFocused = isPassword,
                isSuppressedField = isSuppressedField,
                isDictationOrOrbitActive = isActive,
                dismissedForCurrentSession = dismissedForCurrentSession,
                hasTextSelection = hasSelection,
                isBrowserReadingActive = isBrowserReading,
                isPanelOpen = isPanelOpen
            )
        )

        val tapSummarizesNow = !imeVisible && (hasSelection || isBrowserReading)
        if (decision.visible) {
            cancelPendingHide()
            overlayManager?.showOrUpdate(decision.anchorImeTopPx)
            overlayManager?.setTapSummarizesMode(tapSummarizesNow)
            if (hasSelection && !isActive && !isPanelOpen && overlayManager?.isUserDragging != true) {
                val orb = overlayManager
                if (orb != null && panelOverlay?.isSelectionChipsVisible != true) {
                    panelOverlay?.showSelectionChips(orb.currentOrbCenterY, orb.isOrbOnRightSide)
                }
            } else if (!hasSelection) {
                panelOverlay?.hideSelectionChips()
            }
        } else {
            overlayManager?.setTapSummarizesMode(false)
            panelOverlay?.hideSelectionChips()
            if (decision.delayHideMs <= 0L) {
                cancelPendingHide()
                overlayManager?.hide()
            } else {
                scheduleHide(decision.delayHideMs)
            }
        }
    }

    private fun clearSessionDismiss() {
        dismissedForCurrentSession = false
        dismissedPackageName = null
        dismissedWindowId = -1
        dismissedFieldKey = null
    }

    private fun nodeFieldKey(node: AccessibilityNodeInfo?): String? {
        if (node == null) return null
        val pkg = node.packageName?.toString().orEmpty()
        val viewId = node.viewIdResourceName.orEmpty()
        if (viewId.isNotEmpty()) return "$pkg/$viewId"
        val r = Rect()
        node.getBoundsInScreen(r)
        return "$pkg/${node.className}/${r.left},${r.top},${r.right},${r.bottom}"
    }

    private fun isSystemOrImePackage(pkg: String): Boolean {
        val lower = pkg.lowercase()
        return lower == "com.android.systemui" ||
            lower.contains("inputmethod") ||
            lower.contains("keyboard") ||
            lower.contains("gboard") ||
            lower.contains("swiftkey")
    }

    private fun selectForegroundAppWindow(
        activeWindows: List<AccessibilityWindowInfo>
    ): AccessibilityWindowInfo? {
        return activeWindows
            .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            .sortedWith(
                compareByDescending<AccessibilityWindowInfo> { it.isFocused }
                    .thenByDescending { it.isActive }
                    .thenByDescending { it.layer }
            )
            .firstOrNull()
    }

    private fun findFocusedInputNodes(
        activeWindows: List<AccessibilityWindowInfo>
    ): Pair<AccessibilityNodeInfo?, AccessibilityNodeInfo?> {
        // Strictly prioritize the topmost foreground application window (isFocused -> isActive -> layer)
        // so switching from App 1 to App 2 never picks a lingering background window from App 1!
        val topApp = selectForegroundAppWindow(activeWindows)
        var rawFocused: AccessibilityNodeInfo? = null

        val topRoot = topApp?.root
        if (topRoot != null) {
            val focused = topRoot.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            if (focused != null) {
                rawFocused = focused
                findEditableWithin(focused)?.let { return rawFocused to it }
            }
        }

        val activeRoot = rootInActiveWindow
        if (activeRoot != null && activeRoot.windowId != topApp?.id) {
            val focused = activeRoot.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            if (focused != null) {
                if (rawFocused == null) rawFocused = focused
                findEditableWithin(focused)?.let { return rawFocused to it }
            }
        } else if (activeRoot != null && rawFocused == null) {
            val focused = activeRoot.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            if (focused != null) {
                rawFocused = focused
                findEditableWithin(focused)?.let { return rawFocused to it }
            }
        }

        // Only check remaining visible application windows (e.g., split-screen) if foreground had no FOCUS_INPUT
        val otherWindows = activeWindows
            .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.id != topApp?.id }
            .sortedByDescending { it.layer }
        for (w in otherWindows) {
            val focused = w.root?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: continue
            if (rawFocused == null) rawFocused = focused
            findEditableWithin(focused)?.let { return rawFocused to it }
        }
        return rawFocused to null
    }

    private fun findFocusedEditableNode(): AccessibilityNodeInfo? {
        val activeWindows = runCatching { windows }.getOrNull().orEmpty()
        return findFocusedInputNodes(activeWindows).second
    }

    private fun findFirstEditableInTopAppWindow(
        activeWindows: List<AccessibilityWindowInfo> = runCatching { windows }.getOrNull().orEmpty()
    ): AccessibilityNodeInfo? {
        val topRoot = selectForegroundAppWindow(activeWindows)?.root ?: rootInActiveWindow ?: return null
        return findEditableWithin(topRoot, requireFocused = true)
            ?: findEditableWithin(topRoot, requireFocused = false)
            ?: rootInActiveWindow?.takeIf { it.windowId != topRoot.windowId }?.let { fallback ->
                findEditableWithin(fallback, requireFocused = true)
                    ?: findEditableWithin(fallback, requireFocused = false)
            }
    }

    private fun findEditableWithin(
        node: AccessibilityNodeInfo,
        requireFocused: Boolean = false,
        depth: Int = 0
    ): AccessibilityNodeInfo? {
        if (depth > 18) return null
        val injector = textInjector ?: return null
        if ((node.isVisibleToUser || node.isFocused) &&
            injector.isEditableTextTarget(node) &&
            (!requireFocused || node.isFocused)
        ) {
            return node
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            findEditableWithin(child, requireFocused, depth + 1)?.let { return it }
        }
        return null
    }

    private fun isSuppressedVoiceFlowField(node: AccessibilityNodeInfo?): Boolean {
        if (node == null) return false
        if (node.packageName?.toString() != packageName) return false
        val desc = node.contentDescription?.toString().orEmpty()
        val hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            node.hintText?.toString().orEmpty()
        } else {
            ""
        }
        val viewId = node.viewIdResourceName.orEmpty()
        return desc.contains(SUPPRESS_MARKER, ignoreCase = true) ||
            hint.contains("API Key", ignoreCase = true) ||
            hint.contains("Base URL", ignoreCase = true) ||
            viewId.contains(SUPPRESS_MARKER, ignoreCase = true)
    }

    private fun scheduleHide(delayMs: Long) {
        if (pendingHideRunnable != null) return
        val runnable = Runnable {
            pendingHideRunnable = null
            if (!DictationBus.isSessionActive() && overlayManager?.isOrbitOpen != true) {
                overlayManager?.hide()
            }
        }
        pendingHideRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    private fun cancelPendingHide() {
        pendingHideRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingHideRunnable = null
    }

    companion object {
        private const val TAG = "VoiceFlowA11y"
        const val SUPPRESS_MARKER = "voiceflow_suppress_overlay"
    }
}
