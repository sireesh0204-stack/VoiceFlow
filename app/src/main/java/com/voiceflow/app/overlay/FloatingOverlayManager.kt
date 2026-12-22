package com.voiceflow.app.overlay

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowManager
import com.voiceflow.app.data.OrbitExistingTextBehavior
import com.voiceflow.app.data.RefinementStyle
import com.voiceflow.app.data.VoiceFlowSettings
import com.voiceflow.app.service.DictationBus
import com.voiceflow.app.service.DictationState
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Manages the focus-preserving floating Gemini orb (`TYPE_ACCESSIBILITY_OVERLAY` when hosted
 * by VoiceFlowAccessibilityService so the orb, 5 orbiting buttons, and bottom × kill circle
 * render cleanly ABOVE the soft keyboard on Android 10-15):
 * - Always compact & draggable (both idle AND while actively listening).
 * - Short tap -> start/stop live in-box dictation.
 * - Stationary Long-Hold (300ms) -> blooms 5 icon-only Google-color orbiting buttons both when
 *   idle AND while actively listening (slide to apply tone live without deleting spoken text).
 * - Drag to bottom × kill target -> cancels dictation & closes orb across all apps.
 */
class FloatingOverlayManager(
    private val context: Context,
    private val settings: VoiceFlowSettings,
    private val onTapStartDictation: (RefinementStyle) -> Unit,
    private val onTapStopDictation: (RefinementStyle?) -> Unit,
    private val onTapCancelDictation: () -> Unit,
    private val onOrbitStyleSelected: (RefinementStyle) -> Unit,
    private val onDoubleTapUndo: () -> Unit,
    private val onKillFloatingButton: () -> Unit,
    private val hasExistingFieldText: () -> Boolean,
    private val onOrbitOrDragStarted: () -> Unit = {}
) {

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    private var overlayView: RadialOrbitView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var isAttached = false

    private var dismissView: DismissTargetView? = null
    private var isDismissAttached = false
    private var dismissCenterScreenX = 0f
    private var dismissCenterScreenY = 0f
    private var isHoveringDismissZone = false

    private var lastImeTopPx: Int? = null
    private var currentMicScreenX: Float = 0f
    private var currentMicScreenY: Float = 0f
    private var currentOrbitSatellitesScreen: List<OrbitSatelliteLayout> = emptyList()
    private var isOrbitPinnedOpen = false
    private var currentDictationState: DictationState = DictationState.Idle
    private var lastAppliedX = Int.MIN_VALUE
    private var lastAppliedY = Int.MIN_VALUE
    private var lastAppliedW = Int.MIN_VALUE
    private var lastAppliedH = Int.MIN_VALUE

    // VSYNC-coalesced drag & 120Hz critically-damped spring motion (eliminates jagged IME jumps!)
    private var pendingDragX = 0
    private var pendingDragY = 0
    private var dragFramePending = false
    private val snapSpringX = SpringValue(initial = 0f, stiffness = 390f, dampingRatio = 0.78f)
    private val anchorSpringY = SpringValue(initial = 0f, stiffness = 220f, dampingRatio = 0.96f)
    private var motionLoopRunning = false
    private var lastMotionFrameNanos = 0L
    private var pendingImeAnchorRunnable: Runnable? = null
    private var pendingImeTopPx: Int? = null

    private val dragFrameCallback = Choreographer.FrameCallback {
        dragFramePending = false
        val view = overlayView ?: return@FrameCallback
        val params = layoutParams ?: return@FrameCallback
        if (!isAttached || !isDragging) return@FrameCallback
        params.x = pendingDragX
        params.y = pendingDragY
        currentMicScreenX = params.x + params.width / 2f
        currentMicScreenY = params.y + params.height / 2f
        updateLayoutIfChanged(view, params)
    }

    private val motionFrameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            val view = overlayView
            val params = layoutParams
            if (!motionLoopRunning || !isAttached || view == null || params == null ||
                view.displayMode != RadialOrbitView.DisplayMode.COMPACT_ORB
            ) {
                motionLoopRunning = false
                lastMotionFrameNanos = 0L
                return
            }
            val dt = if (lastMotionFrameNanos == 0L) {
                0.008333f
            } else {
                ((frameTimeNanos - lastMotionFrameNanos) / 1_000_000_000f).coerceIn(0.002f, 0.04f)
            }
            lastMotionFrameNanos = frameTimeNanos

            params.x = snapSpringX.step(dt).roundToInt()
            params.y = anchorSpringY.step(dt).roundToInt()
            currentMicScreenX = params.x + params.width / 2f
            currentMicScreenY = params.y + params.height / 2f
            updateLayoutIfChanged(view, params)

            if (!snapSpringX.isSettled || !anchorSpringY.isSettled) {
                Choreographer.getInstance().postFrameCallback(this)
            } else {
                motionLoopRunning = false
                lastMotionFrameNanos = 0L
            }
        }
    }

    // Touch gesture state
    private var downRawX = 0f
    private var downRawY = 0f
    private var startWindowX = 0
    private var startWindowY = 0
    private var isDragging = false
    private var orbitTriggeredDuringGesture = false
    private var lastHoveredStyle: RefinementStyle? = null
    private var pendingSingleTapRunnable: Runnable? = null

    private val longPressRunnable = Runnable {
        if (isDragging) return@Runnable
        cancelPendingSingleTap()
        when (currentDictationState) {
            is DictationState.Idle,
            is DictationState.Connecting,
            is DictationState.Listening -> {
                orbitTriggeredDuringGesture = true
                onOrbitOrDragStarted()
                openOrbitMenu()
            }
            else -> Unit
        }
    }

    val isOrbitOpen: Boolean
        get() = overlayView?.displayMode == RadialOrbitView.DisplayMode.ORBIT_MENU

    val isUserDragging: Boolean
        get() = isDragging

    val currentOrbCenterY: Float
        get() = if (currentMicScreenY > 0f) currentMicScreenY else context.resources.displayMetrics.heightPixels * 0.5f

    val isOrbOnRightSide: Boolean
        get() = settings.current.bubbleRightSide

    fun setTapSummarizesMode(enabled: Boolean) {
        overlayView?.tapSummarizesMode = enabled
    }

    private fun cancelMotionLoop() {
        motionLoopRunning = false
        lastMotionFrameNanos = 0L
        Choreographer.getInstance().removeFrameCallback(motionFrameCallback)
    }

    private fun startMotionLoop() {
        if (!motionLoopRunning && isAttached) {
            motionLoopRunning = true
            lastMotionFrameNanos = 0L
            Choreographer.getInstance().postFrameCallback(motionFrameCallback)
        }
    }

    private fun cancelPendingImeAnchor() {
        pendingImeAnchorRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingImeAnchorRunnable = null
    }

    private fun cancelDragFrame() {
        dragFramePending = false
        Choreographer.getInstance().removeFrameCallback(dragFrameCallback)
    }

    private fun canShowOverlay(): Boolean = context is AccessibilityService

    private fun overlayWindowType(): Int = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY

    fun showOrUpdate(anchorImeTopPx: Int?) {
        if (!canShowOverlay()) return
        lastImeTopPx = anchorImeTopPx

        val view = overlayView ?: createOverlayView().also { overlayView = it }
        val params = layoutParams ?: createBaseLayoutParams().also { layoutParams = it }

        if (!isAttached) {
            cancelPendingImeAnchor()
            view.setMode(RadialOrbitView.DisplayMode.COMPACT_ORB)
            view.updateDictationState(currentDictationState)
            val (targetX, targetY) = computeCompactOrbTarget(view, params, anchorImeTopPx)
            params.x = targetX
            params.y = targetY
            snapSpringX.snapTo(targetX.toFloat())
            anchorSpringY.snapTo(targetY.toFloat())
            currentMicScreenX = targetX + params.width / 2f
            currentMicScreenY = targetY + params.height / 2f
            runCatching {
                windowManager.addView(view, params)
                isAttached = true
                recordLayout(params)
            }
        } else if (view.displayMode == RadialOrbitView.DisplayMode.COMPACT_ORB && !isDragging) {
            val (targetX, targetY) = computeCompactOrbTarget(view, params, anchorImeTopPx)
            val currentTargetX = if (motionLoopRunning) snapSpringX.target.roundToInt() else params.x
            val currentTargetY = if (motionLoopRunning) anchorSpringY.target.roundToInt() else params.y
            if (targetX == currentTargetX && targetY == currentTargetY) {
                cancelPendingImeAnchor()
                return
            }

            pendingImeTopPx = anchorImeTopPx
            cancelPendingImeAnchor()
            val runnable = Runnable {
                pendingImeAnchorRunnable = null
                val v = overlayView ?: return@Runnable
                val p = layoutParams ?: return@Runnable
                if (!isAttached || v.displayMode != RadialOrbitView.DisplayMode.COMPACT_ORB || isDragging) {
                    return@Runnable
                }
                val (finalX, finalY) = computeCompactOrbTarget(v, p, pendingImeTopPx)
                snapSpringX.snapTo(p.x.toFloat())
                anchorSpringY.snapTo(p.y.toFloat())
                snapSpringX.target = finalX.toFloat()
                anchorSpringY.target = finalY.toFloat()
                if (!snapSpringX.isSettled || !anchorSpringY.isSettled) {
                    startMotionLoop()
                }
            }
            pendingImeAnchorRunnable = runnable
            mainHandler.postDelayed(runnable, IME_SETTLE_DEBOUNCE_MS)
        }
    }

    fun hide() {
        mainHandler.removeCallbacks(longPressRunnable)
        cancelPendingSingleTap()
        cancelPendingImeAnchor()
        cancelMotionLoop()
        cancelDragFrame()
        hideDismissTarget()
        isOrbitPinnedOpen = false
        val view = overlayView
        if (isAttached && view != null) {
            runCatching { windowManager.removeView(view) }
            isAttached = false
            lastAppliedX = Int.MIN_VALUE
        }
    }

    fun onDictationStateChanged(state: DictationState) {
        currentDictationState = state
        val view = overlayView ?: return
        if (!isAttached) return

        view.updateDictationState(state)
        // Keep orbit open while listening so user can switch tone live mid-speech!
        // Only auto-collapse if session moved to Processing or Feedback.
        if ((state is DictationState.Processing || state is DictationState.Feedback) &&
            view.displayMode == RadialOrbitView.DisplayMode.ORBIT_MENU
        ) {
            closeOrbitMenu()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createOverlayView(): RadialOrbitView {
        val view = RadialOrbitView(context)
        view.setOnTouchListener { v, event ->
            handleTouch(v as RadialOrbitView, event)
        }
        return view
    }

    private fun createBaseLayoutParams(): WindowManager.LayoutParams {
        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType(),
            // NOTE: FLAG_WATCH_OUTSIDE_TOUCH is intentionally OFF in COMPACT_ORB mode so
            // everyday taps in other apps never spam cross-process MotionEvents into VoiceFlow!
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            preferredRefreshRate = bestDisplayRefreshRate()
        }
    }

    private fun bestDisplayRefreshRate(): Float {
        return runCatching {
            val dm = context.getSystemService(Context.DISPLAY_SERVICE) as android.hardware.display.DisplayManager
            val display = dm.getDisplay(android.view.Display.DEFAULT_DISPLAY)
            display?.supportedModes?.maxOfOrNull { it.refreshRate } ?: 120f
        }.getOrDefault(120f)
    }

    private fun screenDimensions(): Pair<Int, Int> {
        val metrics = context.resources.displayMetrics
        return metrics.widthPixels to metrics.heightPixels
    }

    private fun statusBarHeightPx(): Int {
        val id = context.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) context.resources.getDimensionPixelSize(id) else (28 * context.resources.displayMetrics.density).roundToInt()
    }

    private fun computeCompactOrbTarget(
        view: RadialOrbitView,
        params: WindowManager.LayoutParams,
        imeTopPx: Int?
    ): Pair<Int, Int> {
        val (screenW, screenH) = screenDimensions()
        // Generous 3D shadow & 4s/4s breathing-aura headroom so the halo NEVER clips at window bounds
        val widthPx = view.dp(118f).roundToInt()
        val heightPx = view.dp(96f).roundToInt()
        val cfg = settings.current

        val restingFraction = if (cfg.bubbleRestingYFraction in
            OverlayAnchorCalculator.MIN_RESTING_Y_FRACTION..OverlayAnchorCalculator.MAX_RESTING_Y_FRACTION
        ) {
            cfg.bubbleRestingYFraction
        } else {
            OverlayAnchorCalculator.DEFAULT_RESTING_Y_FRACTION
        }

        val x = if (cfg.bubbleRightSide) screenW - widthPx else 0
        val y = OverlayAnchorCalculator.computeTargetY(
            restingCenterYFraction = restingFraction,
            heightPx = heightPx,
            statusBarHeightPx = statusBarHeightPx(),
            screenHeightPx = screenH,
            imeTopPx = imeTopPx,
            clearanceAboveImePx = view.dp(14f).roundToInt()
        )

        params.width = widthPx
        params.height = heightPx
        return x to y
    }

    private fun positionCompactOrb(view: RadialOrbitView, params: WindowManager.LayoutParams, imeTopPx: Int?) {
        val (x, y) = computeCompactOrbTarget(view, params, imeTopPx)
        params.x = x
        params.y = y
        snapSpringX.snapTo(x.toFloat())
        anchorSpringY.snapTo(y.toFloat())
        currentMicScreenX = x + params.width / 2f
        currentMicScreenY = y + params.height / 2f
    }

    private fun openOrbitMenu() {
        val view = overlayView ?: return
        val params = layoutParams ?: return
        if (!isAttached) return

        val (screenW, screenH) = screenDimensions()
        val topSafe = statusBarHeightPx() + view.dp(48f)
        val edgeMargin = view.dp(14f)

        val satellitesScreen = OrbitLayoutCalculator.computeSatellites(
            micCenterX = currentMicScreenX,
            micCenterY = currentMicScreenY,
            screenWidth = screenW.toFloat(),
            screenHeight = screenH.toFloat(),
            orbitRadiusPx = view.orbitRadiusPx,
            satelliteRadiusPx = view.satelliteRadiusPx,
            edgeMarginPx = edgeMargin,
            topSafePx = topSafe
        )
        currentOrbitSatellitesScreen = satellitesScreen

        val pad = view.satelliteRadiusPx * 1.65f + view.dp(12f)
        val bannerTopSpace = view.dp(46f)
        var minX = currentMicScreenX - view.pillHalfWidthPx - view.dp(18f)
        var maxX = currentMicScreenX + view.pillHalfWidthPx + view.dp(18f)
        var minY = currentMicScreenY - view.pillHalfHeightPx - view.dp(18f)
        var maxY = currentMicScreenY + view.pillHalfHeightPx + view.dp(18f)

        for (sat in satellitesScreen) {
            minX = minOf(minX, sat.centerX - pad)
            maxX = maxOf(maxX, sat.centerX + pad)
            minY = minOf(minY, sat.centerY - pad)
            maxY = maxOf(maxY, sat.centerY + pad)
        }
        minY -= bannerTopSpace

        val minBannerWidth = view.dp(236f)
        if (maxX - minX < minBannerWidth) {
            val extra = (minBannerWidth - (maxX - minX)) / 2f
            minX -= extra
            maxX += extra
        }

        val winLeft = minX.roundToInt().coerceAtLeast(0)
        val winTop = minY.roundToInt().coerceAtLeast(statusBarHeightPx())
        val winRight = maxX.roundToInt().coerceAtMost(screenW)
        val winBottom = maxY.roundToInt().coerceAtMost(screenH)

        params.x = winLeft
        params.y = winTop
        params.width = (winRight - winLeft).coerceAtLeast(view.dp(120f).roundToInt())
        params.height = (winBottom - winTop).coerceAtLeast(view.dp(120f).roundToInt())
        // Enable outside-touch watch ONLY while the 5-orbit menu is open
        params.flags = params.flags or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH

        view.localMicCenterX = currentMicScreenX - winLeft
        view.localMicCenterY = currentMicScreenY - winTop
        view.localSatellites = satellitesScreen.map { sat ->
            sat.copy(centerX = sat.centerX - winLeft, centerY = sat.centerY - winTop)
        }
        view.existingTextAvailable = hasExistingFieldText()
        view.smartRewriteExistingEnabled =
            settings.current.orbitExistingTextBehavior == OrbitExistingTextBehavior.REWRITE_EXISTING_OR_DICTATE

        lastHoveredStyle = null
        view.hoveredStyle = null
        view.setMode(RadialOrbitView.DisplayMode.ORBIT_MENU)
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        recordLayout(params)
        runCatching { windowManager.updateViewLayout(view, params) }
    }

    private fun closeOrbitMenu() {
        val view = overlayView ?: return
        val params = layoutParams ?: return
        isOrbitPinnedOpen = false
        lastHoveredStyle = null
        view.hoveredStyle = null
        view.updateFingerPosition(null, null)
        if (view.displayMode == RadialOrbitView.DisplayMode.ORBIT_MENU) {
            params.flags = params.flags and WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH.inv()
            view.setMode(RadialOrbitView.DisplayMode.COMPACT_ORB)
            positionCompactOrb(view, params, lastImeTopPx)
            recordLayout(params)
            runCatching { windowManager.updateViewLayout(view, params) }
        }
    }

    private fun handleTouch(view: RadialOrbitView, event: MotionEvent): Boolean {
        val params = layoutParams ?: return false

        when (view.displayMode) {
            RadialOrbitView.DisplayMode.ORBIT_MENU -> {
                when (event.action) {
                    MotionEvent.ACTION_OUTSIDE -> {
                        closeOrbitMenu()
                        return true
                    }
                    MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                        view.updateFingerPosition(event.rawX - params.x, event.rawY - params.y)
                        val hit = hitTestOrbit(view, event.rawX, event.rawY)
                        updateHover(view, hit)
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        view.updateFingerPosition(null, null)
                        val hit = hitTestOrbit(view, event.rawX, event.rawY)
                        orbitTriggeredDuringGesture = false
                        closeOrbitMenu()
                        if (hit != null) {
                            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                            val isLive = currentDictationState is DictationState.Connecting ||
                                currentDictationState is DictationState.Listening
                            if (isLive) {
                                // Immediately stop live dictation and apply the chosen tone to what was spoken!
                                onTapStopDictation(hit)
                            } else {
                                onOrbitStyleSelected(hit)
                            }
                        }
                        return true
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        orbitTriggeredDuringGesture = false
                        closeOrbitMenu()
                        return true
                    }
                }
                return true
            }

            RadialOrbitView.DisplayMode.COMPACT_ORB -> {
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        cancelPendingImeAnchor()
                        cancelMotionLoop()
                        downRawX = event.rawX
                        downRawY = event.rawY
                        startWindowX = params.x
                        startWindowY = params.y
                        isDragging = false
                        orbitTriggeredDuringGesture = false

                        val canOpenOrbit = currentDictationState is DictationState.Idle ||
                            currentDictationState is DictationState.Connecting ||
                            currentDictationState is DictationState.Listening

                        view.setPressedFeedback(
                            pressed = true,
                            longHoldMs = LONG_PRESS_ORBIT_MS,
                            showChargeRing = canOpenOrbit
                        )
                        mainHandler.removeCallbacks(longPressRunnable)
                        if (canOpenOrbit) {
                            mainHandler.postDelayed(longPressRunnable, LONG_PRESS_ORBIT_MS)
                        }
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.rawX - downRawX
                        val dy = event.rawY - downRawY
                        if (!isDragging && hypot(dx.toDouble(), dy.toDouble()) > touchSlop) {
                            isDragging = true
                            cancelPendingSingleTap()
                            view.cancelHoldCharge()
                            mainHandler.removeCallbacks(longPressRunnable)
                            showDismissTarget(view)
                        }
                        if (isDragging) {
                            val (screenW, screenH) = screenDimensions()
                            val rawNextX = (startWindowX + dx.roundToInt()).coerceIn(0, screenW - params.width)
                            val rawNextY = (startWindowY + dy.roundToInt()).coerceIn(statusBarHeightPx(), screenH - params.height)
                            val rawCenterX = rawNextX + params.width / 2f
                            val rawCenterY = rawNextY + params.height / 2f

                            val distToKill = hypot(
                                (rawCenterX - dismissCenterScreenX).toDouble(),
                                (rawCenterY - dismissCenterScreenY).toDouble()
                            ).toFloat()
                            val inKillZone = isDismissAttached && distToKill <= view.dp(68f)

                            if (inKillZone != isHoveringDismissZone) {
                                isHoveringDismissZone = inKillZone
                                dismissView?.setKillHovered(inKillZone)
                                if (inKillZone) {
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                }
                            }

                            // Gentle magnetic pull toward the bottom × kill circle when inside its zone
                            if (inKillZone) {
                                val pullX = (rawCenterX * 0.35f + dismissCenterScreenX * 0.65f) - params.width / 2f
                                val pullY = (rawCenterY * 0.35f + dismissCenterScreenY * 0.65f) - params.height / 2f
                                pendingDragX = pullX.roundToInt()
                                pendingDragY = pullY.roundToInt()
                            } else {
                                pendingDragX = rawNextX
                                pendingDragY = rawNextY
                            }
                            if (!dragFramePending) {
                                dragFramePending = true
                                Choreographer.getInstance().postFrameCallback(dragFrameCallback)
                            }
                        }
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        mainHandler.removeCallbacks(longPressRunnable)
                        cancelDragFrame()
                        view.setPressedFeedback(pressed = false)
                        val droppedOnKill = isDragging && isHoveringDismissZone
                        hideDismissTarget()
                        if (droppedOnKill) {
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            onKillFloatingButton()
                            hide()
                            onTapCancelDictation()
                        } else if (isDragging) {
                            params.x = pendingDragX
                            params.y = pendingDragY
                            snapToHorizontalEdgeAndSave(view, params)
                        } else {
                            handleShortTap(view)
                        }
                        isDragging = false
                        return true
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        mainHandler.removeCallbacks(longPressRunnable)
                        cancelPendingSingleTap()
                        cancelDragFrame()
                        view.setPressedFeedback(pressed = false)
                        hideDismissTarget()
                        isDragging = false
                        return true
                    }
                }
                return true
            }
        }
    }

    private fun handleShortTap(view: RadialOrbitView) {
        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        when (currentDictationState) {
            is DictationState.Idle,
            is DictationState.Feedback -> {
                if (DictationBus.isUndoWindowActive()) {
                    if (pendingSingleTapRunnable != null) {
                        // Second tap within 220ms inside the 6-second post-rewrite window -> Undo!
                        cancelPendingSingleTap()
                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        onDoubleTapUndo()
                        return
                    }
                    val stateAtTap = currentDictationState
                    val singleTapAction = Runnable {
                        pendingSingleTapRunnable = null
                        if (stateAtTap is DictationState.Feedback) {
                            DictationBus.dismissFeedbackNow()
                        } else if (currentDictationState is DictationState.Idle) {
                            onTapStartDictation(RefinementStyle.NONE)
                        }
                    }
                    pendingSingleTapRunnable = singleTapAction
                    mainHandler.postDelayed(singleTapAction, DOUBLE_TAP_WINDOW_MS)
                } else {
                    // Outside the 6-second post-rewrite undo window -> immediate 0ms response
                    if (currentDictationState is DictationState.Feedback) {
                        DictationBus.dismissFeedbackNow()
                    } else {
                        onTapStartDictation(RefinementStyle.NONE)
                    }
                }
            }
            is DictationState.Connecting,
            is DictationState.Listening -> {
                cancelPendingSingleTap()
                onTapStopDictation(null)
            }
            is DictationState.Processing -> Unit
        }
    }

    private fun cancelPendingSingleTap() {
        pendingSingleTapRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingSingleTapRunnable = null
    }

    private fun hitTestOrbit(view: RadialOrbitView, rawX: Float, rawY: Float): RefinementStyle? {
        return OrbitLayoutCalculator.hitTestSatellite(
            rawX = rawX,
            rawY = rawY,
            micCenterX = currentMicScreenX,
            micCenterY = currentMicScreenY,
            centerDeadZonePx = view.micRadiusPx * 1.1f,
            satellites = currentOrbitSatellitesScreen,
            hitRadiusPx = view.satelliteRadiusPx * 1.7f
        )
    }

    private fun updateHover(view: RadialOrbitView, hit: RefinementStyle?) {
        if (hit != lastHoveredStyle) {
            lastHoveredStyle = hit
            view.hoveredStyle = hit
            if (hit != null) {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            }
        }
    }

    private fun snapToHorizontalEdgeAndSave(view: RadialOrbitView, params: WindowManager.LayoutParams) {
        val (screenW, screenH) = screenDimensions()
        val rightSide = (params.x + params.width / 2f) >= screenW / 2f
        val targetX = if (rightSide) screenW - params.width else 0
        val startX = params.x

        val anchorBottom = lastImeTopPx ?: (screenH - view.dp(96f).roundToInt())
        val offsetAboveImePx = (anchorBottom - (params.y + params.height)).coerceAtLeast(0)
        val offsetDp = (offsetAboveImePx / context.resources.displayMetrics.density).roundToInt()
        val restingYFraction = ((params.y + params.height / 2f) / screenH.toFloat())
            .coerceIn(
                OverlayAnchorCalculator.MIN_RESTING_Y_FRACTION,
                OverlayAnchorCalculator.MAX_RESTING_Y_FRACTION
            )
        settings.setBubblePosition(
            rightSide = rightSide,
            verticalOffsetAboveImeDp = offsetDp,
            restingYFraction = restingYFraction
        )

        cancelMotionLoop()
        snapSpringX.snapTo(startX.toFloat())
        snapSpringX.target = targetX.toFloat()
        anchorSpringY.snapTo(params.y.toFloat())
        startMotionLoop()
    }

    private fun showDismissTarget(view: RadialOrbitView) {
        if (isDismissAttached || !canShowOverlay()) return
        val (screenW, screenH) = screenDimensions()
        val winSize = view.dp(116f).roundToInt()
        val bottomMargin = view.dp(24f).roundToInt()

        val targetParams = WindowManager.LayoutParams(
            winSize,
            winSize,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (screenW - winSize) / 2
            y = (screenH - winSize - bottomMargin).coerceAtLeast(statusBarHeightPx())
            preferredRefreshRate = bestDisplayRefreshRate()
        }

        dismissCenterScreenX = targetParams.x + winSize / 2f
        dismissCenterScreenY = targetParams.y + winSize / 2f
        isHoveringDismissZone = false

        val dv = dismissView ?: DismissTargetView(context).also { dismissView = it }
        runCatching {
            windowManager.addView(dv, targetParams)
            isDismissAttached = true
            dv.animateIn()
        }
    }

    private fun hideDismissTarget() {
        isHoveringDismissZone = false
        val dv = dismissView
        if (isDismissAttached && dv != null) {
            runCatching { windowManager.removeView(dv) }
            isDismissAttached = false
        }
    }

    private fun recordLayout(params: WindowManager.LayoutParams) {
        lastAppliedX = params.x
        lastAppliedY = params.y
        lastAppliedW = params.width
        lastAppliedH = params.height
    }

    private fun updateLayoutIfChanged(view: RadialOrbitView, params: WindowManager.LayoutParams) {
        if (params.x == lastAppliedX && params.y == lastAppliedY &&
            params.width == lastAppliedW && params.height == lastAppliedH
        ) {
            return
        }
        recordLayout(params)
        runCatching { windowManager.updateViewLayout(view, params) }
    }

    companion object {
        private const val LONG_PRESS_ORBIT_MS = 300L
        private const val DOUBLE_TAP_WINDOW_MS = 220L
        private const val IME_SETTLE_DEBOUNCE_MS = 95L
    }
}
