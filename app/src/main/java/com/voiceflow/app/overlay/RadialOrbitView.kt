package com.voiceflow.app.overlay

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.os.SystemClock
import android.util.TypedValue
import android.view.View
import com.voiceflow.app.R
import com.voiceflow.app.data.RefinementStyle
import com.voiceflow.app.service.DictationState
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/**
 * Ultra-fluid 120Hz Gemini Live floating orb & Google-color icon-only radial orbit:
 * - Main orb: borderless (no white outline) animated two-color Gemini Live Indigo <-> Purple
 *   gradient fill with layered soft elevation shadow, crisp white 4-point Gemini sparkle,
 *   and breathing indigo-purple gradient ripples while listening.
 * - Orbit menu: 5 icon-only circular buttons (no text labels, no guiding lines!) filled with
 *   animated Google-brand color gradients and soft elevation shadows, spanning edge-to-edge.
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
                    tooltipSpring.impulse(3.2f)
                }
                ensureFrameLoopRunning()
            }
        }

    var existingTextAvailable: Boolean = false
    var smartRewriteExistingEnabled: Boolean = true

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
    val pillHalfWidthPx: Float = dp(30f)   // Sleek 60dp wide 3D capsule framing the 2:1 emblem
    val pillHalfHeightPx: Float = dp(19f)  // 38dp tall tactile 3D pill
    val satelliteRadiusPx: Float = dp(20f)
    val orbitRadiusPx: Float = dp(78f)

    // Real-time 120Hz spring states
    private val orbScaleSpring = SpringValue.snappy(1f)
    private val listenIntensitySpring = SpringValue.silky(0f)
    private val voiceEnergySpring = SpringValue.audioEnvelope(0f)
    private val holdChargeSpring = SpringValue.silky(0f)
    private val tooltipSpring = SpringValue.snappy(0f)
    private val checkDrawSpring = SpringValue.silky(0f)

    private val satBloomSprings = Array(5) { SpringValue.snappy(0f) }
    private val satScaleSprings = Array(5) { SpringValue.magnetic(1f) }
    private val satMagXSprings = Array(5) { SpringValue.magnetic(0f) }
    private val satMagYSprings = Array(5) { SpringValue.magnetic(0f) }

    private var orbitOpenedAtMs: Long = 0L
    private var holdStartedAtMs: Long = 0L
    private var isHoldingForOrbit: Boolean = false
    private var holdDurationMs: Long = 300L

    private var lastFrameMs: Long = 0L
    private var animTimeSec: Float = 0f
    private var frameLoopActive: Boolean = false

    // Reusable geometry & matrices (zero per-frame allocations at 120fps)
    private val bodyMatrix = Matrix()
    private val auraMatrix = Matrix()
    private val satShaderMatrix = Matrix()
    private val shadowMatrix = Matrix()
    private val specMatrix = Matrix()
    private val reusableRect = RectF()
    private val pillRect = RectF()
    private val shadowPillRect = RectF()
    private val mainStarPath = Path()
    private val miniStarPath = Path()
    private val polishPath = Path()

    // Cached 3D pill bevel shaders (top glass cushion + bottom 3D curvature shade)
    private var cachedTopBevelShader: LinearGradient? = null
    private var cachedBottomShadeShader: LinearGradient? = null
    private val pillBevelPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pillShadowLayerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val emblemShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = android.graphics.PorterDuffColorFilter(
            Color.argb(72, 10, 18, 56),
            android.graphics.PorterDuff.Mode.SRC_IN
        )
    }

    // Cached unit-radius shaders transformed via Matrix (zero per-frame RadialGradient allocations!)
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

    // Cached orb shaders
    private var cachedCenterX = Float.NaN
    private var cachedCenterY = Float.NaN
    private var cachedOrbBodyShader: LinearGradient? = null
    private var cachedAuraSweepShader: SweepGradient? = null

    // Cached animated Google-color gradient shaders for the 5 orbiting buttons (origin-centered, transformed per button)
    private val googleSatShaders: Array<LinearGradient>

    // Soft layered drop shadow paints (no harsh edges, works on both dark & light apps)
    private val ambientShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val keyShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val outerBreathRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2.2f)
    }
    private val micFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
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
        BitmapFactory.decodeResource(context.resources, R.drawable.ic_voiceflow_emblem)
    }.getOrNull()
    private val feedbackGlyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2.6f)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val satFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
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
        buildStarPathInto(mainStarPath, 0f, 0f, dp(10.5f))
        val sr = satelliteRadiusPx
        // 5 animated Google-brand two-tone gradient fills:
        // 0: Polish (Google Blue), 1: Professional (Gemini Indigo-Purple),
        // 2: Casual (Google Green), 3: Compact (Google Yellow-Amber), 4: Elaborate (Google Red-Coral)
        googleSatShaders = arrayOf(
            LinearGradient(-sr, -sr, sr, sr, intArrayOf(Color.parseColor("#4285F4"), Color.parseColor("#1A73E8"), Color.parseColor("#60A5FA")), null, Shader.TileMode.MIRROR),
            LinearGradient(-sr, -sr, sr, sr, intArrayOf(Color.parseColor("#4F46E5"), Color.parseColor("#7C3AED"), Color.parseColor("#8B5CF6")), null, Shader.TileMode.MIRROR),
            LinearGradient(-sr, -sr, sr, sr, intArrayOf(Color.parseColor("#34A853"), Color.parseColor("#0F9D58"), Color.parseColor("#4ADE80")), null, Shader.TileMode.MIRROR),
            LinearGradient(-sr, -sr, sr, sr, intArrayOf(Color.parseColor("#FBBC05"), Color.parseColor("#F59E0B"), Color.parseColor("#FDE047")), null, Shader.TileMode.MIRROR),
            LinearGradient(-sr, -sr, sr, sr, intArrayOf(Color.parseColor("#EA4335"), Color.parseColor("#D93025"), Color.parseColor("#FB7185")), null, Shader.TileMode.MIRROR)
        )
    }

    private val frameRunnable = object : Runnable {
        override fun run() {
            if (!isAttachedToWindow) {
                frameLoopActive = false
                return
            }
            val now = SystemClock.uptimeMillis()
            val dt = if (lastFrameMs == 0L) 0.0083f else ((now - lastFrameMs) / 1000f).coerceIn(0.003f, 0.04f)
            lastFrameMs = now
            animTimeSec += dt

            stepPhysics(now, dt)
            invalidate()

            // Full 120Hz when active/orbiting/springing; gentle 30Hz throttle when calm idle to save battery!
            val isCalmIdle = displayMode == DisplayMode.COMPACT_ORB &&
                dictationState is DictationState.Idle &&
                !isHoldingForOrbit &&
                orbScaleSpring.isSettled &&
                listenIntensitySpring.isSettled &&
                voiceEnergySpring.isSettled &&
                holdChargeSpring.isSettled
            if (isCalmIdle) {
                postDelayed(this, 33L)
            } else {
                postOnAnimation(this)
            }
        }
    }

    fun setPressedFeedback(pressed: Boolean, longHoldMs: Long = 300L, showChargeRing: Boolean = true) {
        orbScaleSpring.target = if (pressed) 0.88f else 1f
        if (!pressed) {
            orbScaleSpring.impulse(2.8f)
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
                orbScaleSpring.snapTo(0.86f)
                orbScaleSpring.target = 1f
                orbScaleSpring.impulse(3.0f)
                satBloomSprings.forEach { it.snapTo(0f) }
                hoveredStyle = null
            }
            DisplayMode.ORBIT_MENU -> {
                orbitOpenedAtMs = SystemClock.uptimeMillis()
                orbScaleSpring.target = 1.05f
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

        val isActive = state is DictationState.Connecting ||
            state is DictationState.Listening ||
            state is DictationState.Processing
        listenIntensitySpring.target = if (isActive) 1f else 0f

        when (state) {
            is DictationState.Listening -> voiceEnergySpring.target = max(0.16f, state.amplitude)
            is DictationState.Connecting -> voiceEnergySpring.target = 0.25f
            is DictationState.Processing -> voiceEnergySpring.target = 0.45f
            is DictationState.Feedback -> {
                voiceEnergySpring.target = 0f
                if (prev !is DictationState.Feedback) {
                    checkDrawSpring.snapTo(0f)
                    checkDrawSpring.target = 1f
                    orbScaleSpring.impulse(2.6f)
                }
            }
            DictationState.Idle -> {
                voiceEnergySpring.target = 0f
                checkDrawSpring.snapTo(0f)
            }
        }
        ensureFrameLoopRunning()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        lastFrameMs = 0L
        ensureFrameLoopRunning()
    }

    override fun onDetachedFromWindow() {
        frameLoopActive = false
        removeCallbacks(frameRunnable)
        super.onDetachedFromWindow()
    }

    private fun ensureFrameLoopRunning() {
        if (!frameLoopActive && isAttachedToWindow) {
            frameLoopActive = true
            lastFrameMs = SystemClock.uptimeMillis()
            postOnAnimation(frameRunnable)
        }
    }

    private fun stepPhysics(nowMs: Long, dt: Float) {
        orbScaleSpring.step(dt)
        listenIntensitySpring.step(dt)
        voiceEnergySpring.step(dt)
        checkDrawSpring.step(dt)

        if (isHoldingForOrbit && displayMode == DisplayMode.COMPACT_ORB) {
            val rawProgress = ((nowMs - holdStartedAtMs).toFloat() / holdDurationMs.toFloat()).coerceIn(0f, 1f)
            holdChargeSpring.target = rawProgress
        }
        holdChargeSpring.step(dt)

        if (displayMode == DisplayMode.ORBIT_MENU) {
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
        val r = micRadiusPx

        // Authentic Gemini Live palette: predominantly luminous Gemini Blue gliding smoothly into Indigo-Purple
        val rx = pillHalfWidthPx
        val ry = pillHalfHeightPx
        cachedOrbBodyShader = LinearGradient(
            cx - rx,
            cy - ry,
            cx + rx,
            cy + ry,
            intArrayOf(
                Color.parseColor("#1A73E8"), // Deep Google Gemini Blue
                Color.parseColor("#4285F4"), // Vibrant Gemini Blue (dominant)
                Color.parseColor("#38BDF8"), // Luminous Sky-Blue highlight
                Color.parseColor("#6366F1"), // Soft Gemini Indigo
                Color.parseColor("#7C3AED"), // Subtle Purple accent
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
                Color.argb(115, 255, 255, 255),
                Color.argb(38, 255, 255, 255),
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
                Color.argb(190, 26, 115, 232), // Google Blue
                Color.argb(195, 66, 133, 244), // Gemini Blue
                Color.argb(185, 56, 189, 248), // Bright Blue-Cyan glow
                Color.argb(175, 124, 58, 237), // Subtle Purple accent
                Color.argb(190, 26, 115, 232)
            ),
            null
        )
    }

    /**
     * Multi-pass feathered pill shadow (zero per-frame allocations) giving crisp fine 3D elevation.
     */
    private fun drawFinePillShadow(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        halfW: Float,
        halfH: Float,
        elevated: Boolean
    ) {
        val baseY = cy + dp(if (elevated) 5.2f else 3.4f)
        val extraScale = if (elevated) 1.25f else 1.0f
        // 4 ultra-fine concentric feathered shadow layers from wide soft ambient to crisp contact shadow
        val spreads = floatArrayOf(dp(8.5f) * extraScale, dp(5.2f) * extraScale, dp(2.8f) * extraScale, dp(1.1f))
        val yShifts = floatArrayOf(dp(2.6f), dp(1.6f), dp(0.8f), dp(0.2f))
        val alphas = intArrayOf(14, 22, 34, if (elevated) 56 else 48)

        for (i in spreads.indices) {
            val sp = spreads[i]
            val sw = halfW + sp * 0.85f
            val sh = halfH + sp * 0.72f
            val sy = baseY + yShifts[i]
            shadowPillRect.set(cx - sw, sy - sh, cx + sw, sy + sh)
            pillShadowLayerPaint.color = Color.argb(alphas[i], 6, 10, 28)
            canvas.drawRoundRect(shadowPillRect, sh, sh, pillShadowLayerPaint)
        }
    }

    private fun drawSoftShadow(canvas: Canvas, cx: Float, cy: Float, radius: Float, elevated: Boolean = false) {
        val offsetY = dp(if (elevated) 5.5f else 3.5f)
        val spread = radius * (if (elevated) 1.48f else 1.34f)
        shadowMatrix.setScale(spread, spread)
        shadowMatrix.postTranslate(cx, cy + offsetY)
        unitAmbientShadowShader.setLocalMatrix(shadowMatrix)
        ambientShadowPaint.shader = unitAmbientShadowShader
        ambientShadowPaint.alpha = if (elevated) 255 else 210
        canvas.drawCircle(cx, cy + offsetY, spread, ambientShadowPaint)

        val keyR = radius * 1.12f
        shadowMatrix.setScale(keyR, keyR)
        shadowMatrix.postTranslate(cx, cy + dp(2.2f))
        unitKeyShadowShader.setLocalMatrix(shadowMatrix)
        keyShadowPaint.shader = unitKeyShadowShader
        canvas.drawCircle(cx, cy + dp(2.2f), keyR, keyShadowPaint)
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

        val activeAmt = listenIntensitySpring.value.coerceIn(0f, 1.2f)
        val voice = voiceEnergySpring.value.coerceIn(0f, 1f)
        val charge = holdChargeSpring.value.coerceIn(0f, 1f)
        val state = dictationState

        val idleBreath = 1f + 0.020f * sin(animTimeSec * 2.4f)
        val listenBreath = 1f + 0.068f * sin(animTimeSec * 4.4f) + 0.085f * voice
        val breathScale = idleBreath + (listenBreath - idleBreath) * activeAmt.coerceAtMost(1f)
        val scale = orbScaleSpring.value * (if (isOrbitOpen) 1f else breathScale)
        val halfW = pillHalfWidthPx * scale
        val halfH = pillHalfHeightPx * scale
        val cornerR = halfH

        val auraShader = cachedAuraSweepShader!!

        // 1. Fine multi-layered 3D pill elevation shadow
        drawFinePillShadow(canvas, cx, cy, halfW, halfH, elevated = isOrbitOpen || activeAmt > 0.2f)

        // 2. Expanding pill-shaped Gemini Blue breathing ripples while listening
        if (activeAmt > 0.04f && !isOrbitOpen) {
            val phase1 = (animTimeSec * 0.85f) % 1f
            val phase2 = (animTimeSec * 0.85f + 0.5f) % 1f
            auraMatrix.setRotate((animTimeSec * 115f) % 360f, cx, cy)
            auraShader.setLocalMatrix(auraMatrix)
            outerBreathRingPaint.shader = auraShader

            for (phase in floatArrayOf(phase1, phase2)) {
                val expand = dp(2f) + phase * (dp(14f) + dp(5f) * voice)
                val rw = halfW + expand
                val rh = halfH + expand
                reusableRect.set(cx - rw, cy - rh, cx + rw, cy + rh)
                val ringAlpha = ((1f - phase) * (1f - phase) * 205f * activeAmt.coerceAtMost(1f)).toInt().coerceIn(0, 255)
                outerBreathRingPaint.alpha = ringAlpha
                outerBreathRingPaint.strokeWidth = dp(2.6f - 1.4f * phase)
                canvas.drawRoundRect(reusableRect, rh, rh, outerBreathRingPaint)
            }
            outerBreathRingPaint.alpha = 255
        }

        // 3. Soft breathing Gemini Blue pill glow halo
        val auraSpeed = 48f + 110f * activeAmt
        auraMatrix.setRotate((animTimeSec * auraSpeed) % 360f, cx, cy)
        auraShader.setLocalMatrix(auraMatrix)
        glowPaint.shader = auraShader
        val glowExpand = dp(3.5f) + dp(5.5f) * activeAmt + dp(3.5f) * voice
        reusableRect.set(cx - halfW - glowExpand, cy - halfH - glowExpand, cx + halfW + glowExpand, cy + halfH + glowExpand)
        glowPaint.alpha = (65 + 115 * activeAmt.coerceAtMost(1f)).toInt().coerceIn(0, 195)
        canvas.drawRoundRect(reusableRect, halfH + glowExpand, halfH + glowExpand, glowPaint)
        glowPaint.alpha = 255

        // 4. 3D Pill Body with the EXACT untouched animated Gemini Live Blue gradient fill
        val bodySpeed = when {
            state is DictationState.Processing -> 210f
            state is DictationState.Listening -> 125f + 80f * voice
            state is DictationState.Connecting -> 150f
            isHoldingForOrbit || isOrbitOpen -> 135f
            else -> 42f
        }
        val bodyShader = cachedOrbBodyShader!!
        if (state is DictationState.Feedback) {
            micFillPaint.shader = null
            micFillPaint.color = Color.parseColor(if (state.isError) "#DC2626" else "#10B981")
        } else {
            val drift = sin(animTimeSec * (1.4f + 1.8f * activeAmt)) * halfW * 0.38f
            bodyMatrix.setRotate((animTimeSec * bodySpeed) % 360f, cx, cy)
            bodyMatrix.postTranslate(drift, -drift * 0.35f)
            bodyShader.setLocalMatrix(bodyMatrix)
            micFillPaint.shader = bodyShader
        }
        pillRect.set(cx - halfW, cy - halfH, cx + halfW, cy + halfH)
        canvas.drawRoundRect(pillRect, cornerR, cornerR, micFillPaint)

        // 5. 3D Sculpted Pill Depth: top glass-cushion specular + bottom 3D curvature shade (no white outline!)
        canvas.save()
        canvas.scale(scale, scale, cx, cy)
        reusableRect.set(cx - pillHalfWidthPx, cy - pillHalfHeightPx, cx + pillHalfWidthPx, cy + pillHalfHeightPx)
        pillBevelPaint.shader = cachedBottomShadeShader
        canvas.drawRoundRect(reusableRect, pillHalfHeightPx, pillHalfHeightPx, pillBevelPaint)

        // Inset top specular cushion for unmistakable glossy 3D pill volume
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

        // Subtle animated Gemini Blue charge outline ONLY while holding to open the 5-button orbit
        if (charge > 0.04f && !isOrbitOpen) {
            val pad = dp(2.4f)
            reusableRect.set(cx - halfW - pad, cy - halfH - pad, cx + halfW + pad, cy + halfH + pad)
            chargeArcPaint.shader = auraShader
            chargeArcPaint.alpha = (220 * charge).toInt().coerceIn(0, 220)
            canvas.drawRoundRect(reusableRect, cornerR + pad, cornerR + pad, chargeArcPaint)
            chargeArcPaint.alpha = 255
        }

        // 6. Center Glyph: Feedback checkmark / error OR crisp 3D-lifted Nano Banana VoiceFlow emblem
        if (state is DictationState.Feedback) {
            if (!state.isError) {
                val p = checkDrawSpring.value.coerceIn(0f, 1f)
                feedbackGlyphPaint.color = Color.WHITE
                val x1 = cx - dp(6.4f)
                val y1 = cy + dp(0.4f)
                val x2 = cx - dp(1.6f)
                val y2 = cy + dp(5.4f)
                val x3 = cx + dp(7.2f)
                val y3 = cy - dp(5.0f)
                val seg1 = (p / 0.45f).coerceIn(0f, 1f)
                if (seg1 > 0f) {
                    canvas.drawLine(x1, y1, x1 + (x2 - x1) * seg1, y1 + (y2 - y1) * seg1, feedbackGlyphPaint)
                }
                val seg2 = ((p - 0.45f) / 0.55f).coerceIn(0f, 1f)
                if (seg2 > 0f) {
                    canvas.drawLine(x2, y2, x2 + (x3 - x2) * seg2, y2 + (y3 - y2) * seg2, feedbackGlyphPaint)
                }
            } else {
                feedbackGlyphPaint.color = Color.WHITE
                canvas.drawLine(cx, cy - dp(5.4f), cx, cy + dp(1.8f), feedbackGlyphPaint)
                canvas.drawPoint(cx, cy + dp(5.6f), feedbackGlyphPaint)
            }
        } else {
            canvas.save()
            val emblemTilt = when {
                isOrbitOpen -> 3.5f * sin(animTimeSec * 2.8f)
                state is DictationState.Processing -> 8f * sin(animTimeSec * 5.2f)
                state is DictationState.Listening -> 4.5f * sin(animTimeSec * 3.8f)
                else -> charge * 12f + 1.5f * sin(animTimeSec * 1.8f)
            }
            val emblemPulse = scale * (1f + 0.042f * sin(animTimeSec * 3.4f) + 0.11f * voice)
            canvas.translate(cx, cy)
            canvas.rotate(emblemTilt)
            canvas.scale(emblemPulse, emblemPulse)

            val bmp = emblemBitmap
            if (bmp != null) {
                // Square 256x256 bitmap containing the 2:1 emblem -> 46dp draw box renders crisp ~39dp x 20dp emblem
                val half = dp(23f)
                // Fine soft inner drop shadow behind the white emblem for crisp 3D pop
                reusableRect.set(-half, -half + dp(1.4f), half, half + dp(1.4f))
                canvas.drawBitmap(bmp, null, reusableRect, emblemShadowPaint)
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

        // NO guiding lines & NO track ring — pure floating animated Google-color icon orbs with soft shadows!
        for (i in localSatellites.indices.take(5)) {
            val sat = localSatellites[i]
            val bloom = satBloomSprings[i].value.coerceIn(0f, 1.35f)
            if (bloom <= 0.03f) continue

            val sx = cx + (sat.centerX - cx) * bloom + satMagXSprings[i].value
            val sy = cy + (sat.centerY - cy) * bloom + satMagYSprings[i].value
            val isHovered = hoveredStyle == sat.style
            val radius = satelliteRadiusPx * satScaleSprings[i].value * bloom.coerceAtMost(1f)

            // Soft floating elevation shadow beneath each Google-color satellite
            drawSoftShadow(canvas, sx, sy, radius, elevated = isHovered)

            // Animated rotating/drifting Google-brand gradient background fill (borderless!)
            val shader = googleSatShaders[i % googleSatShaders.size]
            val angle = (animTimeSec * (58f + i * 11f) + i * 40f) % 360f
            satShaderMatrix.setRotate(angle)
            satShaderMatrix.postTranslate(sx, sy)
            shader.setLocalMatrix(satShaderMatrix)
            satFillPaint.shader = shader
            canvas.drawCircle(sx, sy, radius, satFillPaint)

            // Subtle glossy top-left specular highlight (zero per-frame allocation)
            drawGlassSpecular(canvas, sx, sy, radius)

            // Centered bold white modern icon ONLY (zero text labels inside the circle!)
            val glyphScale = satScaleSprings[i].value.coerceIn(0.92f, 1.24f) * bloom.coerceAtMost(1f)
            canvas.save()
            canvas.scale(glyphScale, glyphScale, sx, sy)
            drawModernStyleIcon(canvas, sat.style, sx, sy)
            canvas.restore()
        }

        // Main Gemini Live orb on top
        drawGeminiOrb(canvas, cx, cy, isOrbitOpen = true)

        // Subtle hover tooltip pill ONLY when finger slides onto an icon
        val activeHover = hoveredStyle
        val tipP = tooltipSpring.value.coerceIn(0f, 1.2f)
        if (activeHover != null && tipP > 0.05f) {
            val isLiveNow = dictationState is DictationState.Listening || dictationState is DictationState.Connecting
            val actionSuffix = when {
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
                // Crisp dual sparkle (modern Polish / Enhance icon)
                buildStarPathInto(polishPath, cx - dp(1.2f), cy + dp(0.8f), dp(7.6f))
                satGlyphPaint.style = Paint.Style.FILL
                canvas.drawPath(polishPath, satGlyphPaint)
                buildStarPathInto(polishPath, cx + dp(5.8f), cy - dp(5.4f), dp(3.0f))
                canvas.drawPath(polishPath, satGlyphPaint)
            }
            RefinementStyle.PROFESSIONAL -> {
                // Clean rounded briefcase
                reusableRect.set(cx - dp(7.2f), cy - dp(3.8f), cx + dp(7.2f), cy + dp(5.8f))
                canvas.drawRoundRect(reusableRect, dp(2.2f), dp(2.2f), satGlyphPaint)
                reusableRect.set(cx - dp(3.0f), cy - dp(6.8f), cx + dp(3.0f), cy - dp(3.8f))
                canvas.drawRoundRect(reusableRect, dp(1.2f), dp(1.2f), satGlyphPaint)
                canvas.drawLine(cx - dp(7.0f), cy + dp(0.6f), cx + dp(7.0f), cy + dp(0.6f), satGlyphPaint)
            }
            RefinementStyle.CASUAL -> {
                // Sleek rounded chat bubble with smile curve
                reusableRect.set(cx - dp(7.5f), cy - dp(6.2f), cx + dp(7.5f), cy + dp(4.6f))
                canvas.drawRoundRect(reusableRect, dp(4.8f), dp(4.8f), satGlyphPaint)
                canvas.drawLine(cx - dp(2.5f), cy + dp(4.6f), cx - dp(5.2f), cy + dp(7.6f), satGlyphPaint)
                reusableRect.set(cx - dp(3.2f), cy - dp(2.2f), cx + dp(3.2f), cy + dp(1.8f))
                canvas.drawArc(reusableRect, 15f, 150f, false, satGlyphPaint)
            }
            RefinementStyle.COMPACT -> {
                // Crisp inward-pointing minimize/compress chevrons
                canvas.drawLine(cx - dp(7.4f), cy - dp(4.2f), cx - dp(2.2f), cy, satGlyphPaint)
                canvas.drawLine(cx - dp(7.4f), cy + dp(4.2f), cx - dp(2.2f), cy, satGlyphPaint)
                canvas.drawLine(cx + dp(7.4f), cy - dp(4.2f), cx + dp(2.2f), cy, satGlyphPaint)
                canvas.drawLine(cx + dp(7.4f), cy + dp(4.2f), cx + dp(2.2f), cy, satGlyphPaint)
            }
            RefinementStyle.ELABORATE -> {
                // Crisp outward-expanding lines / plus-detail bars
                canvas.drawLine(cx - dp(7.2f), cy - dp(5.0f), cx + dp(7.2f), cy - dp(5.0f), satGlyphPaint)
                canvas.drawLine(cx - dp(7.2f), cy, cx + dp(7.2f), cy, satGlyphPaint)
                canvas.drawLine(cx - dp(7.2f), cy + dp(5.0f), cx + dp(1.5f), cy + dp(5.0f), satGlyphPaint)
                canvas.drawLine(cx + dp(5.2f), cy + dp(2.6f), cx + dp(5.2f), cy + dp(7.4f), satGlyphPaint)
                canvas.drawLine(cx + dp(2.8f), cy + dp(5.0f), cx + dp(7.6f), cy + dp(5.0f), satGlyphPaint)
            }
            RefinementStyle.NONE -> Unit
        }
    }
}
