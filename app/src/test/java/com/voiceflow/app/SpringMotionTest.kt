package com.voiceflow.app

import com.voiceflow.app.overlay.SpringValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpringMotionTest {

    @Test
    fun `snappy spring overshoots slightly and settles cleanly on target`() {
        val spring = SpringValue.snappy(0f)
        spring.target = 1f

        var peak = 0f
        repeat(120) {
            val v = spring.step(1f / 60f)
            if (v > peak) peak = v
        }

        assertTrue("Expected subtle elastic overshoot (> 1.0), got $peak", peak > 1.01f)
        assertTrue("Expected spring to settle within 2s", spring.isSettled)
        assertEquals(1f, spring.value, 0.002f)
    }

    @Test
    fun `silky spring converges smoothly without instability on variable frame rates`() {
        val spring = SpringValue.silky(0f)
        spring.target = 1f

        // Simulate mixed 120Hz (8ms) and dropped 30Hz (33ms) frames
        repeat(60) { i ->
            val dt = if (i % 5 == 0) 0.033f else 0.0083f
            val v = spring.step(dt)
            assertTrue("Value must remain finite", v.isFinite())
        }

        assertEquals(1f, spring.value, 0.02f)
    }
}
