package com.voiceflow.app.ime

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import android.widget.LinearLayout
import com.voiceflow.app.R
import com.voiceflow.app.data.AppThemeMode
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Vertical `LinearLayout` root for the VoiceFlow keyboard that draws the infinite zero-allocation
 * fluid Google-color aurora directly in `onDraw()` behind its children.
 *
 * Because it IS the `WRAP_CONTENT` root container, its measured height is strictly bounded by
 * `[topBar] + [deckHost] + [bottomDock] + [padding]` — it can never stretch full-screen in
 * immersive apps like Instagram Stories (unlike a `MATCH_PARENT` child `View` under `AT_MOST`).
 */
class AuroraKeyboardRootLayout(context: Context) : LinearLayout(context) {

    private var themeMode: AppThemeMode = AppThemeMode.GRAPHITE
    private var baseColorInt: Int = Color.parseColor("#090C14")
    private var baseR: Float = 0.035f
    private var baseG: Float = 0.047f
    private var baseB: Float = 0.078f
    private var themeEnergy: Float = 0.48f

    private var originXFrac: Float = 0.50f
    private var originYFrac: Float = 0.86f
    private var originPxX: Float = Float.NaN
    private var originPxY: Float = Float.NaN

    private var targetActive: Float = 0f
    private var currentActive: Float = 0f
    private var phaseSec: Float = 0f
    private var isRunning: Boolean = false
    private var frameLoopActive: Boolean = false
    private var lastFrameNanos: Long = 0L

    private val agslShader: RuntimeShader? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        runCatching { RuntimeShader(KEYBOARD_AURORA_AGSL) }.getOrNull()
    } else {
        null
    }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tilePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val blobPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val blobMatrix = Matrix()

    // Fallback Google-color blobs for API 26-32
    private val fallbackBlue = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(Color.argb(190, 37, 116, 241), Color.argb(80, 37, 116, 241), Color.argb(0, 37, 116, 241)),
        floatArrayOf(0f, 0.52f, 1f),
        Shader.TileMode.CLAMP
    )
    private val fallbackGreen = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(Color.argb(180, 22, 167, 93), Color.argb(72, 22, 167, 93), Color.argb(0, 22, 167, 93)),
        floatArrayOf(0f, 0.52f, 1f),
        Shader.TileMode.CLAMP
    )
    private val fallbackYellow = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(Color.argb(170, 244, 185, 17), Color.argb(65, 244, 185, 17), Color.argb(0, 244, 185, 17)),
        floatArrayOf(0f, 0.55f, 1f),
        Shader.TileMode.CLAMP
    )
    private val fallbackRed = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(Color.argb(175, 234, 65, 56), Color.argb(68, 125, 73, 235), Color.argb(0, 125, 73, 235)),
        floatArrayOf(0f, 0.55f, 1f),
        Shader.TileMode.CLAMP
    )
    private val grainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        val size = 64
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        var seed = 0x517CC1B7L
        val pixels = IntArray(size * size)
        for (i in pixels.indices) {
            seed = seed * 6364136223846793005L + 1442695040888963407L
            val lum = ((seed ushr 32) and 0xFFL).toInt()
            pixels[i] = Color.argb(255, lum, lum, lum)
        }
        bmp.setPixels(pixels, 0, size, 0, 0, size, size)
        shader = BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        alpha = 18
    }

    init {
        orientation = VERTICAL
        setWillNotDraw(false)
        clipChildren = false
        clipToPadding = false
        val rawTile = runCatching {
            BitmapFactory.decodeResource(context.resources, R.drawable.bg_espresso_dotgrid_tile_3d)
        }.getOrNull()
        if (rawTile != null) {
            val targetPx = (72f * context.resources.displayMetrics.density).roundToInt().coerceAtLeast(64)
            val scaled = if (rawTile.width == targetPx && rawTile.height == targetPx) {
                rawTile
            } else {
                Bitmap.createScaledBitmap(rawTile, targetPx, targetPx, true).also {
                    if (it !== rawTile) rawTile.recycle()
                }
            }
            tilePaint.shader = BitmapShader(scaled, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        }
        setThemeMode(AppThemeMode.GRAPHITE)
    }

    fun setThemeMode(mode: AppThemeMode) {
        themeMode = mode
        baseColorInt = when (mode) {
            AppThemeMode.PITCH_BLACK -> Color.parseColor("#000000")
            AppThemeMode.GRAPHITE -> Color.parseColor("#090C14")
            AppThemeMode.TITANIUM_GLASS -> Color.parseColor("#161C27")
        }
        themeEnergy = when (mode) {
            AppThemeMode.PITCH_BLACK -> 0.36f
            AppThemeMode.GRAPHITE -> 0.48f
            AppThemeMode.TITANIUM_GLASS -> 0.56f
        }
        baseR = Color.red(baseColorInt) / 255f
        baseG = Color.green(baseColorInt) / 255f
        baseB = Color.blue(baseColorInt) / 255f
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
            if (!isRunning || !isAttachedToWindow) {
                frameLoopActive = false
                lastFrameNanos = 0L
                return
            }
            val dt = if (lastFrameNanos == 0L) {
                0.016f
            } else {
                ((frameTimeNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0.002f, 0.05f)
            }
            lastFrameNanos = frameTimeNanos

            currentActive += (targetActive - currentActive) * (dt * 6f).coerceIn(0f, 1f)
            val speed = 0.42f + 0.34f * currentActive
            phaseSec = (phaseSec + dt * speed) % 10_000f
            invalidate()
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    private fun ensureLoop() {
        if (isRunning && isAttachedToWindow && !frameLoopActive) {
            frameLoopActive = true
            lastFrameNanos = 0L
            Choreographer.getInstance().postFrameCallback(frameCallback)
        }
    }

    private fun stopLoop() {
        if (frameLoopActive) {
            frameLoopActive = false
            lastFrameNanos = 0L
            Choreographer.getInstance().removeFrameCallback(frameCallback)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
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

        if (tilePaint.shader != null) {
            canvas.drawColor(baseColorInt)
            canvas.drawRect(0f, 0f, w, h, tilePaint)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && agslShader != null) {
            agslShader.setFloatUniform("uSize", w, h)
            agslShader.setFloatUniform("uOrigin", ox, oy)
            agslShader.setFloatUniform("uTime", phaseSec)
            agslShader.setFloatUniform("uActive", currentActive)
            agslShader.setFloatUniform("uThemeEnergy", themeEnergy)
            agslShader.setFloatUniform("uBaseColor", baseR, baseG, baseB)
            paint.shader = agslShader
            paint.alpha = if (tilePaint.shader != null) 155 else 255
            canvas.drawRect(0f, 0f, w, h, paint)
            paint.alpha = 255
        } else {
            val layer = if (tilePaint.shader != null) canvas.saveLayerAlpha(0f, 0f, w, h, 155) else -1
            drawFallbackAurora(canvas, w, h, ox, oy)
            if (layer >= 0) canvas.restoreToCount(layer)
        }
    }

    private fun drawFallbackAurora(canvas: Canvas, w: Float, h: Float, ox: Float, oy: Float) {
        canvas.drawColor(baseColorInt)
        val t = phaseSec
        val spreadR = max(w, h) * 1.10f
        val energy = (themeEnergy + 0.16f * currentActive).coerceIn(0f, 0.85f)

        val cycle = t * 0.34
        val wBlue = ((0.5 + 0.5 * sin(cycle)).toFloat().coerceIn(0.28f, 1f)) * energy
        val wGreen = ((0.5 + 0.5 * sin(cycle + 1.57)).toFloat().coerceIn(0.28f, 1f)) * energy
        val wYellow = ((0.5 + 0.5 * sin(cycle + 3.14)).toFloat().coerceIn(0.28f, 1f)) * energy
        val wRed = ((0.5 + 0.5 * sin(cycle + 4.71)).toFloat().coerceIn(0.28f, 1f)) * energy

        val r1 = spreadR * 0.78f
        val x1 = w * 0.5f + sin(t * 0.45).toFloat() * w * 0.42f
        val y1 = h * 0.46f + cos(t * 0.60).toFloat() * h * 0.38f
        blobMatrix.setScale(r1, r1)
        blobMatrix.postTranslate(x1, y1)
        fallbackBlue.setLocalMatrix(blobMatrix)
        blobPaint.shader = fallbackBlue
        blobPaint.alpha = (255 * wBlue).toInt().coerceIn(0, 225)
        canvas.drawCircle(x1, y1, r1, blobPaint)

        val r2 = spreadR * 0.74f
        val x2 = w * 0.5f + cos(t * 0.38 + 1.8).toFloat() * w * 0.44f
        val y2 = h * 0.50f + sin(t * 0.52 + 1.1).toFloat() * h * 0.38f
        blobMatrix.setScale(r2, r2)
        blobMatrix.postTranslate(x2, y2)
        fallbackGreen.setLocalMatrix(blobMatrix)
        blobPaint.shader = fallbackGreen
        blobPaint.alpha = (255 * wGreen).toInt().coerceIn(0, 215)
        canvas.drawCircle(x2, y2, r2, blobPaint)

        val r3 = spreadR * 0.70f
        val x3 = ox + sin(t * 0.34 + 3.4).toFloat() * w * 0.40f
        val y3 = oy * 0.58f + cos(t * 0.46 + 2.5).toFloat() * h * 0.36f
        blobMatrix.setScale(r3, r3)
        blobMatrix.postTranslate(x3, y3)
        fallbackYellow.setLocalMatrix(blobMatrix)
        blobPaint.shader = fallbackYellow
        blobPaint.alpha = (255 * wYellow).toInt().coerceIn(0, 200)
        canvas.drawCircle(x3, y3, r3, blobPaint)

        val r4 = spreadR * 0.72f
        val x4 = w * 0.5f + cos(t * 0.41 + 4.7).toFloat() * w * 0.42f
        val y4 = h * 0.44f + sin(t * 0.50 + 3.9).toFloat() * h * 0.36f
        blobMatrix.setScale(r4, r4)
        blobMatrix.postTranslate(x4, y4)
        fallbackRed.setLocalMatrix(blobMatrix)
        blobPaint.shader = fallbackRed
        blobPaint.alpha = (255 * wRed).toInt().coerceIn(0, 205)
        canvas.drawCircle(x4, y4, r4, blobPaint)

        blobPaint.alpha = 255
        canvas.drawRect(0f, 0f, w, h, grainPaint)
    }

    companion object {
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

            half3 googlePalette(float phase) {
                float idx = mod(phase, 5.0);
                half3 cBlue = half3(0.145, 0.455, 0.945);
                half3 cGreen = half3(0.085, 0.655, 0.365);
                half3 cYellow = half3(0.955, 0.725, 0.065);
                half3 cRed = half3(0.915, 0.255, 0.220);
                half3 cViolet = half3(0.490, 0.285, 0.920);

                if (idx < 1.0) return mix(cBlue, cGreen, smoothstep(0.0, 1.0, idx));
                if (idx < 2.0) return mix(cGreen, cYellow, smoothstep(0.0, 1.0, idx - 1.0));
                if (idx < 3.0) return mix(cYellow, cRed, smoothstep(0.0, 1.0, idx - 2.0));
                if (idx < 4.0) return mix(cRed, cViolet, smoothstep(0.0, 1.0, idx - 3.0));
                return mix(cViolet, cBlue, smoothstep(0.0, 1.0, idx - 4.0));
            }

            half4 main(float2 fragCoord) {
                float2 safeSize = max(uSize, float2(1.0));
                float2 uv = fragCoord / safeSize;
                float aspect = safeSize.x / safeSize.y;
                float2 p = (uv * 2.0 - 1.0) * float2(aspect, 1.0);

                float2 delta = fragCoord - uOrigin;
                float dist = length(delta / max(safeSize, float2(1.0)));

                // Soft focal lift near the mic pill while keeping 100% edge-to-edge coverage
                float focalLift = 0.78 + 0.32 * exp(-dist * 1.45);

                float t = uTime;
                float2 q = p;
                q.x += 0.42 * sin(p.y * 2.0 + t * 0.72) + 0.20 * cos(p.x * 1.5 - t * 0.54);
                q.y += 0.38 * cos(p.x * 1.8 - t * 0.65) + 0.18 * sin(p.y * 2.1 + t * 0.58);

                float cycle = t * 0.32 + dist * 0.55;
                half3 c1 = googlePalette(cycle);
                half3 c2 = googlePalette(cycle + 1.35);
                half3 c3 = googlePalette(cycle + 2.70);

                // Infinite outward flow wave radiating continuously from the mic pill across the whole keyboard
                float wave = 0.5 + 0.5 * sin(dist * 4.5 - t * 1.6);

                float2 p1 = float2(aspect * 0.72 * sin(t * 0.44), 0.70 * cos(t * 0.59));
                float2 p2 = float2(aspect * 0.76 * cos(t * 0.37 + 2.1), 0.68 * sin(t * 0.51 + 1.2));
                float2 p3 = float2(aspect * 0.68 * sin(t * 0.31 + 4.0), 0.62 * sin(t * 0.47 + 2.6));

                float b1 = exp(-dot(q - p1, q - p1) * 0.58);
                float b2 = exp(-dot(q - p2, q - p2) * 0.62);
                float b3 = exp(-dot(q - p3, q - p3) * 0.72);

                half3 aurora = half3(uBaseColor);
                aurora = mix(aurora, c1, clamp(b1 * 0.90, 0.0, 1.0));
                aurora = mix(aurora, c2, clamp(b2 * 0.80, 0.0, 1.0));
                aurora = mix(aurora, c3, clamp(b3 * 0.62, 0.0, 1.0));
                aurora += c1 * half(wave * 0.085);

                float energy = (uThemeEnergy + 0.16 * uActive) * focalLift;
                half3 col = mix(half3(uBaseColor), aurora, clamp(energy, 0.0, 0.86));

                // Fine anti-banded film grain across 100% of the keyboard
                float fine = grainHash(floor(fragCoord * 0.85)) - 0.5;
                col += half3(fine) * half(0.040);

                return half4(clamp(col, 0.0, 1.0), 1.0);
            }
        """
    }
}
