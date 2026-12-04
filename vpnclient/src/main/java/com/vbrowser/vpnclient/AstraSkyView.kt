package com.vbrowser.vpnclient

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.math.sin
import kotlin.random.Random

/**
 * Фон Astra «жидкое стекло»: мягкая цветная аврора — плавно дышащие цветные пятна
 * на светлом/тёмном градиенте, ночью добавляются звёзды. Стеклянные панели поверх
 * читают эти цвета как подсветку. При отключённых системных анимациях статично.
 */
class AstraSkyView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private data class Blob(val cx: Float, val cy: Float, val r: Float, val color: Int, val k: Float, val amp: Float)
    private data class Star(val x: Float, val y: Float, val r: Float, val speed: Float)

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var blobs: List<Blob> = emptyList()
    private var stars: List<Star> = emptyList()
    private var phase = 0f
    private var animator: ValueAnimator? = null
    private val dark = ThemeKit.isDark(context)

    init {
        if (ThemeKit.animMs(context) > 0L) {
            animator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = if (dark) 4200L else 26000L
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.RESTART
                addUpdateListener {
                    phase = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        blobs = if (dark) {
            listOf(
                Blob(0.78f, 0.06f, 0.75f, 0xB4346FEA.toInt(), 0.0f, 0.030f),
                Blob(0.06f, 0.50f, 0.60f, 0x9617CFA0.toInt(), 1.3f, 0.035f),
                Blob(0.48f, 0.96f, 0.62f, 0x927C3CFF.toInt(), 2.4f, 0.028f),
                Blob(0.96f, 0.72f, 0.48f, 0x78E24E9C, 3.6f, 0.032f)
            )
        } else {
            listOf(
                Blob(0.20f, 0.14f, 0.58f, 0xD9377BF0.toInt(), 0.0f, 0.030f),
                Blob(0.84f, 0.28f, 0.52f, 0xBF17CFA0.toInt(), 1.3f, 0.035f),
                Blob(0.55f, 0.86f, 0.62f, 0xB37C5CFF.toInt(), 2.4f, 0.028f),
                Blob(0.06f, 0.66f, 0.45f, 0x87FFC94D.toInt(), 3.6f, 0.032f),
                Blob(0.50f, 0.42f, 0.40f, 0x66FF8FD4, 4.8f, 0.026f)
            )
        }
        val rnd = Random(7)
        stars = if (dark) List(60) {
            Star(
                rnd.nextFloat(),
                rnd.nextFloat() * 0.75f,
                (rnd.nextFloat() * 1.5f + 0.6f),
                rnd.nextFloat() * 6.28f
            )
        } else emptyList()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        // базовый градиент
        paint.shader = LinearGradient(
            0f, 0f, 0f, h,
            if (dark) 0xFF070C22.toInt() else 0xFFEAF3FF.toInt(),
            if (dark) 0xFF101A3E.toInt() else 0xFFD5E6FB.toInt(),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, paint)
        // дышащие цветные пятна
        for (b in blobs) {
            val cx = (b.cx + b.amp * sin(6.2832 * phase + b.k).toFloat()) * w
            val cy = (b.cy + b.amp * sin(6.2832 * phase + b.k + 1.7f).toFloat()) * h
            paint.shader = RadialGradient(
                cx, cy, b.r * w,
                intArrayOf(b.color, 0x00000000), null, Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, h, paint)
        }
        paint.shader = null
        // скользящий диагональный световой блик
        val sweep = (phase * 2f - 0.5f) * (w + h)
        paint.shader = LinearGradient(
            sweep - w * 0.35f, -h * 0.2f, sweep + w * 0.35f, h * 1.2f,
            intArrayOf(0x00FFFFFF, if (dark) 0x2EFFFFFF else 0x59FFFFFF, 0x00FFFFFF),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.shader = null
        // звёзды ночью
        for (s in stars) {
            val tw = ((sin((phase * 6.28 + s.speed).toDouble()) + 1.0) / 2.0).toFloat()
            val a = 0.28f + 0.60f * tw
            paint.color = Color.argb((a * 255f).toInt(), 226, 234, 255)
            canvas.drawCircle(s.x * w, s.y * h, s.r, paint)
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }
}
