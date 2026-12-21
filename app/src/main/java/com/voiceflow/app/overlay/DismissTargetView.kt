package com.voiceflow.app.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.SystemClock
import android.view.View

/**
 * 120Hz spring-animated bottom-center "×" kill target that slides up whenever
 * the user drags the floating Gemini orb. Dropping the orb onto this target
 * closes the floating button cleanly regardless of which app is open.
 */
class DismissTargetView(context: Context) : View(context) {

    private val density = resources.displayMetrics.density
    private fun dp(v: Float): Float = v * density

    private val baseRadiusPx = dp(27f)

    private val entrySpring = SpringValue.snappy(0f)
    private val hoverSpring = SpringValue.magnetic(0f)

    private var lastFrameMs: Long = 0L
    private var loopRunning: Boolean = false
    private var isHovered: Boolean = false

    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val redGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val xPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = dp(2.6f)
        strokeCap = Paint.Cap.ROUND
    }

    private val frameRunnable = object : Runnable {
        override fun run() {
            if (!isAttachedToWindow) {
                loopRunning = false
                return
            }
            val now = SystemClock.uptimeMillis()
            val dt = if (lastFrameMs == 0L) 0.0083f else ((now - lastFrameMs) / 1000f).coerceIn(0.003f, 0.04f)
            lastFrameMs = now

            entrySpring.step(dt)
            hoverSpring.step(dt)
            invalidate()

            if (!entrySpring.isSettled || !hoverSpring.isSettled) {
                postOnAnimation(this)
            } else {
                loopRunning = false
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
        removeCallbacks(frameRunnable)
        super.onDetachedFromWindow()
    }

    private fun startLoop() {
        if (!loopRunning && isAttachedToWindow) {
            loopRunning = true
            lastFrameMs = SystemClock.uptimeMillis()
            postOnAnimation(frameRunnable)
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

        // Soft elevation shadow
        shadowPaint.shader = RadialGradient(
            cx,
            cy + dp(3.5f),
            r * 1.45f,
            intArrayOf(Color.argb(120, 0, 0, 0), Color.argb(0, 0, 0, 0)),
            floatArrayOf(0.45f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy + dp(3.5f), r * 1.45f, shadowPaint)

        // Vibrant red aura glow as the orb enters the kill target
        if (hover > 0.02f) {
            redGlowPaint.shader = RadialGradient(
                cx,
                cy,
                r * 1.65f,
                intArrayOf(
                    Color.argb((155 * hover.coerceAtMost(1f)).toInt(), 239, 68, 68),
                    Color.argb(0, 239, 68, 68)
                ),
                floatArrayOf(0.4f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, r * 1.65f, redGlowPaint)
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
