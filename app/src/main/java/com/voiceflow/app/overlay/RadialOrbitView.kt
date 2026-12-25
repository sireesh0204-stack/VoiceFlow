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
 * Calm, zero-allocation 120Hz 3D Gemini Blue pill & 5-button Google-color radial orbit:
 * - Always full opacity (no idle translucency fade).
 * - Fluid curved Google-color aurora runs continuously inside the pill even when idle.
 * - ACTIVE (Connecting / Listening / Processing): Rhythmic "breathing lungs" scale animation
 *   (smoothly swells big to 1.20x and contracts small to 0.88x) with NO outer halo rings.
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
    // Slow, silky voice glow envelope so speech gently boosts lung swell without jitter
    private val voiceGlowSpring = SpringValue(initial = 0f, stiffness = 65f, dampingRatio = 0.94f)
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
    private var windowVisible: Boolean = true
    private var highRateRequested: Boolean = false
    private var cachedTooltipStyle: RefinementStyle? = null
    private var cachedTooltipSuffix: String = ""
    private var cachedTooltipText: String = ""

    // Pre-allocated shadow pass tables (ZERO per-frame heap allocations at 120Hz!)
    private val shadowSpreadsNormal = floatArrayOf(dp(8.2f), dp(5.0f), dp(2.7f), dp(1.1f))
    private val shadowSpreadsElevated = floatArrayOf(dp(10.0f), dp(6.1f), dp(3.3f), dp(1.1f))
    private val shadowYShifts = floatArrayOf(dp(2.5f), dp(1.5f), dp(0.8f), dp(0.2f))
    private val shadowAlphasNormal = intArrayOf(14, 22, 34, 46)
    private val shadowAlphasElevated = intArrayOf(14, 22, 34, 54)

    // Idle translucency disabled — keyboard mic pill always stays at crisp full opacity (alpha = 1f).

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

    // API 26-32 zero-allocation cool-obsidian 5-stop jewel blobs + subtle champagne glint + dual-scale film grain
    private val fallbackJewelBlobs = arrayOf(
        makeFallbackBlob(37, 99, 235),   // #2563EB Sapphire Cobalt
        makeFallbackBlob(6, 182, 212),   // #06B6D4 Cyan-Teal
        makeFallbackBlob(16, 185, 129),  // #10B981 Emerald
        makeFallbackBlob(124, 58, 237),  // #7C3AED Royal Violet
        makeFallbackBlob(244, 63, 94)    // #F43F5E Coral Rose
    )
    private val fallbackChampagneGlint = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(
            Color.argb(145, 250, 198, 118),
            Color.argb(52, 244, 114, 152),
            Color.argb(0, 244, 114, 152)
        ),
        floatArrayOf(0f, 0.48f, 1f),
        Shader.TileMode.CLAMP
    )
    private val fallbackFreqX = floatArrayOf(0.84f, 0.72f, 0.63f, 0.76f, 0.68f)
    private val fallbackFreqY = floatArrayOf(1.12f, 1.02f, 0.89f, 0.96f, 1.08f)
    private val fallbackPhaseX = floatArrayOf(0.0f, 1.7f, 3.2f, 4.5f, 5.4f)
    private val fallbackPhaseY = floatArrayOf(0.7f, 1.5f, 2.8f, 4.1f, 5.2f)
    private val blobPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val grainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        val size = 128
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val fine = IntArray(size * size)
        var seed = 0x517CC1B7L
        for (i in fine.indices) {
            seed = seed * 6364136223846793005L + 1442695040888963407L
            fine[i] = ((seed ushr 32) and 0xFFL).toInt()
        }
        val pixels = IntArray(size * size)
        for (y in 0 until size) {
            val rowOff = y * size
            val coarseRow = (y / 2) * 2 * size
            for (x in 0 until size) {
                val f = fine[rowOff + x]
                val c = fine[coarseRow + (x / 2) * 2]
                val lum = (f * 60 + c * 40) / 100
                pixels[rowOff + x] = Color.argb(255, lum, lum, lum)
            }
        }
        bmp.setPixels(pixels, 0, size, 0, 0, size, size)
        shader = BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        alpha = 34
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
            if (!isAttachedToWindow || !windowVisible) {
                stopFrameLoop()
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

            if (alpha != 1f) {
                alpha = 1f
            }
            invalidate()

            if (needsContinuousFrames()) {
                val needsHighRate = isHighRefreshNeeded()
                updateRequestedFrameRate(high = needsHighRate)
                Choreographer.getInstance().postFrameCallback(this)
            } else {
                stopFrameLoop()
            }
        }
    }

    private fun updateRequestedFrameRate(high: Boolean) {
        if (highRateRequested == high) return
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
     * Kept for callers; idle translucency is disabled so alpha always stays at 1f.
     */
    fun notifyInteraction(rearmIdleDim: Boolean = false) {
        if (alpha != 1f) alpha = 1f
        ensureFrameLoopRunning()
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
            }
        }
        ensureFrameLoopRunning()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        windowVisible = (visibility == View.VISIBLE)
        if (windowVisible) {
            ensureFrameLoopRunning()
        } else {
            stopFrameLoop()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        windowVisible = (windowVisibility == View.VISIBLE)
        lastFrameNanos = 0L
        alpha = 1f
        ensureFrameLoopRunning()
    }

    override fun onDetachedFromWindow() {
        stopFrameLoop()
        super.onDetachedFromWindow()
    }

    private fun ensureFrameLoopRunning() {
        if (!frameLoopActive && isAttachedToWindow && windowVisible) {
            frameLoopActive = true
            lastFrameNanos = 0L
            updateRequestedFrameRate(high = isHighRefreshNeeded())
            Choreographer.getInstance().postFrameCallback(frameCallback)
        }
    }

    private fun stopFrameLoop() {
        if (frameLoopActive) {
            frameLoopActive = false
            lastFrameNanos = 0L
            Choreographer.getInstance().removeFrameCallback(frameCallback)
        }
        updateRequestedFrameRate(high = false)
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
            !holdChargeSpring.isSettled
    }

    private fun needsContinuousFrames(): Boolean {
        // Keep the fluid curved background gradient running smoothly while attached & visible.
        return isAttachedToWindow && windowVisible
    }

    private fun stepPhysics(nowMs: Long, dt: Float) {
        if (dictationState is DictationState.Listening) {
            voiceGlowSpring.target = max(0f, DictationBus.liveAmplitude)
        }
        orbScaleSpring.step(dt)
        listenIntensitySpring.step(dt)
        voiceGlowSpring.step(dt)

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

            val satCount = localSatellites.size.coerceAtMost(5)
            for (i in 0 until satCount) {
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
                Color.argb(200, 37, 99, 235),   // Sapphire Cobalt
                Color.argb(195, 6, 182, 212),   // Cyan-Teal
                Color.argb(195, 16, 185, 129),  // Emerald
                Color.argb(195, 245, 158, 11),  // Warm Amber
                Color.argb(195, 244, 63, 94),   // Coral Rose
                Color.argb(195, 124, 58, 237),  // Royal Violet
                Color.argb(200, 37, 99, 235)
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

        // Breathing lungs scale animation (big <-> small) when active; completely steady 1.0f when idle.
        val lungScale = computeLungScale(breathElapsedSec, activeAmt) + (0.03f * voice * activeAmt)
        val scale = orbScaleSpring.value * (if (isOrbitOpen) 1f else lungScale)
        val halfW = pillHalfWidthPx * scale
        val halfH = pillHalfHeightPx * scale
        val cornerR = halfH

        val auraShader = cachedAuraSweepShader!!

        // 1. Fine multi-layered 3D pill elevation shadow (no outer glow halo rings)
        drawFinePillShadow(canvas, cx, cy, halfW, halfH, elevated = isOrbitOpen || activeAmt > 0.2f)

        // 2. 3D Pill Body with continuous fluid curved gradient (NEVER stops when idle/stopped!)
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

        // Base deep cool-obsidian velvet (#05070E)
        micFillPaint.shader = null
        micFillPaint.color = Color.rgb(5, 7, 14)
        canvas.drawRoundRect(pillRect, cornerR, cornerR, micFillPaint)

        // Smooth cosine-windowed adjacent hues across the zero-khaki 5-stop jewel ring
        val countF = FALLBACK_BLOB_COUNT.toFloat()
        val halfF = countF * 0.5f
        val cycle = ((t * 0.26f) % countF + countF) % countF
        for (i in 0 until FALLBACK_BLOB_COUNT) {
            var d = abs(cycle - i.toFloat())
            if (d > halfF) d = countF - d
            if (d >= 1.55f) continue

            val weight = (0.5 + 0.5 * cos((d / 1.55f) * PI)).toFloat()
            val alpha = (232f * weight).toInt().coerceIn(0, 232)
            if (alpha <= 2) continue

            val r = halfW * (1.10f + 0.14f * weight)
            val x = cx + sin((t * fallbackFreqX[i] + fallbackPhaseX[i]).toDouble()).toFloat() * halfW * 0.64f
            val y = cy + cos((t * fallbackFreqY[i] + fallbackPhaseY[i]).toDouble()).toFloat() * halfH * 0.56f
            blobMatrix.setScale(r, r)
            blobMatrix.postTranslate(x, y)
            val shader = fallbackJewelBlobs[i]
            shader.setLocalMatrix(blobMatrix)
            blobPaint.shader = shader
            blobPaint.alpha = alpha
            canvas.drawCircle(x, y, r, blobPaint)
        }

        // Crisp luminous champagne-amber glint (kept tight & subtle, zero muddy wash)
        val glintR = halfW * 0.72f
        val glintX = cx + sin((t * 0.44f + 1.1f).toDouble()).toFloat() * halfW * 0.52f
        val glintY = cy + cos((t * 0.52f + 0.6f).toDouble()).toFloat() * halfH * 0.44f
        blobMatrix.setScale(glintR, glintR)
        blobMatrix.postTranslate(glintX, glintY)
        fallbackChampagneGlint.setLocalMatrix(blobMatrix)
        blobPaint.shader = fallbackChampagneGlint
        blobPaint.alpha = 52
        canvas.drawCircle(glintX, glintY, glintR, blobPaint)

        blobPaint.alpha = 255
        // Lush dual-scale analog film grain overlay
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

        val satCount = localSatellites.size.coerceAtMost(5)
        for (i in 0 until satCount) {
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
            if (cachedTooltipStyle != activeHover || cachedTooltipSuffix != actionSuffix) {
                cachedTooltipStyle = activeHover
                cachedTooltipSuffix = actionSuffix
                cachedTooltipText = "${activeHover.label} · $actionSuffix"
            }
            val bannerText = cachedTooltipText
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
        const val BREATH_CYCLE_SEC = 8.0f // 4s smooth inhale + 4s smooth exhale (legacy helper)
        const val LUNG_BREATH_CYCLE_SEC = 3.2f
        const val LUNG_MAX_SCALE = 1.20f
        const val LUNG_MIN_SCALE = 0.88f
        const val IDLE_DIM_DELAY_MS = 10_000L
        const val IDLE_TRANSLUCENT_ALPHA = 1.0f // Idle translucency disabled
        const val EMBLEM_DRAW_SIZE_DP = 23f // 50% smaller center emblem
        const val IDLE_GRADIENT_FLOW_SPEED = 0.72f
        const val ACTIVE_GRADIENT_FLOW_SPEED = 1.25f

        private const val FALLBACK_BLOB_COUNT = 5

        private fun makeFallbackBlob(r: Int, g: Int, b: Int): RadialGradient {
            return RadialGradient(
                0f, 0f, 1f,
                intArrayOf(
                    Color.argb(235, r, g, b),
                    Color.argb(118, r, g, b),
                    Color.argb(0, r, g, b)
                ),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )
        }

        internal const val FLUID_PILL_AGSL = """
            uniform float2 uSize;
            uniform float uTime;
            uniform float uActive;

            float grainHash(float2 p) {
                float3 p3 = fract(float3(p.xyx) * 0.1031);
                p3 += dot(p3, p3.yzx + 33.33);
                return fract((p3.x + p3.y) * p3.z);
            }

            half3 jewelMix(half3 a, half3 b, float t) {
                half s = half(smoothstep(0.0, 1.0, t));
                half3 blended = sqrt(max(mix(a * a, b * b, s), half3(0.0001)));
                half luma = dot(blended, half3(0.2126, 0.7152, 0.0722));
                return clamp(mix(half3(luma), blended, half(1.18)), 0.0, 1.0);
            }

            // Luminous cool-obsidian jewel spectrum (zero khaki/olive-brown mud at any phase)
            half3 studioSpectrum(float phase) {
                float idx = mod(phase, 5.0);
                half3 cSapphire = half3(0.145, 0.388, 0.922); // #2563EB
                half3 cCyan     = half3(0.024, 0.714, 0.831); // #06B6D4
                half3 cEmerald  = half3(0.063, 0.725, 0.506); // #10B981
                half3 cViolet   = half3(0.486, 0.227, 0.929); // #7C3AED
                half3 cRose     = half3(0.957, 0.247, 0.369); // #F43F5E

                if (idx < 1.0) return jewelMix(cSapphire, cCyan, idx);
                if (idx < 2.0) return jewelMix(cCyan, cEmerald, idx - 1.0);
                if (idx < 3.0) return jewelMix(cEmerald, cViolet, idx - 2.0);
                if (idx < 4.0) return jewelMix(cViolet, cRose, idx - 3.0);
                return jewelMix(cRose, cSapphire, idx - 4.0);
            }

            half3 screenLift(half3 dst, half3 src, float amount) {
                half a = half(clamp(amount, 0.0, 1.0));
                half3 screened = half3(1.0) - (half3(1.0) - dst) * (half3(1.0) - src * a);
                return mix(dst, screened, half(0.76));
            }

            half4 main(float2 fragCoord) {
                float2 safeSize = max(uSize, float2(1.0));
                float2 uv = fragCoord / safeSize;
                float2 p = uv * 2.0 - 1.0;
                float aspect = safeSize.x / safeSize.y;
                p.x *= aspect;

                float t = uTime;

                // Domain-warped organic S-curves across the obsidian-prismatic capsule
                float2 q = p;
                q.x += 0.42 * sin(p.y * 2.1 + t * 0.72) + 0.20 * cos(p.x * 1.6 - t * 0.54);
                q.y += 0.38 * cos(p.x * 1.9 - t * 0.65) + 0.18 * sin(p.y * 2.3 + t * 0.58);

                float cycle = t * 0.28;
                half3 cPrimary = studioSpectrum(cycle);
                half3 cSecondary = studioSpectrum(cycle + 0.85);
                half3 cAccent = studioSpectrum(cycle + 1.65);

                // Billowing curved aurora plumes drifting over a deep cool-obsidian base (#05070E)
                float2 p1 = float2(0.88 * sin(t * 0.52), 0.52 * cos(t * 0.69));
                float2 p2 = float2(0.92 * cos(t * 0.44 + 2.0), 0.48 * sin(t * 0.61 + 1.1));
                float2 p3 = float2(0.74 * sin(t * 0.37 + 4.1), 0.46 * sin(t * 0.57 + 2.7));

                float b1 = exp(-dot(q - p1, q - p1) * 0.90);
                float b2 = exp(-dot(q - p2, q - p2) * 1.02);
                float b3 = exp(-dot(q - p3, q - p3) * 1.20);

                half3 obsidian = half3(0.020, 0.027, 0.055);
                half3 col = obsidian;
                col = mix(col, cPrimary, half(clamp(b1 * 0.94, 0.0, 1.0)));
                col = screenLift(col, cSecondary, b2 * 0.82);
                col = screenLift(col, cAccent, b3 * 0.60);

                // Subtle luminous Champagne-Amber specular glint capped tight so pill stays crisp & jewel-bright
                float2 pWarm = float2(0.70 * sin(t * 0.42 + 1.1), 0.42 * cos(t * 0.54 + 0.6));
                float warmGlint = exp(-dot(q - pWarm, q - pWarm) * 2.4);
                half3 cChampagne = half3(0.980, 0.776, 0.463);
                col = screenLift(col, cChampagne, min(warmGlint * (0.14 + 0.06 * uActive), 0.20));

                // Soft curved silk highlight ridge gently lifted when listening/active
                float ribbonDelta = q.y - 0.36 * sin(q.x * 1.75 + t * 0.85);
                float ribbon = exp(-(ribbonDelta * ribbonDelta) * 5.0);
                float auroraEnergy = clamp(b1 + b2 * 0.8 + b3 * 0.5, 0.0, 1.0);
                col += cSecondary * half(ribbon * (0.10 + 0.09 * uActive));

                // Lush dual-scale analog film grain weighted for velvety obsidian + luminous mids
                float fineGrain = grainHash(floor(fragCoord * 0.92)) - 0.5;
                float softGrain = grainHash(floor(fragCoord * 0.38) + 23.7) - 0.5;
                float grain = fineGrain * 0.60 + softGrain * 0.40;
                float luma = dot(float3(col), float3(0.2126, 0.7152, 0.0722));
                float grainMask = clamp(0.74 + 0.44 * (1.0 - abs(luma * 2.0 - 0.72)), 0.55, 1.18);
                col += half3(grain * (0.088 + 0.056 * auroraEnergy) * grainMask);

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
         * Pure JVM-testable "breathing lungs" scale curve:
         * Seamless 1.0x at t=0s -> big 1.20x at t=0.8s -> 1.0x at t=1.6s -> small 0.88x at t=2.4s -> 1.0x at t=3.2s.
         * Smoothly blended by activeAmount so it stays steady at 1.0x when idle/stopped.
         */
        fun computeLungScale(elapsedSeconds: Float, activeAmount: Float): Float {
            val clampedActive = activeAmount.coerceIn(0f, 1f)
            if (clampedActive <= 0f) return 1.0f
            val wave = sin(2.0 * PI * (elapsedSeconds / LUNG_BREATH_CYCLE_SEC)).toFloat()
            val rawScale = if (wave >= 0f) {
                1.0f + (LUNG_MAX_SCALE - 1.0f) * wave
            } else {
                1.0f + (1.0f - LUNG_MIN_SCALE) * wave
            }
            return 1.0f + (rawScale - 1.0f) * clampedActive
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
