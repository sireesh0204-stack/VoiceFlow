package com.voiceflow.app.ime

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.Build
import android.view.Choreographer
import android.widget.LinearLayout
import com.voiceflow.app.R
import com.voiceflow.app.data.AppThemeMode
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Vertical `LinearLayout` root for BOTH the VoiceFlow keyboard and Quick Notes/Scratchpad.
 *
 * Renders the real Blender 5.3 Cycles raytraced **3D Warm Espresso Dot-Grid architectural plate**
 * seamlessly via a single cached `BitmapShader` (zero per-frame allocations at 120Hz), layered
 * with warm upper-left studio spotlight, subtle dark radial edge vignette, and a living
 * warm champagne-amber breathing glow radiating gently from the mic pill.
 *
 * Because it IS the `WRAP_CONTENT` root container, its measured height is strictly bounded by
 * `[topBar] + [deckHost] + [bottomDock] + [padding]` — it can never stretch full-screen in
 * immersive apps like Instagram Stories.
 */
class AuroraKeyboardRootLayout(context: Context) : LinearLayout(context) {

    private var themeMode: AppThemeMode = AppThemeMode.GRAPHITE
    private var baseColorInt: Int = Color.parseColor("#181512")

    private var originXFrac: Float = 0.50f
    private var originYFrac: Float = 0.86f
    private var originPxX: Float = Float.NaN
    private var originPxY: Float = Float.NaN

    private var targetActive: Float = 0f
    private var currentActive: Float = 0f
    private var phaseSec: Float = 0f
    private var isRunning: Boolean = false
    private var frameLoopActive: Boolean = false
    private var lastFrameNanos: Long = 0L

    private val tilePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val spotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val vignettePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val themeVeilPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowMatrix = Matrix()

    // Cached dimensions for radial gradient rebuilds only when size changes
    private var cachedW: Float = -1f
    private var cachedH: Float = -1f
    private var cachedTheme: AppThemeMode? = null

    private val unitGlowShader = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(
            Color.argb(215, 232, 196, 134), // Warm champagne gold core
            Color.argb(120, 200, 155, 91),  // Burnished bronze mid
            Color.argb(28, 128, 102, 74),   // Soft espresso warmth
            Color.argb(0, 128, 102, 74)
        ),
        floatArrayOf(0f, 0.36f, 0.72f, 1f),
        Shader.TileMode.CLAMP
    )

    private val unitHaloShader = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(
            Color.argb(145, 245, 236, 220), // Soft ceramic ivory whisper
            Color.argb(42, 200, 155, 91),
            Color.argb(0, 200, 155, 91)
        ),
        floatArrayOf(0f, 0.50f, 1f),
        Shader.TileMode.CLAMP
    )

    init {
        orientation = VERTICAL
        setWillNotDraw(false)
        clipChildren = false
        clipToPadding = false

        // Decode & scale the seamless Blender 3D dot-grid tile ONCE (4x4 dots per tile -> 18dp pitch)
        val rawTile = runCatching {
            BitmapFactory.decodeResource(context.resources, R.drawable.bg_espresso_dotgrid_tile_3d)
        }.getOrNull()
        if (rawTile != null) {
            val targetPx = (72f * context.resources.displayMetrics.density).roundToInt().coerceAtLeast(64)
            val scaled = if (rawTile.width == targetPx && rawTile.height == targetPx) {
                rawTile
            } else {
                Bitmap.createScaledBitmap(rawTile, targetPx, targetPx, true).also {
                    if (it !== rawTile) rawTile.recycle()
                }
            }
            tilePaint.shader = BitmapShader(scaled, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        }

        setThemeMode(AppThemeMode.GRAPHITE)
    }

    fun setThemeMode(mode: AppThemeMode) {
        themeMode = mode
        baseColorInt = when (mode) {
            AppThemeMode.PITCH_BLACK -> Color.parseColor("#000000")
            AppThemeMode.GRAPHITE -> Color.parseColor("#181512")
            AppThemeMode.TITANIUM_GLASS -> Color.parseColor("#141922")
        }
        cachedTheme = null
        invalidate()
    }

    fun setActive(active: Boolean) {
        targetActive = if (active) 1f else 0f
    }

    fun setOriginPx(x: Float, y: Float) {
        originPxX = x
        originPxY = y
        invalidate()
    }

    fun setRunning(running: Boolean) {
        isRunning = running
        if (running) {
            ensureLoop()
        } else {
            stopLoop()
        }
    }

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!isRunning || !isAttachedToWindow) {
                frameLoopActive = false
                lastFrameNanos = 0L
                return
            }
            val dt = if (lastFrameNanos == 0L) {
                0.016f
            } else {
                ((frameTimeNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0.002f, 0.05f)
            }
            lastFrameNanos = frameTimeNanos

            currentActive += (targetActive - currentActive) * (dt * 6f).coerceIn(0f, 1f)
            val speed = 0.52f + 0.58f * currentActive
            phaseSec = (phaseSec + dt * speed) % 10_000f
            invalidate()
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    private fun ensureLoop() {
        if (isRunning && isAttachedToWindow && !frameLoopActive) {
            frameLoopActive = true
            lastFrameNanos = 0L
            Choreographer.getInstance().postFrameCallback(frameCallback)
        }
    }

    private fun stopLoop() {
        if (frameLoopActive) {
            frameLoopActive = false
            lastFrameNanos = 0L
            Choreographer.getInstance().removeFrameCallback(frameCallback)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        ensureLoop()
    }

    override fun onDetachedFromWindow() {
        stopLoop()
        super.onDetachedFromWindow()
    }

    private fun ensureSizeShaders(w: Float, h: Float) {
        if (cachedW == w && cachedH == h && cachedTheme == themeMode) return
        cachedW = w
        cachedH = h
        cachedTheme = themeMode

        val maxDim = max(w, h).coerceAtLeast(1f)
        val spotColor = when (themeMode) {
            AppThemeMode.GRAPHITE -> Color.argb(52, 255, 245, 228)
            AppThemeMode.TITANIUM_GLASS -> Color.argb(38, 232, 238, 247)
            AppThemeMode.PITCH_BLACK -> Color.TRANSPARENT
        }
        spotPaint.shader = RadialGradient(
            w * 0.28f, h * 0.16f, maxDim * 0.72f,
            intArrayOf(spotColor, Color.argb(Color.alpha(spotColor) / 3, Color.red(spotColor), Color.green(spotColor), Color.blue(spotColor)), Color.TRANSPARENT),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP
        )

        vignettePaint.shader = RadialGradient(
            w * 0.36f, h * 0.28f, maxDim * 0.92f,
            intArrayOf(Color.TRANSPARENT, Color.argb(46, 10, 8, 7), Color.argb(173, 8, 7, 6)),
            floatArrayOf(0f, 0.54f, 1f),
            Shader.TileMode.CLAMP
        )

        themeVeilPaint.shader = when (themeMode) {
            AppThemeMode.TITANIUM_GLASS -> RadialGradient(
                w * 0.34f, h * 0.24f, maxDim * 0.90f,
                intArrayOf(Color.argb(120, 19, 27, 41), Color.argb(162, 11, 15, 23)),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
            else -> null
        }
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 1f || h <= 1f) return

        ensureSizeShaders(w, h)
        val ox = if (!originPxX.isNaN()) originPxX else w * originXFrac
        val oy = if (!originPxY.isNaN()) originPxY else h * originYFrac

        // 1. Base solid tone + real Blender 3D seamless dot-grid plate
        canvas.drawColor(baseColorInt)
        if (tilePaint.shader != null) {
            canvas.drawRect(0f, 0f, w, h, tilePaint)
        }

        // 2. Theme-aware studio light & radial vignette
        when (themeMode) {
            AppThemeMode.PITCH_BLACK -> {
                canvas.drawColor(Color.argb(208, 0, 0, 0))
            }
            AppThemeMode.TITANIUM_GLASS -> {
                canvas.drawRect(0f, 0f, w, h, themeVeilPaint)
                canvas.drawRect(0f, 0f, w, h, spotPaint)
            }
            AppThemeMode.GRAPHITE -> {
                canvas.drawRect(0f, 0f, w, h, vignettePaint)
                canvas.drawRect(0f, 0f, w, h, spotPaint)
            }
        }

        // 3. Living warm champagne-amber breathing glow radiating gently from the mic pill
        val t = phaseSec
        val breath = (0.5f + 0.5f * sin(t * 2.15f)).coerceIn(0f, 1f)
        val maxDim = max(w, h)
        val glowScale = when (themeMode) {
            AppThemeMode.PITCH_BLACK -> 0.55f
            AppThemeMode.TITANIUM_GLASS -> 0.72f
            AppThemeMode.GRAPHITE -> 1.0f
        }

        val rMain = maxDim * (0.54f + 0.20f * currentActive + 0.06f * breath)
        val alphaMain = ((26f + 16f * breath) + (78f + 22f * breath) * currentActive) * glowScale
        glowMatrix.setScale(rMain, rMain * 0.78f)
        glowMatrix.postTranslate(ox, oy)
        unitGlowShader.setLocalMatrix(glowMatrix)
        glowPaint.shader = unitGlowShader
        glowPaint.alpha = alphaMain.roundToInt().coerceIn(0, 155)
        canvas.drawRect(0f, 0f, w, h, glowPaint)

        // Subtle secondary expanding wave ring during active recording
        if (currentActive > 0.04f) {
            val driftX = ox + sin(t * 1.15f) * w * 0.14f
            val rHalo = maxDim * (0.34f + 0.16f * breath)
            glowMatrix.setScale(rHalo, rHalo * 0.65f)
            glowMatrix.postTranslate(driftX, oy - h * 0.06f)
            unitHaloShader.setLocalMatrix(glowMatrix)
            glowPaint.shader = unitHaloShader
            glowPaint.alpha = ((48f + 28f * breath) * currentActive * glowScale).roundToInt().coerceIn(0, 105)
            canvas.drawRect(0f, 0f, w, h, glowPaint)
        }
        glowPaint.alpha = 255
    }
}
