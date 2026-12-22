package com.voiceflow.app

import com.voiceflow.app.overlay.OverlayAnchorCalculator
import com.voiceflow.app.overlay.RadialOrbitView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayAnchorAndFluidGradientTest {

    @Test
    fun `pill resting above keyboard keeps exact same Y when keyboard opens and closes`() {
        val screenH = 2400
        val heightPx = 288
        val statusBarPx = 80
        val clearancePx = 42

        val yClosed = OverlayAnchorCalculator.computeTargetY(
            restingCenterYFraction = 0.38f,
            heightPx = heightPx,
            statusBarHeightPx = statusBarPx,
            screenHeightPx = screenH,
            imeTopPx = null,
            clearanceAboveImePx = clearancePx
        )

        val yOpen = OverlayAnchorCalculator.computeTargetY(
            restingCenterYFraction = 0.38f,
            heightPx = heightPx,
            statusBarHeightPx = statusBarPx,
            screenHeightPx = screenH,
            imeTopPx = 1520,
            clearanceAboveImePx = clearancePx
        )

        assertEquals(yClosed, yOpen)
    }

    @Test
    fun `pill resting near bottom dodges above keyboard and returns when closed`() {
        val screenH = 2400
        val heightPx = 288
        val statusBarPx = 80
        val clearancePx = 42
        val imeTopPx = 1500

        val yClosed = OverlayAnchorCalculator.computeTargetY(
            restingCenterYFraction = 0.80f,
            heightPx = heightPx,
            statusBarHeightPx = statusBarPx,
            screenHeightPx = screenH,
            imeTopPx = null,
            clearanceAboveImePx = clearancePx
        )

        val yOpen = OverlayAnchorCalculator.computeTargetY(
            restingCenterYFraction = 0.80f,
            heightPx = heightPx,
            statusBarHeightPx = statusBarPx,
            screenHeightPx = screenH,
            imeTopPx = imeTopPx,
            clearanceAboveImePx = clearancePx
        )

        assertEquals(imeTopPx - heightPx - clearancePx, yOpen)
        assertTrue(yOpen < yClosed)
    }

    @Test
    fun `meaningful IME height rejects sliver frames during animation`() {
        assertFalse(OverlayAnchorCalculator.isMeaningfulImeHeight(imeHeightPx = 80, screenHeightPx = 2400))
        assertFalse(OverlayAnchorCalculator.isMeaningfulImeHeight(imeHeightPx = 220, screenHeightPx = 2400))
        assertTrue(OverlayAnchorCalculator.isMeaningfulImeHeight(imeHeightPx = 850, screenHeightPx = 2400))
    }

    @Test
    fun `emblem size is halved to 23dp`() {
        assertEquals(23f, RadialOrbitView.EMBLEM_DRAW_SIZE_DP, 0.001f)
    }

    @Test
    fun `fluid gradient phase keeps advancing when idle and accelerates when active`() {
        val start = 12.5f
        val idleNext = RadialOrbitView.advanceGradientPhase(start, dtSec = 0.016f, activeAmount = 0f)
        val activeNext = RadialOrbitView.advanceGradientPhase(start, dtSec = 0.016f, activeAmount = 1f)

        assertTrue("Idle gradient must keep moving forward", idleNext > start)
        assertTrue("Active gradient must flow smoothly faster than idle", activeNext > idleNext)
    }
}
