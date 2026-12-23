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
import android.os.PersistableBundle
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import com.voiceflow.app.VoiceFlowApp
import com.voiceflow.app.data.ClipboardClip
import com.voiceflow.app.data.RefinementStyle
import com.voiceflow.app.overlay.RadialOrbitView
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
import kotlin.math.roundToInt

/**
 * 100% Bank-Safe & Play-Protect-Clean VoiceFlow Keyboard (`InputMethodService`).
 * Zero `AccessibilityService` permission required — works across every app and banking app.
 *
 * Layout:
 * - Top bar: All 5 outline-free dark-glare action pills (Polish, Pro, Casual, Summarize, Clipboard).
 * - Center: Tall scrollable smoked-glass live-transcript area (replaces center mic; auto-scrolls as you speak).
 * - Bottom dock: [ABC] [Space]  [3D Aurora Mic Pill]  [⌫] [↵], padded cleanly above system nav bar.
 */
class VoiceFlowImeService : InputMethodService() {

    private enum class DeckMode {
        VOICE,
        CLIPBOARD,
        SUMMARY
    }

    private var serviceScope: CoroutineScope? = null
    private var rootContainer: LinearLayout? = null
    private var statusTextView: TextView? = null
    private var undoButtonView: TextView? = null
    private var transcriptScrollView: ScrollView? = null
    private var liveTranscriptView: TextView? = null
    private var deckHost: FrameLayout? = null
    private var orbView: RadialOrbitView? = null

    private var currentDeck: DeckMode = DeckMode.VOICE
    private var lastUndoText: String? = null
    private var lastTranscriptText: String = ""
    private var summaryLoading: Boolean = false
    private var summaryTitle: String = "Summary"
    private var summaryBody: String = ""
    private var summaryIsError: Boolean = false

    private val density: Float
        get() = resources.displayMetrics.density

    private fun dp(v: Float): Int = (v * density).roundToInt()

    override fun onCreate() {
        super.onCreate()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        serviceScope = scope

        scope.launch {
            DictationBus.state.collect { state ->
                orbView?.updateDictationState(state)
                updateStatusBanner(state)
                if (state is DictationState.Listening) {
                    val preview = state.displayPreview.trim()
                    if (preview.isNotEmpty()) {
                        lastTranscriptText = preview
                        updateTranscriptView(preview)
                    }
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
                            renderDeck()
                        }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        if (DictationBus.isSessionActive()) {
            DictationForegroundService.cancel(this)
        }
        serviceScope?.cancel()
        serviceScope = null
        super.onDestroy()
    }

    override fun onCreateInputView(): View {
        val basePadH = dp(12f)
        val basePadTop = dp(10f)
        val minBottomPad = dp(14f)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#090C14"))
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
                v.setPadding(basePadH, basePadTop, basePadH, maxOf(minBottomPad, navBottom + dp(6f)))
                insets
            }
        }
        rootContainer = root

        // 1. TOP BAR: All 5 Outline-Free Dark-Glare Action Pills (always visible across decks)
        val actionScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8f) }
        }
        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2f), dp(2f), dp(2f), dp(6f))
        }

        val topPills = listOf(
            Triple(
                "Polish",
                intArrayOf(Color.parseColor("#080D1A"), Color.parseColor("#1D4ED8"), Color.parseColor("#4285F4"), Color.parseColor("#1E3A8A"))
            ) {
                triggerToneAction(RefinementStyle.POLISH)
            },
            Triple(
                "Pro",
                intArrayOf(Color.parseColor("#0B081B"), Color.parseColor("#4F46E5"), Color.parseColor("#8B5CF6"), Color.parseColor("#312E81"))
            ) {
                triggerToneAction(RefinementStyle.PROFESSIONAL)
            },
            Triple(
                "Casual",
                intArrayOf(Color.parseColor("#06130C"), Color.parseColor("#15803D"), Color.parseColor("#34A853"), Color.parseColor("#14532D"))
            ) {
                triggerToneAction(RefinementStyle.CASUAL)
            },
            Triple(
                "Summarize",
                intArrayOf(Color.parseColor("#170F04"), Color.parseColor("#D97706"), Color.parseColor("#FBBC05"), Color.parseColor("#78350F"))
            ) {
                if (currentDeck == DeckMode.SUMMARY) {
                    currentDeck = DeckMode.VOICE
                    renderDeck()
                } else {
                    triggerSummarizeFromBox()
                }
            },
            Triple(
                "Clipboard",
                intArrayOf(Color.parseColor("#19080A"), Color.parseColor("#DC2626"), Color.parseColor("#EA4335"), Color.parseColor("#7F1D1D"))
            ) {
                if (currentDeck == DeckMode.CLIPBOARD) {
                    currentDeck = DeckMode.VOICE
                    renderDeck()
                } else {
                    openClipboardDeck()
                }
            }
        )

        topPills.forEachIndexed { idx, (label, colors, onClick) ->
            if (idx > 0) {
                actionRow.addView(View(this), LinearLayout.LayoutParams(dp(7f), 1))
            }
            actionRow.addView(makeShadowGlarePill(label, colors, onClick))
        }
        actionScroll.addView(actionRow)
        root.addView(actionScroll)

        // 2. CENTER: Swappable Tall Deck Host (Live Transcript / Clipboard / Summary)
        val host = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10f) }
        }
        deckHost = host
        root.addView(host)

        // 3. BOTTOM DOCK: [ABC] [Space]   [3D Aurora Mic Pill]   [⌫] [↵]
        val bottomDock = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val abcBtn = makeUtilityPill("ABC", Color.parseColor("#CBD5E1")) {
            switchBackToPreviousKeyboard()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(42f))
            setOnLongClickListener {
                showKeyboardPicker()
                true
            }
        }
        bottomDock.addView(abcBtn)
        bottomDock.addView(View(this), LinearLayout.LayoutParams(dp(6f), 1))

        val spaceBtn = makeUtilityPill("Space", Color.parseColor("#E2E8F0")) {
            currentInputConnection?.commitText(" ", 1)
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(42f), 1f)
        }
        bottomDock.addView(spaceBtn)
        bottomDock.addView(View(this), LinearLayout.LayoutParams(dp(6f), 1))

        val orb = RadialOrbitView(this).apply {
            setMode(RadialOrbitView.DisplayMode.COMPACT_ORB)
            updateDictationState(DictationBus.state.value)
            layoutParams = LinearLayout.LayoutParams(
                this@VoiceFlowImeService.dp(100f),
                this@VoiceFlowImeService.dp(56f)
            )
            setOnClickListener {
                if (isPasswordField()) {
                    DictationBus.showFeedback("Disabled on password fields", isError = true)
                    return@setOnClickListener
                }
                if (currentDeck != DeckMode.VOICE) {
                    currentDeck = DeckMode.VOICE
                    renderDeck()
                }
                if (DictationBus.isSessionActive()) {
                    DictationForegroundService.stopAndInsert(this@VoiceFlowImeService)
                } else {
                    lastTranscriptText = ""
                    updateTranscriptView("")
                    DictationForegroundService.startDictation(this@VoiceFlowImeService, RefinementStyle.NONE)
                }
            }
        }
        orbView = orb
        bottomDock.addView(orb)
        bottomDock.addView(View(this), LinearLayout.LayoutParams(dp(6f), 1))

        val backspaceBtn = makeUtilityPill("⌫", Color.parseColor("#F8FAFC")) {
            val ic = currentInputConnection ?: return@makeUtilityPill
            val sel = ic.getSelectedText(0)
            if (!sel.isNullOrEmpty()) {
                ic.commitText("", 1)
            } else {
                ic.deleteSurroundingText(1, 0)
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(42f), 0.72f)
            setOnLongClickListener {
                val ic = currentInputConnection ?: return@setOnLongClickListener true
                ic.deleteSurroundingText(40, 0)
                true
            }
        }
        bottomDock.addView(backspaceBtn)
        bottomDock.addView(View(this), LinearLayout.LayoutParams(dp(6f), 1))

        val enterBtn = makeUtilityPill("↵", Color.parseColor("#60A5FA")) {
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
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(42f))
        }
        bottomDock.addView(enterBtn)
        root.addView(bottomDock)

        renderDeck()
        return root
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        currentDeck = DeckMode.VOICE
        lastUndoText = null
        undoButtonView?.visibility = View.GONE
        updateStatusBanner(DictationBus.state.value)
        renderDeck()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        if (DictationBus.isSessionActive()) {
            DictationForegroundService.stopAndInsert(this)
        }
        super.onFinishInputView(finishingInput)
    }

    private fun renderDeck() {
        val host = deckHost ?: return
        host.removeAllViews()
        when (currentDeck) {
            DeckMode.VOICE -> host.addView(buildVoiceDeckView())
            DeckMode.CLIPBOARD -> host.addView(buildClipboardDeckView())
            DeckMode.SUMMARY -> host.addView(buildSummaryDeckView())
        }
    }

    private fun buildVoiceDeckView(): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
            background = GradientDrawable().apply {
                cornerRadius = dp(16f).toFloat()
                setColor(Color.parseColor("#101522"))
            }
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(138f)
            )
        }

        // Subtle header inside transcript box: status/model caption + Copy / Undo / Settings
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
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        statusTextView = statusTv
        header.addView(statusTv)

        val undoBtn = makeTinyTagBtn("Undo", Color.parseColor("#60A5FA")) {
            performUndoRewrite()
        }.apply {
            visibility = if (lastUndoText != null) View.VISIBLE else View.GONE
        }
        undoButtonView = undoBtn
        header.addView(undoBtn)
        header.addView(View(this), LinearLayout.LayoutParams(dp(5f), 1))

        header.addView(
            makeTinyTagBtn("Copy", Color.parseColor("#CBD5E1")) {
                val txt = lastTranscriptText.ifBlank { readSelectedOrAllFieldText() }
                if (txt.isNotBlank()) {
                    copyToSystemClipboard(txt)
                    VoiceFlowApp.instance.clipboardVault.saveClip(txt, pinned = false, source = "Keyboard")
                    DictationBus.showFeedback("Copied & saved", isError = false, durationMs = 1000L)
                }
            }
        )
        header.addView(View(this), LinearLayout.LayoutParams(dp(5f), 1))

        header.addView(
            makeTinyTagBtn("⚙", Color.parseColor("#94A3B8")) {
                val intent = Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching { startActivity(intent) }
            }
        )
        box.addView(header)

        // Scrollable live transcript text body (fills remaining center area)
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
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setLineSpacing(dp(2f).toFloat(), 1.15f)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        liveTranscriptView = transcriptTv
        scroll.addView(transcriptTv)
        box.addView(scroll)

        updateTranscriptView(lastTranscriptText)
        updateStatusBanner(DictationBus.state.value)
        return box
    }

    private fun updateTranscriptView(text: String) {
        val tv = liveTranscriptView ?: return
        val clean = text.trim()
        if (clean.isEmpty()) {
            tv.text = "Live transcription appears here..."
            tv.setTextColor(Color.parseColor("#64748B"))
        } else {
            tv.text = clean
            tv.setTextColor(Color.parseColor("#F8FAFC"))
            transcriptScrollView?.post {
                transcriptScrollView?.fullScroll(View.FOCUS_DOWN)
            }
        }
    }

    private fun openClipboardDeck() {
        runCatching {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val clipText = cm?.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()?.trim()
            if (!clipText.isNullOrBlank()) {
                val vault = VoiceFlowApp.instance.clipboardVault
                if (vault.clips.value.none { it.text == clipText }) {
                    vault.saveClip(clipText, pinned = false, source = "System")
                }
            }
        }
        currentDeck = DeckMode.CLIPBOARD
        renderDeck()
    }

    private fun buildClipboardDeckView(): View {
        val vault = VoiceFlowApp.instance.clipboardVault
        val clips = vault.clips.value
        val pinnedCount = clips.count { it.pinned }

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
            background = GradientDrawable().apply {
                cornerRadius = dp(16f).toFloat()
                setColor(Color.parseColor("#101522"))
            }
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(210f)
            )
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
                text = "Clipboard · ${clips.size} clips ($pinnedCount pinned)"
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTypeface(Typeface.SANS_SERIF, Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
        )
        val selText = currentInputConnection?.getSelectedText(0)?.toString()?.trim().orEmpty()
        if (selText.isNotEmpty() && !isPasswordField()) {
            header.addView(
                makeTinyTagBtn("Pin Sel", Color.parseColor("#FDE047")) {
                    vault.saveClip(selText, pinned = true, source = "Selection")
                    renderDeck()
                }
            )
            header.addView(View(this), LinearLayout.LayoutParams(dp(5f), 1))
        }
        if (clips.any { !it.pinned }) {
            header.addView(
                makeTinyTagBtn("Clear", Color.parseColor("#F87171")) {
                    vault.clearUnpinned()
                    renderDeck()
                }
            )
            header.addView(View(this), LinearLayout.LayoutParams(dp(5f), 1))
        }
        header.addView(
            makeTinyTagBtn("Back", Color.parseColor("#60A5FA")) {
                currentDeck = DeckMode.VOICE
                renderDeck()
            }
        )
        box.addView(header)

        if (clips.isEmpty()) {
            box.addView(
                TextView(this).apply {
                    text = "No saved clips yet.\nCopy text or highlight text in any app → VoiceFlow → Pin Clip to save it here."
                    setTextColor(Color.parseColor("#94A3B8"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    setPadding(dp(4f), dp(22f), dp(4f), dp(22f))
                }
            )
        } else {
            val scroll = ScrollView(this).apply {
                isVerticalScrollBarEnabled = true
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    0,
                    1f
                )
            }
            val listCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
            }
            clips.forEach { clip ->
                listCol.addView(buildClipItemCard(clip))
            }
            scroll.addView(listCol)
            box.addView(scroll)
        }
        return box
    }

    private fun buildClipItemCard(clip: ClipboardClip): View {
        val vault = VoiceFlowApp.instance.clipboardVault
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10f), dp(8f), dp(10f), dp(8f))
            background = GradientDrawable().apply {
                cornerRadius = dp(10f).toFloat()
                setColor(if (clip.pinned) Color.argb(65, 251, 188, 5) else Color.parseColor("#182032"))
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6f) }
            setOnClickListener {
                currentInputConnection?.commitText(clip.text, 1)
                DictationBus.showFeedback("Inserted", isError = false, durationMs = 800L)
            }
        }
        card.addView(
            TextView(this).apply {
                text = clip.text
                setTextColor(Color.parseColor("#F8FAFC"))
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
                setTextColor(if (clip.pinned) Color.parseColor("#FDE047") else Color.parseColor("#94A3B8"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
        )
        row.addView(
            makeTinyTagBtn("Paste", Color.parseColor("#4ADE80")) {
                currentInputConnection?.commitText(clip.text, 1)
            }
        )
        row.addView(View(this), LinearLayout.LayoutParams(dp(5f), 1))
        row.addView(
            makeTinyTagBtn(if (clip.pinned) "Unpin" else "Pin", Color.parseColor("#FDE047")) {
                vault.togglePin(clip.id)
                renderDeck()
            }
        )
        row.addView(View(this), LinearLayout.LayoutParams(dp(5f), 1))
        row.addView(
            makeTinyTagBtn("✕", Color.parseColor("#F87171")) {
                vault.delete(clip.id)
                renderDeck()
            }
        )
        card.addView(row)
        return card
    }

    private fun buildSummaryDeckView(): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
            background = GradientDrawable().apply {
                cornerRadius = dp(16f).toFloat()
                setColor(Color.parseColor("#101522"))
            }
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(185f)
            )
        }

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
                setTextColor(Color.parseColor("#FBBC05"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTypeface(Typeface.SANS_SERIF, Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
        )
        header.addView(
            makeTinyTagBtn("Back", Color.parseColor("#CBD5E1")) {
                currentDeck = DeckMode.VOICE
                renderDeck()
            }
        )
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
                setTextColor(Color.parseColor("#CBD5E1"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setPadding(dp(10f), 0, 0, 0)
            })
            box.addView(loadRow)
        } else {
            val scroll = ScrollView(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    0,
                    1f
                )
            }
            scroll.addView(
                TextView(this).apply {
                    text = summaryBody
                    setTextColor(if (summaryIsError) Color.parseColor("#FCA5A5") else Color.parseColor("#F1F5F9"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    setLineSpacing(dp(2f).toFloat(), 1.12f)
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
                btnRow.addView(makeTinyTagBtn("Copy", Color.parseColor("#60A5FA")) {
                    copyToSystemClipboard(summaryBody)
                    VoiceFlowApp.instance.clipboardVault.saveClip(summaryBody, pinned = false, source = "Summary")
                    currentDeck = DeckMode.VOICE
                    renderDeck()
                })
                btnRow.addView(View(this), LinearLayout.LayoutParams(dp(6f), 1))
                btnRow.addView(makeTinyTagBtn("Pin Clip", Color.parseColor("#FDE047")) {
                    copyToSystemClipboard(summaryBody)
                    VoiceFlowApp.instance.clipboardVault.saveClip(summaryBody, pinned = true, source = "Summary")
                    currentDeck = DeckMode.VOICE
                    renderDeck()
                })
                btnRow.addView(View(this), LinearLayout.LayoutParams(dp(6f), 1))
                btnRow.addView(makeTinyTagBtn("Insert", Color.parseColor("#4ADE80")) {
                    currentInputConnection?.commitText(summaryBody, 1)
                    currentDeck = DeckMode.VOICE
                    renderDeck()
                })
                box.addView(btnRow)
            }
        }
        return box
    }

    // -------------------------------------------------------------------------
    // Dictation / Rewrite / Summarize via InputConnection
    // -------------------------------------------------------------------------

    private fun triggerToneAction(style: RefinementStyle) {
        if (isPasswordField()) {
            DictationBus.showFeedback("Disabled on password fields", isError = true)
            return
        }
        if (currentDeck != DeckMode.VOICE) {
            currentDeck = DeckMode.VOICE
            renderDeck()
        }
        if (DictationBus.isSessionActive()) {
            DictationForegroundService.stopAndInsert(this, overrideStyle = style)
            return
        }
        val existing = readSelectedOrAllFieldText()
        if (existing.isNotBlank()) {
            lastUndoText = readAllFieldText()
            undoButtonView?.visibility = View.VISIBLE
            DictationForegroundService.rewriteExisting(this, existing, style)
        } else {
            lastTranscriptText = ""
            updateTranscriptView("")
            DictationForegroundService.startDictation(this, style)
        }
    }

    private fun triggerSummarizeFromBox() {
        if (isPasswordField()) {
            DictationBus.showFeedback("Disabled on password fields", isError = true)
            return
        }
        val text = readSelectedOrAllFieldText()
        if (text.isBlank()) {
            DictationBus.showFeedback("Type or select text to summarize", isError = true)
            return
        }
        DictationForegroundService.summarizeText(this, text, "Draft")
    }

    private fun handleImeBoxCommand(cmd: LiveBoxCommand) {
        val ic = currentInputConnection ?: return
        if (isPasswordField()) return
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
                    val selected = ic.getSelectedText(0)?.toString()
                    if (!selected.isNullOrEmpty()) {
                        ic.commitText(cmd.text, 1)
                    } else {
                        val allText = readAllFieldText()
                        if (lastUndoText == null && allText.isNotBlank()) {
                            lastUndoText = allText
                        }
                        ic.beginBatchEdit()
                        ic.finishComposingText()
                        ic.performContextMenuAction(android.R.id.selectAll)
                        ic.commitText(cmd.text, 1)
                        ic.endBatchEdit()
                    }
                    undoButtonView?.visibility = if (lastUndoText != null) View.VISIBLE else View.GONE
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

    private fun updateStatusBanner(state: DictationState) {
        val tv = statusTextView ?: return
        when (state) {
            is DictationState.Idle -> {
                tv.text = defaultReadyLabel()
                tv.setTextColor(Color.parseColor("#94A3B8"))
            }
            is DictationState.Connecting -> {
                tv.text = "Connecting..."
                tv.setTextColor(Color.parseColor("#60A5FA"))
            }
            is DictationState.Listening -> {
                tv.text = "Listening..."
                tv.setTextColor(Color.parseColor("#4ADE80"))
            }
            is DictationState.Processing -> {
                tv.text = state.statusLabel
                tv.setTextColor(Color.parseColor("#FBBC05"))
            }
            is DictationState.Feedback -> {
                tv.text = state.message
                tv.setTextColor(if (state.isError) Color.parseColor("#F87171") else Color.parseColor("#4ADE80"))
            }
        }
    }

    private fun defaultReadyLabel(): String {
        val model = VoiceFlowApp.instance.settings.current.activeVoiceModelId
        return if (model.isBlank()) "Tap mic to dictate" else "Tap mic · $model"
    }

    private fun makeShadowGlarePill(text: String, colors: IntArray, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            this.text = text
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(Typeface.SANS_SERIF, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(13f), dp(8f), dp(13f), dp(8f))
            elevation = dp(8f).toFloat()
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                colors
            ).apply {
                cornerRadius = dp(18f).toFloat()
            }
            setOnClickListener { onClick() }
        }
    }

    private fun makeUtilityPill(label: String, tint: Int, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            setTextColor(tint)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTypeface(Typeface.SANS_SERIF, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(12f), dp(8f), dp(12f), dp(8f))
            background = GradientDrawable().apply {
                cornerRadius = dp(13f).toFloat()
                setColor(Color.parseColor("#141926"))
            }
            setOnClickListener { onClick() }
        }
    }

    private fun makeTinyTagBtn(label: String, tint: Int, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            setTextColor(tint)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            setTypeface(Typeface.SANS_SERIF, Typeface.BOLD)
            setPadding(dp(8f), dp(4f), dp(8f), dp(4f))
            background = GradientDrawable().apply {
                cornerRadius = dp(8f).toFloat()
                setColor(Color.argb(42, Color.red(tint), Color.green(tint), Color.blue(tint)))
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
}
