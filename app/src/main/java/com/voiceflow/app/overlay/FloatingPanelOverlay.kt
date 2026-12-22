package com.voiceflow.app.overlay

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import com.voiceflow.app.data.ClipboardClip
import com.voiceflow.app.data.ClipboardVaultStore
import kotlin.math.roundToInt

/**
 * Manages VoiceFlow's anchored smoked-glass companion overlays over `TYPE_ACCESSIBILITY_OVERLAY`:
 * 1. Compact dark-glare **Copy** & **Summarize** quick-chips beside the orb when text is selected.
 * 2. Scrollable **Summary Panel** (1-line TL;DR + bullet points, Copy, Pin Clip, optional Replace).
 * 3. Scrollable **Clipboard Panel** (system clipboard capture on open + pinned & recent clips,
 *    1-tap Paste/Copy, Save/Pin current selection, Pin/Unpin, Delete, Clear Unpinned).
 */
class FloatingPanelOverlay(
    private val context: Context,
    private val clipboardVault: ClipboardVaultStore,
    private val onCopySelection: () -> Unit,
    private val onSummarizeSelection: () -> Unit,
    private val onInsertTextIntoField: (String, Boolean) -> Unit,
    private val onPanelVisibilityChanged: (Boolean) -> Unit
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val density = context.resources.displayMetrics.density

    private var selectionChipView: View? = null
    private var selectionChipAttached = false

    private var activePanelView: View? = null
    private var activePanelAttached = false
    private var currentPanelKind: PanelKind = PanelKind.NONE

    private var lastAnchorY: Int = 0
    private var lastRightSide: Boolean = true
    private var lastEditableAvailable: Boolean = false
    private var lastSelectedTextForPanel: String = ""

    enum class PanelKind {
        NONE,
        SUMMARY,
        CLIPBOARD
    }

    val isPanelOpen: Boolean
        get() = activePanelAttached && currentPanelKind != PanelKind.NONE

    val isSelectionChipsVisible: Boolean
        get() = selectionChipAttached

    private fun dp(v: Float): Int = (v * density).roundToInt()

    private fun canOverlay(): Boolean = context is AccessibilityService

    // -------------------------------------------------------------------------
    // 1. Selection Quick-Chips (Copy + Summarize beside the orb)
    // -------------------------------------------------------------------------

    fun showSelectionChips(anchorCenterY: Float, orbOnRightSide: Boolean) {
        if (!canOverlay() || isPanelOpen) return
        val screenW = context.resources.displayMetrics.widthPixels
        val screenH = context.resources.displayMetrics.heightPixels

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4f), dp(4f), dp(4f), dp(4f))
        }

        val copyChip = makeGlarePillButton(
            text = "Copy",
            darkStart = Color.parseColor("#070C17"),
            glareMid = Color.parseColor("#1D4ED8"),
            glareEnd = Color.parseColor("#38BDF8"),
            rimColor = Color.argb(185, 96, 165, 250)
        ) {
            hideSelectionChips()
            onCopySelection()
        }

        val summarizeChip = makeGlarePillButton(
            text = "Summarize",
            darkStart = Color.parseColor("#120C04"),
            glareMid = Color.parseColor("#B45309"),
            glareEnd = Color.parseColor("#FBBC05"),
            rimColor = Color.argb(195, 251, 191, 36)
        ) {
            hideSelectionChips()
            onSummarizeSelection()
        }

        val lpSpace = LinearLayout.LayoutParams(dp(6f), 1)
        container.addView(copyChip)
        container.addView(View(context), lpSpace)
        container.addView(summarizeChip)

        container.measure(
            View.MeasureSpec.makeMeasureSpec(screenW, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(screenH, View.MeasureSpec.AT_MOST)
        )
        val chipW = container.measuredWidth
        val chipH = container.measuredHeight

        val orbInset = dp(84f)
        val x = if (orbOnRightSide) {
            (screenW - orbInset - chipW).coerceAtLeast(dp(10f))
        } else {
            orbInset.coerceAtMost(screenW - chipW - dp(10f))
        }
        val y = (anchorCenterY.roundToInt() - chipH / 2)
            .coerceIn(dp(44f), (screenH - chipH - dp(24f)).coerceAtLeast(dp(44f)))

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            this.x = x
            this.y = y
        }

        hideSelectionChips()
        runCatching {
            windowManager.addView(container, params)
            selectionChipView = container
            selectionChipAttached = true
        }
    }

    fun hideSelectionChips() {
        val view = selectionChipView
        if (selectionChipAttached && view != null) {
            runCatching { windowManager.removeView(view) }
        }
        selectionChipView = null
        selectionChipAttached = false
    }

    // -------------------------------------------------------------------------
    // 2. Anchored Floating Summary Panel (Loading / Bullets / Error)
    // -------------------------------------------------------------------------

    fun showSummaryLoading(
        sourceLabel: String,
        anchorCenterY: Float,
        orbOnRightSide: Boolean,
        editableAvailable: Boolean
    ) {
        lastAnchorY = anchorCenterY.roundToInt()
        lastRightSide = orbOnRightSide
        lastEditableAvailable = editableAvailable

        val card = createPanelShell(
            title = "Summary",
            subtitle = sourceLabel,
            accentColor = Color.parseColor("#FBBC05")
        )
        val body = card.second

        val loadingRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4f), dp(14f), dp(4f), dp(14f))
        }
        val spinner = ProgressBar(context).apply {
            isIndeterminate = true
            layoutParams = LinearLayout.LayoutParams(dp(22f), dp(22f))
        }
        val label = TextView(context).apply {
            text = "Generating bullet summary..."
            setTextColor(Color.parseColor("#CBD5E1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(dp(12f), 0, 0, 0)
        }
        loadingRow.addView(spinner)
        loadingRow.addView(label)
        body.addView(loadingRow)

        attachPanel(card.first, PanelKind.SUMMARY, focusable = false)
    }

    fun showSummaryResult(
        summaryText: String,
        sourceLabel: String
    ) {
        val card = createPanelShell(
            title = "Summary",
            subtitle = sourceLabel,
            accentColor = Color.parseColor("#FBBC05")
        )
        val body = card.second

        val lines = summaryText.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val tldrLine = lines.firstOrNull { it.startsWith("TL;DR", ignoreCase = true) }
        val bulletLines = lines.filterNot { it == tldrLine }

        val scroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = true
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        val contentCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(2f), dp(4f), dp(4f))
        }

        if (!tldrLine.isNullOrBlank()) {
            val tldrBox = TextView(context).apply {
                text = tldrLine
                setTextColor(Color.parseColor("#E0F2FE"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTypeface(Typeface.SANS_SERIF, Typeface.BOLD)
                setPadding(dp(10f), dp(8f), dp(10f), dp(8f))
                background = GradientDrawable().apply {
                    cornerRadius = dp(10f).toFloat()
                    setColor(Color.argb(65, 37, 99, 235))
                    setStroke(dp(1f), Color.argb(120, 96, 165, 250))
                }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8f) }
            }
            contentCol.addView(tldrBox)
        }

        val itemsToRender = if (bulletLines.isNotEmpty()) bulletLines else listOf(summaryText.trim())
        itemsToRender.forEach { rawLine ->
            val clean = rawLine.removePrefix("- ").removePrefix("* ").removePrefix("• ").trim()
            if (clean.isNotEmpty()) {
                val bulletTv = TextView(context).apply {
                    text = "•  $clean"
                    setTextColor(Color.parseColor("#F1F5F9"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                    setLineSpacing(dp(2f).toFloat(), 1.1f)
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(6f) }
                }
                contentCol.addView(bulletTv)
            }
        }

        scroll.addView(contentCol)
        val scrollContainer = MaxHeightFrameLayout(context, dp(250f)).apply {
            addView(scroll)
        }
        body.addView(scrollContainer)

        // Bottom Action Row
        val actionScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10f) }
        }
        val actionRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val copyBtn = makeGlarePillButton(
            text = "Copy",
            darkStart = Color.parseColor("#070C17"),
            glareMid = Color.parseColor("#1D4ED8"),
            glareEnd = Color.parseColor("#4285F4"),
            rimColor = Color.argb(180, 96, 165, 250)
        ) {
            copyToSystemClipboard(summaryText)
            clipboardVault.saveClip(summaryText, pinned = false, source = "Summary")
            dismissPanel()
        }
        actionRow.addView(copyBtn)
        actionRow.addView(View(context), LinearLayout.LayoutParams(dp(6f), 1))

        val pinBtn = makeGlarePillButton(
            text = "Pin Clip",
            darkStart = Color.parseColor("#120C04"),
            glareMid = Color.parseColor("#B45309"),
            glareEnd = Color.parseColor("#FBBC05"),
            rimColor = Color.argb(185, 251, 191, 36)
        ) {
            copyToSystemClipboard(summaryText)
            clipboardVault.saveClip(summaryText, pinned = true, source = "Summary")
            dismissPanel()
        }
        actionRow.addView(pinBtn)

        if (lastEditableAvailable) {
            actionRow.addView(View(context), LinearLayout.LayoutParams(dp(6f), 1))
            val replaceBtn = makeGlarePillButton(
                text = "Insert",
                darkStart = Color.parseColor("#050E09"),
                glareMid = Color.parseColor("#15803D"),
                glareEnd = Color.parseColor("#34A853"),
                rimColor = Color.argb(180, 74, 222, 128)
            ) {
                dismissPanel()
                onInsertTextIntoField(summaryText, false)
            }
            actionRow.addView(replaceBtn)
        }

        actionScroll.addView(actionRow)
        body.addView(actionScroll)

        attachPanel(card.first, PanelKind.SUMMARY, focusable = false)
    }

    fun showSummaryError(message: String) {
        val card = createPanelShell(
            title = "Summary",
            subtitle = "Error",
            accentColor = Color.parseColor("#EA4335")
        )
        val body = card.second
        val errTv = TextView(context).apply {
            text = message
            setTextColor(Color.parseColor("#FCA5A5"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setPadding(dp(2f), dp(8f), dp(2f), dp(8f))
        }
        body.addView(errTv)
        attachPanel(card.first, PanelKind.SUMMARY, focusable = false)
    }

    // -------------------------------------------------------------------------
    // 3. Scrollable Floating Clipboard Panel (Pinned + Recent Clips)
    // -------------------------------------------------------------------------

    fun showClipboardPanel(
        anchorCenterY: Float,
        orbOnRightSide: Boolean,
        editableAvailable: Boolean,
        currentSelection: String = ""
    ) {
        lastAnchorY = anchorCenterY.roundToInt()
        lastRightSide = orbOnRightSide
        lastEditableAvailable = editableAvailable
        lastSelectedTextForPanel = currentSelection.trim()

        // Render immediately, then capture latest system clipboard once window has focus (Android 10+)
        renderClipboardPanel()
        mainHandler.postDelayed({
            if (isPanelOpen && currentPanelKind == PanelKind.CLIPBOARD) {
                val sysClip = readSystemClipboardText()
                if (!sysClip.isNullOrBlank()) {
                    val existingTop = clipboardVault.clips.value.firstOrNull { it.text == sysClip.trim() }
                    if (existingTop == null) {
                        clipboardVault.saveClip(sysClip, pinned = false, source = "System")
                        renderClipboardPanel()
                    }
                }
            }
        }, 90L)
    }

    private fun renderClipboardPanel() {
        val clips = clipboardVault.clips.value
        val pinnedCount = clips.count { it.pinned }
        val card = createPanelShell(
            title = "Clipboard",
            subtitle = "${clips.size} clips · $pinnedCount pinned",
            accentColor = Color.parseColor("#EA4335"),
            extraHeaderAction = if (clips.any { !it.pinned }) {
                "Clear" to {
                    clipboardVault.clearUnpinned()
                    renderClipboardPanel()
                }
            } else null
        )
        val body = card.second

        // Quick-Save / Pin current selected text right inside the Clipboard Panel
        if (lastSelectedTextForPanel.isNotEmpty()) {
            val preview = lastSelectedTextForPanel.replace("\n", " ").take(42)
            val saveSelRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10f), dp(7f), dp(8f), dp(7f))
                background = GradientDrawable().apply {
                    cornerRadius = dp(10f).toFloat()
                    setColor(Color.argb(60, 234, 67, 53))
                    setStroke(dp(1f), Color.argb(130, 248, 113, 113))
                }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8f) }
            }
            val selTv = TextView(context).apply {
                text = "Selection: \"$preview\""
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val pinSelBtn = makeCompactActionChip("Pin Selection", Color.parseColor("#FBBC05")) {
                clipboardVault.saveClip(lastSelectedTextForPanel, pinned = true, source = "Selection")
                lastSelectedTextForPanel = ""
                renderClipboardPanel()
            }
            saveSelRow.addView(selTv)
            saveSelRow.addView(View(context), LinearLayout.LayoutParams(dp(6f), 1))
            saveSelRow.addView(pinSelBtn)
            body.addView(saveSelRow)
        }

        if (clips.isEmpty()) {
            val emptyTv = TextView(context).apply {
                text = "No saved clips yet.\nSelect any text and tap Copy, summarize a page, or copy anything to pin it here."
                setTextColor(Color.parseColor("#94A3B8"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setLineSpacing(dp(2f).toFloat(), 1.1f)
                setPadding(dp(4f), dp(12f), dp(4f), dp(12f))
            }
            body.addView(emptyTv)
        } else {
            val scroll = ScrollView(context).apply {
                isVerticalScrollBarEnabled = true
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
            val listCol = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(2f), dp(2f), dp(2f))
            }
            clips.forEach { clip ->
                listCol.addView(createClipRowView(clip))
            }
            scroll.addView(listCol)
            val container = MaxHeightFrameLayout(context, dp(290f)).apply {
                addView(scroll)
            }
            body.addView(container)
        }

        // Make Clipboard Panel briefly focusable so Android 10-17 grants system clipboard read
        attachPanel(card.first, PanelKind.CLIPBOARD, focusable = true)
    }

    private fun createClipRowView(clip: ClipboardClip): View {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10f), dp(8f), dp(10f), dp(8f))
            background = GradientDrawable().apply {
                cornerRadius = dp(10f).toFloat()
                setColor(
                    if (clip.pinned) Color.argb(65, 251, 188, 5)
                    else Color.argb(140, 22, 27, 42)
                )
                setStroke(
                    dp(1f),
                    if (clip.pinned) Color.argb(140, 251, 191, 36)
                    else Color.argb(40, 255, 255, 255)
                )
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(7f) }
            setOnClickListener {
                copyToSystemClipboard(clip.text)
                if (lastEditableAvailable) {
                    dismissPanel()
                    mainHandler.postDelayed({
                        onInsertTextIntoField(clip.text, false)
                    }, 70L)
                } else {
                    dismissPanel()
                }
            }
        }

        val textTv = TextView(context).apply {
            text = clip.text
            setTextColor(Color.parseColor("#F8FAFC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            maxLines = 3
            ellipsize = TextUtils.TruncateAt.END
            setLineSpacing(dp(1.5f).toFloat(), 1.05f)
        }
        row.addView(textTv)

        val metaRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6f) }
        }

        val tagTv = TextView(context).apply {
            text = if (clip.pinned) "★ Pinned · ${clip.source}" else clip.source
            setTextColor(if (clip.pinned) Color.parseColor("#FDE047") else Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        metaRow.addView(tagTv)

        if (lastEditableAvailable) {
            metaRow.addView(
                makeCompactActionChip("Paste", Color.parseColor("#4ADE80")) {
                    copyToSystemClipboard(clip.text)
                    dismissPanel()
                    mainHandler.postDelayed({
                        onInsertTextIntoField(clip.text, false)
                    }, 70L)
                }
            )
            metaRow.addView(View(context), LinearLayout.LayoutParams(dp(5f), 1))
        }

        metaRow.addView(
            makeCompactActionChip(
                label = if (clip.pinned) "Unpin" else "Pin",
                tintColor = if (clip.pinned) Color.parseColor("#FDE047") else Color.parseColor("#CBD5E1")
            ) {
                clipboardVault.togglePin(clip.id)
                renderClipboardPanel()
            }
        )
        metaRow.addView(View(context), LinearLayout.LayoutParams(dp(5f), 1))

        metaRow.addView(
            makeCompactActionChip("Copy", Color.parseColor("#60A5FA")) {
                copyToSystemClipboard(clip.text)
                dismissPanel()
            }
        )
        metaRow.addView(View(context), LinearLayout.LayoutParams(dp(5f), 1))

        metaRow.addView(
            makeCompactActionChip("✕", Color.parseColor("#F87171")) {
                clipboardVault.delete(clip.id)
                renderClipboardPanel()
            }
        )

        row.addView(metaRow)
        return row
    }

    // -------------------------------------------------------------------------
    // Shared Shell & Window Lifecycle
    // -------------------------------------------------------------------------

    fun dismissPanel() {
        val view = activePanelView
        val wasOpen = activePanelAttached
        if (activePanelAttached && view != null) {
            runCatching { windowManager.removeView(view) }
        }
        activePanelView = null
        activePanelAttached = false
        currentPanelKind = PanelKind.NONE
        if (wasOpen) {
            onPanelVisibilityChanged(false)
        }
    }

    fun hideAll() {
        hideSelectionChips()
        dismissPanel()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachPanel(rootView: View, kind: PanelKind, focusable: Boolean) {
        if (!canOverlay()) return
        hideSelectionChips()

        val screenW = context.resources.displayMetrics.widthPixels
        val screenH = context.resources.displayMetrics.heightPixels
        val panelW = (screenW * 0.84f).roundToInt().coerceAtMost(dp(340f))

        rootView.measure(
            View.MeasureSpec.makeMeasureSpec(panelW, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(screenH - dp(90f), View.MeasureSpec.AT_MOST)
        )
        val panelH = rootView.measuredHeight.coerceAtLeast(dp(120f))

        val x = if (lastRightSide) {
            (screenW - panelW - dp(12f)).coerceAtLeast(dp(12f))
        } else {
            dp(12f)
        }
        val y = (lastAnchorY - panelH / 2)
            .coerceIn(dp(48f), (screenH - panelH - dp(36f)).coerceAtLeast(dp(48f)))

        var flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        if (!focusable) {
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        }

        val params = WindowManager.LayoutParams(
            panelW,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            this.x = x
            this.y = y
        }

        rootView.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_OUTSIDE) {
                dismissPanel()
                true
            } else {
                false
            }
        }

        val prev = activePanelView
        if (activePanelAttached && prev != null) {
            runCatching { windowManager.removeView(prev) }
            activePanelAttached = false
        }

        runCatching {
            windowManager.addView(rootView, params)
            activePanelView = rootView
            activePanelAttached = true
            currentPanelKind = kind
            onPanelVisibilityChanged(true)
        }
    }

    private fun createPanelShell(
        title: String,
        subtitle: String,
        accentColor: Int,
        extraHeaderAction: Pair<String, () -> Unit>? = null
    ): Pair<LinearLayout, LinearLayout> {
        val shell = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14f), dp(12f), dp(14f), dp(12f))
            elevation = dp(16f).toFloat()
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(
                    Color.argb(244, 10, 13, 22),
                    Color.argb(244, 15, 19, 32),
                    Color.argb(244, 8, 10, 18)
                )
            ).apply {
                cornerRadius = dp(18f).toFloat()
                setStroke(dp(1.2f), Color.argb(95, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)))
            }
        }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8f) }
        }

        val titleCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleCol.addView(
            TextView(context).apply {
                text = title
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                setTypeface(Typeface.SANS_SERIF, Typeface.BOLD)
            }
        )
        titleCol.addView(
            TextView(context).apply {
                text = subtitle
                setTextColor(accentColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            }
        )
        header.addView(titleCol)

        if (extraHeaderAction != null) {
            header.addView(
                makeCompactActionChip(extraHeaderAction.first, Color.parseColor("#F87171")) {
                    extraHeaderAction.second()
                }
            )
            header.addView(View(context), LinearLayout.LayoutParams(dp(6f), 1))
        }

        val closeBtn = TextView(context).apply {
            text = "✕"
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#CBD5E1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(dp(8f), dp(4f), dp(8f), dp(4f))
            background = GradientDrawable().apply {
                cornerRadius = dp(12f).toFloat()
                setColor(Color.argb(45, 255, 255, 255))
            }
            setOnClickListener { dismissPanel() }
        }
        header.addView(closeBtn)
        shell.addView(header)

        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        shell.addView(body)
        return shell to body
    }

    private fun makeGlarePillButton(
        text: String,
        darkStart: Int,
        glareMid: Int,
        glareEnd: Int,
        rimColor: Int,
        onClick: () -> Unit
    ): TextView {
        return TextView(context).apply {
            this.text = text
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(Typeface.SANS_SERIF, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(12f), dp(7f), dp(12f), dp(7f))
            elevation = dp(6f).toFloat()
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(darkStart, glareMid, glareEnd, darkStart)
            ).apply {
                cornerRadius = dp(18f).toFloat()
                setStroke(dp(1.1f), rimColor)
            }
            setOnClickListener { onClick() }
        }
    }

    private fun makeCompactActionChip(label: String, tintColor: Int, onClick: () -> Unit): TextView {
        return TextView(context).apply {
            text = label
            setTextColor(tintColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            setTypeface(Typeface.SANS_SERIF, Typeface.BOLD)
            setPadding(dp(7f), dp(3f), dp(7f), dp(3f))
            background = GradientDrawable().apply {
                cornerRadius = dp(8f).toFloat()
                setColor(Color.argb(38, Color.red(tintColor), Color.green(tintColor), Color.blue(tintColor)))
                setStroke(dp(0.8f), Color.argb(110, Color.red(tintColor), Color.green(tintColor), Color.blue(tintColor)))
            }
            setOnClickListener { onClick() }
        }
    }

    private fun copyToSystemClipboard(text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        val clip = ClipData.newPlainText("VoiceFlow", text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            clip.description.extras = android.os.PersistableBundle().apply {
                putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        cm.setPrimaryClip(clip)
    }

    private fun readSystemClipboardText(): String? {
        return runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
            val item = cm.primaryClip?.getItemAt(0) ?: return null
            item.coerceToText(context)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    private class MaxHeightFrameLayout(
        context: Context,
        private val maxHeightPx: Int
    ) : android.widget.FrameLayout(context) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val capped = MeasureSpec.makeMeasureSpec(maxHeightPx, MeasureSpec.AT_MOST)
            super.onMeasure(widthMeasureSpec, capped)
        }
    }
}
