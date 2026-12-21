package com.voiceflow.app.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * VoiceFlow "Prismatic Smoked Graphite" Liquid Glass Design Tokens
 * Translated faithfully from Stitch DESIGN.md & HomePrismaticGraphite.html.
 */
object VoiceFlowTokens {
    // Base neutral obsidian-graphite canvas
    val CanvasBase = Color(0xFF090B10)
    val SurfaceLowest = Color(0xFF0B0E15)
    val SurfaceLow = Color(0xFF141720)
    val SurfaceCardHighest = Color(0xFF282C36)

    // Monochrome cool-silver ambient refraction & text ink
    val OnSurface = Color(0xFFE0E2EC)
    val SilverAccent = Color(0xFFE2E8F0)
    val SilverMuted = Color(0xFFCBD5E1)
    val SilverSubtle = Color(0xFF94A3B8)
    val OutlineVariant = Color(0xFF414754)

    // Untouched Gemini Live Blue 3D Pill & primary container tokens
    val GeminiBlueDeep = Color(0xFF1A73E8)
    val GeminiBlue = Color(0xFF4285F4)
    val GeminiSky = Color(0xFF38BDF8)
    val GeminiIndigo = Color(0xFF6366F1)
    val GeminiViolet = Color(0xFF7C3AED)
    val PrimaryLightBlue = Color(0xFFADC7FF)

    // 5 Google-color orbiting tone jewels
    val TonePolish = Color(0xFF4285F4)
    val TonePro = Color(0xFF6366F1)
    val ToneCasual = Color(0xFF34A853)
    val ToneCompact = Color(0xFFFBBC04)
    val ToneElaborate = Color(0xFFEA4335)

    // Semantic status colors
    val Success = Color(0xFF34A853)
    val LiveWsMint = Color(0xFF6EE7B7)
    val Warning = Color(0xFFFBBC04)
    val OnWarning = Color(0xFF1F1600)
    val ErrorLight = Color(0xFFFFB4AB)
    val ErrorContainer = Color(0xCC3B1318)
    val SuccessContainer = Color(0xCC0C2B22)

    // Liquid Glass surface & rim brushes
    val GeminiLivePillBrush = Brush.linearGradient(
        colors = listOf(
            GeminiBlueDeep,
            GeminiBlue,
            GeminiSky,
            GeminiIndigo,
            GeminiViolet
        )
    )

    val SmokedGlassFillBrush = Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = 0.09f),
            Color.White.copy(alpha = 0.048f),
            SilverAccent.copy(alpha = 0.062f)
        )
    )

    val SmokedGlassRimBrush = Brush.verticalGradient(
        colors = listOf(
            SilverAccent.copy(alpha = 0.30f),
            SilverAccent.copy(alpha = 0.12f),
            Color.White.copy(alpha = 0.05f)
        )
    )

    val SmokedGlassSubFill = Color.White.copy(alpha = 0.055f)
    val SmokedGlassSubRimBrush = Brush.verticalGradient(
        colors = listOf(
            SilverAccent.copy(alpha = 0.22f),
            SilverAccent.copy(alpha = 0.10f),
            Color.White.copy(alpha = 0.04f)
        )
    )

    val SmokedInputFill = Color(0x94090B10) // rgba(9, 11, 16, 0.58)
    val SmokedInputBorder = SilverAccent.copy(alpha = 0.14f)

    val LiquidDockFillBrush = Brush.verticalGradient(
        colors = listOf(
            Color(0xC7121620), // rgba(18, 22, 32, 0.78)
            Color(0xE00A0C12)  // rgba(10, 12, 18, 0.88)
        )
    )
    val LiquidDockRimBrush = Brush.verticalGradient(
        colors = listOf(
            SilverAccent.copy(alpha = 0.36f),
            SilverAccent.copy(alpha = 0.16f),
            Color.White.copy(alpha = 0.06f)
        )
    )

    // Corner radii matching DESIGN.md
    val RadiusXs = 8.dp
    val RadiusSm = 12.dp
    val RadiusMd = 16.dp
    val RadiusLg = 20.dp
    val RadiusXl = 24.dp
    val PillShape = RoundedCornerShape(50)

    // Monospace text styles for model IDs, timestamps, mode badges
    val MonoSm = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontFeatureSettings = "tnum"
    )
    val MonoXs = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 15.sp,
        fontFeatureSettings = "tnum"
    )
}

val VoiceFlowColorScheme = darkColorScheme(
    primary = VoiceFlowTokens.PrimaryLightBlue,
    onPrimary = Color(0xFF002E68),
    primaryContainer = VoiceFlowTokens.GeminiBlueDeep,
    onPrimaryContainer = Color.White,
    secondary = Color(0xFFAFC7FB),
    onSecondary = Color(0xFF15305B),
    background = VoiceFlowTokens.CanvasBase,
    onBackground = VoiceFlowTokens.OnSurface,
    surface = VoiceFlowTokens.CanvasBase,
    onSurface = VoiceFlowTokens.OnSurface,
    surfaceVariant = Color(0xFF1D2027),
    onSurfaceVariant = VoiceFlowTokens.SilverMuted,
    outline = Color(0xFF8B909F),
    outlineVariant = VoiceFlowTokens.OutlineVariant,
    error = VoiceFlowTokens.ErrorLight
)

val VoiceFlowTypography = Typography(
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.1).sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp,
        letterSpacing = 0.1.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.1.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.2.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.25.sp
    )
)

@Composable
fun VoiceFlowTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = VoiceFlowColorScheme,
        typography = VoiceFlowTypography,
        content = content
    )
}

/**
 * Multi-point neutral cool-silver ambient light mesh behind Prismatic Smoked Graphite glass.
 * Uses drawWithCache so all 4 radial GPU shaders are allocated ONCE per screen size (0 allocs/frame).
 */
@Composable
fun LiquidAmbientBackdrop(
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val scale = if (enabled) 1f else 0.52f
                val maxDim = size.maxDimension
                val c1 = Offset(size.width * 0.18f, size.height * 0.14f)
                val r1 = maxDim * 0.44f
                val b1 = Brush.radialGradient(
                    colors = listOf(Color(0xFFE2E8F0).copy(alpha = 0.11f * scale), Color.Transparent),
                    center = c1,
                    radius = r1
                )
                val c2 = Offset(size.width * 0.86f, size.height * 0.32f)
                val r2 = maxDim * 0.46f
                val b2 = Brush.radialGradient(
                    colors = listOf(Color(0xFF94A3B8).copy(alpha = 0.09f * scale), Color.Transparent),
                    center = c2,
                    radius = r2
                )
                val c3 = Offset(size.width * 0.30f, size.height * 0.78f)
                val r3 = maxDim * 0.48f
                val b3 = Brush.radialGradient(
                    colors = listOf(Color(0xFFCBD5E1).copy(alpha = 0.07f * scale), Color.Transparent),
                    center = c3,
                    radius = r3
                )
                val c4 = Offset(size.width * 0.75f, size.height * 0.88f)
                val r4 = maxDim * 0.40f
                val b4 = Brush.radialGradient(
                    colors = listOf(Color(0xFFE2E8F0).copy(alpha = 0.06f * scale), Color.Transparent),
                    center = c4,
                    radius = r4
                )
                onDrawBehind {
                    drawRect(VoiceFlowTokens.CanvasBase)
                    drawCircle(brush = b1, center = c1, radius = r1)
                    drawCircle(brush = b2, center = c2, radius = r2)
                    drawCircle(brush = b3, center = c3, radius = r3)
                    drawCircle(brush = b4, center = c4, radius = r4)
                }
            }
    )
}

/**
 * Primary Liquid Glass smoked container with GPU-cached top-edge specular sheen (0 allocs/scroll frame).
 */
@Composable
fun SmokedGlassSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = VoiceFlowTokens.RadiusXl,
    contentPadding: Dp = 16.dp,
    animateSize: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(VoiceFlowTokens.SmokedGlassFillBrush)
            .border(1.dp, VoiceFlowTokens.SmokedGlassRimBrush, shape)
            .drawWithCache {
                val radiusPx = cornerRadius.toPx()
                val cr = CornerRadius(radiusPx, radiusPx)
                val sheenBrush = Brush.verticalGradient(
                    0f to VoiceFlowTokens.SilverAccent.copy(alpha = 0.11f),
                    0.12f to Color.Transparent
                )
                onDrawWithContent {
                    drawContent()
                    drawRoundRect(
                        brush = sheenBrush,
                        size = Size(size.width, size.height),
                        cornerRadius = cr
                    )
                }
            }
            .then(
                if (animateSize) {
                    Modifier.animateContentSize(
                        animationSpec = spring(
                            dampingRatio = 0.82f,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    )
                } else {
                    Modifier
                }
            )
            .padding(contentPadding),
        content = content
    )
}

@Composable
fun SmokedGlassSubBox(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = VoiceFlowTokens.RadiusMd,
    content: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .clip(shape)
            .background(VoiceFlowTokens.SmokedGlassSubFill)
            .border(1.dp, VoiceFlowTokens.SmokedGlassSubRimBrush, shape)
    ) {
        content()
    }
}

@Composable
fun smokedInputColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = VoiceFlowTokens.PrimaryLightBlue,
    unfocusedBorderColor = VoiceFlowTokens.SmokedInputBorder,
    focusedContainerColor = VoiceFlowTokens.SmokedInputFill,
    unfocusedContainerColor = VoiceFlowTokens.SmokedInputFill,
    focusedLabelColor = VoiceFlowTokens.PrimaryLightBlue,
    unfocusedLabelColor = VoiceFlowTokens.SilverMuted,
    cursorColor = VoiceFlowTokens.PrimaryLightBlue,
    focusedTextColor = VoiceFlowTokens.OnSurface,
    unfocusedTextColor = VoiceFlowTokens.OnSurface,
    focusedPlaceholderColor = VoiceFlowTokens.SilverSubtle,
    unfocusedPlaceholderColor = VoiceFlowTokens.SilverSubtle
)

@Composable
fun smokedChipColors() = FilterChipDefaults.filterChipColors(
    containerColor = VoiceFlowTokens.SmokedGlassSubFill,
    labelColor = VoiceFlowTokens.SilverMuted,
    selectedContainerColor = VoiceFlowTokens.GeminiBlueDeep,
    selectedLabelColor = Color.White
)
