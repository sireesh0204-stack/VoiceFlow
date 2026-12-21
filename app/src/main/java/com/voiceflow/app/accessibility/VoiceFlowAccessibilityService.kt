package com.voiceflow.app.accessibility

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.voiceflow.app.VoiceFlowApp
import com.voiceflow.app.data.OrbitExistingTextBehavior
import com.voiceflow.app.data.RefinementStyle
import com.voiceflow.app.overlay.FloatingOverlayManager
import com.voiceflow.app.service.DictationBus
import com.voiceflow.app.service.DictationForegroundService
import com.voiceflow.app.service.DictationState
import com.voiceflow.app.service.LiveBoxCommand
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

    private val mainHandler = Handler(Looper.getMainLooper())
    private var serviceScope: CoroutineScope? = null
    private var overlayManager: FloatingOverlayManager? = null
    private var textInjector: TextInjector? = null

    private var lastEditableNode: AccessibilityNodeInfo? = null
    private var activeBaseline: LiveBoxBaseline? = null
    private var lastLiveWriteMs: Long = 0L
    private var pendingHideRunnable: Runnable? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        DictationBus.setAccessibilityConnected(true)

        val app = VoiceFlowApp.instance
        textInjector = TextInjector(this)
        overlayManager = FloatingOverlayManager(
            context = this,
            settings = app.settings,
            onTapStartDictation = { style ->
                DictationForegroundService.startDictation(this, style)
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
            onKillFloatingButton = {
                app.settings.setMasterEnabled(false)
            },
            hasExistingFieldText = {
                currentFocusedFieldText().isNotBlank()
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
            app.settings.config.collect {
                evaluateTypingScope()
            }
        }

        evaluateTypingScope()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        // Capture focused/clicked editable source immediately before recomposition/overlay taps
        if (event.eventType == AccessibilityEvent.TYPE_VIEW_FOCUSED ||
            event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED
        ) {
            val src = event.source
            if (src != null) {
                findEditableWithin(src)?.let { editable ->
                    lastEditableNode = editable
                }
            }
        }

        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_FOCUSED,
            AccessibilityEvent.TYPE_VIEW_CLICKED,
            AccessibilityEvent.TYPE_WINDOWS_CHANGED,
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> {
                evaluateTypingScope()
            }
        }
    }

    override fun onInterrupt() {
        // Keep active dictation alive on transient accessibility interrupts
        if (!DictationBus.isSessionActive()) {
            overlayManager?.hide()
        }
    }

    override fun onDestroy() {
        DictationBus.setAccessibilityConnected(false)
        cancelPendingHide()
        overlayManager?.hide()
        serviceScope?.cancel()
        serviceScope = null
        lastEditableNode = null
        activeBaseline = null
        super.onDestroy()
    }

    private fun handleBoxCommand(cmd: LiveBoxCommand) {
        val injector = textInjector ?: return
        when (cmd) {
            is LiveBoxCommand.CaptureBaseline -> {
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
                Log.d(TAG, "Captured pinned baseline len=${text.length}, targetFound=${safeTarget != null}")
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
                    Log.d(TAG, "Direct live ACTION_SET_TEXT unsupported by this box; will paste on stop")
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

                val outcome = injector.commitFinal(
                    targetNode = target,
                    baselineText = if (cmd.replaceWholeField) null else baseline?.text,
                    baselineSelStart = baseline?.selStart ?: -1,
                    baselineSelEnd = baseline?.selEnd ?: -1,
                    text = cmd.text,
                    replaceWholeField = cmd.replaceWholeField
                )
                Log.d(TAG, "CommitFinalText outcome=$outcome len=${cmd.text.length}")

                when (outcome) {
                    InjectionOutcome.DIRECT_SET_TEXT,
                    InjectionOutcome.CLIPBOARD_PASTE -> {
                        DictationBus.showFeedback("Done", isError = false, durationMs = 1100L)
                    }
                    InjectionOutcome.COPIED_ONLY_FALLBACK -> {
                        DictationBus.showFeedback("Copied to clipboard", isError = false, durationMs = 1800L)
                    }
                }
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
        }
    }

    private fun handleOrbitStyleSelection(style: RefinementStyle) {
        val cfg = VoiceFlowApp.instance.settings.current
        val existingText = currentFocusedFieldText()
        val shouldRewriteExisting =
            cfg.orbitExistingTextBehavior == OrbitExistingTextBehavior.REWRITE_EXISTING_OR_DICTATE &&
                existingText.isNotBlank()

        if (shouldRewriteExisting) {
            DictationForegroundService.rewriteExisting(this, existingText, style)
        } else {
            DictationForegroundService.startDictation(this, style)
        }
    }

    private fun currentFocusedFieldText(): String {
        val node = resolveEditableTargetNode()
        return textInjector?.readNodeText(node)?.trim().orEmpty()
    }

    private fun resolvePinnedNode(baseline: LiveBoxBaseline): AccessibilityNodeInfo? {
        val injector = textInjector ?: return null
        val pinned = baseline.pinnedNode
        if (pinned != null && pinned.refresh() && injector.isEditableTextTarget(pinned)) {
            return pinned
        }
        // Fallback only if currently focused node belongs to the exact same window & explicit non-null viewId
        val focused = findFocusedEditableNode()
        if (focused != null &&
            baseline.pinnedWindowId >= 0 &&
            baseline.pinnedViewId != null &&
            focused.windowId == baseline.pinnedWindowId &&
            focused.viewIdResourceName == baseline.pinnedViewId
        ) {
            return focused
        }
        return null
    }

    private fun resolveEditableTargetNode(): AccessibilityNodeInfo? {
        // 1. Live focused editable node across application windows (never overlay windows!)
        findFocusedEditableNode()?.let { editable ->
            lastEditableNode = editable
            return editable
        }
        // 2. Cached node if still attached and editable
        val cached = lastEditableNode
        if (cached != null) {
            cached.refresh()
            if (textInjector?.isEditableTextTarget(cached) == true) {
                return cached
            }
        }
        // 3. Last resort: find any focused/visible editable node in the top application window
        findFirstEditableInTopAppWindow()?.let { editable ->
            lastEditableNode = editable
            return editable
        }
        return null
    }

    private fun evaluateTypingScope() {
        val app = VoiceFlowApp.instance
        val cfg = app.settings.current

        var imeVisible = false
        var imeTopPx: Int? = null
        val rect = Rect()

        val activeWindows = runCatching { windows }.getOrNull().orEmpty()
        for (w in activeWindows) {
            if (w.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
                w.getBoundsInScreen(rect)
                if (rect.height() > 80) {
                    imeVisible = true
                    imeTopPx = rect.top
                }
            }
        }

        val focusedEditable = findFocusedEditableNode()
        val focusedRaw = findRawFocusedInputNode()
        val isPassword = textInjector?.isPasswordField(focusedRaw) == true ||
            textInjector?.isPasswordField(focusedEditable) == true
        val editableFocused = focusedEditable != null && !isPassword
        if (editableFocused) {
            lastEditableNode = focusedEditable
        }
        val isSuppressedField = isSuppressedVoiceFlowField(focusedEditable ?: focusedRaw)
        val isActive = DictationBus.isSessionActive() || (overlayManager?.isOrbitOpen == true)

        val decision = InputScopeTracker.evaluate(
            InputScopeSnapshot(
                masterEnabled = cfg.masterEnabled,
                imeVisible = imeVisible,
                imeTopPx = imeTopPx,
                editableFocused = editableFocused,
                isPasswordFocused = isPassword,
                isSuppressedField = isSuppressedField,
                isDictationOrOrbitActive = isActive
            )
        )

        if (decision.visible) {
            cancelPendingHide()
            overlayManager?.showOrUpdate(decision.anchorImeTopPx)
        } else {
            if (decision.delayHideMs <= 0L) {
                cancelPendingHide()
                overlayManager?.hide()
            } else {
                scheduleHide(decision.delayHideMs)
            }
        }
    }

    private fun findRawFocusedInputNode(): AccessibilityNodeInfo? {
        val activeWindows = runCatching { windows }.getOrNull().orEmpty()
        val appWindows = activeWindows
            .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            .sortedByDescending { if (it.isFocused || it.isActive) 1 else 0 }

        for (w in appWindows) {
            w.root?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.let { return it }
        }
        return rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
    }

    private fun findFocusedEditableNode(): AccessibilityNodeInfo? {
        val activeWindows = runCatching { windows }.getOrNull().orEmpty()
        // Inspect application windows in priority order (active/focused first), skipping overlays & IME
        val appWindows = activeWindows
            .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            .sortedByDescending { if (it.isFocused || it.isActive) 1 else 0 }

        for (w in appWindows) {
            val root = w.root ?: continue
            val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            if (focused != null) {
                findEditableWithin(focused)?.let { return it }
            }
        }

        val rootFallback = rootInActiveWindow
        if (rootFallback != null) {
            val focused = rootFallback.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            if (focused != null) {
                findEditableWithin(focused)?.let { return it }
            }
        }
        return null
    }

    private fun findFirstEditableInTopAppWindow(): AccessibilityNodeInfo? {
        val activeWindows = runCatching { windows }.getOrNull().orEmpty()
        val topApp = activeWindows
            .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            .sortedByDescending { if (it.isFocused || it.isActive) 1 else 0 }
            .firstOrNull() ?: return null
        val root = topApp.root ?: return null
        return findEditableWithin(root, requireFocused = true) ?: findEditableWithin(root, requireFocused = false)
    }

    private fun findEditableWithin(
        node: AccessibilityNodeInfo,
        requireFocused: Boolean = false,
        depth: Int = 0
    ): AccessibilityNodeInfo? {
        if (depth > 8) return null
        val injector = textInjector ?: return null
        if (injector.isEditableTextTarget(node) && (!requireFocused || node.isFocused)) {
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
