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
import androidx.compose.ui.draw.shadow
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
 * VoiceFlow 3D Warm Espresso Dot-Grid Design Tokens
 * Matched to the finalized Option C (Voice -> Keyboard) icon standard:
 * warm matte espresso + ceramic ivory + brushed bronze-taupe + smoked glass.
 */
object VoiceFlowTokens {
    // Warm espresso-obsidian canvas matching the 6-layer icon standard
    val CanvasBase = Color(0xFF151311)
    val SurfaceLowest = Color(0xFF0E0D0B)
    val SurfaceLow = Color(0xFF1E1B18)
    val SurfaceCardHighest = Color(0xFF2D2823)

    // Ceramic-ivory & stone-taupe ink hierarchy
    val OnSurface = Color(0xFFF4EFE6)
    val SilverAccent = Color(0xFFE8DFD0)
    val SilverMuted = Color(0xFFC8BFB2)
    val SilverSubtle = Color(0xFF948B7E)
    val OutlineVariant = Color(0xFF4A443C)

    // Canonical ceramic-ivory & espresso hardware tokens
    val CeramicIvory = Color(0xFFF4EEE2)
    val CeramicIvoryDeep = Color(0xFFD4CBB9)
    val EspressoInk = Color(0xFF161411)
    val WarmAmberGlow = Color(0xFFE7C284)

    // Cohesive warm brushed bronze-taupe & ceramic-ivory accents (WCAG contrast preserved)
    val GeminiBlueDeep = Color(0xFF83735E)
    val GeminiBlue = Color(0xFF9C8972)
    val GeminiSky = Color(0xFFE8DFD0)
    val GeminiIndigo = Color(0xFF6B5D4D)
    val GeminiViolet = Color(0xFF4B4237)
    val PrimaryLightBlue = Color(0xFFEBE2D2)

    // 5 tone accent jewels (subtle warm harmony)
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

    // 3D Warm Brushed Bronze-Espresso Pill Brush
    val GeminiLivePillBrush = Brush.linearGradient(
        colors = listOf(
            Color(0xFF3E362D),
            Color(0xFF6B5D4D),
            Color(0xFF9C8972),
            Color(0xFF5D5042),
            Color(0xFF2B251F)
        )
    )

    // 3D Tactile Machined Espresso Hardware Slabs (strong top-ivory bevel + dark bottom edge)
    val SmokedGlassFillBrush = Brush.verticalGradient(
        colors = listOf(
            Color(0xDE292521),
            Color(0xE81C1916),
            Color(0xF213110F)
        )
    )

    val SmokedGlassRimBrush = Brush.verticalGradient(
        colors = listOf(
            Color(0x66FFFBF2),
            Color(0x28D8CEBE),
            Color(0x88060504)
        )
    )

    val SmokedGlassSubFill = Color(0xB8211E1A)
    val SmokedGlassSubRimBrush = Brush.verticalGradient(
        colors = listOf(
            Color(0x4AF2E8D8),
            Color(0x1AD8CEBE),
            Color(0x66060504)
        )
    )

    val SmokedInputFill = Color(0xB8110F0D)
    val SmokedInputBorder = Color(0x36F2E8D8)

    val LiquidDockFillBrush = Brush.verticalGradient(
        colors = listOf(
            Color(0xEB181512),
            Color(0xF50E0C0B)
        )
    )
    val LiquidDockRimBrush = Brush.verticalGradient(
        colors = listOf(
            Color(0x5CFFFBF2),
            Color(0x22D8CEBE),
            Color(0x88040303)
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
    onPrimary = VoiceFlowTokens.EspressoInk,
    primaryContainer = VoiceFlowTokens.GeminiBlueDeep,
    onPrimaryContainer = Color.White,
    secondary = VoiceFlowTokens.SilverAccent,
    onSecondary = VoiceFlowTokens.EspressoInk,
    background = VoiceFlowTokens.CanvasBase,
    onBackground = VoiceFlowTokens.OnSurface,
    surface = VoiceFlowTokens.CanvasBase,
    onSurface = VoiceFlowTokens.OnSurface,
    surfaceVariant = Color(0xFF211E1A),
    onSurfaceVariant = VoiceFlowTokens.SilverMuted,
    outline = Color(0xFF8E8578),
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
    val radialCenterColor: Color,
    val radialEdgeColor: Color,
    val dotGridColor: Color,
    val spotlightColor: Color,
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
        radialCenterColor = Color(0xFF060606),
        radialEdgeColor = Color(0xFF000000),
        dotGridColor = Color(0x18F2E8D8),
        spotlightColor = Color.Transparent,
        surfaceLowest = Color(0xFF070709),
        surfaceLow = Color(0xFF0E0E12),
        surfaceCardHighest = Color(0xFF181820),
        glassFillBrush = Brush.verticalGradient(
            colors = listOf(Color(0xFF111114), Color(0xFF09090B), Color(0xFF060608))
        ),
        glassRimBrush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.18f),
                Color.White.copy(alpha = 0.06f),
                Color.Black.copy(alpha = 0.55f)
            )
        ),
        glassSubFill = Color.White.copy(alpha = 0.045f),
        glassSubRimBrush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.14f),
                Color.White.copy(alpha = 0.05f),
                Color.Black.copy(alpha = 0.45f)
            )
        ),
        inputFill = Color(0xCC050507),
        inputBorder = Color.White.copy(alpha = 0.12f),
        dockFillBrush = Brush.verticalGradient(
            colors = listOf(Color(0xE80A0A0D), Color(0xF6040406))
        ),
        dockRimBrush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.22f),
                Color.White.copy(alpha = 0.08f),
                Color.Black.copy(alpha = 0.60f)
            )
        ),
        ambientAlphaScale = 0.0f,
        ambientColors = listOf(Color.Transparent, Color.Transparent, Color.Transparent, Color.Transparent),
        sheenAlpha = 0.06f,
        dialogBackground = Color(0xFA09090D)
    )

    AppThemeMode.GRAPHITE -> VoiceFlowPalette(
        mode = AppThemeMode.GRAPHITE,
        canvasBase = Color(0xFF1A1815),
        radialCenterColor = Color(0xFF34302B),
        radialEdgeColor = Color(0xFF0D0C0B),
        dotGridColor = Color(0x2CF2E8D8),
        spotlightColor = Color(0x30FFF5E4),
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
        ambientAlphaScale = 0.62f,
        ambientColors = listOf(
            Color(0xFFFFF5E4),
            Color(0xFFD4CEC0),
            Color(0xFFB4AEA4),
            Color(0xFF8C8478)
        ),
        sheenAlpha = 0.14f,
        dialogBackground = Color(0xFA191613)
    )

    AppThemeMode.TITANIUM_GLASS -> VoiceFlowPalette(
        mode = AppThemeMode.TITANIUM_GLASS,
        canvasBase = Color(0xFF141922),
        radialCenterColor = Color(0xFF232B3A),
        radialEdgeColor = Color(0xFF0B0E14),
        dotGridColor = Color(0x20E2E8F0),
        spotlightColor = Color(0x24E8EEF7),
        surfaceLowest = Color(0xFF10141C),
        surfaceLow = Color(0xFF1B222F),
        surfaceCardHighest = Color(0xFF2A3345),
        glassFillBrush = Brush.verticalGradient(
            colors = listOf(
                Color(0xD8283242),
                Color(0xE21A2230),
                Color(0xEE121822)
            )
        ),
        glassRimBrush = Brush.verticalGradient(
            colors = listOf(
                Color(0xFFEFF4FB).copy(alpha = 0.48f),
                Color(0xFFBAC8DC).copy(alpha = 0.18f),
                Color(0x8006090F)
            )
        ),
        glassSubFill = Color(0xFFDBE6F5).copy(alpha = 0.085f),
        glassSubRimBrush = Brush.verticalGradient(
            colors = listOf(
                Color(0xFFEFF4FB).copy(alpha = 0.34f),
                Color(0xFFBAC8DC).copy(alpha = 0.14f),
                Color(0x6606090F)
            )
        ),
        inputFill = Color(0xB2121721),
        inputBorder = Color(0xFFD8E3F2).copy(alpha = 0.24f),
        dockFillBrush = Brush.verticalGradient(
            colors = listOf(Color(0xDC232C3C), Color(0xEE151C27))
        ),
        dockRimBrush = Brush.verticalGradient(
            colors = listOf(
                Color(0xFFEFF4FB).copy(alpha = 0.50f),
                Color(0xFFBAC8DC).copy(alpha = 0.20f),
                Color(0x8006090F)
            )
        ),
        ambientAlphaScale = 0.90f,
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
        onPrimary = VoiceFlowTokens.EspressoInk,
        primaryContainer = VoiceFlowTokens.GeminiBlueDeep,
        onPrimaryContainer = Color.White,
        secondary = VoiceFlowTokens.SilverAccent,
        onSecondary = VoiceFlowTokens.EspressoInk,
        background = palette.canvasBase,
        onBackground = VoiceFlowTokens.OnSurface,
        surface = palette.canvasBase,
        onSurface = VoiceFlowTokens.OnSurface,
        surfaceVariant = palette.surfaceLow,
        onSurfaceVariant = VoiceFlowTokens.SilverMuted,
        outline = Color(0xFF8E8578),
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
 * Real Blender 5.3 Cycles raytraced 3D Warm Espresso Dot-Grid architectural plate, tiled seamlessly
 * via ImageShader(TileMode.Repeated) with theme-matched studio spotlight & radial edge vignette.
 * Cached inside drawWithCache for 1 single GPU drawRect per frame at 120Hz.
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

                val spotCenter = Offset(size.width * 0.28f, size.height * 0.16f)
                val spotRadius = maxDim * 0.68f
                val spotScale = if (enabled) 1f else 0.65f
                val spotBrush = Brush.radialGradient(
                    0.0f to palette.spotlightColor.copy(alpha = palette.spotlightColor.alpha * spotScale),
                    0.46f to palette.spotlightColor.copy(alpha = palette.spotlightColor.alpha * 0.34f * spotScale),
                    1.0f to Color.Transparent,
                    center = spotCenter,
                    radius = spotRadius
                )

                val vignetteBrush = Brush.radialGradient(
                    0.0f to Color.Transparent,
                    0.56f to Color(0x2E0A0807),
                    1.0f to Color(0xB2080706),
                    center = Offset(size.width * 0.36f, size.height * 0.28f),
                    radius = maxDim * 0.90f
                )

                val titaniumGlaze = Brush.radialGradient(
                    0.0f to Color(0x82141B27),
                    1.0f to Color(0xA60B0F17),
                    center = Offset(size.width * 0.34f, size.height * 0.24f),
                    radius = maxDim * 0.88f
                )

                onDrawBehind {
                    drawRect(palette.canvasBase)
                    if (tileBrush != null) {
                        drawRect(tileBrush)
                    }
                    when (palette.mode) {
                        AppThemeMode.GRAPHITE -> {
                            drawRect(vignetteBrush)
                            if (palette.spotlightColor.alpha > 0.001f) {
                                drawRect(spotBrush)
                            }
                        }
                        AppThemeMode.PITCH_BLACK -> {
                            drawRect(Color(0xD4000000))
                        }
                        AppThemeMode.TITANIUM_GLASS -> {
                            drawRect(titaniumGlaze)
                            if (palette.spotlightColor.alpha > 0.001f) {
                                drawRect(spotBrush)
                            }
                        }
                    }
                }
            }
    )
}

/**
 * Primary 3D machined espresso hardware card with soft outer drop shadow, bright warm ivory top
 * bevel sheen, and subtle dark bottom under-curvature (0 allocs/scroll frame).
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
            .shadow(
                elevation = 14.dp,
                shape = shape,
                ambientColor = Color.Black,
                spotColor = Color.Black
            )
            .clip(shape)
            .background(palette.glassFillBrush)
            .border(1.dp, palette.glassRimBrush, shape)
            .drawWithCache {
                val radiusPx = cornerRadius.toPx()
                val cr = CornerRadius(radiusPx, radiusPx)
                val sheenBrush = Brush.verticalGradient(
                    0f to VoiceFlowTokens.CeramicIvory.copy(alpha = palette.sheenAlpha),
                    0.14f to Color.Transparent,
                    0.84f to Color.Transparent,
                    1f to Color.Black.copy(alpha = 0.28f)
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
            .shadow(
                elevation = 6.dp,
                shape = shape,
                ambientColor = Color.Black,
                spotColor = Color.Black
            )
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
    selectedContainerColor = VoiceFlowTokens.CeramicIvory,
    selectedLabelColor = VoiceFlowTokens.EspressoInk
)
