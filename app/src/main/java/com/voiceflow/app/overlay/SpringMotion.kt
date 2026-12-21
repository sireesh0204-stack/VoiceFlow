package com.voiceflow.app.overlay

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Real-time critically/under-damped harmonic spring integrator (Remotion/Apple-style spring physics)
 * for smooth 60/120Hz Choreographer-driven animations on Canvas and overlays.
 */
class SpringValue(
    initial: Float = 0f,
    private val stiffness: Float = 420f,
    private val dampingRatio: Float = 0.74f
) {
    var value: Float = initial
        private set
    var velocity: Float = 0f
        private set
    var target: Float = initial

    private val damping: Float = 2f * dampingRatio * sqrt(stiffness)

    val isSettled: Boolean
        get() = abs(target - value) < SETTLE_EPSILON && abs(velocity) < VELOCITY_EPSILON

    fun snapTo(newValue: Float) {
        value = newValue
        target = newValue
        velocity = 0f
    }

    fun impulse(deltaVelocity: Float) {
        velocity += deltaVelocity
    }

    /**
     * Advances the spring by [dtSeconds], sub-stepping for numerical stability at any frame rate.
     */
    fun step(dtSeconds: Float): Float {
        if (isSettled) {
            value = target
            velocity = 0f
            return value
        }
        val clampedDt = dtSeconds.coerceIn(0.001f, 0.05f)
        val subSteps = if (clampedDt > 0.016f) 2 else 1
        val h = clampedDt / subSteps

        repeat(subSteps) {
            val force = -stiffness * (value - target)
            val drag = -damping * velocity
            val accel = force + drag
            velocity += accel * h
            value += velocity * h
        }

        if (isSettled) {
            value = target
            velocity = 0f
        }
        return value
    }

    companion object {
        private const val SETTLE_EPSILON = 0.0015f
        private const val VELOCITY_EPSILON = 0.008f

        fun snappy(initial: Float = 0f): SpringValue =
            SpringValue(initial = initial, stiffness = 520f, dampingRatio = 0.70f)

        fun silky(initial: Float = 0f): SpringValue =
            SpringValue(initial = initial, stiffness = 310f, dampingRatio = 0.84f)

        fun magnetic(initial: Float = 0f): SpringValue =
            SpringValue(initial = initial, stiffness = 460f, dampingRatio = 0.66f)

        fun audioEnvelope(initial: Float = 0f): SpringValue =
            SpringValue(initial = initial, stiffness = 260f, dampingRatio = 0.78f)
    }
}
