package com.voiceflow.app.overlay

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.os.Build
import android.os.SystemClock
import android.util.TypedValue
import android.view.Choreographer
import android.view.View
import com.voiceflow.app.R
import com.voiceflow.app.data.RefinementStyle
import com.voiceflow.app.service.DictationBus
import com.voiceflow.app.service.DictationState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Calm, zero-allocation 120Hz 3D Gemini Blue floating pill & 5-button Google-color radial orbit:
 * - IDLE: Completely still (zero idle GPU loop!). After 10s of idle inactivity, smoothly fades
 *   to a sleek translucent ghost (alpha = 0.34) until touched or activated.
 * - ACTIVE (Connecting / Listening / Processing): Soothing meditative 8-second breath cycle
 *   (4.0s gentle inhale -> 4.0s gentle exhale) smoothly swelling the 3D pill & soft Gemini Blue
 *   glow halo, plus a subtle silky glow brightness lift when speech is detected (zero fast ripples,
 *   zero emblem wobble).
 * - ORBIT_MENU: 5 icon-only animated Google-color jewel buttons spanning a 180° edge-to-edge arc.
 */
class RadialOrbitView(context: Context) : View(context) {

    enum class DisplayMode {
        COMPACT_ORB,
        ORBIT_MENU
    }

    var displayMode: DisplayMode = DisplayMode.COMPACT_ORB
        private set

    var dictationState: DictationState = DictationState.Idle
        private set

    var hoveredStyle: RefinementStyle? = null
        set(value) {
            if (field != value) {
                field = value
                tooltipSpring.target = if (value != null) 1f else 0f
                if (value != null) {
                    tooltipSpring.impulse(3.0f)
                }
                ensureFrameLoopRunning()
            }
        }

    var existingTextAvailable: Boolean = false
    var smartRewriteExistingEnabled: Boolean = true
    var tapSummarizesMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var localMicCenterX: Float = 0f
    var localMicCenterY: Float = 0f
    var localSatellites: List<OrbitSatelliteLayout> = emptyList()

    private var fingerLocalX: Float? = null
    private var fingerLocalY: Float? = null

    private val density = resources.displayMetrics.density
    fun dp(value: Float): Float = value * density
    fun sp(value: Float): Float = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_SP,
        value,
        resources.displayMetrics
    )

    val micRadiusPx: Float = dp(21f)
    val pillHalfWidthPx: Float = dp(30f)   // Sleek 60dp wide 3D capsule
    val pillHalfHeightPx: Float = dp(19f)  // 38dp tall tactile 3D pill
    val satelliteRadiusPx: Float = dp(20f)
    val orbitRadiusPx: Float = dp(78f)

    // Real-time 120Hz springs
    private val orbScaleSpring = SpringValue.snappy(1f)
    private val listenIntensitySpring = SpringValue(initial = 0f, stiffness = 260f, dampingRatio = 0.92f)
    // Slow, silky voice glow envelope so speech gently brightens the aura without jitter
    private val voiceGlowSpring = SpringValue(initial = 0f, stiffness = 65f, dampingRatio = 0.94f)
    private val idleOpacitySpring = SpringValue(initial = 1f, stiffness = 130f, dampingRatio = 0.94f)
    private val holdChargeSpring = SpringValue.silky(0f)
    private val tooltipSpring = SpringValue.snappy(0f)

    private val satBloomSprings = Array(5) { SpringValue.snappy(0f) }
    private val satScaleSprings = Array(5) { SpringValue.magnetic(1f) }
    private val satMagXSprings = Array(5) { SpringValue.magnetic(0f) }
    private val satMagYSprings = Array(5) { SpringValue.magnetic(0f) }

    private var orbitOpenedAtMs: Long = 0L
    private var holdStartedAtMs: Long = 0L
    private var isHoldingForOrbit: Boolean = false
    private var holdDurationMs: Long = 300L

    private var lastFrameNanos: Long = 0L
    private var gradientPhaseSec: Float = 0f
    private var breathElapsedSec: Float = 0f
    private var satAnimSec: Float = 0f
    private var frameLoopActive: Boolean = false
    private var highRateRequested: Boolean = false

    // Pre-allocated shadow pass tables (ZERO per-frame heap allocations at 120Hz!)
    private val shadowSpreadsNormal = floatArrayOf(dp(8.2f), dp(5.0f), dp(2.7f), dp(1.1f))
    private val shadowSpreadsElevated = floatArrayOf(dp(10.0f), dp(6.1f), dp(3.3f), dp(1.1f))
    private val shadowYShifts = floatArrayOf(dp(2.5f), dp(1.5f), dp(0.8f), dp(0.2f))
    private val shadowAlphasNormal = intArrayOf(14, 22, 34, 46)
    private val shadowAlphasElevated = intArrayOf(14, 22, 34, 54)

    // 10-second idle translucency timer
    private val idleDimRunnable = Runnable {
        if (displayMode == DisplayMode.COMPACT_ORB &&
            dictationState is DictationState.Idle &&
            !isHoldingForOrbit
        ) {
            idleOpacitySpring.target = IDLE_TRANSLUCENT_ALPHA
            ensureFrameLoopRunning()
        }
    }

    // Reusable geometry & matrices (zero per-frame allocations at 120fps)
    private val bodyMatrix = Matrix()
    private val auraMatrix = Matrix()
    private val satShaderMatrix = Matrix()
    private val shadowMatrix = Matrix()
    private val specMatrix = Matrix()
    private val blobMatrix = Matrix()
    private val reusableRect = RectF()
    private val pillRect = RectF()
    private val shadowPillRect = RectF()
    private val pillClipPath = Path()
    private val mainStarPath = Path()
    private val polishPath = Path()

    // Cached unit-radius shaders (zero per-frame allocations)
    private val unitAmbientShadowShader = RadialGradient(
        0f,
        0f,
        1f,
        intArrayOf(Color.argb(105, 6, 8, 22), Color.argb(45, 6, 8, 22), Color.argb(0, 6, 8, 22)),
        floatArrayOf(0.35f, 0.72f, 1f),
        Shader.TileMode.CLAMP
    )
    private val unitKeyShadowShader = RadialGradient(
        0f,
        0f,
        1f,
        intArrayOf(Color.argb(82, 0, 0, 0), Color.argb(0, 0, 0, 0)),
        floatArrayOf(0.55f, 1f),
        Shader.TileMode.CLAMP
    )
    private val unitGlassSpecShader = RadialGradient(
        -0.30f,
        -0.34f,
        0.90f,
        intArrayOf(Color.argb(95, 255, 255, 255), Color.argb(0, 255, 255, 255)),
        floatArrayOf(0f, 1f),
        Shader.TileMode.CLAMP
    )

    private var cachedCenterX = Float.NaN
    private var cachedCenterY = Float.NaN
    private var cachedOrbBodyShader: LinearGradient? = null
    private var cachedAuraSweepShader: SweepGradient? = null
    private var cachedTopBevelShader: LinearGradient? = null
    private var cachedBottomShadeShader: LinearGradient? = null

    // API 33+ fluid domain-warped AGSL shader (compiled ONCE in init, zero per-frame allocations)
    private val fluidAgslShader: RuntimeShader? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        runCatching { RuntimeShader(FLUID_PILL_AGSL) }.getOrNull()
    } else {
        null
    }

    // API 26-32 zero-allocation curved Google-color liquid-blob fallback shaders + cached film grain
    private val fallbackBlueBlob = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(Color.argb(235, 37, 116, 241), Color.argb(120, 37, 116, 241), Color.argb(0, 37, 116, 241)),
        floatArrayOf(0f, 0.52f, 1f),
        Shader.TileMode.CLAMP
    )
    private val fallbackGreenBlob = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(Color.argb(230, 22, 167, 93), Color.argb(115, 22, 167, 93), Color.argb(0, 22, 167, 93)),
        floatArrayOf(0f, 0.52f, 1f),
        Shader.TileMode.CLAMP
    )
    private val fallbackYellowBlob = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(Color.argb(225, 244, 185, 17), Color.argb(110, 244, 185, 17), Color.argb(0, 244, 185, 17)),
        floatArrayOf(0f, 0.55f, 1f),
        Shader.TileMode.CLAMP
    )
    private val fallbackRedBlob = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(Color.argb(225, 234, 65, 56), Color.argb(110, 125, 73, 235), Color.argb(0, 125, 73, 235)),
        floatArrayOf(0f, 0.55f, 1f),
        Shader.TileMode.CLAMP
    )
    private val blobPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val grainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        val size = 64
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        var seed = 0x517CC1B7L
        val pixels = IntArray(size * size)
        for (i in pixels.indices) {
            seed = seed * 6364136223846793005L + 1442695040888963407L
            val lum = ((seed ushr 32) and 0xFFL).toInt()
            pixels[i] = Color.argb(255, lum, lum, lum)
        }
        bmp.setPixels(pixels, 0, size, 0, 0, size, size)
        shader = BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        alpha = 26
    }

    private val googleSatShaders: Array<LinearGradient>

    private val ambientShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val keyShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pillShadowLayerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val micFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pillBevelPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glassSpecPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val chargeArcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2.8f)
        strokeCap = Paint.Cap.ROUND
    }
    private val geminiSparklePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val emblemBitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val emblemBitmap: Bitmap? = runCatching {
        val raw = BitmapFactory.decodeResource(context.resources, R.drawable.ic_voiceflow_emblem)
            ?: return@runCatching null
        // Pre-bake the crisp supersampled 50%-smaller emblem + subtle drop shadow ONCE in init
        // so 120Hz frames perform 1 single tiny GPU blit.
        val targetPx = dp(EMBLEM_DRAW_SIZE_DP * 1.5f).roundToInt().coerceAtLeast(32)
        val shadowOffsetPx = dp(0.9f)
        val out = Bitmap.createBitmap(targetPx, targetPx, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = PorterDuffColorFilter(Color.argb(72, 10, 18, 56), PorterDuff.Mode.SRC_IN)
        }
        val dstShadow = RectF(0f, shadowOffsetPx, targetPx.toFloat(), targetPx.toFloat() + shadowOffsetPx)
        c.drawBitmap(raw, null, dstShadow, shadowPaint)
        val dstMain = RectF(0f, 0f, targetPx.toFloat(), targetPx.toFloat())
        c.drawBitmap(raw, null, dstMain, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        if (raw !== out) raw.recycle()
        out
    }.getOrNull()

    private val feedbackGlyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2.0f)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val satFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val satColorShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val satColorShadowTints = intArrayOf(
        Color.argb(115, 66, 133, 244),  // Polish (Blue)
        Color.argb(115, 139, 92, 246),  // Professional (Violet)
        Color.argb(115, 52, 168, 83),   // Casual (Green)
        Color.argb(120, 251, 188, 5),   // Summarize (Amber/Gold)
        Color.argb(115, 234, 67, 53)    // Clipboard (Coral/Red)
    )
    private val satCutoutPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(215, 10, 14, 24)
        style = Paint.Style.STROKE
        strokeWidth = dp(1.8f)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val satGlyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = dp(2.0f)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val tooltipBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(235, 15, 23, 42)
    }
    private val tooltipTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = sp(11.8f)
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }

    init {
        buildStarPathInto(mainStarPath, 0f, 0f, dp(5.5f))
        val sr = satelliteRadiusPx
        googleSatShaders = arrayOf(
            // Filled edge-to-edge color glare gradients infused with dark obsidian tone (zero outer outline)
            LinearGradient(
                -sr, -sr, sr, sr,
                intArrayOf(Color.parseColor("#080D1A"), Color.parseColor("#1D4ED8"), Color.parseColor("#4285F4"), Color.parseColor("#1E3A8A")),
                floatArrayOf(0f, 0.34f, 0.72f, 1f),
                Shader.TileMode.CLAMP
            ),
            LinearGradient(
                -sr, -sr, sr, sr,
                intArrayOf(Color.parseColor("#0B081B"), Color.parseColor("#4F46E5"), Color.parseColor("#8B5CF6"), Color.parseColor("#312E81")),
                floatArrayOf(0f, 0.34f, 0.72f, 1f),
                Shader.TileMode.CLAMP
            ),
            LinearGradient(
                -sr, -sr, sr, sr,
                intArrayOf(Color.parseColor("#06130C"), Color.parseColor("#15803D"), Color.parseColor("#34A853"), Color.parseColor("#14532D")),
                floatArrayOf(0f, 0.34f, 0.72f, 1f),
                Shader.TileMode.CLAMP
            ),
            LinearGradient(
                -sr, -sr, sr, sr,
                intArrayOf(Color.parseColor("#170F04"), Color.parseColor("#D97706"), Color.parseColor("#FBBC05"), Color.parseColor("#78350F")),
                floatArrayOf(0f, 0.34f, 0.72f, 1f),
                Shader.TileMode.CLAMP
            ),
            LinearGradient(
                -sr, -sr, sr, sr,
                intArrayOf(Color.parseColor("#19080A"), Color.parseColor("#DC2626"), Color.parseColor("#EA4335"), Color.parseColor("#7F1D1D")),
                floatArrayOf(0f, 0.34f, 0.72f, 1f),
                Shader.TileMode.CLAMP
            )
        )
    }

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!isAttachedToWindow) {
                frameLoopActive = false
                updateRequestedFrameRate(high = false)
                return
            }
            val dt = if (lastFrameNanos == 0L) {
                0.008333f
            } else {
                ((frameTimeNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0.002f, 0.04f)
            }
            lastFrameNanos = frameTimeNanos

            val nowMs = SystemClock.uptimeMillis()
            stepPhysics(nowMs, dt)

            // Only touch View.alpha when opacity is actually animating (avoids extra hardware layer pass at 1.0)
            val nextAlpha = if (idleOpacitySpring.isSettled && idleOpacitySpring.target >= 0.999f) {
                1f
            } else {
                idleOpacitySpring.value.coerceIn(IDLE_TRANSLUCENT_ALPHA, 1f)
            }
            if (abs(alpha - nextAlpha) > 0.002f) {
                alpha = nextAlpha
            }
            invalidate()

            if (needsContinuousFrames()) {
                val needsHighRate = isHighRefreshNeeded()
                if (needsHighRate != highRateRequested) {
                    updateRequestedFrameRate(high = needsHighRate)
                }
                Choreographer.getInstance().postFrameCallback(this)
            } else {
                frameLoopActive = false
                lastFrameNanos = 0L
                updateRequestedFrameRate(high = false)
            }
        }
    }

    private fun updateRequestedFrameRate(high: Boolean) {
        highRateRequested = high
        if (Build.VERSION.SDK_INT >= 35) {
            runCatching {
                requestedFrameRate = if (high) {
                    View.REQUESTED_FRAME_RATE_CATEGORY_HIGH
                } else {
                    View.REQUESTED_FRAME_RATE_CATEGORY_NO_PREFERENCE
                }
            }
        }
    }

    /**
     * Immediately wakes the pill to full opacity on any touch/drag/activation and
     * re-arms the 10-second idle fade timer when idle.
     */
    fun notifyInteraction(rearmIdleDim: Boolean = false) {
        removeCallbacks(idleDimRunnable)
        if (idleOpacitySpring.target < 0.99f || idleOpacitySpring.value < 0.99f) {
            idleOpacitySpring.target = 1f
            ensureFrameLoopRunning()
        }
        if (rearmIdleDim) {
            scheduleIdleDimIfIdle()
        }
    }

    private fun scheduleIdleDimIfIdle() {
        removeCallbacks(idleDimRunnable)
        if (isAttachedToWindow &&
            displayMode == DisplayMode.COMPACT_ORB &&
            dictationState is DictationState.Idle &&
            !isHoldingForOrbit
        ) {
            postDelayed(idleDimRunnable, IDLE_DIM_DELAY_MS)
        }
    }

    fun setPressedFeedback(pressed: Boolean, longHoldMs: Long = 300L, showChargeRing: Boolean = true) {
        notifyInteraction(rearmIdleDim = !pressed)
        orbScaleSpring.target = if (pressed) 0.90f else 1f
        if (!pressed) {
            orbScaleSpring.impulse(2.4f)
            isHoldingForOrbit = false
            holdChargeSpring.target = 0f
        } else {
            isHoldingForOrbit = showChargeRing
            holdDurationMs = longHoldMs
            holdStartedAtMs = SystemClock.uptimeMillis()
        }
        ensureFrameLoopRunning()
    }

    fun cancelHoldCharge() {
        isHoldingForOrbit = false
        holdChargeSpring.target = 0f
        orbScaleSpring.target = 1f
        ensureFrameLoopRunning()
    }

    fun updateFingerPosition(localX: Float?, localY: Float?) {
        fingerLocalX = localX
        fingerLocalY = localY
        ensureFrameLoopRunning()
    }

    fun setMode(mode: DisplayMode) {
        if (displayMode == mode) return
        displayMode = mode
        isHoldingForOrbit = false
        holdChargeSpring.snapTo(0f)
        fingerLocalX = null
        fingerLocalY = null

        when (mode) {
            DisplayMode.COMPACT_ORB -> {
                orbScaleSpring.snapTo(0.88f)
                orbScaleSpring.target = 1f
                orbScaleSpring.impulse(2.5f)
                satBloomSprings.forEach { it.snapTo(0f) }
                hoveredStyle = null
                scheduleIdleDimIfIdle()
            }
            DisplayMode.ORBIT_MENU -> {
                notifyInteraction(rearmIdleDim = false)
                orbitOpenedAtMs = SystemClock.uptimeMillis()
                orbScaleSpring.target = 1.04f
                satBloomSprings.forEach {
                    it.snapTo(0f)
                    it.target = 0f
                }
                satScaleSprings.forEach { it.snapTo(1f) }
                satMagXSprings.forEach { it.snapTo(0f) }
                satMagYSprings.forEach { it.snapTo(0f) }
                tooltipSpring.snapTo(0f)
            }
        }
        ensureFrameLoopRunning()
    }

    fun updateDictationState(state: DictationState) {
        val prev = dictationState
        dictationState = state

        val wasActive = prev is DictationState.Connecting ||
            prev is DictationState.Listening ||
            prev is DictationState.Processing
        val isActive = state is DictationState.Connecting ||
            state is DictationState.Listening ||
            state is DictationState.Processing

        if (isActive && !wasActive) {
            // Start cleanly on inhale from 0s every time dictation activates!
            breathElapsedSec = 0f
            notifyInteraction(rearmIdleDim = false)
        }

        listenIntensitySpring.target = if (isActive) 1f else 0f

        when (state) {
            is DictationState.Listening -> {
                voiceGlowSpring.target = max(0f, state.amplitude)
            }
            is DictationState.Connecting -> {
                voiceGlowSpring.target = 0.15f
            }
            is DictationState.Processing -> {
                voiceGlowSpring.target = 0.30f
            }
            is DictationState.Feedback -> {
                notifyInteraction(rearmIdleDim = false)
                voiceGlowSpring.target = 0f
                if (state.isError && prev !is DictationState.Feedback) {
                    orbScaleSpring.impulse(2.2f)
                }
            }
            DictationState.Idle -> {
                voiceGlowSpring.snapTo(0f)
                scheduleIdleDimIfIdle()
            }
        }
        ensureFrameLoopRunning()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        lastFrameNanos = 0L
        idleOpacitySpring.snapTo(1f)
        alpha = 1f
        scheduleIdleDimIfIdle()
        ensureFrameLoopRunning()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(idleDimRunnable)
        frameLoopActive = false
        lastFrameNanos = 0L
        Choreographer.getInstance().removeFrameCallback(frameCallback)
        updateRequestedFrameRate(high = false)
        super.onDetachedFromWindow()
    }

    private fun ensureFrameLoopRunning() {
        if (!frameLoopActive && isAttachedToWindow) {
            frameLoopActive = true
            lastFrameNanos = 0L
            updateRequestedFrameRate(high = true)
            Choreographer.getInstance().postFrameCallback(frameCallback)
        }
    }

    private fun isHighRefreshNeeded(): Boolean {
        if (displayMode == DisplayMode.ORBIT_MENU) return true
        if (dictationState is DictationState.Connecting ||
            dictationState is DictationState.Listening ||
            dictationState is DictationState.Processing
        ) {
            return true
        }
        if (isHoldingForOrbit) return true
        return !orbScaleSpring.isSettled ||
            !listenIntensitySpring.isSettled ||
            !voiceGlowSpring.isSettled ||
            !idleOpacitySpring.isSettled ||
            !holdChargeSpring.isSettled
    }

    private fun needsContinuousFrames(): Boolean {
        // Keep the fluid curved background gradient running smoothly even when idle or stopped.
        return isAttachedToWindow
    }

    private fun stepPhysics(nowMs: Long, dt: Float) {
        if (dictationState is DictationState.Listening) {
            voiceGlowSpring.target = max(0f, DictationBus.liveAmplitude)
        }
        orbScaleSpring.step(dt)
        listenIntensitySpring.step(dt)
        voiceGlowSpring.step(dt)
        idleOpacitySpring.step(dt)

        // Independent clock: background gradient NEVER stops when mic stops.
        gradientPhaseSec = advanceGradientPhase(
            currentPhaseSec = gradientPhaseSec,
            dtSec = dt,
            activeAmount = listenIntensitySpring.value
        )

        val isActive = dictationState is DictationState.Connecting ||
            dictationState is DictationState.Listening ||
            dictationState is DictationState.Processing
        if (isActive || listenIntensitySpring.value > 0.02f) {
            breathElapsedSec += dt
        }

        if (isHoldingForOrbit && displayMode == DisplayMode.COMPACT_ORB) {
            val rawProgress = ((nowMs - holdStartedAtMs).toFloat() / holdDurationMs.toFloat()).coerceIn(0f, 1f)
            holdChargeSpring.target = rawProgress
        }
        holdChargeSpring.step(dt)

        if (displayMode == DisplayMode.ORBIT_MENU) {
            satAnimSec += dt
            tooltipSpring.step(dt)
            val elapsed = nowMs - orbitOpenedAtMs
            val fx = fingerLocalX
            val fy = fingerLocalY

            for (i in localSatellites.indices.take(5)) {
                val sat = localSatellites[i]
                val staggerDelayMs = i * 22L
                if (elapsed >= staggerDelayMs && satBloomSprings[i].target < 0.5f) {
                    satBloomSprings[i].target = 1f
                    satBloomSprings[i].impulse(2.2f)
                }
                satBloomSprings[i].step(dt)

                val isHovered = hoveredStyle == sat.style
                val someoneHovered = hoveredStyle != null
                satScaleSprings[i].target = when {
                    isHovered -> 1.26f
                    someoneHovered -> 0.91f
                    else -> 1f
                }
                satScaleSprings[i].step(dt)

                var magX = 0f
                var magY = 0f
                if (fx != null && fy != null) {
                    val dx = fx - sat.centerX
                    val dy = fy - sat.centerY
                    val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
                    val pullRange = dp(58f)
                    if (dist > 1f && dist < pullRange) {
                        val strength = (1f - dist / pullRange) * dp(if (isHovered) 7f else 3f)
                        magX = (dx / dist) * strength
                        magY = (dy / dist) * strength
                    }
                }
                satMagXSprings[i].target = magX
                satMagYSprings[i].target = magY
                satMagXSprings[i].step(dt)
                satMagYSprings[i].step(dt)
            }
        }
    }

    private fun ensureOrbShaders(cx: Float, cy: Float) {
        if (cachedCenterX == cx && cachedCenterY == cy && cachedOrbBodyShader != null) return
        cachedCenterX = cx
        cachedCenterY = cy
        val rx = pillHalfWidthPx
        val ry = pillHalfHeightPx

        // Untouched Gemini Live Blue-dominant gradient with subtle Indigo-Purple accent
        cachedOrbBodyShader = LinearGradient(
            cx - rx,
            cy - ry,
            cx + rx,
            cy + ry,
            intArrayOf(
                Color.parseColor("#1A73E8"),
                Color.parseColor("#4285F4"),
                Color.parseColor("#38BDF8"),
                Color.parseColor("#6366F1"),
                Color.parseColor("#7C3AED"),
                Color.parseColor("#1A73E8")
            ),
            floatArrayOf(0f, 0.28f, 0.52f, 0.74f, 0.90f, 1f),
            Shader.TileMode.MIRROR
        )

        cachedTopBevelShader = LinearGradient(
            cx,
            cy - ry,
            cx,
            cy + ry * 0.12f,
            intArrayOf(
                Color.argb(88, 255, 255, 255),
                Color.argb(28, 255, 255, 255),
                Color.argb(0, 255, 255, 255)
            ),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )

        cachedBottomShadeShader = LinearGradient(
            cx,
            cy + ry * 0.15f,
            cx,
            cy + ry,
            intArrayOf(
                Color.argb(0, 12, 18, 62),
                Color.argb(55, 12, 18, 62),
                Color.argb(120, 8, 12, 46)
            ),
            floatArrayOf(0f, 0.58f, 1f),
            Shader.TileMode.CLAMP
        )

        cachedAuraSweepShader = SweepGradient(
            cx,
            cy,
            intArrayOf(
                Color.argb(190, 66, 133, 244),
                Color.argb(185, 52, 168, 83),
                Color.argb(190, 251, 188, 5),
                Color.argb(185, 234, 67, 53),
                Color.argb(180, 124, 58, 237),
                Color.argb(190, 66, 133, 244)
            ),
            null
        )
    }

    private fun drawFinePillShadow(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        halfW: Float,
        halfH: Float,
        elevated: Boolean
    ) {
        val baseY = cy + dp(if (elevated) 5.0f else 3.4f)
        val spreads = if (elevated) shadowSpreadsElevated else shadowSpreadsNormal
        val alphas = if (elevated) shadowAlphasElevated else shadowAlphasNormal

        for (i in spreads.indices) {
            val sp = spreads[i]
            val sw = halfW + sp * 0.85f
            val sh = halfH + sp * 0.72f
            val sy = baseY + shadowYShifts[i]
            shadowPillRect.set(cx - sw, sy - sh, cx + sw, sy + sh)
            pillShadowLayerPaint.color = Color.argb(alphas[i], 6, 10, 28)
            canvas.drawRoundRect(shadowPillRect, sh, sh, pillShadowLayerPaint)
        }
    }

    private fun drawSoftShadow(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        elevated: Boolean = false,
        tintColor: Int? = null
    ) {
        val offsetY = dp(if (elevated) 7.5f else 5.2f)
        val spread = radius * (if (elevated) 1.68f else 1.48f)
        shadowMatrix.setScale(spread, spread)
        shadowMatrix.postTranslate(cx, cy + offsetY)
        unitAmbientShadowShader.setLocalMatrix(shadowMatrix)
        ambientShadowPaint.shader = unitAmbientShadowShader
        ambientShadowPaint.alpha = if (elevated) 255 else 235
        canvas.drawCircle(cx, cy + offsetY, spread, ambientShadowPaint)

        if (tintColor != null) {
            satColorShadowPaint.color = tintColor
            satColorShadowPaint.alpha = if (elevated) 85 else 52
            canvas.drawCircle(cx, cy + dp(if (elevated) 4.2f else 2.8f), radius * 1.14f, satColorShadowPaint)
        }

        val keyR = radius * 1.16f
        shadowMatrix.setScale(keyR, keyR)
        shadowMatrix.postTranslate(cx, cy + dp(if (elevated) 4.2f else 2.8f))
        unitKeyShadowShader.setLocalMatrix(shadowMatrix)
        keyShadowPaint.shader = unitKeyShadowShader
        canvas.drawCircle(cx, cy + dp(if (elevated) 4.2f else 2.8f), keyR, keyShadowPaint)
    }

    private fun drawGlassSpecular(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        specMatrix.setScale(radius, radius)
        specMatrix.postTranslate(cx, cy)
        unitGlassSpecShader.setLocalMatrix(specMatrix)
        glassSpecPaint.shader = unitGlassSpecShader
        canvas.drawCircle(cx, cy, radius, glassSpecPaint)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        when (displayMode) {
            DisplayMode.COMPACT_ORB -> drawGeminiOrb(
                canvas = canvas,
                cx = width / 2f,
                cy = height / 2f,
                isOrbitOpen = false
            )
            DisplayMode.ORBIT_MENU -> drawOrbitMenu(canvas)
        }
    }

    private fun drawGeminiOrb(canvas: Canvas, cx: Float, cy: Float, isOrbitOpen: Boolean) {
        ensureOrbShaders(cx, cy)

        val activeAmt = listenIntensitySpring.value.coerceIn(0f, 1f)
        val voice = voiceGlowSpring.value.coerceIn(0f, 1f)
        val charge = holdChargeSpring.value.coerceIn(0f, 1f)
        val state = dictationState

        // Pure soothing 8-second sinusoidal breath (4.0s gentle inhale -> 4.0s gentle exhale).
        // Completely STILL when idle (activeAmt == 0f)!
        val breathWave = computeBreathFactor(breathElapsedSec)
        val breathScale = 1f + (0.082f * breathWave * activeAmt)
        val scale = orbScaleSpring.value * (if (isOrbitOpen) 1f else breathScale)
        val halfW = pillHalfWidthPx * scale
        val halfH = pillHalfHeightPx * scale
        val cornerR = halfH

        val auraShader = cachedAuraSweepShader!!

        // 1. Fine multi-layered 3D pill elevation shadow
        drawFinePillShadow(canvas, cx, cy, halfW, halfH, elevated = isOrbitOpen || activeAmt > 0.2f)

        // 2. Soft breathing Gemini Blue glow halo (ONLY appears when active — zero ripple rings!)
        if (activeAmt > 0.02f) {
            auraMatrix.setRotate((breathElapsedSec * 16f) % 360f, cx, cy)
            auraShader.setLocalMatrix(auraMatrix)
            glowPaint.shader = auraShader

            // Swells gracefully on the 4s inhale, eases in on the 4s exhale + subtle voice brightness lift
            val outerExpand = dp(4.5f) + dp(8.5f) * breathWave + dp(2.2f) * voice
            reusableRect.set(
                cx - halfW - outerExpand,
                cy - halfH - outerExpand,
                cx + halfW + outerExpand,
                cy + halfH + outerExpand
            )
            val glowAlpha = ((72f + 78f * breathWave + 55f * voice) * activeAmt).toInt().coerceIn(0, 215)
            glowPaint.alpha = glowAlpha
            canvas.drawRoundRect(reusableRect, halfH + outerExpand, halfH + outerExpand, glowPaint)

            // Soft inner core bloom that gently brightens when speech is heard
            val innerExpand = dp(2.0f) + dp(3.5f) * breathWave
            reusableRect.set(
                cx - halfW - innerExpand,
                cy - halfH - innerExpand,
                cx + halfW + innerExpand,
                cy + halfH + innerExpand
            )
            glowPaint.alpha = ((55f + 65f * breathWave + 60f * voice) * activeAmt).toInt().coerceIn(0, 225)
            canvas.drawRoundRect(reusableRect, halfH + innerExpand, halfH + innerExpand, glowPaint)
            glowPaint.alpha = 255
        }

        // 3. 3D Pill Body with continuous fluid curved gradient (NEVER stops when idle/stopped!)
        // Only show red tint on actual errors — never flash a green checkmark at the end!
        pillRect.set(cx - halfW, cy - halfH, cx + halfW, cy + halfH)
        if (state is DictationState.Feedback && state.isError) {
            micFillPaint.shader = null
            micFillPaint.color = Color.parseColor("#DC2626")
            canvas.drawRoundRect(pillRect, cornerR, cornerR, micFillPaint)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && fluidAgslShader != null) {
            fluidAgslShader.setFloatUniform("uSize", halfW * 2f, halfH * 2f)
            fluidAgslShader.setFloatUniform("uTime", gradientPhaseSec)
            fluidAgslShader.setFloatUniform("uActive", activeAmt)
            bodyMatrix.setTranslate(cx - halfW, cy - halfH)
            fluidAgslShader.setLocalMatrix(bodyMatrix)
            micFillPaint.shader = fluidAgslShader
            canvas.drawRoundRect(pillRect, cornerR, cornerR, micFillPaint)
        } else {
            drawCurvedBlobFallback(canvas, cx, cy, halfW, halfH, cornerR)
        }

        // 4. 3D Sculpted Pill Depth: bottom curvature shade + top glass cushion bevel
        canvas.save()
        canvas.scale(scale, scale, cx, cy)
        reusableRect.set(cx - pillHalfWidthPx, cy - pillHalfHeightPx, cx + pillHalfWidthPx, cy + pillHalfHeightPx)
        pillBevelPaint.shader = cachedBottomShadeShader
        canvas.drawRoundRect(reusableRect, pillHalfHeightPx, pillHalfHeightPx, pillBevelPaint)

        val insetX = dp(2.4f)
        val insetY = dp(1.2f)
        reusableRect.set(
            cx - pillHalfWidthPx + insetX,
            cy - pillHalfHeightPx + insetY,
            cx + pillHalfWidthPx - insetX,
            cy + pillHalfHeightPx * 0.16f
        )
        pillBevelPaint.shader = cachedTopBevelShader
        canvas.drawRoundRect(reusableRect, pillHalfHeightPx * 0.72f, pillHalfHeightPx * 0.72f, pillBevelPaint)
        canvas.restore()

        // Subtle hold charge glow ONLY during the 0..300ms hold before opening the 5-button orbit
        if (charge > 0.04f && !isOrbitOpen) {
            val pad = dp(2.4f)
            reusableRect.set(cx - halfW - pad, cy - halfH - pad, cx + halfW + pad, cy + halfH + pad)
            chargeArcPaint.shader = auraShader
            chargeArcPaint.alpha = (210 * charge).toInt().coerceIn(0, 210)
            canvas.drawRoundRect(reusableRect, cornerR + pad, cornerR + pad, chargeArcPaint)
            chargeArcPaint.alpha = 255
        }

        // 5. Center Emblem: calm, steady, 50% smaller (ZERO wobble, ZERO end checkmark — only "!" on error).
        // Shows a crisp bullet-summary icon when single-tap is in Reading/Selection Summarize mode!
        if (state is DictationState.Feedback && state.isError) {
            feedbackGlyphPaint.color = Color.WHITE
            canvas.drawLine(cx, cy - dp(3.8f), cx, cy + dp(1.2f), feedbackGlyphPaint)
            canvas.drawPoint(cx, cy + dp(3.8f), feedbackGlyphPaint)
        } else if (tapSummarizesMode && !isOrbitOpen && state is DictationState.Idle) {
            canvas.save()
            canvas.translate(cx, cy)
            canvas.scale(scale * 0.96f, scale * 0.96f)
            drawModernStyleIcon(canvas, RefinementStyle.SUMMARIZE, 0f, 0f)
            canvas.restore()
        } else {
            canvas.save()
            canvas.translate(cx, cy)
            canvas.scale(scale, scale)

            val bmp = emblemBitmap
            if (bmp != null) {
                val half = dp(EMBLEM_DRAW_SIZE_DP * 0.5f)
                reusableRect.set(-half, -half, half, half)
                canvas.drawBitmap(bmp, null, reusableRect, emblemBitmapPaint)
            } else {
                geminiSparklePaint.shader = null
                geminiSparklePaint.color = Color.WHITE
                canvas.drawPath(mainStarPath, geminiSparklePaint)
            }
            canvas.restore()
        }
    }

    private fun drawCurvedBlobFallback(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        halfW: Float,
        halfH: Float,
        cornerR: Float
    ) {
        val t = gradientPhaseSec
        canvas.save()
        pillClipPath.reset()
        pillClipPath.addRoundRect(pillRect, cornerR, cornerR, Path.Direction.CW)
        canvas.clipPath(pillClipPath)

        // Base deep obsidian velvet (#060910)
        micFillPaint.shader = null
        micFillPaint.color = Color.rgb(6, 9, 16)
        canvas.drawRoundRect(pillRect, cornerR, cornerR, micFillPaint)

        // Smoothly cycle Google colors (Blue -> Green -> Yellow -> Red/Violet) on curved Lissajous paths
        val cycle = t * 0.34
        val wBlue = (0.5 + 0.5 * sin(cycle * 1.0)).toFloat().coerceIn(0.15f, 1f)
        val wGreen = (0.5 + 0.5 * sin(cycle * 1.0 + 1.57)).toFloat().coerceIn(0.15f, 1f)
        val wYellow = (0.5 + 0.5 * sin(cycle * 1.0 + 3.14)).toFloat().coerceIn(0.15f, 1f)
        val wRed = (0.5 + 0.5 * sin(cycle * 1.0 + 4.71)).toFloat().coerceIn(0.15f, 1f)

        val r1 = halfW * 1.18f
        val x1 = cx + sin(t * 0.85).toFloat() * halfW * 0.65f
        val y1 = cy + cos(t * 1.15 + 0.7).toFloat() * halfH * 0.58f
        blobMatrix.setScale(r1, r1)
        blobMatrix.postTranslate(x1, y1)
        fallbackBlueBlob.setLocalMatrix(blobMatrix)
        blobPaint.shader = fallbackBlueBlob
        blobPaint.alpha = (225 * wBlue).toInt()
        canvas.drawCircle(x1, y1, r1, blobPaint)

        val r2 = halfW * 1.12f
        val x2 = cx + cos(t * 0.72 + 1.9).toFloat() * halfW * 0.68f
        val y2 = cy + sin(t * 1.04 + 1.2).toFloat() * halfH * 0.55f
        blobMatrix.setScale(r2, r2)
        blobMatrix.postTranslate(x2, y2)
        fallbackGreenBlob.setLocalMatrix(blobMatrix)
        blobPaint.shader = fallbackGreenBlob
        blobPaint.alpha = (220 * wGreen).toInt()
        canvas.drawCircle(x2, y2, r2, blobPaint)

        val r3 = halfW * 1.08f
        val x3 = cx + sin(t * 0.61 + 3.4).toFloat() * halfW * 0.60f
        val y3 = cy + cos(t * 0.90 + 2.7).toFloat() * halfH * 0.56f
        blobMatrix.setScale(r3, r3)
        blobMatrix.postTranslate(x3, y3)
        fallbackYellowBlob.setLocalMatrix(blobMatrix)
        blobPaint.shader = fallbackYellowBlob
        blobPaint.alpha = (210 * wYellow).toInt()
        canvas.drawCircle(x3, y3, r3, blobPaint)

        val r4 = halfW * 1.08f
        val x4 = cx + cos(t * 0.68 + 4.8).toFloat() * halfW * 0.58f
        val y4 = cy + sin(t * 0.96 + 4.1).toFloat() * halfH * 0.54f
        blobMatrix.setScale(r4, r4)
        blobMatrix.postTranslate(x4, y4)
        fallbackRedBlob.setLocalMatrix(blobMatrix)
        blobPaint.shader = fallbackRedBlob
        blobPaint.alpha = (215 * wRed).toInt()
        canvas.drawCircle(x4, y4, r4, blobPaint)

        blobPaint.alpha = 255
        // Subtle tactile film grain overlay
        canvas.drawRoundRect(pillRect, cornerR, cornerR, grainPaint)

        canvas.restore()
    }

    private fun buildStarPathInto(path: Path, cx: Float, cy: Float, radius: Float) {
        path.reset()
        path.moveTo(cx, cy - radius)
        path.quadTo(cx, cy, cx + radius, cy)
        path.quadTo(cx, cy, cx, cy + radius)
        path.quadTo(cx, cy, cx - radius, cy)
        path.quadTo(cx, cy, cx, cy - radius)
        path.close()
    }

    private fun drawOrbitMenu(canvas: Canvas) {
        val cx = localMicCenterX
        val cy = localMicCenterY

        for (i in localSatellites.indices.take(5)) {
            val sat = localSatellites[i]
            val bloom = satBloomSprings[i].value.coerceIn(0f, 1.35f)
            if (bloom <= 0.03f) continue

            val sx = cx + (sat.centerX - cx) * bloom + satMagXSprings[i].value
            val sy = cy + (sat.centerY - cy) * bloom + satMagYSprings[i].value
            val isHovered = hoveredStyle == sat.style
            val radius = satelliteRadiusPx * satScaleSprings[i].value * bloom.coerceAtMost(1f)

            drawSoftShadow(
                canvas = canvas,
                cx = sx,
                cy = sy,
                radius = radius,
                elevated = isHovered,
                tintColor = satColorShadowTints[i % satColorShadowTints.size]
            )

            val shader = googleSatShaders[i % googleSatShaders.size]
            val angle = (satAnimSec * (36f + i * 7f) + i * 48f) % 360f
            satShaderMatrix.setRotate(angle)
            satShaderMatrix.postTranslate(sx, sy)
            shader.setLocalMatrix(satShaderMatrix)
            satFillPaint.shader = shader
            canvas.drawCircle(sx, sy, radius, satFillPaint)
            canvas.drawCircle(sx, sy, radius, grainPaint)

            drawGlassSpecular(canvas, sx, sy, radius)

            val glyphScale = satScaleSprings[i].value.coerceIn(0.92f, 1.24f) * bloom.coerceAtMost(1f)
            canvas.save()
            canvas.scale(glyphScale, glyphScale, sx, sy)
            drawModernStyleIcon(canvas, sat.style, sx, sy)
            canvas.restore()
        }

        drawGeminiOrb(canvas, cx, cy, isOrbitOpen = true)

        val activeHover = hoveredStyle
        val tipP = tooltipSpring.value.coerceIn(0f, 1.2f)
        if (activeHover != null && tipP > 0.05f) {
            val isLiveNow = dictationState is DictationState.Listening || dictationState is DictationState.Connecting
            val actionSuffix = when {
                activeHover == RefinementStyle.SUMMARIZE -> "Bullet Summary"
                activeHover == RefinementStyle.CLIPBOARD -> "Clips & Pins"
                isLiveNow -> "Apply now"
                existingTextAvailable && smartRewriteExistingEnabled -> "Rewrite"
                else -> "Dictate"
            }
            val bannerText = "${activeHover.label} · $actionSuffix"
            val textW = tooltipTextPaint.measureText(bannerText)
            val padH = dp(13f)
            val pillH = dp(28f)
            val bx = (width / 2f).coerceIn(textW / 2f + padH + dp(6f), width - textW / 2f - padH - dp(6f))
            val by = dp(18f)

            canvas.save()
            val scaleT = 0.85f + 0.15f * tipP
            canvas.scale(scaleT, scaleT, bx, by)
            reusableRect.set(bx - textW / 2f - padH, by - pillH / 2f, bx + textW / 2f + padH, by + pillH / 2f)
            canvas.drawRoundRect(reusableRect, pillH / 2f, pillH / 2f, tooltipBgPaint)
            canvas.drawText(bannerText, bx, by + dp(4.2f), tooltipTextPaint)
            canvas.restore()
        }
    }

    private fun drawModernStyleIcon(canvas: Canvas, style: RefinementStyle, cx: Float, cy: Float) {
        satGlyphPaint.color = Color.WHITE
        satGlyphPaint.strokeWidth = dp(2.1f)
        satGlyphPaint.style = Paint.Style.STROKE
        when (style) {
            RefinementStyle.POLISH -> {
                buildStarPathInto(polishPath, cx - dp(1.2f), cy + dp(0.8f), dp(7.6f))
                satGlyphPaint.style = Paint.Style.FILL
                canvas.drawPath(polishPath, satGlyphPaint)
                buildStarPathInto(polishPath, cx + dp(5.8f), cy - dp(5.4f), dp(3.0f))
                canvas.drawPath(polishPath, satGlyphPaint)
            }
            RefinementStyle.PROFESSIONAL -> {
                // Filled briefcase body + handle + dark clasp cutout
                satGlyphPaint.style = Paint.Style.STROKE
                satGlyphPaint.strokeWidth = dp(2.0f)
                reusableRect.set(cx - dp(3.0f), cy - dp(6.8f), cx + dp(3.0f), cy - dp(3.4f))
                canvas.drawRoundRect(reusableRect, dp(1.4f), dp(1.4f), satGlyphPaint)
                satGlyphPaint.style = Paint.Style.FILL
                reusableRect.set(cx - dp(7.4f), cy - dp(3.8f), cx + dp(7.4f), cy + dp(6.0f))
                canvas.drawRoundRect(reusableRect, dp(2.4f), dp(2.4f), satGlyphPaint)
                canvas.drawLine(cx - dp(6.8f), cy + dp(0.5f), cx + dp(6.8f), cy + dp(0.5f), satCutoutPaint)
            }
            RefinementStyle.CASUAL -> {
                // Filled chat bubble + tail + dark smile cutout
                satGlyphPaint.style = Paint.Style.FILL
                reusableRect.set(cx - dp(7.6f), cy - dp(6.4f), cx + dp(7.6f), cy + dp(4.8f))
                canvas.drawRoundRect(reusableRect, dp(5.0f), dp(5.0f), satGlyphPaint)
                polishPath.reset()
                polishPath.moveTo(cx - dp(4.5f), cy + dp(3.8f))
                polishPath.lineTo(cx - dp(5.8f), cy + dp(7.8f))
                polishPath.lineTo(cx - dp(0.8f), cy + dp(4.4f))
                polishPath.close()
                canvas.drawPath(polishPath, satGlyphPaint)
                reusableRect.set(cx - dp(3.2f), cy - dp(2.2f), cx + dp(3.2f), cy + dp(1.8f))
                canvas.drawArc(reusableRect, 15f, 150f, false, satCutoutPaint)
            }
            RefinementStyle.COMPACT -> {
                canvas.drawLine(cx - dp(7.4f), cy - dp(4.2f), cx - dp(2.2f), cy, satGlyphPaint)
                canvas.drawLine(cx - dp(7.4f), cy + dp(4.2f), cx - dp(2.2f), cy, satGlyphPaint)
                canvas.drawLine(cx + dp(7.4f), cy - dp(4.2f), cx + dp(2.2f), cy, satGlyphPaint)
                canvas.drawLine(cx + dp(7.4f), cy + dp(4.2f), cx + dp(2.2f), cy, satGlyphPaint)
            }
            RefinementStyle.ELABORATE -> {
                canvas.drawLine(cx - dp(7.2f), cy - dp(5.0f), cx + dp(7.2f), cy - dp(5.0f), satGlyphPaint)
                canvas.drawLine(cx - dp(7.2f), cy, cx + dp(7.2f), cy, satGlyphPaint)
                canvas.drawLine(cx - dp(7.2f), cy + dp(5.0f), cx + dp(1.5f), cy + dp(5.0f), satGlyphPaint)
                canvas.drawLine(cx + dp(5.2f), cy + dp(2.6f), cx + dp(5.2f), cy + dp(7.4f), satGlyphPaint)
                canvas.drawLine(cx + dp(2.8f), cy + dp(5.0f), cx + dp(7.6f), cy + dp(5.0f), satGlyphPaint)
            }
            RefinementStyle.SUMMARIZE -> {
                // Crisp filled bullet dots + solid rounded pill bars
                satGlyphPaint.style = Paint.Style.FILL
                val dotR = dp(1.75f)
                val dotX = cx - dp(6.0f)
                val barH = dp(1.35f)
                canvas.drawCircle(dotX, cy - dp(4.8f), dotR, satGlyphPaint)
                canvas.drawCircle(dotX, cy, dotR, satGlyphPaint)
                canvas.drawCircle(dotX, cy + dp(4.8f), dotR, satGlyphPaint)
                reusableRect.set(cx - dp(2.6f), cy - dp(4.8f) - barH, cx + dp(7.4f), cy - dp(4.8f) + barH)
                canvas.drawRoundRect(reusableRect, barH, barH, satGlyphPaint)
                reusableRect.set(cx - dp(2.6f), cy - barH, cx + dp(7.4f), cy + barH)
                canvas.drawRoundRect(reusableRect, barH, barH, satGlyphPaint)
                reusableRect.set(cx - dp(2.6f), cy + dp(4.8f) - barH, cx + dp(4.8f), cy + dp(4.8f) + barH)
                canvas.drawRoundRect(reusableRect, barH, barH, satGlyphPaint)
            }
            RefinementStyle.CLIPBOARD -> {
                // Solid filled clipboard board + top clasp + crisp dark line cutouts
                satGlyphPaint.style = Paint.Style.FILL
                reusableRect.set(cx - dp(6.4f), cy - dp(5.2f), cx + dp(6.4f), cy + dp(7.4f))
                canvas.drawRoundRect(reusableRect, dp(2.4f), dp(2.4f), satGlyphPaint)
                reusableRect.set(cx - dp(3.0f), cy - dp(7.6f), cx + dp(3.0f), cy - dp(3.8f))
                canvas.drawRoundRect(reusableRect, dp(1.5f), dp(1.5f), satGlyphPaint)
                canvas.drawLine(cx - dp(3.4f), cy - dp(0.6f), cx + dp(3.4f), cy - dp(0.6f), satCutoutPaint)
                canvas.drawLine(cx - dp(3.4f), cy + dp(3.2f), cx + dp(1.8f), cy + dp(3.2f), satCutoutPaint)
            }
            RefinementStyle.NONE -> Unit
        }
    }

    companion object {
        const val BREATH_CYCLE_SEC = 8.0f // 4s smooth inhale + 4s smooth exhale
        const val IDLE_DIM_DELAY_MS = 10_000L
        const val IDLE_TRANSLUCENT_ALPHA = 0.34f
        const val EMBLEM_DRAW_SIZE_DP = 23f // 50% smaller center emblem
        const val IDLE_GRADIENT_FLOW_SPEED = 0.72f
        const val ACTIVE_GRADIENT_FLOW_SPEED = 1.25f

        private const val FLUID_PILL_AGSL = """
            uniform float2 uSize;
            uniform float uTime;
            uniform float uActive;

            float grainHash(float2 p) {
                float3 p3 = fract(float3(p.xyx) * 0.1031);
                p3 += dot(p3, p3.yzx + 33.33);
                return fract((p3.x + p3.y) * p3.z);
            }

            half3 googlePalette(float phase) {
                float idx = mod(phase, 5.0);
                half3 cBlue = half3(0.145, 0.455, 0.945);
                half3 cGreen = half3(0.085, 0.655, 0.365);
                half3 cYellow = half3(0.955, 0.725, 0.065);
                half3 cRed = half3(0.915, 0.255, 0.220);
                half3 cViolet = half3(0.490, 0.285, 0.920);

                if (idx < 1.0) return mix(cBlue, cGreen, smoothstep(0.0, 1.0, idx));
                if (idx < 2.0) return mix(cGreen, cYellow, smoothstep(0.0, 1.0, idx - 1.0));
                if (idx < 3.0) return mix(cYellow, cRed, smoothstep(0.0, 1.0, idx - 2.0));
                if (idx < 4.0) return mix(cRed, cViolet, smoothstep(0.0, 1.0, idx - 3.0));
                return mix(cViolet, cBlue, smoothstep(0.0, 1.0, idx - 4.0));
            }

            half4 main(float2 fragCoord) {
                float2 uv = fragCoord / max(uSize, float2(1.0));
                float2 p = uv * 2.0 - 1.0;
                float aspect = uSize.x / max(uSize.y, 1.0);
                p.x *= aspect;

                float t = uTime;

                // Domain-warped organic S-curves matching the fluid Gemini aurora
                float2 q = p;
                q.x += 0.42 * sin(p.y * 2.1 + t * 0.75) + 0.20 * cos(p.x * 1.6 - t * 0.55);
                q.y += 0.38 * cos(p.x * 1.9 - t * 0.68) + 0.18 * sin(p.y * 2.3 + t * 0.60);

                float cycle = t * 0.34;
                half3 cPrimary = googlePalette(cycle);
                half3 cSecondary = googlePalette(cycle + 1.15);
                half3 cAccent = googlePalette(cycle + 2.35);

                // Billowing curved aurora plumes drifting over a deep obsidian velvet base
                float2 p1 = float2(0.88 * sin(t * 0.54), 0.52 * cos(t * 0.71));
                float2 p2 = float2(0.92 * cos(t * 0.46 + 2.0), 0.48 * sin(t * 0.63 + 1.1));
                float2 p3 = float2(0.74 * sin(t * 0.39 + 4.1), 0.46 * sin(t * 0.59 + 2.7));

                float b1 = exp(-dot(q - p1, q - p1) * 0.92);
                float b2 = exp(-dot(q - p2, q - p2) * 1.05);
                float b3 = exp(-dot(q - p3, q - p3) * 1.25);

                half3 obsidian = half3(0.025, 0.035, 0.065);
                half3 col = obsidian;
                col = mix(col, cPrimary, clamp(b1 * 0.95, 0.0, 1.0));
                col = mix(col, cSecondary, clamp(b2 * 0.85, 0.0, 1.0));
                col = mix(col, cAccent, clamp(b3 * 0.55, 0.0, 1.0));

                // Soft curved silk highlight ridge gently lifted when listening/active
                float ribbon = exp(-pow(q.y - 0.36 * sin(q.x * 1.75 + t * 0.85), 2.0) * 5.0);
                float auroraEnergy = clamp(b1 + b2 * 0.8 + b3 * 0.5, 0.0, 1.0);
                col += cPrimary * half(ribbon * (0.10 + 0.08 * uActive));

                // Anti-banded fine stippled film grain
                float fineGrain = grainHash(floor(fragCoord * 0.85)) - 0.5;
                float softGrain = grainHash(floor(fragCoord * 0.42) + 17.3) - 0.5;
                float grain = fineGrain * 0.65 + softGrain * 0.35;
                col += half3(grain) * half(0.085 + 0.055 * auroraEnergy);

                return half4(clamp(col, 0.0, 1.0), 1.0);
            }
        """

        /**
         * Pure JVM-testable 8-second sinusoidal breath curve:
         * 0.0 at t=0s -> 1.0 peak inhale at t=4.0s -> 0.0 calm exhale at t=8.0s.
         */
        fun computeBreathFactor(elapsedSeconds: Float): Float {
            return ((1.0 - cos(2.0 * PI * (elapsedSeconds / BREATH_CYCLE_SEC))) * 0.5).toFloat()
                .coerceIn(0f, 1f)
        }

        /**
         * Pure JVM-testable continuous phase advance for the fluid pill background gradient.
         * Keeps flowing uninterrupted when idle/stopped (activeAmount == 0f) and smoothly
         * accelerates when actively listening/processing.
         */
        fun advanceGradientPhase(currentPhaseSec: Float, dtSec: Float, activeAmount: Float): Float {
            val clampedActive = activeAmount.coerceIn(0f, 1f)
            val speed = IDLE_GRADIENT_FLOW_SPEED +
                (ACTIVE_GRADIENT_FLOW_SPEED - IDLE_GRADIENT_FLOW_SPEED) * clampedActive
            return (currentPhaseSec + dtSec.coerceIn(0f, 0.05f) * speed) % 10_000f
        }
    }
}
