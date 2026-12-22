package com.voiceflow.app.overlay

import kotlin.math.roundToInt

/**
 * Pure JVM-testable vertical anchor math for the floating VoiceFlow pill.
 *
 * Key property: when the pill rests comfortably above the soft keyboard, opening or closing
 * the keyboard produces the exact same target Y (zero vertical jump). Only when the keyboard
 * would actually overlap the pill does it glide smoothly up to clear the IME top edge.
 */
object OverlayAnchorCalculator {
    const val DEFAULT_RESTING_Y_FRACTION = 0.48f
    const val MIN_RESTING_Y_FRACTION = 0.12f
    const val MAX_RESTING_Y_FRACTION = 0.88f

    fun computeTargetY(
        restingCenterYFraction: Float,
        heightPx: Int,
        statusBarHeightPx: Int,
        screenHeightPx: Int,
        imeTopPx: Int?,
        clearanceAboveImePx: Int
    ): Int {
        val maxTop = (screenHeightPx - heightPx).coerceAtLeast(statusBarHeightPx)
        val clampedFraction = restingCenterYFraction.coerceIn(
            MIN_RESTING_Y_FRACTION,
            MAX_RESTING_Y_FRACTION
        )
        val restingTopY = (screenHeightPx * clampedFraction - heightPx / 2f)
            .roundToInt()
            .coerceIn(statusBarHeightPx, maxTop)

        if (imeTopPx == null) {
            return restingTopY
        }

        val maxAllowedTopY = (imeTopPx - heightPx - clearanceAboveImePx)
            .coerceAtLeast(statusBarHeightPx)
        return minOf(restingTopY, maxAllowedTopY).coerceIn(statusBarHeightPx, maxTop)
    }

    /**
     * Filters out transient sliver IME windows (navigation hint bars or mid-animation frames)
     * so Accessibility IPC ticks do not falsely teleport the floating pill.
     */
    fun isMeaningfulImeHeight(imeHeightPx: Int, screenHeightPx: Int): Boolean {
        val thresholdPx = maxOf(180, (screenHeightPx * 0.16f).roundToInt())
        return imeHeightPx >= thresholdPx
    }
}
