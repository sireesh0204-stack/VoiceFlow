package com.voiceflow.app.overlay

import com.voiceflow.app.data.RefinementStyle
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

data class OrbitSatelliteLayout(
    val style: RefinementStyle,
    val centerX: Float,
    val centerY: Float,
    val angleDeg: Float
)

/**
 * Pure JVM-testable geometry engine that places the 5 orbiting refinement buttons
 * evenly across a full 180° edge-to-edge semicircle around the floating Gemini orb
 * (zero wasted trailing space, zero clipping off any screen edge).
 */
object OrbitLayoutCalculator {

    fun computeSatellites(
        micCenterX: Float,
        micCenterY: Float,
        screenWidth: Float,
        screenHeight: Float,
        orbitRadiusPx: Float,
        satelliteRadiusPx: Float,
        edgeMarginPx: Float,
        topSafePx: Float,
        styles: List<RefinementStyle> = RefinementStyle.ORBIT_STYLES
    ): List<OrbitSatelliteLayout> {
        if (styles.isEmpty()) return emptyList()

        // Screen coords: 0° = right, 90° = down, 180° = left, 270° = up
        // Full 180° edge-to-edge semicircle with 5 icons spaced at exact 45° intervals!
        val (startDeg, endDeg) = when {
            micCenterX >= screenWidth * 0.60f -> {
                // Right edge: straight top (270°) -> upper-left (225°) -> left (180°) -> lower-left (135°) -> straight bottom (90°)
                270f to 90f
            }
            micCenterX <= screenWidth * 0.40f -> {
                // Left edge: straight top (270°) -> upper-right (315°) -> right (360°) -> lower-right (405°) -> straight bottom (450°)
                270f to 450f
            }
            else -> {
                // Center: full symmetric upper semicircle left (180°) -> top (270°) -> right (360°)
                180f to 360f
            }
        }

        val minX = edgeMarginPx + satelliteRadiusPx
        val maxX = (screenWidth - edgeMarginPx - satelliteRadiusPx).coerceAtLeast(minX)
        val minY = topSafePx + satelliteRadiusPx
        val maxY = (screenHeight - edgeMarginPx - satelliteRadiusPx).coerceAtLeast(minY)

        val count = styles.size
        return styles.mapIndexed { index, style ->
            val fraction = if (count == 1) 0.5f else index.toFloat() / (count - 1).toFloat()
            val angleDeg = startDeg + (endDeg - startDeg) * fraction
            val rad = Math.toRadians(angleDeg.toDouble())
            val rawX = micCenterX + (orbitRadiusPx * cos(rad)).toFloat()
            val rawY = micCenterY + (orbitRadiusPx * sin(rad)).toFloat()
            OrbitSatelliteLayout(
                style = style,
                centerX = rawX.coerceIn(minX, maxX),
                centerY = rawY.coerceIn(minY, maxY),
                angleDeg = angleDeg
            )
        }
    }

    /**
     * Returns the hovered satellite in absolute screen coordinates (rawX, rawY),
     * or null if the finger is still over the center orb or outside all targets.
     */
    fun hitTestSatellite(
        rawX: Float,
        rawY: Float,
        micCenterX: Float,
        micCenterY: Float,
        centerDeadZonePx: Float,
        satellites: List<OrbitSatelliteLayout>,
        hitRadiusPx: Float
    ): RefinementStyle? {
        if (hypot((rawX - micCenterX).toDouble(), (rawY - micCenterY).toDouble()) <= centerDeadZonePx) {
            return null
        }
        var bestStyle: RefinementStyle? = null
        var bestDist = Double.MAX_VALUE
        for (sat in satellites) {
            val d = hypot((rawX - sat.centerX).toDouble(), (rawY - sat.centerY).toDouble())
            if (d <= hitRadiusPx && d < bestDist) {
                bestDist = d
                bestStyle = sat.style
            }
        }
        return bestStyle
    }
}
