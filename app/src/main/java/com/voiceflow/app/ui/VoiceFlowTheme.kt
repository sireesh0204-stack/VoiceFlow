package com.voiceflow.app.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.voiceflow.app.R
import com.voiceflow.app.data.AppThemeMode
import kotlin.math.roundToInt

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
        surfaceLowest = Color(0xFF070709),
        surfaceLow = Color(0xFF0E0E12),
        surfaceCardHighest = Color(0xFF181820),
        glassFillBrush = Brush.linearGradient(
            colors = listOf(Color(0xFF0D0D11), Color(0xFF08080B), Color(0xFF0C0C10))
        ),
        glassRimBrush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.14f),
                Color.White.copy(alpha = 0.06f),
                Color.White.copy(alpha = 0.02f)
            )
        ),
        glassSubFill = Color.White.copy(alpha = 0.04f),
        glassSubRimBrush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.11f),
                Color.White.copy(alpha = 0.05f),
                Color.White.copy(alpha = 0.02f)
            )
        ),
        inputFill = Color(0xCC050507),
        inputBorder = Color.White.copy(alpha = 0.12f),
        dockFillBrush = Brush.verticalGradient(
            colors = listOf(Color(0xE60A0A0D), Color(0xF5040406))
        ),
        dockRimBrush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.18f),
                Color.White.copy(alpha = 0.08f),
                Color.White.copy(alpha = 0.03f)
            )
        ),
        ambientAlphaScale = 0.0f,
        ambientColors = listOf(Color.Transparent, Color.Transparent, Color.Transparent, Color.Transparent),
        sheenAlpha = 0.04f,
        dialogBackground = Color(0xFA09090D)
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
        sheenAlpha = 0.11f,
        dialogBackground = Color(0xF7111520)
    )

    AppThemeMode.TITANIUM_GLASS -> VoiceFlowPalette(
        mode = AppThemeMode.TITANIUM_GLASS,
        canvasBase = Color(0xFF141922),
        surfaceLowest = Color(0xFF10141C),
        surfaceLow = Color(0xFF1B222F),
        surfaceCardHighest = Color(0xFF2A3345),
        glassFillBrush = Brush.linearGradient(
            colors = listOf(
                Color(0xFFDBE6F5).copy(alpha = 0.14f),
                Color(0xFFB6C6DD).copy(alpha = 0.06f),
                Color(0xFFD5E1F2).copy(alpha = 0.10f)
            )
        ),
        glassRimBrush = Brush.verticalGradient(
            colors = listOf(
                Color(0xFFEFF4FB).copy(alpha = 0.46f),
                Color(0xFFBAC8DC).copy(alpha = 0.18f),
                Color.White.copy(alpha = 0.08f)
            )
        ),
        glassSubFill = Color(0xFFDBE6F5).copy(alpha = 0.075f),
        glassSubRimBrush = Brush.verticalGradient(
            colors = listOf(
                Color(0xFFEFF4FB).copy(alpha = 0.30f),
                Color(0xFFBAC8DC).copy(alpha = 0.13f),
                Color.White.copy(alpha = 0.05f)
            )
        ),
        inputFill = Color(0xA6121721),
        inputBorder = Color(0xFFD8E3F2).copy(alpha = 0.22f),
        dockFillBrush = Brush.verticalGradient(
            colors = listOf(Color(0xCC232C3C), Color(0xE6171E2A))
        ),
        dockRimBrush = Brush.verticalGradient(
            colors = listOf(
                Color(0xFFEFF4FB).copy(alpha = 0.46f),
                Color(0xFFBAC8DC).copy(alpha = 0.20f),
                Color.White.copy(alpha = 0.08f)
            )
        ),
        ambientAlphaScale = 1.45f,
        ambientColors = listOf(
            Color(0xFFE8EEF7),
            Color(0xFF9EB0C8),
            Color(0xFFCBD7E8),
            Color(0xFFE2E8F0)
        ),
        sheenAlpha = 0.18f,
        dialogBackground = Color(0xF51A212E)
    )
}

val LocalVoiceFlowPalette = staticCompositionLocalOf { paletteFor(AppThemeMode.GRAPHITE) }

@Composable
fun VoiceFlowTheme(
    themeMode: AppThemeMode = AppThemeMode.GRAPHITE,
    content: @Composable () -> Unit
) {
    val palette = paletteFor(themeMode)
    val dynamicScheme = darkColorScheme(
        primary = VoiceFlowTokens.PrimaryLightBlue,
        onPrimary = Color(0xFF002E68),
        primaryContainer = VoiceFlowTokens.GeminiBlueDeep,
        onPrimaryContainer = Color.White,
        secondary = Color(0xFFAFC7FB),
        onSecondary = Color(0xFF15305B),
        background = palette.canvasBase,
        onBackground = VoiceFlowTokens.OnSurface,
        surface = palette.canvasBase,
        onSurface = VoiceFlowTokens.OnSurface,
        surfaceVariant = palette.surfaceLow,
        onSurfaceVariant = VoiceFlowTokens.SilverMuted,
        outline = Color(0xFF8B909F),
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
@Composable
fun LiquidAmbientBackdrop(
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    val palette = LocalVoiceFlowPalette.current
    val context = LocalContext.current
    val rawTileBitmap = remember(context) {
        runCatching {
            BitmapFactory.decodeResource(context.resources, R.drawable.bg_espresso_dotgrid_tile_3d)
        }.getOrNull()
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val scale = (if (enabled) 1f else 0.52f) * palette.ambientAlphaScale
                val maxDim = size.maxDimension.coerceAtLeast(1f)
                val tileTargetPx = 72.dp.toPx().roundToInt().coerceAtLeast(64)
                val tileBrush = rawTileBitmap?.let { src ->
                    val scaled = if (src.width == tileTargetPx && src.height == tileTargetPx) {
                        src
                    } else {
                        Bitmap.createScaledBitmap(src, tileTargetPx, tileTargetPx, true)
                    }
                    ShaderBrush(
                        ImageShader(
                            image = scaled.asImageBitmap(),
                            tileModeX = TileMode.Repeated,
                            tileModeY = TileMode.Repeated
                        )
                    )
                }
                val vignetteBrush = Brush.radialGradient(
                    0.0f to Color.Transparent,
                    0.56f to Color(0x280A0807),
                    1.0f to Color(0x9E080706),
                    center = Offset(size.width * 0.36f, size.height * 0.28f),
                    radius = maxDim * 0.90f
                )
                val titaniumGlaze = Brush.radialGradient(
                    0.0f to Color(0x78141B27),
                    1.0f to Color(0x9E0B0F17),
                    center = Offset(size.width * 0.34f, size.height * 0.24f),
                    radius = maxDim * 0.88f
                )
                val c1 = Offset(size.width * 0.18f, size.height * 0.14f)
                val r1 = maxDim * 0.44f
                val b1 = Brush.radialGradient(
                    colors = listOf(palette.ambientColors[0].copy(alpha = (0.11f * scale).coerceAtMost(0.32f)), Color.Transparent),
                    center = c1,
                    radius = r1
                )
                val c2 = Offset(size.width * 0.86f, size.height * 0.32f)
                val r2 = maxDim * 0.46f
                val b2 = Brush.radialGradient(
                    colors = listOf(palette.ambientColors[1].copy(alpha = (0.09f * scale).coerceAtMost(0.28f)), Color.Transparent),
                    center = c2,
                    radius = r2
                )
                val c3 = Offset(size.width * 0.30f, size.height * 0.78f)
                val r3 = maxDim * 0.48f
                val b3 = Brush.radialGradient(
                    colors = listOf(palette.ambientColors[2].copy(alpha = (0.07f * scale).coerceAtMost(0.24f)), Color.Transparent),
                    center = c3,
                    radius = r3
                )
                val c4 = Offset(size.width * 0.75f, size.height * 0.88f)
                val r4 = maxDim * 0.40f
                val b4 = Brush.radialGradient(
                    colors = listOf(palette.ambientColors[3].copy(alpha = (0.06f * scale).coerceAtMost(0.22f)), Color.Transparent),
                    center = c4,
                    radius = r4
                )
                onDrawBehind {
                    drawRect(palette.canvasBase)
                    if (tileBrush != null) {
                        drawRect(tileBrush)
                    }
                    when (palette.mode) {
                        AppThemeMode.PITCH_BLACK -> drawRect(Color(0xD8000000))
                        AppThemeMode.GRAPHITE -> drawRect(vignetteBrush)
                        AppThemeMode.TITANIUM_GLASS -> drawRect(titaniumGlaze)
                    }
                    if (scale > 0.01f) {
                        drawCircle(brush = b1, center = c1, radius = r1)
                        drawCircle(brush = b2, center = c2, radius = r2)
                        drawCircle(brush = b3, center = c3, radius = r3)
                        drawCircle(brush = b4, center = c4, radius = r4)
                    }
                }
            }
    )
}

/**
 * Primary Liquid Glass container with GPU-cached top-edge specular sheen (0 allocs/scroll frame).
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
    val palette = LocalVoiceFlowPalette.current
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .clip(shape)
            .background(palette.glassSubFill)
            .border(1.dp, palette.glassSubRimBrush, shape)
    ) {
        content()
    }
}

@Composable
fun smokedInputColors() = LocalVoiceFlowPalette.current.let { palette ->
    OutlinedTextFieldDefaults.colors(
        focusedBorderColor = VoiceFlowTokens.PrimaryLightBlue,
        unfocusedBorderColor = palette.inputBorder,
        focusedContainerColor = palette.inputFill,
        unfocusedContainerColor = palette.inputFill,
        focusedLabelColor = VoiceFlowTokens.PrimaryLightBlue,
        unfocusedLabelColor = VoiceFlowTokens.SilverMuted,
        cursorColor = VoiceFlowTokens.PrimaryLightBlue,
        focusedTextColor = VoiceFlowTokens.OnSurface,
        unfocusedTextColor = VoiceFlowTokens.OnSurface,
        focusedPlaceholderColor = VoiceFlowTokens.SilverSubtle,
        unfocusedPlaceholderColor = VoiceFlowTokens.SilverSubtle
    )
}

@Composable
fun smokedChipColors() = FilterChipDefaults.filterChipColors(
    containerColor = LocalVoiceFlowPalette.current.glassSubFill,
    labelColor = VoiceFlowTokens.SilverMuted,
    selectedContainerColor = VoiceFlowTokens.GeminiBlueDeep,
    selectedLabelColor = Color.White
)
