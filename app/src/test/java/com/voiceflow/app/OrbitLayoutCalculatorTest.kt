package com.voiceflow.app

import com.voiceflow.app.data.RefinementStyle
import com.voiceflow.app.overlay.OrbitLayoutCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class OrbitLayoutCalculatorTest {

    @Test
    fun `places all 5 orbiting buttons inside screen bounds for right, left, and center anchors`() {
        val screenW = 1080f
        val screenH = 2220f
        val orbitR = 240f
        val satR = 64f
        val margin = 24f
        val topSafe = 140f

        val anchors = listOf(
            1000f to 1350f, // Right edge above keyboard
            80f to 1350f,   // Left edge above keyboard
            540f to 1350f   // Center above keyboard
        )

        for ((mx, my) in anchors) {
            val sats = OrbitLayoutCalculator.computeSatellites(
                micCenterX = mx,
                micCenterY = my,
                screenWidth = screenW,
                screenHeight = screenH,
                orbitRadiusPx = orbitR,
                satelliteRadiusPx = satR,
                edgeMarginPx = margin,
                topSafePx = topSafe
            )
            assertEquals(5, sats.size)
            assertEquals(RefinementStyle.ORBIT_STYLES, sats.map { it.style })

            // Every satellite must stay strictly inside visible screen bounds
            for (sat in sats) {
                assertTrue("Left bound violated", sat.centerX - satR >= margin - 0.5f)
                assertTrue("Right bound violated", sat.centerX + satR <= screenW - margin + 0.5f)
                assertTrue("Top bound violated", sat.centerY - satR >= topSafe - 0.5f)
                assertTrue("Bottom bound violated", sat.centerY + satR <= screenH - margin + 0.5f)
            }

            // Adjacent satellites must not overlap
            for (i in 0 until sats.size - 1) {
                val dist = hypot(
                    (sats[i + 1].centerX - sats[i].centerX).toDouble(),
                    (sats[i + 1].centerY - sats[i].centerY).toDouble()
                )
                assertTrue("Adjacent satellites overlap: dist=$dist", dist >= satR * 1.8)
            }
        }
    }

    @Test
    fun `hitTestSatellite selects closest satellite and respects center dead zone`() {
        val sats = OrbitLayoutCalculator.computeSatellites(
            micCenterX = 980f,
            micCenterY = 1350f,
            screenWidth = 1080f,
            screenHeight = 2220f,
            orbitRadiusPx = 240f,
            satelliteRadiusPx = 64f,
            edgeMarginPx = 24f,
            topSafePx = 140f
        )

        // Touching center mic returns null
        assertNull(
            OrbitLayoutCalculator.hitTestSatellite(
                rawX = 985f,
                rawY = 1355f,
                micCenterX = 980f,
                micCenterY = 1350f,
                centerDeadZonePx = 80f,
                satellites = sats,
                hitRadiusPx = 105f
            )
        )

        // Touching near each satellite selects that exact style
        for (sat in sats) {
            val hit = OrbitLayoutCalculator.hitTestSatellite(
                rawX = sat.centerX + 10f,
                rawY = sat.centerY - 8f,
                micCenterX = 980f,
                micCenterY = 1350f,
                centerDeadZonePx = 80f,
                satellites = sats,
                hitRadiusPx = 105f
            )
            assertEquals(sat.style, hit)
        }
    }
}
