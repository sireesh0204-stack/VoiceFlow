package com.voiceflow.app.ime

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.view.Choreographer
import android.view.View
import android.widget.LinearLayout
import com.voiceflow.app.data.AppThemeMode
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Shared 120Hz zero-allocation grainy fluid gradient engine powering the VoiceFlow Main App,
 * Voice Keyboard, Quick Notes/Scratchpad, and Action Sheet.
 *
 * Automatically pauses its `Choreographer` loop when the window is not visible to avoid
 * background battery drain, and keeps `WRAP_CONTENT` sizing safe for IME overlays.
 */
class AuroraKeyboardRootLayout(context: Context) : LinearLayout(context) {

    private var themeMode: AppThemeMode = AppThemeMode.GRAPHITE
    private var baseColorInt: Int = Color.parseColor("#060911")
    private var baseR: Float = 0.024f
    private var baseG: Float = 0.035f
    private var baseB: Float = 0.067f
    private var themeEnergy: Float = 0.50f
    private var intensityScale: Float = 1.0f

    private var originXFrac: Float = 0.50f
    private var originYFrac: Float = 0.86f
    private var originPxX: Float = Float.NaN
    private var originPxY: Float = Float.NaN

    private var targetActive: Float = 0f
    private var currentActive: Float = 0f
    private var phaseSec: Float = 0f
    private var isRunning: Boolean = false
    private var windowVisible: Boolean = true
    private var frameLoopActive: Boolean = false
    private var highRateRequested: Boolean = false
    private var lastFrameNanos: Long = 0L

    private val agslShader: RuntimeShader? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        runCatching { RuntimeShader(KEYBOARD_AURORA_AGSL) }.getOrNull()
    } else {
        null
    }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val blobPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val blobMatrix = Matrix()

    // Cool-obsidian jewel 5-stop full-viewport blobs + capped champagne-amber glint (zero khaki wash)
    private val fallbackBlobs = arrayOf(
        makeFallbackBlob(37, 99, 235),   // #2563EB Sapphire Cobalt
        makeFallbackBlob(6, 182, 212),   // #06B6D4 Cyan-Teal
        makeFallbackBlob(16, 185, 129),  // #10B981 Emerald
        makeFallbackBlob(124, 58, 237),  // #7C3AED Royal Violet
        makeFallbackBlob(244, 63, 94)    // #F43F5E Coral Rose
    )
    private val fallbackChampagneGlint = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(
            Color.argb(128, 250, 198, 118),
            Color.argb(46, 244, 114, 152),
            Color.argb(0, 244, 114, 152)
        ),
        floatArrayOf(0f, 0.48f, 1f),
        Shader.TileMode.CLAMP
    )
    private val blobFreqX = floatArrayOf(0.41f, 0.36f, 0.33f, 0.39f, 0.35f)
    private val blobFreqY = floatArrayOf(0.55f, 0.49f, 0.44f, 0.52f, 0.47f)
    private val blobPhaseX = floatArrayOf(0.0f, 1.4f, 2.7f, 3.9f, 5.1f)
    private val blobPhaseY = floatArrayOf(0.9f, 2.1f, 3.5f, 4.6f, 5.8f)

    // Lush dual-scale analog tiled film grain for API 26-32 fallback
    private val grainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        val size = 128
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val fine = IntArray(size * size)
        var seed = 0x517CC1B7L
        for (i in fine.indices) {
            seed = seed * 6364136223846793005L + 1442695040888963407L
            fine[i] = ((seed ushr 32) and 0xFFL).toInt()
        }
        val pixels = IntArray(size * size)
        for (y in 0 until size) {
            val rowOff = y * size
            val coarseRow = (y / 2) * 2 * size
            for (x in 0 until size) {
                val f = fine[rowOff + x]
                val c = fine[coarseRow + (x / 2) * 2]
                val lum = (f * 60 + c * 40) / 100
                pixels[rowOff + x] = Color.argb(255, lum, lum, lum)
            }
        }
        bmp.setPixels(pixels, 0, size, 0, 0, size, size)
        shader = BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        alpha = 56
    }

    init {
        orientation = VERTICAL
        setWillNotDraw(false)
        clipChildren = false
        clipToPadding = false
        setThemeMode(AppThemeMode.GRAPHITE)
    }

    fun setThemeMode(mode: AppThemeMode) {
        themeMode = mode
        baseColorInt = when (mode) {
            AppThemeMode.PITCH_BLACK -> Color.parseColor("#000000")
            AppThemeMode.GRAPHITE -> Color.parseColor("#060911")
            AppThemeMode.TITANIUM_GLASS -> Color.parseColor("#0B101B")
        }
        themeEnergy = when (mode) {
            AppThemeMode.PITCH_BLACK -> 0.22f
            AppThemeMode.GRAPHITE -> 0.50f
            AppThemeMode.TITANIUM_GLASS -> 0.56f
        }
        baseR = Color.red(baseColorInt) / 255f
        baseG = Color.green(baseColorInt) / 255f
        baseB = Color.blue(baseColorInt) / 255f
        invalidate()
    }

    fun setIntensityScale(scale: Float) {
        intensityScale = scale.coerceIn(0.2f, 1.3f)
        invalidate()
    }

    fun setActive(active: Boolean) {
        targetActive = if (active) 1f else 0f
    }

    fun setOriginPx(x: Float, y: Float) {
        originPxX = x
        originPxY = y
        invalidate()
    }

    fun setRunning(running: Boolean) {
        isRunning = running
        if (running) {
            ensureLoop()
        } else {
            stopLoop()
        }
    }

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!isRunning || !isAttachedToWindow || !windowVisible || visibility != View.VISIBLE) {
                stopLoop()
                return
            }
            val dt = if (lastFrameNanos == 0L) {
                0.016f
            } else {
                ((frameTimeNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0.002f, 0.05f)
            }
            lastFrameNanos = frameTimeNanos

            currentActive += (targetActive - currentActive) * (dt * 6f).coerceIn(0f, 1f)
            val speed = 0.48f + 0.38f * currentActive
            phaseSec = (phaseSec + dt * speed) % 10_000f
            invalidate()
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    private fun updateRequestedFrameRate(high: Boolean) {
        if (highRateRequested == high) return
        highRateRequested = high
        if (Build.VERSION.SDK_INT >= 35) {
            runCatching {
                requestedFrameRate = if (high) {
                    View.REQUESTED_FRAME_RATE_CATEGORY_HIGH
                } else {
                    View.REQUESTED_FRAME_RATE_CATEGORY_NO_PREFERENCE
                }
            }
        }
    }

    private fun ensureLoop() {
        if (isRunning && isAttachedToWindow && windowVisible && visibility == View.VISIBLE && !frameLoopActive) {
            frameLoopActive = true
            lastFrameNanos = 0L
            updateRequestedFrameRate(high = true)
            Choreographer.getInstance().postFrameCallback(frameCallback)
        }
    }

    private fun stopLoop() {
        if (frameLoopActive) {
            frameLoopActive = false
            lastFrameNanos = 0L
            Choreographer.getInstance().removeFrameCallback(frameCallback)
        }
        updateRequestedFrameRate(high = false)
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        windowVisible = (visibility == View.VISIBLE)
        if (windowVisible) {
            ensureLoop()
        } else {
            stopLoop()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        windowVisible = (windowVisibility == View.VISIBLE)
        ensureLoop()
    }

    override fun onDetachedFromWindow() {
        stopLoop()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 1f || h <= 1f) return

        val ox = if (!originPxX.isNaN()) originPxX else w * originXFrac
        val oy = if (!originPxY.isNaN()) originPxY else h * originYFrac
        val effectiveEnergy = (themeEnergy * intensityScale).coerceIn(0.08f, 0.88f)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && agslShader != null) {
            agslShader.setFloatUniform("uSize", w, h)
            agslShader.setFloatUniform("uOrigin", ox, oy)
            agslShader.setFloatUniform("uTime", phaseSec)
            agslShader.setFloatUniform("uActive", currentActive)
            agslShader.setFloatUniform("uThemeEnergy", effectiveEnergy)
            agslShader.setFloatUniform("uBaseColor", baseR, baseG, baseB)
            paint.shader = agslShader
            paint.alpha = 255
            canvas.drawRect(0f, 0f, w, h, paint)
        } else {
            drawFallbackAurora(canvas, w, h, ox, oy, effectiveEnergy)
        }
    }

    private fun drawFallbackAurora(
        canvas: Canvas,
        w: Float,
        h: Float,
        ox: Float,
        oy: Float,
        effectiveEnergy: Float
    ) {
        canvas.drawColor(baseColorInt)
        val t = phaseSec
        val spreadR = max(w, h) * 1.16f
        val energy = (effectiveEnergy + 0.14f * currentActive).coerceIn(0f, 0.82f)
        val countF = FALLBACK_BLOB_COUNT.toFloat()
        val halfF = countF * 0.5f
        val cycle = ((t * 0.24f) % countF + countF) % countF

        // Smooth cosine window illuminates only 2-3 cool-obsidian jewel neighbors at once (zero khaki/brown wash)
        for (i in 0 until FALLBACK_BLOB_COUNT) {
            var d = abs(cycle - i.toFloat())
            if (d > halfF) d = countF - d
            if (d >= 1.55f) continue

            val weight = (0.5 + 0.5 * cos((d / 1.55f) * PI)).toFloat() * energy
            val alpha = (218f * weight).toInt().coerceIn(0, 206)
            if (alpha <= 2) continue

            val r = spreadR * (0.72f + 0.10f * weight)
            val anchorX = if (i % 2 == 0) w * 0.50f else (w * 0.50f + ox) * 0.50f
            val anchorY = if (i % 3 == 0) (h * 0.46f + oy * 0.54f) else h * 0.48f
            val x = anchorX + sin((t * blobFreqX[i] + blobPhaseX[i]).toDouble()).toFloat() * w * 0.42f
            val y = anchorY + cos((t * blobFreqY[i] + blobPhaseY[i]).toDouble()).toFloat() * h * 0.38f

            blobMatrix.setScale(r, r)
            blobMatrix.postTranslate(x, y)
            val shader = fallbackBlobs[i]
            shader.setLocalMatrix(blobMatrix)
            blobPaint.shader = shader
            blobPaint.alpha = alpha
            canvas.drawCircle(x, y, r, blobPaint)
        }

        // Subtle champagne-amber studio glint strictly capped <= 0.14 opacity (never washes full-viewport)
        val glintR = spreadR * 0.46f
        val glintX = w * 0.54f + sin((t * 0.26f + 1.1f).toDouble()).toFloat() * w * 0.34f
        val glintY = h * 0.32f + cos((t * 0.31f + 0.6f).toDouble()).toFloat() * h * 0.28f
        blobMatrix.setScale(glintR, glintR)
        blobMatrix.postTranslate(glintX, glintY)
        fallbackChampagneGlint.setLocalMatrix(blobMatrix)
        blobPaint.shader = fallbackChampagneGlint
        blobPaint.alpha = (34f * energy).toInt().coerceIn(0, 34)
        canvas.drawCircle(glintX, glintY, glintR, blobPaint)

        blobPaint.alpha = 255
        canvas.drawRect(0f, 0f, w, h, grainPaint)
    }

    companion object {
        private const val FALLBACK_BLOB_COUNT = 5

        private fun makeFallbackBlob(r: Int, g: Int, b: Int): RadialGradient {
            return RadialGradient(
                0f, 0f, 1f,
                intArrayOf(
                    Color.argb(215, r, g, b),
                    Color.argb(92, r, g, b),
                    Color.argb(0, r, g, b)
                ),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )
        }

        private const val KEYBOARD_AURORA_AGSL = """
            uniform float2 uSize;
            uniform float2 uOrigin;
            uniform float uTime;
            uniform float uActive;
            uniform float uThemeEnergy;
            uniform float3 uBaseColor;

            float grainHash(float2 p) {
                float3 p3 = fract(float3(p.xyx) * 0.1031);
                p3 += dot(p3, p3.yzx + 33.33);
                return fract((p3.x + p3.y) * p3.z);
            }

            half3 jewelMix(half3 a, half3 b, float t) {
                half s = half(smoothstep(0.0, 1.0, t));
                half3 blended = sqrt(max(mix(a * a, b * b, s), half3(0.0001)));
                half luma = dot(blended, half3(0.2126, 0.7152, 0.0722));
                return clamp(mix(half3(luma), blended, half(1.18)), 0.0, 1.0);
            }

            // Pure cool-obsidian jewel spectrum for broad full-viewport plumes (zero khaki/olive-brown)
            half3 studioSpectrum(float phase) {
                float idx = mod(phase, 5.0);
                half3 cSapphire = half3(0.145, 0.388, 0.922); // #2563EB
                half3 cCyan     = half3(0.024, 0.714, 0.831); // #06B6D4
                half3 cEmerald  = half3(0.063, 0.725, 0.506); // #10B981
                half3 cViolet   = half3(0.486, 0.227, 0.929); // #7C3AED
                half3 cRose     = half3(0.957, 0.247, 0.369); // #F43F5E

                if (idx < 1.0) return jewelMix(cSapphire, cCyan, idx);
                if (idx < 2.0) return jewelMix(cCyan, cEmerald, idx - 1.0);
                if (idx < 3.0) return jewelMix(cEmerald, cViolet, idx - 2.0);
                if (idx < 4.0) return jewelMix(cViolet, cRose, idx - 3.0);
                return jewelMix(cRose, cSapphire, idx - 4.0);
            }

            half3 screenLift(half3 dst, half3 src, float amount) {
                half a = half(clamp(amount, 0.0, 1.0));
                half3 screened = half3(1.0) - (half3(1.0) - dst) * (half3(1.0) - src * a);
                return mix(dst, screened, half(0.74));
            }

            half4 main(float2 fragCoord) {
                float2 safeSize = max(uSize, float2(1.0));
                float2 uv = fragCoord / safeSize;
                float aspect = safeSize.x / safeSize.y;
                float2 p = (uv * 2.0 - 1.0) * float2(aspect, 1.0);

                float2 delta = fragCoord - uOrigin;
                float dist = length(delta / safeSize);

                // Stronger cool-obsidian edge anchor keeps every phase sleek and legible
                float focalLift = 0.74 + 0.34 * exp(-dist * 1.48);

                float t = uTime;
                float2 q = p;
                q.x += 0.40 * sin(p.y * 2.0 + t * 0.68) + 0.18 * cos(p.x * 1.5 - t * 0.50);
                q.y += 0.36 * cos(p.x * 1.8 - t * 0.60) + 0.16 * sin(p.y * 2.1 + t * 0.54);

                float cycle = t * 0.24 + dist * 0.44;
                half3 c1 = studioSpectrum(cycle);
                half3 c2 = studioSpectrum(cycle + 0.85);
                half3 c3 = studioSpectrum(cycle + 1.65);

                float wave = 0.5 + 0.5 * sin(dist * 4.2 - t * 1.45);

                float2 p1 = float2(aspect * 0.70 * sin(t * 0.40), 0.68 * cos(t * 0.55));
                float2 p2 = float2(aspect * 0.74 * cos(t * 0.35 + 2.0), 0.66 * sin(t * 0.48 + 1.2));
                float2 p3 = float2(aspect * 0.66 * sin(t * 0.29 + 3.8), 0.60 * sin(t * 0.44 + 2.5));

                float b1 = exp(-dot(q - p1, q - p1) * 0.62);
                float b2 = exp(-dot(q - p2, q - p2) * 0.68);
                float b3 = exp(-dot(q - p3, q - p3) * 0.80);

                // Deep cool-obsidian base anchor (#05070E - #0A0F1A) blended into jewel plumes
                half3 obsidian = half3(uBaseColor);
                half3 aurora = obsidian;
                aurora = mix(aurora, c1, half(clamp(b1 * 0.88, 0.0, 1.0)));
                aurora = screenLift(aurora, c2, b2 * 0.74);
                aurora = screenLift(aurora, c3, b3 * 0.56);
                aurora += c2 * half(wave * 0.068);

                // Subtle Champagne-Amber specular glint strictly capped <= 0.14 (never full-viewport khaki)
                float2 pWarm = float2(aspect * 0.58 * sin(t * 0.26 + 1.1), 0.50 * cos(t * 0.31 + 0.6));
                float warmGlint = exp(-dot(q - pWarm, q - pWarm) * 2.15);
                half3 cChampagne = half3(0.980, 0.776, 0.463);
                float warmAmt = min(warmGlint * (0.095 + 0.035 * uActive), 0.135);
                aurora = screenLift(aurora, cChampagne, warmAmt);

                float energy = (uThemeEnergy + 0.15 * uActive) * focalLift;
                half3 col = mix(obsidian, aurora, half(clamp(energy, 0.0, 0.84)));

                // Lush dual-scale analog film grain weighted for velvety obsidian + tactile jewel mids
                float fine = grainHash(floor(fragCoord * 0.92)) - 0.5;
                float soft = grainHash(floor(fragCoord * 0.38) + 23.7) - 0.5;
                float grain = fine * 0.60 + soft * 0.40;
                float luma = dot(float3(col), float3(0.2126, 0.7152, 0.0722));
                float grainMask = clamp(0.74 + 0.44 * (1.0 - abs(luma * 2.0 - 0.72)), 0.55, 1.18);
                col += half3(grain * (0.084 + 0.042 * clamp(energy, 0.0, 1.0)) * grainMask);

                return half4(clamp(col, 0.0, 1.0), 1.0);
            }
        """
    }
}
