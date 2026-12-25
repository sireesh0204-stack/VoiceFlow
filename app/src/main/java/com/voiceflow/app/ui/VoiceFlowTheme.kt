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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.voiceflow.app.data.AppThemeMode
import com.voiceflow.app.ime.AuroraKeyboardRootLayout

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
            Color(0xAD151B28),
            Color(0x940B0F18),
            Color(0xA3121824)
        )
    )

    val SmokedGlassRimBrush = Brush.verticalGradient(
        colors = listOf(
            Color(0xFFF1F5FA).copy(alpha = 0.36f),
            SilverAccent.copy(alpha = 0.14f),
            Color.White.copy(alpha = 0.05f)
        )
    )

    val SmokedGlassSubFill = Color(0x80151C2B)
    val SmokedGlassSubRimBrush = Brush.verticalGradient(
        colors = listOf(
            Color(0xFFEBF1FA).copy(alpha = 0.25f),
            SilverAccent.copy(alpha = 0.11f),
            Color.White.copy(alpha = 0.04f)
        )
    )

    val SmokedInputFill = Color(0xA3080B12)
    val SmokedInputBorder = SilverAccent.copy(alpha = 0.16f)

    val LiquidDockFillBrush = Brush.verticalGradient(
        colors = listOf(
            Color(0xEB0E131E),
            Color(0xF5070A11)
        )
    )
    val LiquidDockRimBrush = Brush.verticalGradient(
        colors = listOf(
            Color(0xFFF1F5FA).copy(alpha = 0.44f),
            SilverAccent.copy(alpha = 0.18f),
            Color.White.copy(alpha = 0.07f)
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

data class VoiceFlowPalette(
    val mode: AppThemeMode,
    val canvasBase: Color,
    val surfaceLowest: Color,
    val surfaceLow: Color,
    val surfaceCardHighest: Color,
    val glassFillBrush: Brush,
    val glassRimBrush: Brush,
    val glassSubFill: Color,
    val glassSubRimBrush: Brush,
    val inputFill: Color,
    val inputBorder: Color,
    val dockFillBrush: Brush,
    val dockRimBrush: Brush,
    val ambientAlphaScale: Float,
    val ambientColors: List<Color>,
    val sheenAlpha: Float,
    val dialogBackground: Color
)

fun paletteFor(mode: AppThemeMode): VoiceFlowPalette = when (mode) {
    AppThemeMode.PITCH_BLACK -> VoiceFlowPalette(
        mode = AppThemeMode.PITCH_BLACK,
        canvasBase = Color(0xFF000000),
        surfaceLowest = Color(0xFF060609),
        surfaceLow = Color(0xFF0D0E13),
        surfaceCardHighest = Color(0xFF171921),
        glassFillBrush = Brush.linearGradient(
            colors = listOf(Color(0xDB0E0F15), Color(0xD407080B), Color(0xDB0C0D12))
        ),
        glassRimBrush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.20f),
                Color.White.copy(alpha = 0.08f),
                Color.White.copy(alpha = 0.025f)
            )
        ),
        glassSubFill = Color(0xB80E1016),
        glassSubRimBrush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.15f),
                Color.White.copy(alpha = 0.06f),
                Color.White.copy(alpha = 0.02f)
            )
        ),
        inputFill = Color(0xD9050508),
        inputBorder = Color.White.copy(alpha = 0.14f),
        dockFillBrush = Brush.verticalGradient(
            colors = listOf(Color(0xF208090D), Color(0xFA030305))
        ),
        dockRimBrush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.24f),
                Color.White.copy(alpha = 0.10f),
                Color.White.copy(alpha = 0.03f)
            )
        ),
        ambientAlphaScale = 0.0f,
        ambientColors = listOf(Color.Transparent, Color.Transparent, Color.Transparent, Color.Transparent),
        sheenAlpha = 0.075f,
        dialogBackground = Color(0xFA090A0E)
    )

    AppThemeMode.GRAPHITE -> VoiceFlowPalette(
        mode = AppThemeMode.GRAPHITE,
        canvasBase = VoiceFlowTokens.CanvasBase,
        surfaceLowest = VoiceFlowTokens.SurfaceLowest,
        surfaceLow = VoiceFlowTokens.SurfaceLow,
        surfaceCardHighest = VoiceFlowTokens.SurfaceCardHighest,
        glassFillBrush = VoiceFlowTokens.SmokedGlassFillBrush,
        glassRimBrush = VoiceFlowTokens.SmokedGlassRimBrush,
        glassSubFill = VoiceFlowTokens.SmokedGlassSubFill,
        glassSubRimBrush = VoiceFlowTokens.SmokedGlassSubRimBrush,
        inputFill = VoiceFlowTokens.SmokedInputFill,
        inputBorder = VoiceFlowTokens.SmokedInputBorder,
        dockFillBrush = VoiceFlowTokens.LiquidDockFillBrush,
        dockRimBrush = VoiceFlowTokens.LiquidDockRimBrush,
        ambientAlphaScale = 1.0f,
        ambientColors = listOf(
            Color(0xFFE2E8F0),
            Color(0xFF94A3B8),
            Color(0xFFCBD5E1),
            Color(0xFFE2E8F0)
        ),
        sheenAlpha = 0.135f,
        dialogBackground = Color(0xF7101520)
    )

    AppThemeMode.TITANIUM_GLASS -> VoiceFlowPalette(
        mode = AppThemeMode.TITANIUM_GLASS,
        canvasBase = Color(0xFF0E141E),
        surfaceLowest = Color(0xFF0A0F17),
        surfaceLow = Color(0xFF161E2D),
        surfaceCardHighest = Color(0xFF253044),
        glassFillBrush = Brush.linearGradient(
            colors = listOf(
                Color(0xBA1A2334),
                Color(0xA8111825),
                Color(0xB5161F2F)
            )
        ),
        glassRimBrush = Brush.verticalGradient(
            colors = listOf(
                Color(0xFFF3F7FD).copy(alpha = 0.54f),
                Color(0xFFBCCAE0).copy(alpha = 0.22f),
                Color.White.copy(alpha = 0.09f)
            )
        ),
        glassSubFill = Color(0x991C2638),
        glassSubRimBrush = Brush.verticalGradient(
            colors = listOf(
                Color(0xFFF3F7FD).copy(alpha = 0.36f),
                Color(0xFFBCCAE0).copy(alpha = 0.16f),
                Color.White.copy(alpha = 0.07f)
            )
        ),
        inputFill = Color(0xCC0D131E),
        inputBorder = Color(0xFFDCE7F7).copy(alpha = 0.26f),
        dockFillBrush = Brush.verticalGradient(
            colors = listOf(Color(0xE81C2535), Color(0xF5111825))
        ),
        dockRimBrush = Brush.verticalGradient(
            colors = listOf(
                Color(0xFFF3F7FD).copy(alpha = 0.52f),
                Color(0xFFBCCAE0).copy(alpha = 0.24f),
                Color.White.copy(alpha = 0.09f)
            )
        ),
        ambientAlphaScale = 1.45f,
        ambientColors = listOf(
            Color(0xFFE8EEF7),
            Color(0xFF9EB0C8),
            Color(0xFFCBD7E8),
            Color(0xFFE2E8F0)
        ),
        sheenAlpha = 0.20f,
        dialogBackground = Color(0xF7151C2A)
    )
}

val LocalVoiceFlowPalette = staticCompositionLocalOf { paletteFor(AppThemeMode.GRAPHITE) }

@Composable
fun VoiceFlowTheme(
    themeMode: AppThemeMode = AppThemeMode.GRAPHITE,
    content: @Composable () -> Unit
) {
    val palette = paletteFor(themeMode)
    val isTitanium = (themeMode == AppThemeMode.TITANIUM_GLASS)
    val dynamicScheme = darkColorScheme(
        primary = VoiceFlowTokens.PrimaryLightBlue,
        onPrimary = Color(0xFF002E68),
        primaryContainer = VoiceFlowTokens.GeminiBlueDeep,
        onPrimaryContainer = Color.White,
        secondary = Color(0xFFAFC7FB),
        onSecondary = Color(0xFF15305B),
        background = palette.canvasBase,
        onBackground = if (isTitanium) Color(0xFFF2F6FC) else VoiceFlowTokens.OnSurface,
        surface = palette.canvasBase,
        onSurface = if (isTitanium) Color(0xFFF2F6FC) else VoiceFlowTokens.OnSurface,
        surfaceVariant = palette.surfaceLow,
        onSurfaceVariant = if (isTitanium) Color(0xFFE4ECF8) else VoiceFlowTokens.SilverMuted,
        outline = if (isTitanium) Color(0xFFA8B9D0) else Color(0xFF8B909F),
        outlineVariant = VoiceFlowTokens.OutlineVariant,
        error = VoiceFlowTokens.ErrorLight
    )
    CompositionLocalProvider(LocalVoiceFlowPalette provides palette) {
        MaterialTheme(
            colorScheme = dynamicScheme,
            typography = VoiceFlowTypography,
            content = content
        )
    }
}

/**
 * Multi-point ambient light mesh adapted to the active theme (Pitch Black / Graphite / Titanium Glass).
 * Uses drawWithCache so all radial GPU shaders are allocated once per screen size/theme (0 allocs/frame).
 */
/**
 * Live 120Hz dual-scale grainy fluid gradient backdrop shared across the whole app
 * (Main App, Voice Keyboard, Quick Notes, and Action Sheet).
 */
@Composable
fun LiquidAmbientBackdrop(
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    val palette = LocalVoiceFlowPalette.current
    val veilColor = when (palette.mode) {
        AppThemeMode.PITCH_BLACK -> Color(0x6E000000)
        AppThemeMode.GRAPHITE -> Color(0x4705080F)
        AppThemeMode.TITANIUM_GLASS -> Color(0x360A0F1A)
    }
    Box(modifier = modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                AuroraKeyboardRootLayout(ctx).apply {
                    setThemeMode(palette.mode)
                    setActive(enabled)
                    setIntensityScale(0.88f)
                    setRunning(true)
                    addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                        setOriginPx(v.width * 0.50f, v.height * 0.24f)
                    }
                }
            },
            update = { view ->
                view.setThemeMode(palette.mode)
                view.setActive(enabled)
                view.setIntensityScale(0.88f)
                view.setRunning(true)
            },
            onRelease = { view ->
                view.setRunning(false)
            }
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(veilColor)
        )
    }
}

/**
 * Reusable tactile spring-press modifier with GPU-only scale rebound and subtle haptic feedback.
 */
fun Modifier.pressScaleClickable(
    enabled: Boolean = true,
    pressedScale: Float = 0.965f,
    onClick: () -> Unit
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    val scale by animateFloatAsState(
        targetValue = if (enabled && isPressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = 0.62f,
            stiffness = Spring.StiffnessMedium
        ),
        label = "pressScale"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
        )
}

/**
 * Primary Liquid Glass container with GPU-cached top-edge specular sheen and hairline rim
 * (0 allocs/scroll frame).
 */
@Composable
fun SmokedGlassSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = VoiceFlowTokens.RadiusXl,
    contentPadding: Dp = 16.dp,
    animateSize: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val palette = LocalVoiceFlowPalette.current
    val shape = RoundedCornerShape(cornerRadius)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.glassFillBrush)
            .border(1.dp, palette.glassRimBrush, shape)
            .drawWithCache {
                val radiusPx = cornerRadius.toPx()
                val cr = CornerRadius(radiusPx, radiusPx)
                val sheenBrush = Brush.verticalGradient(
                    0f to VoiceFlowTokens.SilverAccent.copy(alpha = palette.sheenAlpha),
                    0.14f to Color.Transparent
                )
                val bottomDepthBrush = Brush.verticalGradient(
                    0.82f to Color.Transparent,
                    1f to Color.Black.copy(alpha = 0.22f)
                )
                val hairlineInsetX = (radiusPx * 0.72f).coerceAtMost(size.width * 0.25f)
                val hairlineY = 1.dp.toPx() * 0.75f
                val hairlineStrokePx = 0.9.dp.toPx()
                val hairlineBrush = Brush.horizontalGradient(
                    0f to Color.Transparent,
                    0.22f to Color.White.copy(alpha = (palette.sheenAlpha * 2.1f).coerceAtMost(0.46f)),
                    0.50f to Color.White.copy(alpha = (palette.sheenAlpha * 2.8f).coerceAtMost(0.62f)),
                    0.78f to Color.White.copy(alpha = (palette.sheenAlpha * 2.1f).coerceAtMost(0.46f)),
                    1f to Color.Transparent
                )
                onDrawWithContent {
                    drawRoundRect(
                        brush = sheenBrush,
                        size = Size(size.width, size.height),
                        cornerRadius = cr
                    )
                    drawRoundRect(
                        brush = bottomDepthBrush,
                        size = Size(size.width, size.height),
                        cornerRadius = cr
                    )
                    drawContent()
                    drawLine(
                        brush = hairlineBrush,
                        start = Offset(hairlineInsetX, hairlineY),
                        end = Offset(size.width - hairlineInsetX, hairlineY),
                        strokeWidth = hairlineStrokePx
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
    val palette = LocalVoiceFlowPalette.current
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .clip(shape)
            .background(palette.glassSubFill)
            .border(1.dp, palette.glassSubRimBrush, shape)
            .drawWithCache {
                val radiusPx = cornerRadius.toPx()
                val cr = CornerRadius(radiusPx, radiusPx)
                val sheenBrush = Brush.verticalGradient(
                    0f to Color.White.copy(alpha = (palette.sheenAlpha * 0.58f).coerceAtMost(0.12f)),
                    0.28f to Color.Transparent
                )
                val hairlineInsetX = (radiusPx * 0.72f).coerceAtMost(size.width * 0.28f)
                val hairlineY = 0.8.dp.toPx()
                val hairlineStrokePx = 0.75.dp.toPx()
                val hairlineBrush = Brush.horizontalGradient(
                    0f to Color.Transparent,
                    0.50f to Color.White.copy(alpha = (palette.sheenAlpha * 1.65f).coerceAtMost(0.32f)),
                    1f to Color.Transparent
                )
                onDrawWithContent {
                    drawRoundRect(
                        brush = sheenBrush,
                        size = Size(size.width, size.height),
                        cornerRadius = cr
                    )
                    drawContent()
                    drawLine(
                        brush = hairlineBrush,
                        start = Offset(hairlineInsetX, hairlineY),
                        end = Offset(size.width - hairlineInsetX, hairlineY),
                        strokeWidth = hairlineStrokePx
                    )
                }
            }
    ) {
        content()
    }
}

@Composable
fun smokedInputColors() = LocalVoiceFlowPalette.current.let { palette ->
    val isTitanium = (palette.mode == AppThemeMode.TITANIUM_GLASS)
    OutlinedTextFieldDefaults.colors(
        focusedBorderColor = VoiceFlowTokens.PrimaryLightBlue,
        unfocusedBorderColor = palette.inputBorder,
        focusedContainerColor = palette.inputFill,
        unfocusedContainerColor = palette.inputFill,
        focusedLabelColor = VoiceFlowTokens.PrimaryLightBlue,
        unfocusedLabelColor = if (isTitanium) Color(0xFFE4ECF8) else VoiceFlowTokens.SilverMuted,
        cursorColor = VoiceFlowTokens.PrimaryLightBlue,
        focusedTextColor = if (isTitanium) Color(0xFFF2F6FC) else VoiceFlowTokens.OnSurface,
        unfocusedTextColor = if (isTitanium) Color(0xFFF2F6FC) else VoiceFlowTokens.OnSurface,
        focusedPlaceholderColor = if (isTitanium) Color(0xFFBCCBDF) else VoiceFlowTokens.SilverSubtle,
        unfocusedPlaceholderColor = if (isTitanium) Color(0xFFBCCBDF) else VoiceFlowTokens.SilverSubtle
    )
}

@Composable
fun smokedChipColors() = LocalVoiceFlowPalette.current.let { palette ->
    val isTitanium = (palette.mode == AppThemeMode.TITANIUM_GLASS)
    FilterChipDefaults.filterChipColors(
        containerColor = palette.glassSubFill,
        labelColor = if (isTitanium) Color(0xFFE4ECF8) else VoiceFlowTokens.SilverMuted,
        selectedContainerColor = VoiceFlowTokens.GeminiBlueDeep,
        selectedLabelColor = Color.White
    )
}
