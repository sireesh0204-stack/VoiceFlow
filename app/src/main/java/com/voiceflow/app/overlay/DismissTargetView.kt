package com.voiceflow.app.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.Build
import android.view.Choreographer
import android.view.View

/**
 * Zero-allocation 120Hz Choreographer spring-animated bottom-center "×" kill target
 * that slides up whenever the user drags the floating Gemini pill.
 */
class DismissTargetView(context: Context) : View(context) {

    private val density = resources.displayMetrics.density
    private fun dp(v: Float): Float = v * density

    private val baseRadiusPx = dp(27f)

    private val entrySpring = SpringValue.snappy(0f)
    private val hoverSpring = SpringValue.magnetic(0f)

    private var lastFrameNanos: Long = 0L
    private var loopRunning: Boolean = false
    private var isHovered: Boolean = false

    // Pre-allocated unit shaders + matrix (zero allocations inside onDraw at 120Hz!)
    private val shaderMatrix = Matrix()
    private val unitShadowShader = RadialGradient(
        0f,
        0f,
        1f,
        intArrayOf(Color.argb(120, 0, 0, 0), Color.argb(0, 0, 0, 0)),
        floatArrayOf(0.45f, 1f),
        Shader.TileMode.CLAMP
    )
    private val unitRedGlowShader = RadialGradient(
        0f,
        0f,
        1f,
        intArrayOf(Color.argb(155, 239, 68, 68), Color.argb(0, 239, 68, 68)),
        floatArrayOf(0.4f, 1f),
        Shader.TileMode.CLAMP
    )

    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = unitShadowShader
    }
    private val redGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = unitRedGlowShader
    }
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val xPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = dp(2.6f)
        strokeCap = Paint.Cap.ROUND
    }

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!isAttachedToWindow) {
                loopRunning = false
                lastFrameNanos = 0L
                updateRequestedFrameRate(high = false)
                return
            }
            val dt = if (lastFrameNanos == 0L) {
                0.008333f
            } else {
                ((frameTimeNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0.002f, 0.04f)
            }
            lastFrameNanos = frameTimeNanos

            entrySpring.step(dt)
            hoverSpring.step(dt)
            invalidate()

            if (!entrySpring.isSettled || !hoverSpring.isSettled) {
                Choreographer.getInstance().postFrameCallback(this)
            } else {
                loopRunning = false
                lastFrameNanos = 0L
                updateRequestedFrameRate(high = false)
            }
        }
    }

    private fun updateRequestedFrameRate(high: Boolean) {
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

    fun animateIn() {
        isHovered = false
        entrySpring.snapTo(0f)
        entrySpring.target = 1f
        entrySpring.impulse(3.2f)
        hoverSpring.snapTo(0f)
        hoverSpring.target = 0f
        startLoop()
    }

    fun setKillHovered(hovered: Boolean) {
        if (isHovered == hovered) return
        isHovered = hovered
        hoverSpring.target = if (hovered) 1f else 0f
        if (hovered) hoverSpring.impulse(3.0f)
        startLoop()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startLoop()
    }

    override fun onDetachedFromWindow() {
        loopRunning = false
        lastFrameNanos = 0L
        Choreographer.getInstance().removeFrameCallback(frameCallback)
        updateRequestedFrameRate(high = false)
        super.onDetachedFromWindow()
    }

    private fun startLoop() {
        if (!loopRunning && isAttachedToWindow) {
            loopRunning = true
            lastFrameNanos = 0L
            updateRequestedFrameRate(high = true)
            Choreographer.getInstance().postFrameCallback(frameCallback)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val entry = entrySpring.value.coerceIn(0f, 1.3f)
        if (entry <= 0.02f) return
        val hover = hoverSpring.value.coerceIn(0f, 1.3f)

        val cx = width / 2f
        val slideOffset = (1f - entry.coerceAtMost(1f)) * dp(36f)
        val cy = height / 2f + slideOffset
        val r = baseRadiusPx * (0.75f + 0.25f * entry.coerceAtMost(1f)) * (1f + 0.20f * hover)

        // Soft elevation shadow (zero-allocation cached unit shader)
        val shadowR = r * 1.45f
        val shadowY = cy + dp(3.5f)
        shaderMatrix.setScale(shadowR, shadowR)
        shaderMatrix.postTranslate(cx, shadowY)
        unitShadowShader.setLocalMatrix(shaderMatrix)
        canvas.drawCircle(cx, shadowY, shadowR, shadowPaint)

        // Vibrant red aura glow as the orb enters the kill target
        if (hover > 0.02f) {
            val glowR = r * 1.65f
            shaderMatrix.setScale(glowR, glowR)
            shaderMatrix.postTranslate(cx, cy)
            unitRedGlowShader.setLocalMatrix(shaderMatrix)
            redGlowPaint.alpha = (255 * hover.coerceAtMost(1f)).toInt()
            canvas.drawCircle(cx, cy, glowR, redGlowPaint)
        }

        // Smooth color blend: translucent dark charcoal -> vivid Google Red (#EA4335) on hover
        val h = hover.coerceIn(0f, 1f)
        val bgR = (20 + (234 - 20) * h).toInt()
        val bgG = (24 + (67 - 24) * h).toInt()
        val bgB = (36 + (53 - 36) * h).toInt()
        bgPaint.color = Color.argb((225 + 30 * h).toInt(), bgR, bgG, bgB)
        canvas.drawCircle(cx, cy, r, bgPaint)

        // Bold crisp white × icon
        val arm = dp(7.6f) * (1f + 0.14f * hover)
        canvas.drawLine(cx - arm, cy - arm, cx + arm, cy + arm, xPaint)
        canvas.drawLine(cx + arm, cy - arm, cx - arm, cy + arm, xPaint)
    }
}
