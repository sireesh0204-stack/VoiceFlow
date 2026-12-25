package com.voiceflow.app.ime

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.os.SystemClock
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.voiceflow.app.R
import com.voiceflow.app.VoiceFlowApp
import com.voiceflow.app.data.ApiProviderType
import com.voiceflow.app.data.AppThemeMode
import com.voiceflow.app.data.ClipboardClip
import com.voiceflow.app.data.KeyboardHeightMode
import com.voiceflow.app.data.KeyboardPillId
import com.voiceflow.app.data.ObsidianProjectLinkFormatter
import com.voiceflow.app.data.RefinementStyle
import com.voiceflow.app.data.SavedSnippet
import com.voiceflow.app.data.ScratchpadNote
import com.voiceflow.app.data.UsageCallType
import com.voiceflow.app.overlay.RadialOrbitView
import com.voiceflow.app.provider.PhraseRewriteService
import com.voiceflow.app.provider.SmartReplyOption
import com.voiceflow.app.service.DictationBus
import com.voiceflow.app.service.DictationForegroundService
import com.voiceflow.app.service.DictationState
import com.voiceflow.app.service.LiveBoxCommand
import com.voiceflow.app.service.SummaryEvent
import com.voiceflow.app.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * 100% Bank-Safe & Play-Protect-Clean VoiceFlow Keyboard (`InputMethodService`).
 * Zero `AccessibilityService` permission required — works across every app and banking app.
 *
 * Features:
 * - Horizontally scrollable top bar with 8 muted, outline-free, roomy, soft-shadowed pills:
 *   Tones, Fix, Summarize, Clipboard, Snippets, Reply, Translate, Scratchpad.
 * - Swappable roomy center deck matching configured height (`Compact` / `Standard` / `Tall`)
 *   and active theme (`Pitch Black` / `Graphite` / `Titanium Liquid Glass`).
 * - Bottom dock: [ABC] [Space]  [3D Aurora Mic Pill]  [⌫] [↵], padded cleanly above system nav bar.
 */
class VoiceFlowImeService : InputMethodService() {

    private enum class DeckMode {
        VOICE,
        TONES,
        CLIPBOARD,
        SUMMARY,
        SNIPPETS,
        REPLY,
        TRANSLATE,
        SCRATCHPAD
    }

    private enum class VoiceCaptureTarget {
        HOST_FIELD,
        SCRATCHPAD,
        SNIPPET_DRAFT
    }

    private data class ImeThemePalette(
        val rootColors: IntArray,
        val deckColor: Int,
        val deckStrokeColor: Int,
        val cardColor: Int,
        val cardHighlightColor: Int,
        val utilityBgColor: Int,
        val primaryTextColor: Int,
        val secondaryTextColor: Int,
        val hintTextColor: Int,
        val accentTextColor: Int
    )

    private data class TopPillSpec(
        val id: KeyboardPillId,
        val label: String,
        val activeDeck: DeckMode?,
        val jewelColor: Int,
        val rimColor: Int,
        val onClick: () -> Unit
    )

    private var serviceScope: CoroutineScope? = null
    private var rootContainer: AuroraKeyboardRootLayout? = null
    private var actionScrollView: HorizontalScrollView? = null
    private var topBarRow: LinearLayout? = null
    private var currentPillOrder: MutableList<KeyboardPillId> = KeyboardPillId.DEFAULT_ORDER.toMutableList()
    private var isDraggingPill: Boolean = false
    private var statusTextView: TextView? = null
    private var micMeterView: TextView? = null
    private var undoButtonView: TextView? = null
    private var transcriptScrollView: ScrollView? = null
    private var liveTranscriptView: TextView? = null
    private var deckHost: FrameLayout? = null
    private var activeDeckView: View? = null
    private var lastRenderedDeck: DeckMode? = null
    private var orbView: RadialOrbitView? = null
    private var utilityViews: MutableList<Pair<TextView, Int>> = mutableListOf()

    private val deckEnterInterpolator = DecelerateInterpolator()
    private val pressDownInterpolator = DecelerateInterpolator()
    private val pressUpInterpolator = OvershootInterpolator(2.1f)

    private val backspaceHandler = Handler(Looper.getMainLooper())
    private var backspaceRepeating: Boolean = false
    private var backspaceHoldStartMs: Long = 0L
    private var backspaceViewRef: View? = null
    private val backspaceRepeatRunnable = object : Runnable {
        override fun run() {
            if (!backspaceRepeating) return
            val ic = currentInputConnection
            if (ic == null) {
                stopBackspaceRepeat()
                return
            }
            val heldMs = SystemClock.uptimeMillis() - backspaceHoldStartMs
            if (heldMs >= BACKSPACE_WORD_MODE_MS) {
                val deleted = deletePreviousWord(ic)
                if (!deleted) {
                    stopBackspaceRepeat()
                    return
                }
                backspaceViewRef?.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                backspaceHandler.postDelayed(this, BACKSPACE_WORD_INTERVAL_MS)
            } else {
                deleteOneCharOrSelection(ic)
                backspaceHandler.postDelayed(this, BACKSPACE_CHAR_INTERVAL_MS)
            }
        }
    }

    private val meterHandler = Handler(Looper.getMainLooper())
    private var meterPolling: Boolean = false
    private val meterTickRunnable = object : Runnable {
        override fun run() {
            val st = DictationBus.state.value
            val keepPolling = isInputViewShown &&
                (st is DictationState.Connecting || st is DictationState.Listening)
            if (!keepPolling) {
                meterPolling = false
                updateMicMeterViews(st)
                return
            }
            updateMicMeterViews(st)
            meterHandler.postDelayed(this, 85L)
        }
    }

    private var currentTheme: AppThemeMode = AppThemeMode.GRAPHITE
    private var currentHeightMode: KeyboardHeightMode = KeyboardHeightMode.STANDARD
    private var currentDeck: DeckMode = DeckMode.VOICE

    private var lastUndoText: String? = null
    private var lastTranscriptText: String = ""
    private var voiceCaptureTarget: VoiceCaptureTarget = VoiceCaptureTarget.HOST_FIELD

    // Cross-deck feedback pill state
    private var activeToastMessage: String? = null
    private var activeToastIsError: Boolean = false
    private var deckToastView: TextView? = null
    private val hideToastRunnable = Runnable {
        activeToastMessage = null
        deckToastView?.visibility = View.GONE
    }

    // Inline Snippet Composer state
    private var isSnippetComposerOpen: Boolean = false
    private var snippetDraftText: String = ""
    private var snippetLivePreviewView: TextView? = null

    // Scratchpad live capture state
    private var scratchpadLiveDraft: String = ""
    private var scratchpadLiveStatusView: TextView? = null
    private var scratchpadMicMeterView: TextView? = null
    private var scratchpadLivePreviewView: TextView? = null
    private var captureSessionPending: Boolean = false

    private fun isRecordingFor(target: VoiceCaptureTarget): Boolean =
        voiceCaptureTarget == target && (captureSessionPending || DictationBus.isSessionActive())

    // Summary deck state
    private var summaryLoading: Boolean = false
    private var summaryTitle: String = "Summary"
    private var summaryBody: String = ""
    private var summaryIsError: Boolean = false

    // Tones 5-card stack state
    private var tonesSourceText: String = ""
    private var tonesLoading: Boolean = false
    private var tonesError: String? = null
    private val tonesResults: LinkedHashMap<RefinementStyle, String> = linkedMapOf()
    private val tonesRecreating: MutableSet<RefinementStyle> = mutableSetOf()

    // Smart Reply state
    private var replySourceText: String = ""
    private var replyLoading: Boolean = false
    private var replyError: String? = null
    private var replyOptions: List<SmartReplyOption> = emptyList()

    // Translate state
    private var translateSourceText: String = ""
    private var translateResultText: String = ""
    private var translateTargetLang: String = "English"
    private var translateLoading: Boolean = false
    private var translateError: String? = null

    // Scratchpad checklist state
    private val scratchpadConvertingIds: MutableSet<String> = mutableSetOf()

    private val density: Float
        get() = resources.displayMetrics.density

    private val courierTypeface: Typeface by lazy {
        runCatching { ResourcesCompat.getFont(this, R.font.courier_prime) }
            .getOrNull() ?: Typeface.MONOSPACE
    }

    private fun dp(v: Float): Int = (v * density).roundToInt()

    private fun themePalette(): ImeThemePalette = when (currentTheme) {
        AppThemeMode.PITCH_BLACK -> ImeThemePalette(
            rootColors = intArrayOf(Color.parseColor("#000000"), Color.parseColor("#000000")),
            deckColor = Color.argb(208, 9, 10, 15),
            deckStrokeColor = Color.argb(42, 255, 255, 255),
            cardColor = Color.argb(214, 14, 16, 23),
            cardHighlightColor = Color.argb(218, 24, 23, 27),
            utilityBgColor = Color.argb(204, 14, 15, 22),
            primaryTextColor = Color.parseColor("#F1F5F9"),
            secondaryTextColor = Color.parseColor("#A3B1C6"),
            hintTextColor = Color.parseColor("#73849C"),
            accentTextColor = Color.parseColor("#8AB4F8")
        )
        AppThemeMode.GRAPHITE -> ImeThemePalette(
            rootColors = intArrayOf(Color.parseColor("#090C14"), Color.parseColor("#090C14")),
            deckColor = Color.argb(204, 12, 16, 28),
            deckStrokeColor = Color.argb(46, 226, 232, 240),
            cardColor = Color.argb(212, 16, 22, 36),
            cardHighlightColor = Color.argb(216, 27, 30, 38),
            utilityBgColor = Color.argb(200, 16, 21, 35),
            primaryTextColor = Color.parseColor("#F1F5F9"),
            secondaryTextColor = Color.parseColor("#B1BFCF"),
            hintTextColor = Color.parseColor("#7D8FA8"),
            accentTextColor = Color.parseColor("#93B4E8")
        )
        AppThemeMode.TITANIUM_GLASS -> ImeThemePalette(
            rootColors = intArrayOf(
                Color.parseColor("#1A212E"),
                Color.parseColor("#141A24"),
                Color.parseColor("#1D2533")
            ),
            deckColor = Color.argb(198, 24, 31, 45),
            deckStrokeColor = Color.argb(92, 226, 234, 246),
            cardColor = Color.argb(210, 29, 37, 52),
            cardHighlightColor = Color.argb(214, 39, 44, 54),
            utilityBgColor = Color.argb(202, 28, 36, 51),
            primaryTextColor = Color.parseColor("#F5F8FC"),
            secondaryTextColor = Color.parseColor("#D5DFEB"),
            hintTextColor = Color.parseColor("#9FB0C4"),
            accentTextColor = Color.parseColor("#BFD3F2")
        )
    }

    override fun onCreate() {
        super.onCreate()
        val cfg = VoiceFlowApp.instance.settings.current
        currentTheme = cfg.appThemeMode
        currentHeightMode = cfg.keyboardHeightMode
        translateTargetLang = cfg.translateTargetLanguage
        currentPillOrder = KeyboardPillId.normalizeOrder(cfg.topBarPillOrder).toMutableList()

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        serviceScope = scope

        scope.launch {
            VoiceFlowApp.instance.settings.config.collect { latest ->
                val themeChanged = latest.appThemeMode != currentTheme
                val heightChanged = latest.keyboardHeightMode != currentHeightMode
                val orderChanged = !isDraggingPill &&
                    KeyboardPillId.normalizeOrder(latest.topBarPillOrder) != currentPillOrder
                currentTheme = latest.appThemeMode
                currentHeightMode = latest.keyboardHeightMode
                translateTargetLang = latest.translateTargetLanguage
                if (orderChanged) {
                    currentPillOrder = KeyboardPillId.normalizeOrder(latest.topBarPillOrder).toMutableList()
                }
                if (themeChanged || heightChanged || orderChanged) {
                    applyRootTheme()
                    if (!isDraggingPill) rebuildTopBar()
                    applyUtilityTheme()
                    if (themeChanged || heightChanged) renderDeck()
                }
            }
        }

        scope.launch {
            DictationBus.state.collect { state ->
                if (DictationBus.externalCaptureActive) return@collect
                orbView?.updateDictationState(state)
                val active = state is DictationState.Connecting ||
                    state is DictationState.Listening ||
                    state is DictationState.Processing
                rootContainer?.setActive(active)
                if (state is DictationState.Connecting || state is DictationState.Listening) {
                    startMicMeterPolling()
                } else {
                    stopMicMeterPolling()
                }
                updateStatusBanner(state)
                updateMicMeterViews(state)
                if (state is DictationState.Feedback) {
                    showDeckToast(
                        state.message,
                        state.isError,
                        durationMs = if (state.isError) 4500L else 1500L
                    )
                    if (state.isError) {
                        captureSessionPending = false
                        voiceCaptureTarget = VoiceCaptureTarget.HOST_FIELD
                        if (currentDeck == DeckMode.SCRATCHPAD || (currentDeck == DeckMode.SNIPPETS && isSnippetComposerOpen)) {
                            renderDeck()
                        } else if (currentDeck == DeckMode.VOICE && lastTranscriptText.isBlank()) {
                            showErrorInTranscriptView(state.message)
                        }
                    }
                }
                if (state is DictationState.Connecting || state is DictationState.Processing) {
                    captureSessionPending = false
                    if (currentDeck == DeckMode.SCRATCHPAD || (currentDeck == DeckMode.SNIPPETS && isSnippetComposerOpen)) {
                        renderDeck()
                    }
                }
                if (state is DictationState.Listening) {
                    captureSessionPending = false
                    val preview = state.displayPreview.trim()
                    if (preview.isNotEmpty()) {
                        lastTranscriptText = preview
                        when (voiceCaptureTarget) {
                            VoiceCaptureTarget.HOST_FIELD -> updateTranscriptView(preview)
                            VoiceCaptureTarget.SCRATCHPAD -> {
                                scratchpadLiveDraft = preview
                                val tv = scratchpadLivePreviewView
                                if (tv != null) tv.text = preview else if (currentDeck == DeckMode.SCRATCHPAD) renderDeck()
                            }
                            VoiceCaptureTarget.SNIPPET_DRAFT -> {
                                snippetDraftText = preview
                                val tv = snippetLivePreviewView
                                if (tv != null) tv.text = preview else if (currentDeck == DeckMode.SNIPPETS && isSnippetComposerOpen) renderDeck()
                            }
                        }
                    } else if (currentDeck == DeckMode.SCRATCHPAD || (currentDeck == DeckMode.SNIPPETS && isSnippetComposerOpen)) {
                        renderDeck()
                    }
                } else if (state is DictationState.Idle &&
                    voiceCaptureTarget != VoiceCaptureTarget.HOST_FIELD &&
                    !captureSessionPending &&
                    (currentDeck == DeckMode.SCRATCHPAD || currentDeck == DeckMode.SNIPPETS)
                ) {
                    renderDeck()
                }
            }
        }
        scope.launch {
            VoiceFlowApp.instance.snippets.snippets.collect {
                if (isInputViewShown && currentDeck == DeckMode.SNIPPETS && !isSnippetComposerOpen) {
                    renderDeck()
                }
            }
        }
        scope.launch {
            VoiceFlowApp.instance.scratchpad.notes.collect {
                if (isInputViewShown && currentDeck == DeckMode.SCRATCHPAD) {
                    renderDeck()
                }
            }
        }
        scope.launch {
            DictationBus.boxCommands.collect { cmd ->
                handleImeBoxCommand(cmd)
            }
        }
        scope.launch {
            DictationBus.summaryEvents.collect { evt ->
                when (evt) {
                    is SummaryEvent.Loading -> {
                        summaryLoading = true
                        summaryIsError = false
                        summaryTitle = evt.sourceLabel
                        summaryBody = ""
                        if (isInputViewShown) {
                            currentDeck = DeckMode.SUMMARY
                            rebuildTopBar()
                            renderDeck()
                        }
                    }
                    is SummaryEvent.Result -> {
                        summaryLoading = false
                        summaryIsError = false
                        summaryTitle = evt.sourceLabel
                        summaryBody = evt.summaryText
                        if (isInputViewShown) {
                            currentDeck = DeckMode.SUMMARY
                            rebuildTopBar()
                            renderDeck()
                        }
                    }
                    is SummaryEvent.Error -> {
                        summaryLoading = false
                        summaryIsError = true
                        summaryTitle = "Error"
                        summaryBody = evt.message
                        if (isInputViewShown) {
                            currentDeck = DeckMode.SUMMARY
                            rebuildTopBar()
                            renderDeck()
                        }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        stopMicMeterPolling()
        stopBackspaceRepeat()
        cancelDeckTransition()
        deckToastView?.removeCallbacks(hideToastRunnable)
        rootContainer?.setRunning(false)
        if (DictationBus.isSessionActive()) {
            DictationForegroundService.cancel(this)
        }
        serviceScope?.cancel()
        serviceScope = null
        super.onDestroy()
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onCreateInputView(): View {
        val cfg = VoiceFlowApp.instance.settings.current
        currentTheme = cfg.appThemeMode
        currentHeightMode = cfg.keyboardHeightMode
        translateTargetLang = cfg.translateTargetLanguage
        currentPillOrder = KeyboardPillId.normalizeOrder(cfg.topBarPillOrder).toMutableList()
        isDraggingPill = false
        utilityViews.clear()

        val basePadH = dp(14f)
        val basePadTop = dp(12f)
        val minBottomPad = dp(34f)

        val root = AuroraKeyboardRootLayout(this).apply {
            setThemeMode(currentTheme)
            setRunning(true)
            setPadding(basePadH, basePadTop, basePadH, minBottomPad)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setOnApplyWindowInsetsListener { v, insets ->
                val navBottom = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    insets.getInsets(WindowInsets.Type.navigationBars()).bottom
                } else {
                    @Suppress("DEPRECATION")
                    insets.systemWindowInsetBottom
                }
                val safeNavBottom = navBottom.coerceIn(0, dp(64f))
                v.setPadding(basePadH, basePadTop, basePadH, maxOf(minBottomPad, safeNavBottom + dp(26f)))
                insets
            }
        }
        rootContainer = root
        root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit
            override fun onViewDetachedFromWindow(v: View) {
                stopBackspaceRepeat()
                cancelDeckTransition()
                resetTopBarPillState()
            }
        })
        applyRootTheme()

        // 1. TOP BAR: Horizontally scrollable 8 muted, slightly dull, outline-free, roomy pills (long-hold drag to reorder)
        val actionScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            clipChildren = false
            clipToPadding = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10f) }
        }
        actionScrollView = actionScroll
        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            clipChildren = false
            clipToPadding = false
            setPadding(dp(4f), dp(6f), dp(8f), dp(10f))
        }
        topBarRow = actionRow
        actionScroll.addView(actionRow)
        root.addView(actionScroll)
        rebuildTopBar()

        // 2. CENTER: Swappable Roomy Deck Host (constant configured height across ALL decks)
        val host = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12f) }
        }
        deckHost = host
        root.addView(host)

        // 3. BOTTOM DOCK: [ABC] [Space]   [3D Aurora Mic Pill]   [⌫] [↵]
        val palette = themePalette()
        val bottomDock = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            clipChildren = false
            clipToPadding = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val abcBtn = makeUtilityPill("ABC", palette.secondaryTextColor) {
            switchBackToPreviousKeyboard()
        }.apply {
            setPadding(dp(6f), 0, dp(6f), 0)
            layoutParams = LinearLayout.LayoutParams(dp(58f), dp(46f))
            setOnLongClickListener {
                showKeyboardPicker()
                true
            }
        }
        utilityViews.add(abcBtn to palette.secondaryTextColor)
        bottomDock.addView(abcBtn)
        bottomDock.addView(View(this), LinearLayout.LayoutParams(dp(8f), 1))

        val spaceBtn = makeUtilityPill("Space", palette.primaryTextColor) {
            currentInputConnection?.commitText(" ", 1)
        }.apply {
            setPadding(dp(8f), 0, dp(8f), 0)
            layoutParams = LinearLayout.LayoutParams(0, dp(46f), 1f)
        }
        utilityViews.add(spaceBtn to palette.primaryTextColor)
        bottomDock.addView(spaceBtn)
        bottomDock.addView(View(this), LinearLayout.LayoutParams(dp(8f), 1))

        val orb = RadialOrbitView(this).apply {
            setMode(RadialOrbitView.DisplayMode.COMPACT_ORB)
            updateDictationState(DictationBus.state.value)
            clipToOutline = false
            layoutParams = LinearLayout.LayoutParams(
                this@VoiceFlowImeService.dp(108f),
                this@VoiceFlowImeService.dp(62f)
            )
            setOnClickListener {
                if (isPasswordField()) {
                    DictationBus.showFeedback("Disabled on password fields", isError = true)
                    showDeckToast("Disabled on password fields", isError = true)
                    return@setOnClickListener
                }
                if (DictationBus.isSessionActive() || captureSessionPending) {
                    captureSessionPending = false
                    DictationForegroundService.stopAndInsert(this@VoiceFlowImeService)
                    return@setOnClickListener
                }
                when (currentDeck) {
                    DeckMode.SCRATCHPAD -> {
                        startScratchpadRecording()
                    }
                    DeckMode.SNIPPETS -> {
                        isSnippetComposerOpen = true
                        startSnippetDictation()
                    }
                    else -> {
                        voiceCaptureTarget = VoiceCaptureTarget.HOST_FIELD
                        if (currentDeck != DeckMode.VOICE) {
                            currentDeck = DeckMode.VOICE
                            rebuildTopBar()
                            renderDeck()
                        }
                        lastTranscriptText = ""
                        updateTranscriptView("")
                        val started = DictationForegroundService.startDictation(
                            this@VoiceFlowImeService,
                            RefinementStyle.NONE
                        )
                        if (!started) {
                            captureSessionPending = false
                            voiceCaptureTarget = VoiceCaptureTarget.HOST_FIELD
                        }
                    }
                }
            }
        }
        orbView = orb
        bottomDock.addView(orb)
        bottomDock.addView(View(this), LinearLayout.LayoutParams(dp(8f), 1))

        val backspaceBtn = makeUtilityPill("⌫", palette.primaryTextColor) {
            currentInputConnection?.let(::deleteOneCharOrSelection)
        }.apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            includeFontPadding = false
            setPadding(0, 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, dp(46f), 0.85f)
            contentDescription = "Backspace"
        }
        attachBackspaceTouchHandler(backspaceBtn)
        backspaceViewRef = backspaceBtn
        utilityViews.add(backspaceBtn to palette.primaryTextColor)
        bottomDock.addView(backspaceBtn)
        bottomDock.addView(View(this), LinearLayout.LayoutParams(dp(8f), 1))

        val enterBtn = makeUtilityPill("↵", palette.accentTextColor) {
            val ic = currentInputConnection ?: return@makeUtilityPill
            val info = currentInputEditorInfo
            val actionId = info?.imeOptions?.and(EditorInfo.IME_MASK_ACTION) ?: EditorInfo.IME_ACTION_NONE
            if (actionId != EditorInfo.IME_ACTION_NONE && actionId != EditorInfo.IME_ACTION_UNSPECIFIED &&
                (info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) == 0
            ) {
                ic.performEditorAction(actionId)
            } else {
                ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
                ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
            }
        }.apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 21f)
            includeFontPadding = false
            setPadding(0, 0, 0, dp(1f))
            layoutParams = LinearLayout.LayoutParams(dp(58f), dp(46f))
            contentDescription = "Return"
        }
        utilityViews.add(enterBtn to palette.accentTextColor)
        bottomDock.addView(enterBtn)
        root.addView(bottomDock)

        root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            val targetOrb = orbView ?: return@addOnLayoutChangeListener
            val cx = bottomDock.left + targetOrb.left + targetOrb.width / 2f
            val cy = bottomDock.top + targetOrb.top + targetOrb.height / 2f
            root.setOriginPx(cx, cy)
        }

        lastRenderedDeck = null
        renderDeck()
        return root
    }

    private fun applyRootTheme() {
        rootContainer?.setThemeMode(currentTheme)
    }

    private fun applyUtilityTheme() {
        val palette = themePalette()
        utilityViews.forEachIndexed { idx, (tv, _) ->
            val tint = when (idx) {
                0 -> palette.secondaryTextColor
                3 -> palette.accentTextColor
                else -> palette.primaryTextColor
            }
            tv.setTextColor(tint)
            tv.background = GradientDrawable().apply {
                cornerRadius = dp(14f).toFloat()
                setColor(palette.utilityBgColor)
            }
        }
    }

    private fun blendColor(baseColor: Int, tintColor: Int, ratio: Float): Int {
        val r = ratio.coerceIn(0f, 1f)
        val inv = 1f - r
        val red = (Color.red(baseColor) * inv + Color.red(tintColor) * r).roundToInt().coerceIn(0, 255)
        val green = (Color.green(baseColor) * inv + Color.green(tintColor) * r).roundToInt().coerceIn(0, 255)
        val blue = (Color.blue(baseColor) * inv + Color.blue(tintColor) * r).roundToInt().coerceIn(0, 255)
        return Color.rgb(red, green, blue)
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    private fun buildPillVisualColors(
        jewelColor: Int,
        rimColor: Int,
        isActive: Boolean
    ): Triple<IntArray, Int, Int> {
        return when (currentTheme) {
            AppThemeMode.PITCH_BLACK -> {
                val startBase = if (isActive) Color.parseColor("#131822") else Color.parseColor("#0E121A")
                val endBase = if (isActive) Color.parseColor("#19202E") else Color.parseColor("#141923")
                val gradient = intArrayOf(
                    blendColor(startBase, jewelColor, if (isActive) 0.36f else 0.20f),
                    blendColor(endBase, jewelColor, if (isActive) 0.50f else 0.32f)
                )
                val stroke = withAlpha(
                    blendColor(Color.WHITE, rimColor, 0.65f),
                    if (isActive) 140 else 58
                )
                val textColor = if (isActive) Color.WHITE else Color.parseColor("#E6ECF5")
                Triple(gradient, stroke, textColor)
            }
            AppThemeMode.GRAPHITE -> {
                val startBase = if (isActive) Color.parseColor("#1A2232") else Color.parseColor("#141B29")
                val endBase = if (isActive) Color.parseColor("#222D42") else Color.parseColor("#1B2435")
                val gradient = intArrayOf(
                    blendColor(startBase, jewelColor, if (isActive) 0.36f else 0.20f),
                    blendColor(endBase, jewelColor, if (isActive) 0.48f else 0.32f)
                )
                val stroke = withAlpha(
                    blendColor(Color.parseColor("#E2E8F0"), rimColor, 0.62f),
                    if (isActive) 148 else 64
                )
                val textColor = if (isActive) Color.WHITE else Color.parseColor("#E9EFF8")
                Triple(gradient, stroke, textColor)
            }
            AppThemeMode.TITANIUM_GLASS -> {
                val startBase = if (isActive) Color.parseColor("#263042") else Color.parseColor("#202938")
                val endBase = if (isActive) Color.parseColor("#313E55") else Color.parseColor("#2A3548")
                val gradient = intArrayOf(
                    blendColor(startBase, jewelColor, if (isActive) 0.34f else 0.20f),
                    blendColor(endBase, jewelColor, if (isActive) 0.46f else 0.30f)
                )
                val stroke = withAlpha(
                    blendColor(Color.parseColor("#F1F5F9"), rimColor, 0.48f),
                    if (isActive) 172 else 88
                )
                val textColor = if (isActive) Color.WHITE else Color.parseColor("#F4F7FC")
                Triple(gradient, stroke, textColor)
            }
        }
    }

    private fun rebuildTopBar() {
        val row = topBarRow ?: return
        row.removeAllViews()

        val specsById = mapOf(
            KeyboardPillId.TONES to TopPillSpec(
                id = KeyboardPillId.TONES,
                label = "Tones",
                activeDeck = DeckMode.TONES,
                jewelColor = Color.parseColor("#2563EB"),
                rimColor = Color.parseColor("#60A5FA")
            ) { toggleOrOpenTonesDeck() },
            KeyboardPillId.FIX to TopPillSpec(
                id = KeyboardPillId.FIX,
                label = "Fix",
                activeDeck = null,
                jewelColor = Color.parseColor("#0891B2"),
                rimColor = Color.parseColor("#22D3EE")
            ) { triggerQuickFix() },
            KeyboardPillId.SUMMARIZE to TopPillSpec(
                id = KeyboardPillId.SUMMARIZE,
                label = "Summarize",
                activeDeck = DeckMode.SUMMARY,
                jewelColor = Color.parseColor("#C26B08"),
                rimColor = Color.parseColor("#F59E0B")
            ) {
                if (currentDeck == DeckMode.SUMMARY) {
                    switchDeck(DeckMode.VOICE)
                } else {
                    triggerSummarizeFromBox()
                }
            },
            KeyboardPillId.CLIPBOARD to TopPillSpec(
                id = KeyboardPillId.CLIPBOARD,
                label = "Clipboard",
                activeDeck = DeckMode.CLIPBOARD,
                jewelColor = Color.parseColor("#BE123C"),
                rimColor = Color.parseColor("#FB7185")
            ) {
                if (currentDeck == DeckMode.CLIPBOARD) {
                    switchDeck(DeckMode.VOICE)
                } else {
                    openClipboardDeck()
                }
            },
            KeyboardPillId.SNIPPETS to TopPillSpec(
                id = KeyboardPillId.SNIPPETS,
                label = "Snippets",
                activeDeck = DeckMode.SNIPPETS,
                jewelColor = Color.parseColor("#059669"),
                rimColor = Color.parseColor("#34D399")
            ) {
                switchDeck(if (currentDeck == DeckMode.SNIPPETS) DeckMode.VOICE else DeckMode.SNIPPETS)
            },
            KeyboardPillId.REPLY to TopPillSpec(
                id = KeyboardPillId.REPLY,
                label = "Reply",
                activeDeck = DeckMode.REPLY,
                jewelColor = Color.parseColor("#6D28D9"),
                rimColor = Color.parseColor("#A78BFA")
            ) {
                if (currentDeck == DeckMode.REPLY) {
                    switchDeck(DeckMode.VOICE)
                } else {
                    openReplyDeck()
                }
            },
            KeyboardPillId.TRANSLATE to TopPillSpec(
                id = KeyboardPillId.TRANSLATE,
                label = "Translate",
                activeDeck = DeckMode.TRANSLATE,
                jewelColor = Color.parseColor("#0369A1"),
                rimColor = Color.parseColor("#38BDF8")
            ) {
                if (currentDeck == DeckMode.TRANSLATE) {
                    switchDeck(DeckMode.VOICE)
                } else {
                    openTranslateDeck()
                }
            },
            KeyboardPillId.SCRATCHPAD to TopPillSpec(
                id = KeyboardPillId.SCRATCHPAD,
                label = "Scratchpad",
                activeDeck = DeckMode.SCRATCHPAD,
                jewelColor = Color.parseColor("#64748B"),
                rimColor = Color.parseColor("#E5C07B")
            ) {
                switchDeck(if (currentDeck == DeckMode.SCRATCHPAD) DeckMode.VOICE else DeckMode.SCRATCHPAD)
            }
        )

        val ordered = KeyboardPillId.normalizeOrder(currentPillOrder)
        currentPillOrder = ordered.toMutableList()
        val gapPx = dp(9f)

        ordered.forEach { pillId ->
            val spec = specsById[pillId] ?: return@forEach
            val isActive = spec.activeDeck != null && spec.activeDeck == currentDeck
            val (colors, strokeColor, textColor) = buildPillVisualColors(
                jewelColor = spec.jewelColor,
                rimColor = spec.rimColor,
                isActive = isActive
            )
            val pillView = makeMutedGlarePill(
                text = spec.label,
                colors = colors,
                strokeColor = strokeColor,
                textColor = textColor,
                dotColor = blendColor(Color.WHITE, spec.rimColor, 0.45f),
                isActive = isActive,
                onClick = spec.onClick
            )
            attachPillReorderTouchHandler(pillView, row, gapPx, spec.onClick)
            row.addView(
                pillView,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { rightMargin = gapPx }
            )
        }
    }

    private fun attachPillReorderTouchHandler(
        pillView: View,
        row: LinearLayout,
        gapPx: Int,
        onTap: () -> Unit
    ) {
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop.toFloat()
        val edgeZonePx = dp(44f).toFloat()
        val autoScrollStepPx = dp(10f)
        val scrollLoc = IntArray(2)

        var downRawX = 0f
        var downRawY = 0f
        var lastRawX = 0f
        var lastAnchorRawX = 0f
        var movedPastSlop = false
        var dragStarted = false

        val longPressRunnable = Runnable {
            if (!movedPastSlop && !isDraggingPill) {
                dragStarted = true
                isDraggingPill = true
                lastAnchorRawX = lastRawX
                actionScrollView?.requestDisallowInterceptTouchEvent(true)
                pillView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                pillView.translationZ = dp(12f).toFloat()
                pillView.animate().cancel()
                pillView.animate()
                    .scaleX(1.08f)
                    .scaleY(1.08f)
                    .alpha(0.95f)
                    .setDuration(110L)
                    .setInterpolator(pressUpInterpolator)
                    .start()
                DictationBus.showFeedback("Drag left or right to reorder", isError = false, durationMs = 1100L)
            }
        }

        pillView.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    lastRawX = event.rawX
                    movedPastSlop = false
                    dragStarted = false
                    v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    animatePressDown(v, 0.94f)
                    v.postDelayed(longPressRunnable, 300L)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    lastRawX = event.rawX
                    if (!dragStarted) {
                        val dist = hypot((event.rawX - downRawX).toDouble(), (event.rawY - downRawY).toDouble()).toFloat()
                        if (dist > touchSlop) {
                            movedPastSlop = true
                            v.removeCallbacks(longPressRunnable)
                            animatePressRelease(v)
                        }
                        false
                    } else {
                        val scrollView = actionScrollView
                        if (scrollView != null) {
                            scrollView.getLocationOnScreen(scrollLoc)
                            val leftEdge = scrollLoc[0].toFloat()
                            val rightEdge = leftEdge + scrollView.width
                            val beforeScroll = scrollView.scrollX
                            when {
                                event.rawX < leftEdge + edgeZonePx -> scrollView.scrollBy(-autoScrollStepPx, 0)
                                event.rawX > rightEdge - edgeZonePx -> scrollView.scrollBy(autoScrollStepPx, 0)
                            }
                            val actualDx = scrollView.scrollX - beforeScroll
                            if (actualDx != 0) {
                                lastAnchorRawX -= actualDx
                            }
                        }

                        v.translationX = event.rawX - lastAnchorRawX

                        val dragIndex = row.indexOfChild(v)
                        if (dragIndex in 0 until row.childCount) {
                            val dragCenterX = v.left + v.width / 2f + v.translationX
                            if (dragIndex < row.childCount - 1) {
                                val nextView = row.getChildAt(dragIndex + 1)
                                if (dragCenterX > nextView.left + nextView.width * 0.5f) {
                                    val tmp = currentPillOrder[dragIndex]
                                    currentPillOrder[dragIndex] = currentPillOrder[dragIndex + 1]
                                    currentPillOrder[dragIndex + 1] = tmp

                                    val shift = nextView.width + gapPx
                                    lastAnchorRawX += shift
                                    v.translationX = event.rawX - lastAnchorRawX

                                    row.removeViewAt(dragIndex)
                                    row.addView(v, dragIndex + 1)

                                    nextView.translationX = (v.width + gapPx).toFloat()
                                    nextView.animate().translationX(0f).setDuration(130L).start()
                                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                }
                            } else if (dragIndex > 0) {
                                val prevView = row.getChildAt(dragIndex - 1)
                                if (dragCenterX < prevView.left + prevView.width * 0.5f) {
                                    val tmp = currentPillOrder[dragIndex]
                                    currentPillOrder[dragIndex] = currentPillOrder[dragIndex - 1]
                                    currentPillOrder[dragIndex - 1] = tmp

                                    val shift = prevView.width + gapPx
                                    lastAnchorRawX -= shift
                                    v.translationX = event.rawX - lastAnchorRawX

                                    row.removeViewAt(dragIndex)
                                    row.addView(v, dragIndex - 1)

                                    prevView.translationX = -(v.width + gapPx).toFloat()
                                    prevView.animate().translationX(0f).setDuration(130L).start()
                                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                }
                            }
                            // Also handle moving left when not at the rightmost index
                            val currentIdx = row.indexOfChild(v)
                            if (currentIdx == dragIndex && dragIndex > 0 && dragIndex < row.childCount - 1) {
                                val prevView = row.getChildAt(dragIndex - 1)
                                if (dragCenterX < prevView.left + prevView.width * 0.5f) {
                                    val tmp = currentPillOrder[dragIndex]
                                    currentPillOrder[dragIndex] = currentPillOrder[dragIndex - 1]
                                    currentPillOrder[dragIndex - 1] = tmp

                                    val shift = prevView.width + gapPx
                                    lastAnchorRawX -= shift
                                    v.translationX = event.rawX - lastAnchorRawX

                                    row.removeViewAt(dragIndex)
                                    row.addView(v, dragIndex - 1)

                                    prevView.translationX = -(v.width + gapPx).toFloat()
                                    prevView.animate().translationX(0f).setDuration(130L).start()
                                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                }
                            }
                        }
                        true
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.removeCallbacks(longPressRunnable)
                    if (dragStarted) {
                        dragStarted = false
                        isDraggingPill = false
                        actionScrollView?.requestDisallowInterceptTouchEvent(false)
                        v.translationZ = 0f
                        v.animate().cancel()
                        v.animate()
                            .translationX(0f)
                            .scaleX(1f)
                            .scaleY(1f)
                            .alpha(1f)
                            .setDuration(180L)
                            .setInterpolator(pressUpInterpolator)
                            .start()
                        VoiceFlowApp.instance.settings.setTopBarPillOrder(currentPillOrder.toList())
                        DictationBus.showFeedback("Pill order saved", isError = false, durationMs = 900L)
                        true
                    } else if (event.actionMasked == MotionEvent.ACTION_UP && !movedPastSlop) {
                        animatePressRelease(v)
                        onTap()
                        true
                    } else {
                        animatePressRelease(v)
                        v.translationX = 0f
                        v.translationZ = 0f
                        v.alpha = 1f
                        false
                    }
                }
                else -> false
            }
        }
    }

    private fun switchDeck(next: DeckMode) {
        if (next != DeckMode.SNIPPETS) {
            isSnippetComposerOpen = false
        }
        if (!DictationBus.isSessionActive()) {
            voiceCaptureTarget = VoiceCaptureTarget.HOST_FIELD
            scratchpadLiveDraft = ""
        }
        currentDeck = next
        rebuildTopBar()
        renderDeck()
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        val cfg = VoiceFlowApp.instance.settings.current
        currentTheme = cfg.appThemeMode
        currentHeightMode = cfg.keyboardHeightMode
        translateTargetLang = cfg.translateTargetLanguage
        currentPillOrder = KeyboardPillId.normalizeOrder(cfg.topBarPillOrder).toMutableList()
        isDraggingPill = false
        isSnippetComposerOpen = false
        voiceCaptureTarget = VoiceCaptureTarget.HOST_FIELD
        scratchpadLiveDraft = ""
        currentDeck = DeckMode.VOICE
        lastUndoText = null
        undoButtonView?.visibility = View.GONE
        lastRenderedDeck = null
        applyRootTheme()
        rootContainer?.setRunning(true)
        rebuildTopBar()
        applyUtilityTheme()
        updateStatusBanner(DictationBus.state.value)
        renderDeck()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        stopMicMeterPolling()
        stopBackspaceRepeat()
        cancelDeckTransition()
        resetTopBarPillState()
        deckToastView?.removeCallbacks(hideToastRunnable)
        rootContainer?.setRunning(false)
        if (DictationBus.isSessionActive()) {
            DictationForegroundService.stopAndInsert(this)
        }
        super.onFinishInputView(finishingInput)
    }

    private fun cancelDeckTransition() {
        activeDeckView?.animate()?.cancel()
        activeDeckView?.alpha = 1f
        activeDeckView?.translationY = 0f
        activeDeckView = null
        deckHost?.let { host ->
            for (i in 0 until host.childCount) {
                host.getChildAt(i).animate().cancel()
            }
        }
    }

    private fun resetTopBarPillState() {
        isDraggingPill = false
        actionScrollView?.requestDisallowInterceptTouchEvent(false)
        topBarRow?.let { row ->
            for (i in 0 until row.childCount) {
                val child = row.getChildAt(i)
                child.animate().cancel()
                child.scaleX = 1f
                child.scaleY = 1f
                child.alpha = 1f
                child.translationX = 0f
                child.translationZ = 0f
            }
        }
    }

    private fun animatePressDown(view: View, scale: Float = 0.94f) {
        view.animate().cancel()
        view.animate()
            .scaleX(scale)
            .scaleY(scale)
            .setDuration(75L)
            .setInterpolator(pressDownInterpolator)
            .start()
    }

    private fun animatePressRelease(view: View) {
        view.animate().cancel()
        view.animate()
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(180L)
            .setInterpolator(pressUpInterpolator)
            .start()
    }

    private fun attachTactilePressEffect(view: View) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    animatePressDown(v, 0.94f)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    animatePressRelease(v)
                }
            }
            false
        }
    }

    private fun attachBackspaceTouchHandler(view: View) {
        view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit
            override fun onViewDetachedFromWindow(v: View) {
                stopBackspaceRepeat()
            }
        })
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    animatePressDown(v, 0.94f)
                    backspaceHandler.removeCallbacks(backspaceRepeatRunnable)
                    backspaceViewRef = v
                    backspaceHoldStartMs = SystemClock.uptimeMillis()
                    backspaceRepeating = true
                    currentInputConnection?.let(::deleteOneCharOrSelection)
                    backspaceHandler.postDelayed(backspaceRepeatRunnable, BACKSPACE_INITIAL_DELAY_MS)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    backspaceRepeating = false
                    backspaceHandler.removeCallbacks(backspaceRepeatRunnable)
                    animatePressRelease(v)
                    true
                }
                else -> false
            }
        }
    }

    private fun stopBackspaceRepeat() {
        backspaceRepeating = false
        backspaceHandler.removeCallbacks(backspaceRepeatRunnable)
        backspaceViewRef?.let { btn ->
            btn.animate().cancel()
            btn.scaleX = 1f
            btn.scaleY = 1f
        }
    }

    private fun deleteOneCharOrSelection(ic: InputConnection) {
        val sel = ic.getSelectedText(0)
        if (!sel.isNullOrEmpty()) {
            ic.commitText("", 1)
            return
        }
        val before = ic.getTextBeforeCursor(2, 0)
        if (before != null && before.length >= 2 &&
            Character.isLowSurrogate(before[before.length - 1]) &&
            Character.isHighSurrogate(before[before.length - 2])
        ) {
            ic.deleteSurroundingText(2, 0)
        } else {
            ic.deleteSurroundingText(1, 0)
        }
    }

    private fun deletePreviousWord(ic: InputConnection): Boolean {
        val sel = ic.getSelectedText(0)
        if (!sel.isNullOrEmpty()) {
            ic.commitText("", 1)
            return true
        }
        val before = ic.getTextBeforeCursor(64, 0)?.toString()
        if (before.isNullOrEmpty()) {
            return false
        }
        var idx = before.length
        while (idx > 0 && before[idx - 1].isWhitespace()) {
            idx--
        }
        if (idx > 0 && (before[idx - 1].isLetterOrDigit() || before[idx - 1] == '_' || before[idx - 1] == '\'')) {
            while (idx > 0 && (before[idx - 1].isLetterOrDigit() || before[idx - 1] == '_' || before[idx - 1] == '\'')) {
                idx--
            }
        } else if (idx > 0) {
            val last = before[idx - 1]
            if (Character.isLowSurrogate(last) && idx >= 2 && Character.isHighSurrogate(before[idx - 2])) {
                idx -= 2
            } else {
                val startCat = last.category
                while (idx > 0 && !before[idx - 1].isWhitespace() && !before[idx - 1].isLetterOrDigit() && before[idx - 1].category == startCat) {
                    idx--
                }
            }
        }
        val count = (before.length - idx).coerceAtLeast(1)
        ic.deleteSurroundingText(count, 0)
        return true
    }

    private fun deckContainer(): LinearLayout {
        val palette = themePalette()
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14f), dp(12f), dp(14f), dp(12f))
            background = GradientDrawable().apply {
                cornerRadius = dp(18f).toFloat()
                setColor(palette.deckColor)
                setStroke(dp(1f), palette.deckStrokeColor)
            }
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(currentHeightMode.centerHeightDp)
            )
        }
    }

    private fun renderDeck() {
        val host = deckHost ?: return
        val shouldAnimateDeckSwitch = lastRenderedDeck != null && lastRenderedDeck != currentDeck
        cancelDeckTransition()
        host.removeAllViews()
        statusTextView = null
        micMeterView = null
        snippetLivePreviewView = null
        scratchpadLiveStatusView = null
        scratchpadMicMeterView = null
        scratchpadLivePreviewView = null
        val view = when (currentDeck) {
            DeckMode.VOICE -> buildVoiceDeckView()
            DeckMode.TONES -> buildTonesDeckView()
            DeckMode.CLIPBOARD -> buildClipboardDeckView()
            DeckMode.SUMMARY -> buildSummaryDeckView()
            DeckMode.SNIPPETS -> buildSnippetsDeckView()
            DeckMode.REPLY -> buildReplyDeckView()
            DeckMode.TRANSLATE -> buildTranslateDeckView()
            DeckMode.SCRATCHPAD -> buildScratchpadDeckView()
        }
        lastRenderedDeck = currentDeck
        activeDeckView = view
        host.addView(view)
        if (shouldAnimateDeckSwitch) {
            view.alpha = 0f
            view.translationY = dp(8f).toFloat()
            view.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(140L)
                .setInterpolator(deckEnterInterpolator)
                .start()
        }

        val toast = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTypeface(Typeface.SANS_SERIF, Typeface.BOLD)
            setPadding(dp(12f), dp(6f), dp(12f), dp(6f))
            gravity = Gravity.CENTER
            elevation = dp(6f).toFloat()
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ).apply { bottomMargin = dp(10f) }
            visibility = View.GONE
        }
        deckToastView = toast
        host.addView(toast)
        val msg = activeToastMessage
        if (!msg.isNullOrBlank()) {
            applyToastAppearance(toast, msg, activeToastIsError)
        }
    }

    private fun showDeckToast(message: String, isError: Boolean, durationMs: Long = 1600L) {
        val clean = message.trim()
        if (clean.isEmpty()) return
        activeToastMessage = clean
        activeToastIsError = isError
        val tv = deckToastView
        if (tv != null) {
            tv.removeCallbacks(hideToastRunnable)
            applyToastAppearance(tv, clean, isError)
            tv.postDelayed(hideToastRunnable, durationMs)
        }
    }

    private fun applyToastAppearance(tv: TextView, message: String, isError: Boolean) {
        tv.text = message
        tv.setTextColor(if (isError) Color.parseColor("#FECACA") else Color.parseColor("#E2F5EA"))
        tv.background = GradientDrawable().apply {
            cornerRadius = dp(14f).toFloat()
            setColor(if (isError) Color.argb(232, 110, 32, 36) else Color.argb(232, 26, 62, 46))
        }
        tv.visibility = View.VISIBLE
    }

    private fun openSnippetsInApp() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_OPEN_TAB, MainActivity.TAB_SETTINGS_SNIPPETS)
        }
        runCatching { startActivity(intent) }
    }

    private fun startSnippetDictation() {
        voiceCaptureTarget = VoiceCaptureTarget.SNIPPET_DRAFT
        captureSessionPending = true
        val started = DictationForegroundService.startDictation(this, RefinementStyle.NONE)
        if (started) {
            showDeckToast("Listening for snippet...", isError = false, durationMs = 1200L)
        } else {
            captureSessionPending = false
            voiceCaptureTarget = VoiceCaptureTarget.HOST_FIELD
        }
        renderDeck()
    }

    private fun startScratchpadRecording() {
        voiceCaptureTarget = VoiceCaptureTarget.SCRATCHPAD
        captureSessionPending = true
        scratchpadLiveDraft = ""
        val started = DictationForegroundService.startDictation(
            this,
            RefinementStyle.NONE,
            forNotes = true
        )
        if (started) {
            showDeckToast("Listening for Scratchpad...", isError = false, durationMs = 1200L)
        } else {
            captureSessionPending = false
            voiceCaptureTarget = VoiceCaptureTarget.HOST_FIELD
        }
        renderDeck()
    }

    // -------------------------------------------------------------------------
    // DECK 1: VOICE (Live Transcript Box)
    // -------------------------------------------------------------------------

    private fun buildVoiceDeckView(): View {
        val palette = themePalette()
        val box = deckContainer()

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8f) }
        }

        val statusTv = TextView(this).apply {
            text = defaultReadyLabel()
            setTextColor(palette.secondaryTextColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        statusTextView = statusTv
        header.addView(statusTv)

        val meterTv = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            setPadding(dp(6f), 0, dp(6f), 0)
            visibility = View.GONE
            maxLines = 1
        }
        micMeterView = meterTv
        header.addView(meterTv)

        val undoBtn = makeTinyTagBtn("Undo", Color.parseColor("#8AB4F8")) {
            performUndoRewrite()
        }.apply {
            visibility = if (lastUndoText != null) View.VISIBLE else View.GONE
        }
        undoButtonView = undoBtn
        header.addView(undoBtn)
        header.addView(View(this), LinearLayout.LayoutParams(dp(6f), 1))

        header.addView(
            makeTinyTagBtn("Copy", palette.secondaryTextColor) {
                val txt = lastTranscriptText.ifBlank { readSelectedOrAllFieldText() }
                if (txt.isNotBlank()) {
                    copyToSystemClipboard(txt)
                    VoiceFlowApp.instance.clipboardVault.saveClip(txt, pinned = false, source = "Keyboard")
                    DictationBus.showFeedback("Copied & saved", isError = false, durationMs = 1000L)
                }
            }
        )
        header.addView(View(this), LinearLayout.LayoutParams(dp(6f), 1))

        header.addView(
            makeTinyTagBtn("⚙", palette.secondaryTextColor) {
                val intent = Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching { startActivity(intent) }
            }
        )
        box.addView(header)

        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = true
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        transcriptScrollView = scroll

        val transcriptTv = TextView(this).apply {
            typeface = courierTypeface
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            setLineSpacing(dp(3f).toFloat(), 1.24f)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        liveTranscriptView = transcriptTv
        scroll.addView(transcriptTv)
        box.addView(scroll)

        updateTranscriptView(lastTranscriptText)
        val latestState = DictationBus.state.value
        updateStatusBanner(latestState)
        updateMicMeterViews(latestState)
        if (latestState is DictationState.Feedback && latestState.isError && lastTranscriptText.isBlank()) {
            showErrorInTranscriptView(latestState.message)
        }
        return box
    }

    private fun showErrorInTranscriptView(message: String) {
        val tv = liveTranscriptView ?: return
        tv.text = "⚠ $message"
        tv.setTextColor(Color.parseColor("#FCA5A5"))
    }

    private fun updateTranscriptView(text: String) {
        val tv = liveTranscriptView ?: return
        val palette = themePalette()
        val clean = text.trim()
        if (clean.isEmpty()) {
            tv.text = "Live transcription appears here..."
            tv.setTextColor(palette.hintTextColor)
        } else {
            tv.text = clean
            tv.setTextColor(palette.primaryTextColor)
            transcriptScrollView?.post {
                transcriptScrollView?.fullScroll(View.FOCUS_DOWN)
            }
        }
    }

    // -------------------------------------------------------------------------
    // DECK 2: TONES (Scrollable 5-Tone Stack with Copy & Recreate)
    // -------------------------------------------------------------------------

    private fun toggleOrOpenTonesDeck() {
        if (isPasswordField()) {
            DictationBus.showFeedback("Disabled on password fields", isError = true)
            return
        }
        if (currentDeck == DeckMode.TONES) {
            switchDeck(DeckMode.VOICE)
            return
        }
        if (DictationBus.isSessionActive()) {
            DictationForegroundService.stopAndInsert(this, overrideStyle = RefinementStyle.POLISH)
            return
        }
        val source = readSelectedOrAllFieldText()
        tonesSourceText = source
        tonesError = null
        tonesResults.clear()
        tonesRecreating.clear()
        switchDeck(DeckMode.TONES)
        if (source.isNotBlank()) {
            generateAllFiveTones(source)
        }
    }

    private fun generateAllFiveTones(source: String) {
        val app = VoiceFlowApp.instance
        val cfg = app.settings.current
        val provider = cfg.activeRewriteProvider()
        val isLocal = provider?.type == ApiProviderType.LOCAL_ON_DEVICE
        val apiKey = provider?.let { app.keyStore.getApiKey(it.id) }.orEmpty()
        val modelId = cfg.activeRewriteModelId

        if (provider == null || modelId.isBlank() || (!isLocal && apiKey.isBlank())) {
            tonesLoading = false
            tonesError = "Configure a rewrite model & API key (or local model) in VoiceFlow Models."
            renderDeck()
            return
        }
        if (isLocal && !app.localModels.isDownloaded(modelId)) {
            tonesLoading = false
            tonesError = "Download your local rewrite model in VoiceFlow Models first."
            renderDeck()
            return
        }

        tonesLoading = true
        tonesError = null
        tonesResults.clear()
        renderDeck()

        serviceScope?.launch {
            val rewriter = PhraseRewriteService(app.httpClient)
            val outcome = rewriter.rewriteAllFiveTones(
                provider = provider,
                apiKey = apiKey,
                modelId = modelId,
                inputText = source,
                customVocabulary = cfg.customVocabulary,
                effort = cfg.rewriteThinkingEffort,
                onToneProgress = { style, text ->
                    serviceScope?.launch {
                        tonesResults[style] = text
                        if (currentDeck == DeckMode.TONES) renderDeck()
                    }
                }
            )
            tonesLoading = false
            outcome.onSuccess { res ->
                res.tones.forEach { (style, text) -> tonesResults[style] = text }
                app.usageStats.recordCall(
                    callType = UsageCallType.REWRITE,
                    modelId = modelId,
                    inputTokens = res.usage.inputTokens,
                    outputTokens = res.usage.outputTokens,
                    audioSeconds = 0.0,
                    usdToInrRate = cfg.usdToInrRate
                )
            }.onFailure { err ->
                tonesError = err.message ?: "Failed to generate tones."
            }
            if (currentDeck == DeckMode.TONES) renderDeck()
        }
    }

    private fun recreateTone(style: RefinementStyle) {
        val source = tonesSourceText.trim()
        if (source.isEmpty() || style in tonesRecreating) return
        val app = VoiceFlowApp.instance
        val cfg = app.settings.current
        val provider = cfg.activeRewriteProvider() ?: return
        val isLocal = provider.type == ApiProviderType.LOCAL_ON_DEVICE
        val apiKey = app.keyStore.getApiKey(provider.id).orEmpty()
        val modelId = cfg.activeRewriteModelId
        if (modelId.isBlank() || (!isLocal && apiKey.isBlank())) return

        val prev = tonesResults[style].orEmpty()
        tonesRecreating.add(style)
        renderDeck()

        serviceScope?.launch {
            val rewriter = PhraseRewriteService(app.httpClient)
            val result = rewriter.recreateSingleTone(
                provider = provider,
                apiKey = apiKey,
                modelId = modelId,
                inputText = source,
                style = style,
                previousVariant = prev,
                customVocabulary = cfg.customVocabulary,
                effort = cfg.rewriteThinkingEffort
            )
            tonesRecreating.remove(style)
            result.onSuccess { outcome ->
                if (outcome.text.isNotBlank()) {
                    tonesResults[style] = outcome.text
                }
                app.usageStats.recordCall(
                    callType = UsageCallType.REWRITE,
                    modelId = modelId,
                    inputTokens = outcome.usage.inputTokens,
                    outputTokens = outcome.usage.outputTokens,
                    audioSeconds = 0.0,
                    usdToInrRate = cfg.usdToInrRate
                )
            }.onFailure { err ->
                DictationBus.showFeedback(err.message ?: "Recreate failed", isError = true)
            }
            if (currentDeck == DeckMode.TONES) renderDeck()
        }
    }

    private fun buildTonesDeckView(): View {
        val palette = themePalette()
        val box = deckContainer()

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8f) }
        }
        header.addView(
            TextView(this).apply {
                text = "All 5 Tones"
                setTextColor(palette.primaryTextColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTypeface(Typeface.SANS_SERIF, Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
        )
        if (tonesSourceText.isNotBlank()) {
            header.addView(makeTinyTagBtn("↻ All", palette.accentTextColor) {
                generateAllFiveTones(tonesSourceText)
            })
            header.addView(View(this), LinearLayout.LayoutParams(dp(6f), 1))
        }
        header.addView(makeTinyTagBtn("Back", palette.secondaryTextColor) {
            switchDeck(DeckMode.VOICE)
        })
        box.addView(header)

        if (tonesSourceText.isBlank()) {
            box.addView(
                TextView(this).apply {
                    text = "Type, select, or dictate text in the text box first, then tap Tones to compare Polish, Professional, Compact, Elaborate & Casual."
                    setTextColor(palette.secondaryTextColor)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    setPadding(dp(4f), dp(22f), dp(4f), dp(22f))
                }
            )
            return box
        }

        if (tonesError != null && tonesResults.isEmpty()) {
            box.addView(
                TextView(this).apply {
                    text = tonesError
                    setTextColor(Color.parseColor("#E89B9B"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    setPadding(dp(4f), dp(14f), dp(4f), dp(14f))
                }
            )
            return box
        }

        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = true
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val listCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val mutedToneColors = mapOf(
            RefinementStyle.POLISH to Color.parseColor("#7397C7"),
            RefinementStyle.PROFESSIONAL to Color.parseColor("#8D86B8"),
            RefinementStyle.COMPACT to Color.parseColor("#C2A96B"),
            RefinementStyle.ELABORATE to Color.parseColor("#BA7F7A"),
            RefinementStyle.CASUAL to Color.parseColor("#6FA384")
        )

        RefinementStyle.TONE_STACK_STYLES.forEach { style ->
            val value = tonesResults[style]
            val isUpdating = style in tonesRecreating || (tonesLoading && value == null)
            val dotColor = mutedToneColors[style] ?: palette.accentTextColor

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(11f), dp(9f), dp(11f), dp(9f))
                background = GradientDrawable().apply {
                    cornerRadius = dp(12f).toFloat()
                    setColor(palette.cardColor)
                }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(7f) }
                setOnClickListener {
                    if (!value.isNullOrBlank()) {
                        replaceFieldOrInsert(value)
                        DictationBus.showFeedback("${style.label} inserted", isError = false, durationMs = 900L)
                    }
                }
            }

            val cardHeader = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(4f) }
            }
            cardHeader.addView(View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(dotColor)
                }
                layoutParams = LinearLayout.LayoutParams(dp(8f), dp(8f)).apply { rightMargin = dp(7f) }
            })
            cardHeader.addView(
                TextView(this).apply {
                    text = style.label
                    setTextColor(dotColor)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    setTypeface(Typeface.SANS_SERIF, Typeface.BOLD)
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
            )
            cardHeader.addView(makeTinyTagBtn("Copy", palette.secondaryTextColor) {
                if (!value.isNullOrBlank()) {
                    copyToSystemClipboard(value)
                    VoiceFlowApp.instance.clipboardVault.saveClip(value, pinned = false, source = style.label)
                    DictationBus.showFeedback("Copied", isError = false, durationMs = 800L)
                }
            })
            cardHeader.addView(View(this), LinearLayout.LayoutParams(dp(5f), 1))
            cardHeader.addView(
                makeTinyTagBtn(if (style in tonesRecreating) "…" else "↻", palette.accentTextColor) {
                    recreateTone(style)
                }.apply {
                    contentDescription = "Recreate ${style.label}"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                    setPadding(dp(9f), dp(3.5f), dp(9f), dp(3.5f))
                }
            )
            card.addView(cardHeader)

            if (isUpdating && value.isNullOrBlank()) {
                val loadRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                loadRow.addView(ProgressBar(this).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(14f), dp(14f))
                })
                loadRow.addView(TextView(this).apply {
                    text = "Generating ${style.label.lowercase()}..."
                    setTextColor(palette.secondaryTextColor)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    setPadding(dp(8f), 0, 0, 0)
                })
                card.addView(loadRow)
            } else {
                card.addView(
                    TextView(this).apply {
                        text = if (style in tonesRecreating) "Refreshing..." else value.orEmpty()
                        setTextColor(if (style in tonesRecreating) palette.secondaryTextColor else palette.primaryTextColor)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                        setLineSpacing(dp(2f).toFloat(), 1.12f)
                    }
                )
            }
            listCol.addView(card)
        }
        scroll.addView(listCol)
        box.addView(scroll)
        return box
    }

    // -------------------------------------------------------------------------
    // DECK 3: CLIPBOARD VAULT
    // -------------------------------------------------------------------------

    private fun openClipboardDeck() {
        runCatching {
            val clipText = readSystemClipboardText()
            if (clipText.isNotBlank()) {
                val vault = VoiceFlowApp.instance.clipboardVault
                if (vault.clips.value.none { it.text == clipText }) {
                    vault.saveClip(clipText, pinned = false, source = "System")
                }
            }
        }
        switchDeck(DeckMode.CLIPBOARD)
    }

    private fun buildClipboardDeckView(): View {
        val palette = themePalette()
        val vault = VoiceFlowApp.instance.clipboardVault
        val clips = vault.clips.value
        val pinnedCount = clips.count { it.pinned }
        val box = deckContainer()

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8f) }
        }
        header.addView(
            TextView(this).apply {
                text = "Clipboard · ${clips.size} ($pinnedCount pinned)"
                setTextColor(palette.primaryTextColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTypeface(Typeface.SANS_SERIF, Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
        )
        val selText = currentInputConnection?.getSelectedText(0)?.toString()?.trim().orEmpty()
        if (selText.isNotEmpty() && !isPasswordField()) {
            header.addView(
                makeTinyTagBtn("Pin Sel", Color.parseColor("#C2A96B")) {
                    vault.saveClip(selText, pinned = true, source = "Selection")
                    renderDeck()
                }
            )
            header.addView(View(this), LinearLayout.LayoutParams(dp(5f), 1))
        }
        if (clips.any { !it.pinned }) {
            header.addView(
                makeTinyTagBtn("Clear", Color.parseColor("#CC8585")) {
                    vault.clearUnpinned()
                    renderDeck()
                }
            )
            header.addView(View(this), LinearLayout.LayoutParams(dp(5f), 1))
        }
        header.addView(
            makeTinyTagBtn("Back", palette.secondaryTextColor) {
                switchDeck(DeckMode.VOICE)
            }
        )
        box.addView(header)

        if (clips.isEmpty()) {
            box.addView(
                TextView(this).apply {
                    text = "No saved clips yet.\nCopy text or highlight text in any app → VoiceFlow → Pin Clip to save it here."
                    setTextColor(palette.secondaryTextColor)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    setPadding(dp(4f), dp(22f), dp(4f), dp(22f))
                }
            )
        } else {
            val scroll = ScrollView(this).apply {
                isVerticalScrollBarEnabled = true
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            }
            val listCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            clips.forEach { listCol.addView(buildClipItemCard(it)) }
            scroll.addView(listCol)
            box.addView(scroll)
        }
        return box
    }

    private fun buildClipItemCard(clip: ClipboardClip): View {
        val palette = themePalette()
        val vault = VoiceFlowApp.instance.clipboardVault
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(11f), dp(9f), dp(11f), dp(9f))
            background = GradientDrawable().apply {
                cornerRadius = dp(12f).toFloat()
                setColor(if (clip.pinned) palette.cardHighlightColor else palette.cardColor)
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(7f) }
            setOnClickListener {
                currentInputConnection?.commitText(clip.text, 1)
                DictationBus.showFeedback("Inserted", isError = false, durationMs = 800L)
            }
        }
        card.addView(
            TextView(this).apply {
                text = clip.text
                setTextColor(palette.primaryTextColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }
        )
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(5f) }
        }
        row.addView(
            TextView(this).apply {
                text = if (clip.pinned) "★ Pinned · ${clip.source}" else clip.source
                setTextColor(if (clip.pinned) Color.parseColor("#D4BA7A") else palette.secondaryTextColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
        )
        row.addView(makeTinyTagBtn("Paste", Color.parseColor("#7AB893")) {
            currentInputConnection?.commitText(clip.text, 1)
        })
        row.addView(View(this), LinearLayout.LayoutParams(dp(5f), 1))
        row.addView(makeTinyTagBtn(if (clip.pinned) "Unpin" else "Pin", Color.parseColor("#C9B174")) {
            vault.togglePin(clip.id)
            renderDeck()
        })
        row.addView(View(this), LinearLayout.LayoutParams(dp(5f), 1))
        row.addView(makeTinyTagBtn("✕", Color.parseColor("#CC8585")) {
            vault.delete(clip.id)
            renderDeck()
        })
        card.addView(row)
        return card
    }

    // -------------------------------------------------------------------------
    // DECK 4: SUMMARY
    // -------------------------------------------------------------------------

    private fun buildSummaryDeckView(): View {
        val palette = themePalette()
        val box = deckContainer()

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6f) }
        }
        header.addView(
            TextView(this).apply {
                text = "Summary · $summaryTitle"
                setTextColor(Color.parseColor("#C9B174"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTypeface(Typeface.SANS_SERIF, Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
        )
        header.addView(makeTinyTagBtn("Back", palette.secondaryTextColor) {
            switchDeck(DeckMode.VOICE)
        })
        box.addView(header)

        if (summaryLoading) {
            val loadRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(4f), dp(28f), dp(4f), dp(28f))
            }
            loadRow.addView(ProgressBar(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(20f), dp(20f))
            })
            loadRow.addView(TextView(this).apply {
                text = "Summarizing into bullet points..."
                setTextColor(palette.secondaryTextColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setPadding(dp(10f), 0, 0, 0)
            })
            box.addView(loadRow)
        } else {
            val scroll = ScrollView(this).apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            }
            scroll.addView(
                TextView(this).apply {
                    text = summaryBody
                    setTextColor(if (summaryIsError) Color.parseColor("#E89B9B") else palette.primaryTextColor)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    setLineSpacing(dp(2f).toFloat(), 1.15f)
                }
            )
            box.addView(scroll)

            if (!summaryIsError && summaryBody.isNotBlank()) {
                val btnRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = dp(8f) }
                }
                btnRow.addView(makeTinyTagBtn("Copy", palette.accentTextColor) {
                    copyToSystemClipboard(summaryBody)
                    VoiceFlowApp.instance.clipboardVault.saveClip(summaryBody, pinned = false, source = "Summary")
                    switchDeck(DeckMode.VOICE)
                })
                btnRow.addView(View(this), LinearLayout.LayoutParams(dp(6f), 1))
                btnRow.addView(makeTinyTagBtn("Pin Clip", Color.parseColor("#C9B174")) {
                    copyToSystemClipboard(summaryBody)
                    VoiceFlowApp.instance.clipboardVault.saveClip(summaryBody, pinned = true, source = "Summary")
                    switchDeck(DeckMode.VOICE)
                })
                btnRow.addView(View(this), LinearLayout.LayoutParams(dp(6f), 1))
                btnRow.addView(makeTinyTagBtn("Insert", Color.parseColor("#7AB893")) {
                    currentInputConnection?.commitText(summaryBody, 1)
                    switchDeck(DeckMode.VOICE)
                })
                box.addView(btnRow)
            }
        }
        return box
    }

    // -------------------------------------------------------------------------
    // DECK 5: SNIPPETS (0ms Offline Templates)
    // -------------------------------------------------------------------------

    private fun buildSnippetsDeckView(): View {
        val palette = themePalette()
        val store = VoiceFlowApp.instance.snippets
        val items = store.snippets.value
        val box = deckContainer()

        if (isSnippetComposerOpen) {
            val isRecordingSnippet = isRecordingFor(VoiceCaptureTarget.SNIPPET_DRAFT)

            val header = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8f) }
            }
            header.addView(
                TextView(this).apply {
                    text = if (isRecordingSnippet) "🎙 Dictating Snippet..." else "New Snippet"
                    setTextColor(Color.parseColor("#81B89A"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    setTypeface(Typeface.SANS_SERIF, Typeface.BOLD)
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
            )
            header.addView(makeTinyTagBtn("Cancel", palette.secondaryTextColor) {
                if (isRecordingSnippet) {
                    DictationForegroundService.cancel(this)
                }
                voiceCaptureTarget = VoiceCaptureTarget.HOST_FIELD
                isSnippetComposerOpen = false
                snippetDraftText = ""
                renderDeck()
            })
            box.addView(header)

            val draftScroll = ScrollView(this).apply {
                background = GradientDrawable().apply {
                    cornerRadius = dp(12f).toFloat()
                    setColor(palette.cardColor)
                    if (isRecordingSnippet) {
                        setStroke(dp(1f), Color.parseColor("#7AB893"))
                    }
                }
                setPadding(dp(11f), dp(9f), dp(11f), dp(9f))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            }
            val draftTv = TextView(this).apply {
                typeface = courierTypeface
                text = snippetDraftText.ifBlank {
                    "Tap 🎙 Dictate (or mic below) to speak your address/template, tap Paste, or Type in App."
                }
                setTextColor(
                    if (snippetDraftText.isBlank()) palette.hintTextColor else palette.primaryTextColor
                )
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                setLineSpacing(dp(2f).toFloat(), 1.2f)
            }
            snippetLivePreviewView = draftTv
            draftScroll.addView(draftTv)
            box.addView(draftScroll)

            val btnRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(8f) }
            }
            btnRow.addView(
                makeTinyTagBtn(
                    if (isRecordingSnippet) "Stop" else "🎙 Dictate",
                    if (isRecordingSnippet) Color.parseColor("#E08B8B") else Color.parseColor("#7AB893")
                ) {
                    if (isRecordingSnippet) {
                        DictationForegroundService.stopAndInsert(this)
                    } else {
                        startSnippetDictation()
                    }
                }
            )
            btnRow.addView(View(this), LinearLayout.LayoutParams(dp(5f), 1))
            btnRow.addView(makeTinyTagBtn("Paste", palette.accentTextColor) {
                val pasted = readSystemClipboardText().ifBlank { readSelectedOrAllFieldText() }
                if (pasted.isBlank()) {
                    showDeckToast("Clipboard is empty — tap 🎙 Dictate or Type ↗", isError = true)
                } else {
                    snippetDraftText = pasted
                    showDeckToast("Pasted into draft", isError = false, durationMs = 900L)
                    renderDeck()
                }
            })
            btnRow.addView(View(this), LinearLayout.LayoutParams(dp(5f), 1))
            btnRow.addView(makeTinyTagBtn("Type ↗", palette.secondaryTextColor) {
                openSnippetsInApp()
            })
            btnRow.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
            btnRow.addView(makeTinyTagBtn("Save", Color.parseColor("#7AB893")) {
                val body = snippetDraftText.trim()
                if (body.isEmpty()) {
                    showDeckToast("Dictate, paste, or type text first", isError = true)
                } else {
                    store.saveSnippet(
                        title = body.lineSequence().firstOrNull()?.take(24).orEmpty(),
                        body = body
                    )
                    isSnippetComposerOpen = false
                    snippetDraftText = ""
                    voiceCaptureTarget = VoiceCaptureTarget.HOST_FIELD
                    showDeckToast("Snippet saved", isError = false, durationMs = 1100L)
                    renderDeck()
                }
            })
            box.addView(btnRow)
            return box
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8f) }
        }
        header.addView(
            TextView(this).apply {
                text = "Snippets · ${items.size}"
                setTextColor(palette.primaryTextColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTypeface(Typeface.SANS_SERIF, Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
        )
        header.addView(makeTinyTagBtn("+ New", Color.parseColor("#7AB893")) {
            isSnippetComposerOpen = true
            snippetDraftText = ""
            renderDeck()
        })
        header.addView(View(this), LinearLayout.LayoutParams(dp(5f), 1))
        header.addView(makeTinyTagBtn("Type ↗", palette.accentTextColor) {
            openSnippetsInApp()
        })
        header.addView(View(this), LinearLayout.LayoutParams(dp(5f), 1))
        header.addView(makeTinyTagBtn("Back", palette.secondaryTextColor) {
            switchDeck(DeckMode.VOICE)
        })
        box.addView(header)

        if (items.isEmpty()) {
            box.addView(
                TextView(this).apply {
                    text = "No snippets saved yet.\nTap \"+ New\" to dictate or paste your address right here, or tap \"Type ↗\" to type it in Settings."
                    setTextColor(palette.secondaryTextColor)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    setPadding(dp(4f), dp(22f), dp(4f), dp(22f))
                }
            )
        } else {
            val scroll = ScrollView(this).apply {
                isVerticalScrollBarEnabled = true
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            }
            val listCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            items.forEach { snippet ->
                listCol.addView(buildSnippetCard(snippet))
            }
            scroll.addView(listCol)
            box.addView(scroll)
        }
        return box
    }

    private fun buildSnippetCard(snippet: SavedSnippet): View {
        val palette = themePalette()
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(11f), dp(9f), dp(11f), dp(9f))
            background = GradientDrawable().apply {
                cornerRadius = dp(12f).toFloat()
                setColor(palette.cardColor)
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(7f) }
            setOnClickListener {
                currentInputConnection?.commitText(snippet.body, 1)
                DictationBus.showFeedback("Inserted", isError = false, durationMs = 700L)
            }
        }
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        titleRow.addView(
            TextView(this).apply {
                text = if (snippet.trigger.isNotBlank()) "${snippet.title}  ·  \"${snippet.trigger}\"" else snippet.title
                setTextColor(Color.parseColor("#81B89A"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                setTypeface(Typeface.SANS_SERIF, Typeface.BOLD)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
        )
        titleRow.addView(makeTinyTagBtn("Copy", palette.secondaryTextColor) {
            copyToSystemClipboard(snippet.body)
            DictationBus.showFeedback("Copied", isError = false, durationMs = 700L)
        })
        titleRow.addView(View(this), LinearLayout.LayoutParams(dp(5f), 1))
        titleRow.addView(makeTinyTagBtn("✕", Color.parseColor("#CC8585")) {
            VoiceFlowApp.instance.snippets.delete(snippet.id)
            renderDeck()
        })
        card.addView(titleRow)
        card.addView(
            TextView(this).apply {
                text = snippet.body
                setTextColor(palette.primaryTextColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, dp(3f), 0, 0)
            }
        )
        return card
    }

    // -------------------------------------------------------------------------
    // DECK 6: REPLY (3-Option Smart Reply)
    // -------------------------------------------------------------------------

    private fun openReplyDeck() {
        val source = readSelectedOrAllFieldText()
            .ifBlank { readSystemClipboardText() }
            .ifBlank { lastTranscriptText.trim() }
        replySourceText = source
        replyError = null
        replyOptions = emptyList()
        switchDeck(DeckMode.REPLY)
        if (source.isNotBlank()) {
            fetchSmartReplies(source)
        }
    }

    private fun fetchSmartReplies(message: String) {
        val app = VoiceFlowApp.instance
        val cfg = app.settings.current
        val provider = cfg.activeRewriteProvider()
        val isLocal = provider?.type == ApiProviderType.LOCAL_ON_DEVICE
        val apiKey = provider?.let { app.keyStore.getApiKey(it.id) }.orEmpty()
        val modelId = cfg.activeRewriteModelId

        if (provider == null || modelId.isBlank() || (!isLocal && apiKey.isBlank())) {
            replyLoading = false
            replyError = "Configure a rewrite model & API key (or local model) in VoiceFlow Models."
            renderDeck()
            return
        }
        if (isLocal && !app.localModels.isDownloaded(modelId)) {
            replyLoading = false
            replyError = "Download your local rewrite model in VoiceFlow Models first."
            renderDeck()
            return
        }

        replyLoading = true
        replyError = null
        replyOptions = emptyList()
        renderDeck()

        serviceScope?.launch {
            val rewriter = PhraseRewriteService(app.httpClient)
            val result = rewriter.generateSmartReplies(
                provider = provider,
                apiKey = apiKey,
                modelId = modelId,
                incomingMessage = message,
                customVocabulary = cfg.customVocabulary,
                effort = cfg.rewriteThinkingEffort
            )
            replyLoading = false
            result.onSuccess { res ->
                replyOptions = res.replies
                app.usageStats.recordCall(
                    callType = UsageCallType.REWRITE,
                    modelId = modelId,
                    inputTokens = res.usage.inputTokens,
                    outputTokens = res.usage.outputTokens,
                    audioSeconds = 0.0,
                    usdToInrRate = cfg.usdToInrRate
                )
            }.onFailure { err ->
                replyError = err.message ?: "Smart reply failed."
            }
            if (currentDeck == DeckMode.REPLY) renderDeck()
        }
    }

    private fun buildReplyDeckView(): View {
        val palette = themePalette()
        val box = deckContainer()

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6f) }
        }
        header.addView(
            TextView(this).apply {
                text = "Smart Reply"
                setTextColor(Color.parseColor("#A49AC9"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTypeface(Typeface.SANS_SERIF, Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
        )
        if (replySourceText.isNotBlank()) {
            header.addView(makeTinyTagBtn("↻ Refresh", palette.accentTextColor) {
                fetchSmartReplies(replySourceText)
            })
            header.addView(View(this), LinearLayout.LayoutParams(dp(5f), 1))
        }
        header.addView(makeTinyTagBtn("Back", palette.secondaryTextColor) {
            switchDeck(DeckMode.VOICE)
        })
        box.addView(header)

        if (replySourceText.isNotBlank()) {
            box.addView(
                TextView(this).apply {
                    text = "Replying to: \"$replySourceText\""
                    setTextColor(palette.secondaryTextColor)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setPadding(0, 0, 0, dp(6f))
                }
            )
        } else {
            box.addView(
                TextView(this).apply {
                    text = "Copy or select the message you want to reply to, then tap Reply."
                    setTextColor(palette.secondaryTextColor)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    setPadding(dp(4f), dp(22f), dp(4f), dp(22f))
                }
            )
            return box
        }

        if (replyLoading) {
            val loadRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(4f), dp(24f), dp(4f), dp(24f))
            }
            loadRow.addView(ProgressBar(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(18f), dp(18f))
            })
            loadRow.addView(TextView(this).apply {
                text = "Drafting 3 replies..."
                setTextColor(palette.secondaryTextColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setPadding(dp(10f), 0, 0, 0)
            })
            box.addView(loadRow)
            return box
        }

        if (replyError != null) {
            box.addView(
                TextView(this).apply {
                    text = replyError
                    setTextColor(Color.parseColor("#E89B9B"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    setPadding(dp(4f), dp(12f), dp(4f), dp(12f))
                }
            )
            return box
        }

        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = true
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val listCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        replyOptions.forEach { opt ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(11f), dp(9f), dp(11f), dp(9f))
                background = GradientDrawable().apply {
                    cornerRadius = dp(12f).toFloat()
                    setColor(palette.cardColor)
                }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(7f) }
                setOnClickListener {
                    currentInputConnection?.commitText(opt.text, 1)
                    DictationBus.showFeedback("Reply inserted", isError = false, durationMs = 800L)
                }
            }
            val top = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            top.addView(
                TextView(this).apply {
                    text = opt.label
                    setTextColor(Color.parseColor("#A49AC9"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                    setTypeface(Typeface.SANS_SERIF, Typeface.BOLD)
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
            )
            top.addView(makeTinyTagBtn("Copy", palette.secondaryTextColor) {
                copyToSystemClipboard(opt.text)
                DictationBus.showFeedback("Copied", isError = false, durationMs = 700L)
            })
            card.addView(top)
            card.addView(
                TextView(this).apply {
                    text = opt.text
                    setTextColor(palette.primaryTextColor)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                    setPadding(0, dp(3f), 0, 0)
                }
            )
            listCol.addView(card)
        }
        scroll.addView(listCol)
        box.addView(scroll)
        return box
    }

    // -------------------------------------------------------------------------
    // DECK 7: TRANSLATE
    // -------------------------------------------------------------------------

    private fun openTranslateDeck() {
        translateTargetLang = VoiceFlowApp.instance.settings.current.translateTargetLanguage
        translateSourceText = readSelectedOrAllFieldText()
            .ifBlank { lastTranscriptText.trim() }
            .ifBlank { readSystemClipboardText() }
        translateResultText = ""
        translateError = null
        switchDeck(DeckMode.TRANSLATE)
        if (translateSourceText.isNotBlank()) {
            runTranslate(translateSourceText, translateTargetLang)
        }
    }

    private fun runTranslate(source: String, targetLang: String) {
        val app = VoiceFlowApp.instance
        val cfg = app.settings.current
        val provider = cfg.activeRewriteProvider()
        val isLocal = provider?.type == ApiProviderType.LOCAL_ON_DEVICE
        val apiKey = provider?.let { app.keyStore.getApiKey(it.id) }.orEmpty()
        val modelId = cfg.activeRewriteModelId

        if (provider == null || modelId.isBlank() || (!isLocal && apiKey.isBlank())) {
            translateLoading = false
            translateError = "Configure a rewrite model & API key (or local model) in VoiceFlow Models."
            renderDeck()
            return
        }
        if (isLocal && !app.localModels.isDownloaded(modelId)) {
            translateLoading = false
            translateError = "Download your local rewrite model in VoiceFlow Models first."
            renderDeck()
            return
        }

        translateTargetLang = targetLang
        app.settings.setTranslateTargetLanguage(targetLang)
        translateLoading = true
        translateError = null
        translateResultText = ""
        renderDeck()

        serviceScope?.launch {
            val rewriter = PhraseRewriteService(app.httpClient)
            val result = rewriter.translateText(
                provider = provider,
                apiKey = apiKey,
                modelId = modelId,
                inputText = source,
                targetLanguage = targetLang,
                effort = cfg.rewriteThinkingEffort
            )
            translateLoading = false
            result.onSuccess { res ->
                translateResultText = res.text
                app.usageStats.recordCall(
                    callType = UsageCallType.REWRITE,
                    modelId = modelId,
                    inputTokens = res.usage.inputTokens,
                    outputTokens = res.usage.outputTokens,
                    audioSeconds = 0.0,
                    usdToInrRate = cfg.usdToInrRate
                )
            }.onFailure { err ->
                translateError = err.message ?: "Translation failed."
            }
            if (currentDeck == DeckMode.TRANSLATE) renderDeck()
        }
    }

    private fun buildTranslateDeckView(): View {
        val palette = themePalette()
        val box = deckContainer()

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6f) }
        }
        header.addView(
            TextView(this).apply {
                text = "Translate → $translateTargetLang"
                setTextColor(Color.parseColor("#7DAEC9"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTypeface(Typeface.SANS_SERIF, Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
        )
        header.addView(makeTinyTagBtn("Back", palette.secondaryTextColor) {
            switchDeck(DeckMode.VOICE)
        })
        box.addView(header)

        // Language chips strip
        val langScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8f) }
        }
        val langRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val langs = listOf("English", "Hindi", "Telugu", "Tamil", "Spanish", "French")
        langs.forEachIndexed { idx, lang ->
            if (idx > 0) langRow.addView(View(this), LinearLayout.LayoutParams(dp(5f), 1))
            val isSelected = lang.equals(translateTargetLang, ignoreCase = true)
            langRow.addView(
                makeTinyTagBtn(
                    label = lang,
                    tint = if (isSelected) Color.WHITE else palette.secondaryTextColor
                ) {
                    if (translateSourceText.isNotBlank()) {
                        runTranslate(translateSourceText, lang)
                    } else {
                        translateTargetLang = lang
                        VoiceFlowApp.instance.settings.setTranslateTargetLanguage(lang)
                        renderDeck()
                    }
                }
            )
        }
        langScroll.addView(langRow)
        box.addView(langScroll)

        if (translateSourceText.isBlank()) {
            box.addView(
                TextView(this).apply {
                    text = "Type, dictate, highlight, or copy any text (including Hinglish / regional), then tap Translate."
                    setTextColor(palette.secondaryTextColor)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    setPadding(dp(4f), dp(14f), dp(4f), dp(14f))
                }
            )
            return box
        }

        if (translateLoading) {
            val loadRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(4f), dp(20f), dp(4f), dp(20f))
            }
            loadRow.addView(ProgressBar(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(18f), dp(18f))
            })
            loadRow.addView(TextView(this).apply {
                text = "Translating into $translateTargetLang..."
                setTextColor(palette.secondaryTextColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setPadding(dp(10f), 0, 0, 0)
            })
            box.addView(loadRow)
            return box
        }

        if (translateError != null) {
            box.addView(
                TextView(this).apply {
                    text = translateError
                    setTextColor(Color.parseColor("#E89B9B"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                }
            )
            return box
        }

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        scroll.addView(
            TextView(this).apply {
                text = translateResultText
                setTextColor(palette.primaryTextColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                setLineSpacing(dp(2f).toFloat(), 1.15f)
            }
        )
        box.addView(scroll)

        if (translateResultText.isNotBlank()) {
            val actions = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(8f) }
            }
            actions.addView(makeTinyTagBtn("Replace", Color.parseColor("#7AB893")) {
                replaceFieldOrInsert(translateResultText)
                switchDeck(DeckMode.VOICE)
            })
            actions.addView(View(this), LinearLayout.LayoutParams(dp(6f), 1))
            actions.addView(makeTinyTagBtn("Insert", palette.accentTextColor) {
                currentInputConnection?.commitText(translateResultText, 1)
                switchDeck(DeckMode.VOICE)
            })
            actions.addView(View(this), LinearLayout.LayoutParams(dp(6f), 1))
            actions.addView(makeTinyTagBtn("Copy", palette.secondaryTextColor) {
                copyToSystemClipboard(translateResultText)
                DictationBus.showFeedback("Copied", isError = false, durationMs = 700L)
            })
            box.addView(actions)
        }
        return box
    }

    // -------------------------------------------------------------------------
    // DECK 8: SCRATCHPAD (Quick Voice Notes + 1-Tap Checklist)
    // -------------------------------------------------------------------------

    private fun saveScratchpadNote(rawText: String, successMessage: String = "Saved to Scratchpad") {
        val clean = rawText.trim()
        if (clean.isEmpty()) return
        val settings = VoiceFlowApp.instance.settings.current
        val finalNote = if (settings.obsidianProjectLinksEnabled) {
            ObsidianProjectLinkFormatter.formatNote(clean)
        } else {
            clean
        }
        VoiceFlowApp.instance.scratchpad.addNote(finalNote)
        if (settings.obsidianProjectLinksEnabled && !ObsidianProjectLinkFormatter.hasProjectWikilink(finalNote)) {
            showDeckToast("! Saved — missing [[Project]] link", isError = true, durationMs = 3000L)
        } else {
            showDeckToast(successMessage, isError = false, durationMs = 1200L)
        }
    }

    private fun buildScratchpadDeckView(): View {
        val palette = themePalette()
        val store = VoiceFlowApp.instance.scratchpad
        val notes = store.notes.value
        val starredCount = notes.count { it.starred }
        val isRecordingNote = isRecordingFor(VoiceCaptureTarget.SCRATCHPAD)
        val box = deckContainer()

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8f) }
        }
        header.addView(
            TextView(this).apply {
                text = when {
                    isRecordingNote -> "🎙 Recording..."
                    starredCount > 0 -> "Scratchpad · ★$starredCount"
                    else -> "Scratchpad"
                }
                setTextColor(if (starredCount > 0 && !isRecordingNote) Color.parseColor("#E5C07B") else Color.parseColor("#C2A78E"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTypeface(Typeface.SANS_SERIF, Typeface.BOLD)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
        )
        header.addView(
            makeTinyTagBtn(
                if (isRecordingNote) "Stop & Save" else "🎙 Record",
                if (isRecordingNote) Color.parseColor("#E08B8B") else Color.parseColor("#7AB893")
            ) {
                if (isRecordingNote) {
                    DictationForegroundService.stopAndInsert(this)
                } else {
                    startScratchpadRecording()
                }
            }
        )
        header.addView(View(this), LinearLayout.LayoutParams(dp(5f), 1))
        header.addView(makeTinyTagBtn("+ Paste", palette.accentTextColor) {
            val txt = readSystemClipboardText()
                .ifBlank { readSelectedOrAllFieldText() }
                .ifBlank { lastTranscriptText.trim() }
            if (txt.isBlank()) {
                showDeckToast("Clipboard is empty — tap 🎙 Record", isError = true)
            } else {
                saveScratchpadNote(txt, successMessage = "Note saved to Scratchpad")
            }
        })
        header.addView(View(this), LinearLayout.LayoutParams(dp(5f), 1))
        header.addView(makeTinyTagBtn("Back", palette.secondaryTextColor) {
            switchDeck(DeckMode.VOICE)
        })
        box.addView(header)

        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = true
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val listCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        if (isRecordingNote) {
            val liveCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(11f), dp(9f), dp(11f), dp(9f))
                background = GradientDrawable().apply {
                    cornerRadius = dp(12f).toFloat()
                    setColor(palette.cardHighlightColor)
                    setStroke(dp(1f), Color.parseColor("#C2A78E"))
                }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8f) }
            }
            val statusRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, dp(4f))
            }
            val liveStatusTv = TextView(this).apply {
                text = scratchpadStatusLabel(DictationBus.state.value)
                setTextColor(scratchpadStatusColor(DictationBus.state.value))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                setTypeface(Typeface.SANS_SERIF, Typeface.BOLD)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            scratchpadLiveStatusView = liveStatusTv
            statusRow.addView(liveStatusTv)

            val padMeterTv = TextView(this).apply {
                typeface = Typeface.MONOSPACE
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                setPadding(dp(6f), 0, 0, 0)
                maxLines = 1
            }
            scratchpadMicMeterView = padMeterTv
            statusRow.addView(padMeterTv)
            liveCard.addView(statusRow)

            val previewTv = TextView(this).apply {
                typeface = courierTypeface
                text = scratchpadLiveDraft.ifBlank { "Speak your note..." }
                setTextColor(palette.primaryTextColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                setLineSpacing(dp(2f).toFloat(), 1.2f)
            }
            scratchpadLivePreviewView = previewTv
            liveCard.addView(previewTv)
            listCol.addView(liveCard)
            updateMicMeterViews(DictationBus.state.value)
        }

        if (notes.isEmpty() && !isRecordingNote) {
            listCol.addView(
                TextView(this).apply {
                    text = "Your offline voice notes vault.\nTap \"🎙 Record\" (or the mic below) to dictate notes right here, or tap \"+ Paste\" to save copied text."
                    setTextColor(palette.secondaryTextColor)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    setPadding(dp(4f), dp(22f), dp(4f), dp(22f))
                }
            )
        } else {
            notes.forEach { listCol.addView(buildScratchpadNoteCard(it)) }
        }
        scroll.addView(listCol)
        box.addView(scroll)
        return box
    }

    private fun buildScratchpadNoteCard(note: ScratchpadNote): View {
        val palette = themePalette()
        val store = VoiceFlowApp.instance.scratchpad
        val isConverting = note.id in scratchpadConvertingIds
        val goldStarColor = Color.parseColor("#FBBC04")
        val needsProject = VoiceFlowApp.instance.settings.current.obsidianProjectLinksEnabled &&
            !ObsidianProjectLinkFormatter.hasProjectWikilink(note.text)
        val cardBgColor = when {
            note.starred -> withAlpha(blendColor(palette.cardColor, goldStarColor, 0.06f), 216)
            else -> withAlpha(palette.cardColor, 214)
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(11f), dp(9f), dp(11f), dp(9f))
            background = GradientDrawable().apply {
                cornerRadius = dp(12f).toFloat()
                setColor(cardBgColor)
                when {
                    needsProject -> setStroke(dp(1f), Color.argb(136, 239, 68, 68))
                    note.starred -> setStroke(dp(1f), Color.argb(115, 251, 188, 4))
                }
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(7f) }
        }

        val starToggleBtn = TextView(this).apply {
            text = if (note.starred) "★" else "☆"
            contentDescription = if (note.starred) "Unstar note" else "Star note"
            setTextColor(if (note.starred) goldStarColor else palette.hintTextColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTypeface(Typeface.SANS_SERIF, Typeface.BOLD)
            gravity = Gravity.CENTER
            minWidth = dp(28f)
            minHeight = dp(26f)
            setPadding(dp(6f), dp(2f), dp(6f), dp(2f))
            background = GradientDrawable().apply {
                cornerRadius = dp(8f).toFloat()
                setColor(if (note.starred) Color.argb(42, 251, 188, 4) else Color.argb(24, 148, 163, 184))
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = dp(8f) }
            setOnClickListener {
                store.toggleStar(note.id)
                showDeckToast(
                    if (note.starred) "Unstarred" else "★ Starred",
                    isError = false,
                    durationMs = 900L
                )
            }
        }
        attachTactilePressEffect(starToggleBtn)

        if (note.starred || needsProject) {
            val badgeRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(5f) }
            }
            if (note.starred) {
                badgeRow.addView(
                    TextView(this).apply {
                        text = "★ Starred"
                        setTextColor(goldStarColor)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                        setTypeface(Typeface.SANS_SERIF, Typeface.BOLD)
                        setPadding(dp(7f), dp(2f), dp(7f), dp(2f))
                        background = GradientDrawable().apply {
                            cornerRadius = dp(7f).toFloat()
                            setColor(Color.argb(40, 251, 188, 4))
                        }
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply { rightMargin = dp(6f) }
                    }
                )
            }
            if (needsProject) {
                badgeRow.addView(
                    TextView(this).apply {
                        text = "!"
                        setTextColor(Color.WHITE)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                        setTypeface(Typeface.SANS_SERIF, Typeface.BOLD)
                        gravity = Gravity.CENTER
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(Color.parseColor("#EF4444"))
                        }
                        layoutParams = LinearLayout.LayoutParams(dp(18f), dp(18f)).apply {
                            rightMargin = dp(5f)
                        }
                    }
                )
                badgeRow.addView(
                    TextView(this).apply {
                        text = "Missing [[Project]]"
                        setTextColor(Color.parseColor("#FCA5A5"))
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                        setTypeface(Typeface.SANS_SERIF, Typeface.BOLD)
                    }
                )
            }
            badgeRow.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
            badgeRow.addView(starToggleBtn)
            card.addView(badgeRow)

            card.addView(
                TextView(this).apply {
                    text = note.text
                    setTextColor(palette.primaryTextColor)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    setLineSpacing(dp(2f).toFloat(), 1.12f)
                }
            )
        } else {
            val contentRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.TOP
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
            contentRow.addView(
                TextView(this).apply {
                    text = note.text
                    setTextColor(palette.primaryTextColor)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    setLineSpacing(dp(2f).toFloat(), 1.12f)
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
            )
            contentRow.addView(starToggleBtn)
            card.addView(contentRow)
        }

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6f) }
        }
        row.addView(makeTinyTagBtn(if (isConverting) "..." else "☐ Checklist", Color.parseColor("#C2A96B")) {
            if (!isConverting) convertScratchpadNoteToChecklist(note)
        })
        row.addView(View(this), LinearLayout.LayoutParams(dp(5f), 1))
        row.addView(makeTinyTagBtn("Insert", Color.parseColor("#7AB893")) {
            currentInputConnection?.commitText(note.text, 1)
            DictationBus.showFeedback("Inserted", isError = false, durationMs = 700L)
        })
        row.addView(View(this), LinearLayout.LayoutParams(dp(5f), 1))
        row.addView(makeTinyTagBtn("Copy", palette.secondaryTextColor) {
            copyToSystemClipboard(note.text)
            DictationBus.showFeedback("Copied", isError = false, durationMs = 700L)
        })
        row.addView(View(this), LinearLayout.LayoutParams(dp(5f), 1))
        row.addView(makeTinyTagBtn("✕", Color.parseColor("#CC8585")) {
            store.delete(note.id)
        })
        card.addView(row)
        return card
    }

    private fun convertScratchpadNoteToChecklist(note: ScratchpadNote) {
        val app = VoiceFlowApp.instance
        val cfg = app.settings.current
        val provider = cfg.activeRewriteProvider() ?: return
        val isLocal = provider.type == ApiProviderType.LOCAL_ON_DEVICE
        val apiKey = app.keyStore.getApiKey(provider.id).orEmpty()
        val modelId = cfg.activeRewriteModelId
        if (modelId.isBlank() || (!isLocal && apiKey.isBlank())) {
            DictationBus.showFeedback("Configure a rewrite model in VoiceFlow Models", isError = true)
            return
        }

        scratchpadConvertingIds.add(note.id)
        renderDeck()

        serviceScope?.launch {
            val rewriter = PhraseRewriteService(app.httpClient)
            val result = rewriter.convertToChecklist(
                provider = provider,
                apiKey = apiKey,
                modelId = modelId,
                rawNote = note.text,
                effort = cfg.rewriteThinkingEffort
            )
            scratchpadConvertingIds.remove(note.id)
            result.onSuccess { res ->
                if (res.text.isNotBlank()) {
                    app.scratchpad.updateNote(note.id, res.text)
                }
                app.usageStats.recordCall(
                    callType = UsageCallType.REWRITE,
                    modelId = modelId,
                    inputTokens = res.usage.inputTokens,
                    outputTokens = res.usage.outputTokens,
                    audioSeconds = 0.0,
                    usdToInrRate = cfg.usdToInrRate
                )
            }.onFailure { err ->
                DictationBus.showFeedback(err.message ?: "Checklist failed", isError = true)
            }
            if (currentDeck == DeckMode.SCRATCHPAD) renderDeck()
        }
    }

    // -------------------------------------------------------------------------
    // Dictation / Quick Fix / Summarize via InputConnection
    // -------------------------------------------------------------------------

    private fun triggerQuickFix() {
        if (isPasswordField()) {
            DictationBus.showFeedback("Disabled on password fields", isError = true)
            return
        }
        if (currentDeck != DeckMode.VOICE) {
            switchDeck(DeckMode.VOICE)
        }
        if (DictationBus.isSessionActive()) {
            DictationForegroundService.stopAndInsert(this, overrideStyle = RefinementStyle.NONE)
            return
        }
        val existing = readSelectedOrAllFieldText()
        if (existing.isBlank()) {
            DictationBus.showFeedback("Type or select text to fix", isError = true)
            return
        }
        lastUndoText = readAllFieldText()
        undoButtonView?.visibility = View.VISIBLE
        DictationForegroundService.rewriteExisting(this, existing, RefinementStyle.NONE)
    }

    private fun triggerSummarizeFromBox() {
        if (isPasswordField()) {
            DictationBus.showFeedback("Disabled on password fields", isError = true)
            return
        }
        val text = readSelectedOrAllFieldText()
            .ifBlank { readSystemClipboardText() }
        if (text.isBlank()) {
            DictationBus.showFeedback("Type, select, or copy text to summarize", isError = true)
            return
        }
        DictationForegroundService.summarizeText(this, text, "Draft")
    }

    private fun handleImeBoxCommand(cmd: LiveBoxCommand) {
        if (DictationBus.externalCaptureActive) return
        if (isPasswordField()) return

        // Handle Scratchpad / Snippet dictation BEFORE requiring currentInputConnection
        if (voiceCaptureTarget != VoiceCaptureTarget.HOST_FIELD) {
            when (cmd) {
                is LiveBoxCommand.CaptureBaseline -> {
                    DictationBus.lastLiveDirectSucceeded = true
                }
                is LiveBoxCommand.UpdateLiveText -> {
                    lastTranscriptText = cmd.text
                    when (voiceCaptureTarget) {
                        VoiceCaptureTarget.SCRATCHPAD -> {
                            scratchpadLiveDraft = cmd.text
                            val tv = scratchpadLivePreviewView
                            if (tv != null) tv.text = cmd.text else renderDeck()
                        }
                        VoiceCaptureTarget.SNIPPET_DRAFT -> {
                            snippetDraftText = cmd.text
                            val tv = snippetLivePreviewView
                            if (tv != null) {
                                tv.text = cmd.text
                                tv.setTextColor(themePalette().primaryTextColor)
                            } else {
                                renderDeck()
                            }
                        }
                        VoiceCaptureTarget.HOST_FIELD -> Unit
                    }
                    DictationBus.lastLiveDirectSucceeded = true
                }
                is LiveBoxCommand.CommitFinalText -> {
                    val target = voiceCaptureTarget
                    captureSessionPending = false
                    voiceCaptureTarget = VoiceCaptureTarget.HOST_FIELD
                    when (target) {
                        VoiceCaptureTarget.SCRATCHPAD -> {
                            scratchpadLiveDraft = ""
                            if (cmd.text.isNotBlank()) {
                                saveScratchpadNote(cmd.text, successMessage = "Saved to Scratchpad")
                            }
                        }
                        VoiceCaptureTarget.SNIPPET_DRAFT -> {
                            if (cmd.text.isNotBlank()) {
                                snippetDraftText = cmd.text
                                showDeckToast("Tap Save to store snippet", isError = false, durationMs = 1500L)
                            }
                        }
                        VoiceCaptureTarget.HOST_FIELD -> Unit
                    }
                    DictationBus.updateState(DictationState.Idle)
                    if (currentDeck == DeckMode.SCRATCHPAD || currentDeck == DeckMode.SNIPPETS) {
                        renderDeck()
                    }
                }
                is LiveBoxCommand.RevertBaseline -> {
                    captureSessionPending = false
                    voiceCaptureTarget = VoiceCaptureTarget.HOST_FIELD
                    scratchpadLiveDraft = ""
                    if (currentDeck == DeckMode.SCRATCHPAD || currentDeck == DeckMode.SNIPPETS) {
                        renderDeck()
                    }
                }
                is LiveBoxCommand.UndoLastRewrite -> Unit
            }
            return
        }

        val ic = currentInputConnection ?: return
        when (cmd) {
            is LiveBoxCommand.CaptureBaseline -> {
                DictationBus.lastLiveDirectSucceeded = true
            }
            is LiveBoxCommand.UpdateLiveText -> {
                lastTranscriptText = cmd.text
                updateTranscriptView(cmd.text)
                ic.setComposingText(cmd.text, 1)
                DictationBus.lastLiveDirectSucceeded = true
            }
            is LiveBoxCommand.CommitFinalText -> {
                lastTranscriptText = cmd.text
                updateTranscriptView(cmd.text)
                if (cmd.replaceWholeField) {
                    replaceFieldOrInsert(cmd.text)
                } else {
                    ic.commitText(cmd.text, 1)
                }
                DictationBus.updateState(DictationState.Idle)
            }
            is LiveBoxCommand.RevertBaseline -> {
                ic.setComposingText("", 1)
                ic.finishComposingText()
            }
            is LiveBoxCommand.UndoLastRewrite -> {
                performUndoRewrite()
            }
        }
    }

    private fun replaceFieldOrInsert(text: String) {
        val ic = currentInputConnection ?: return
        val selected = ic.getSelectedText(0)?.toString()
        if (!selected.isNullOrEmpty()) {
            ic.commitText(text, 1)
        } else {
            val allText = readAllFieldText()
            if (lastUndoText == null && allText.isNotBlank()) {
                lastUndoText = allText
            }
            ic.beginBatchEdit()
            ic.finishComposingText()
            ic.performContextMenuAction(android.R.id.selectAll)
            ic.commitText(text, 1)
            ic.endBatchEdit()
        }
        undoButtonView?.visibility = if (lastUndoText != null) View.VISIBLE else View.GONE
    }

    private fun performUndoRewrite() {
        val restore = lastUndoText ?: return
        val ic = currentInputConnection ?: return
        ic.beginBatchEdit()
        ic.finishComposingText()
        ic.performContextMenuAction(android.R.id.selectAll)
        ic.commitText(restore, 1)
        ic.endBatchEdit()
        lastTranscriptText = restore
        updateTranscriptView(restore)
        lastUndoText = null
        undoButtonView?.visibility = View.GONE
        DictationBus.showFeedback("Restored", isError = false, durationMs = 900L)
    }

    private fun readSelectedOrAllFieldText(): String {
        val ic = currentInputConnection ?: return ""
        val selected = ic.getSelectedText(0)?.toString()?.trim().orEmpty()
        if (selected.isNotEmpty()) return selected
        return readAllFieldText()
    }

    private fun readAllFieldText(): String {
        val ic = currentInputConnection ?: return ""
        val extracted = ic.getExtractedText(ExtractedTextRequest(), 0)?.text?.toString()?.trim().orEmpty()
        if (extracted.isNotEmpty()) return extracted
        val before = ic.getTextBeforeCursor(4000, 0)?.toString().orEmpty()
        val after = ic.getTextAfterCursor(4000, 0)?.toString().orEmpty()
        return (before + after).trim()
    }

    private fun readSystemClipboardText(): String = runCatching {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()?.trim().orEmpty()
    }.getOrDefault("")

    private fun isPasswordField(): Boolean {
        val inputType = currentInputEditorInfo?.inputType ?: return false
        val cls = inputType and InputType.TYPE_MASK_CLASS
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        return (cls == InputType.TYPE_CLASS_TEXT && (
            variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            )) || (cls == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
    }

    private fun switchBackToPreviousKeyboard() {
        val switched = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { switchToPreviousInputMethod() }.getOrDefault(false)
        } else {
            false
        }
        if (!switched) {
            showKeyboardPicker()
        }
    }

    private fun showKeyboardPicker() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showInputMethodPicker()
    }

    private fun startMicMeterPolling() {
        if (meterPolling) return
        meterPolling = true
        meterHandler.post(meterTickRunnable)
    }

    private fun stopMicMeterPolling() {
        meterPolling = false
        meterHandler.removeCallbacks(meterTickRunnable)
    }

    private fun formatSignalBars(amp: Float): String {
        val level = (amp * 5f).roundToInt().coerceIn(0, 5)
        return when (level) {
            0 -> "▁▁▁▁▁"
            1 -> "▁▂▁▁▁"
            2 -> "▁▃▄▂▁"
            3 -> "▂▄▆▃▂"
            4 -> "▃▆█▅▃"
            else -> "▅▇█▇▅"
        }
    }

    private fun updateMicMeterViews(state: DictationState) {
        val showMeter = state is DictationState.Connecting || state is DictationState.Listening
        val silenced = DictationBus.micSilenced || (state is DictationState.Listening && state.micSilenced)
        val receiving = DictationBus.micReceivingSignal
        val palette = themePalette()

        val text = when {
            !showMeter -> ""
            silenced -> "⚠ NO MIC"
            else -> formatSignalBars(DictationBus.liveAmplitude)
        }
        val color = when {
            silenced -> Color.parseColor("#FBBF24")
            receiving -> Color.parseColor("#7AB893")
            else -> palette.hintTextColor
        }

        micMeterView?.let { mv ->
            if (showMeter) {
                mv.visibility = View.VISIBLE
                mv.text = text
                mv.setTextColor(color)
            } else {
                mv.visibility = View.GONE
            }
        }
        scratchpadMicMeterView?.let { pmv ->
            if (showMeter) {
                pmv.visibility = View.VISIBLE
                pmv.text = text
                pmv.setTextColor(color)
            } else {
                pmv.visibility = View.GONE
            }
        }
        scratchpadLiveStatusView?.let { stv ->
            stv.text = scratchpadStatusLabel(state)
            stv.setTextColor(scratchpadStatusColor(state))
        }
    }

    private fun scratchpadStatusLabel(state: DictationState): String {
        val model = VoiceFlowApp.instance.settings.current.activeVoiceModelId.ifBlank { "model" }
        return when (state) {
            is DictationState.Connecting -> "Connecting · $model..."
            is DictationState.Listening -> when {
                state.micSilenced -> "⚠ Mic muted / no audio · $model"
                !state.supportsLiveInterim -> "Recording ($model) · tap Stop & Save"
                else -> "Listening · $model"
            }
            is DictationState.Processing -> state.statusLabel
            else -> "Starting mic..."
        }
    }

    private fun scratchpadStatusColor(state: DictationState): Int = when (state) {
        is DictationState.Connecting -> themePalette().accentTextColor
        is DictationState.Listening -> if (state.micSilenced) Color.parseColor("#FBBF24") else Color.parseColor("#7AB893")
        is DictationState.Processing -> Color.parseColor("#C9B174")
        else -> Color.parseColor("#D4BA7A")
    }

    private fun updateStatusBanner(state: DictationState) {
        val tv = statusTextView ?: return
        val palette = themePalette()
        val model = VoiceFlowApp.instance.settings.current.activeVoiceModelId.ifBlank { "model" }
        when (state) {
            is DictationState.Idle -> {
                tv.text = defaultReadyLabel()
                tv.setTextColor(palette.secondaryTextColor)
            }
            is DictationState.Connecting -> {
                tv.text = "Connecting · $model..."
                tv.setTextColor(palette.accentTextColor)
            }
            is DictationState.Listening -> {
                when {
                    state.micSilenced -> {
                        tv.text = "⚠ Mic muted / no audio · $model"
                        tv.setTextColor(Color.parseColor("#FBBF24"))
                    }
                    !state.supportsLiveInterim -> {
                        tv.text = "Recording ($model) · tap mic to transcribe"
                        tv.setTextColor(Color.parseColor("#7AB893"))
                    }
                    else -> {
                        tv.text = "Listening · $model"
                        tv.setTextColor(Color.parseColor("#7AB893"))
                    }
                }
            }
            is DictationState.Processing -> {
                tv.text = state.statusLabel
                tv.setTextColor(Color.parseColor("#C9B174"))
            }
            is DictationState.Feedback -> {
                tv.text = state.message
                tv.setTextColor(if (state.isError) Color.parseColor("#E08B8B") else Color.parseColor("#7AB893"))
            }
        }
    }

    private fun defaultReadyLabel(): String {
        val model = VoiceFlowApp.instance.settings.current.activeVoiceModelId
        return if (model.isBlank()) "Tap mic to dictate" else "Tap mic · $model"
    }

    private fun makeMutedGlarePill(
        text: String,
        colors: IntArray,
        strokeColor: Int,
        textColor: Int,
        dotColor: Int,
        isActive: Boolean,
        onClick: () -> Unit
    ): View {
        val wrapper = FrameLayout(this).apply {
            minimumHeight = dp(40f)
            minimumWidth = dp(58f)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            elevation = dp(if (isActive) 6f else 4f).toFloat()
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                colors
            ).apply {
                cornerRadius = dp(20f).toFloat()
                setStroke(dp(1f), strokeColor)
            }
        }
        wrapper.addView(
            TextView(this).apply {
                this.text = text
                setTextColor(textColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f)
                setTypeface(Typeface.SANS_SERIF, Typeface.BOLD)
                gravity = Gravity.CENTER
                isSingleLine = true
                maxLines = 1
                setPadding(dp(16f), 0, dp(16f), 0)
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                ).apply {
                    bottomMargin = if (isActive) dp(2.5f) else 0
                }
            }
        )
        if (isActive) {
            wrapper.addView(View(this).apply {
                background = GradientDrawable().apply {
                    cornerRadius = dp(2f).toFloat()
                    setColor(withAlpha(dotColor, 240))
                }
                layoutParams = FrameLayout.LayoutParams(
                    dp(14f),
                    dp(2.5f),
                    Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                ).apply {
                    bottomMargin = dp(4f)
                }
            })
        }
        return wrapper
    }

    private fun makeUtilityPill(label: String, tint: Int, onClick: () -> Unit): TextView {
        val palette = themePalette()
        return TextView(this).apply {
            text = label
            setTextColor(tint)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTypeface(Typeface.SANS_SERIF, Typeface.BOLD)
            gravity = Gravity.CENTER
            isSingleLine = true
            maxLines = 1
            setPadding(dp(14f), dp(9f), dp(14f), dp(9f))
            background = GradientDrawable().apply {
                cornerRadius = dp(14f).toFloat()
                setColor(palette.utilityBgColor)
            }
            setOnClickListener { onClick() }
        }.also { attachTactilePressEffect(it) }
    }

    private fun makeTinyTagBtn(label: String, tint: Int, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            setTextColor(tint)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            setTypeface(Typeface.SANS_SERIF, Typeface.BOLD)
            setPadding(dp(8.5f), dp(4.5f), dp(8.5f), dp(4.5f))
            background = GradientDrawable().apply {
                cornerRadius = dp(8.5f).toFloat()
                setColor(Color.argb(38, Color.red(tint), Color.green(tint), Color.blue(tint)))
            }
            setOnClickListener { onClick() }
        }
    }

    private fun copyToSystemClipboard(text: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        val clip = ClipData.newPlainText("VoiceFlow", text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            clip.description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        cm.setPrimaryClip(clip)
    }

    companion object {
        private const val BACKSPACE_INITIAL_DELAY_MS = 280L
        private const val BACKSPACE_CHAR_INTERVAL_MS = 60L
        private const val BACKSPACE_WORD_MODE_MS = 700L
        private const val BACKSPACE_WORD_INTERVAL_MS = 100L
    }
}
