package com.vbrowser.vpnclient

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.math.sin
import kotlin.random.Random

/**
 * Фон Astra: живое небо. В тёмной теме — звёздное поле с туманностями (мерцание),
 * в светлой — мягкие тёплые ореолы и лёгкие «частицы». Рисуется за всем контентом.
 * При отключённых системных анимациях статично.
 */
class AstraSkyView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private data class Star(val x: Float, val y: Float, val r: Float, val speed: Float)

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var stars: List<Star> = emptyList()
    private var phase = 0f
    private var twinkle: ValueAnimator? = null
    private val dark = ThemeKit.isDark(context)

    init {
        if (ThemeKit.animMs(context) > 0L) {
            twinkle = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 4200L
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.REVERSE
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
        val rnd = Random(7)
        stars = List(if (dark) 72 else 20) {
            Star(
                rnd.nextFloat(),
                rnd.nextFloat() * 0.8f,
                (rnd.nextFloat() * 1.7f + 0.7f) * if (dark) 1f else 1.6f,
                rnd.nextFloat() * 6.28f
            )
        }
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        if (dark) {
            // туманность: индиго сверху-справа
            paint.shader = RadialGradient(
                w * 0.85f, h * 0.06f, w * 0.75f,
                intArrayOf(0x2E7C8CFF, 0x007C8CFF), null, Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, h, paint)
            // туманность: мята снизу-слева
            paint.shader = RadialGradient(
                w * 0.06f, h * 0.6f, w * 0.55f,
                intArrayOf(0x1F34D399, 0x0034D399), null, Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, h, paint)
            paint.shader = null
            for (s in stars) {
                val tw = ((sin((phase * 6.28 + s.speed).toDouble()) + 1.0) / 2.0).toFloat()
                val a = 0.30f + 0.62f * tw
                paint.color = Color.argb((a * 255f).toInt(), 232, 238, 255)
                canvas.drawCircle(s.x * w, s.y * h, s.r, paint)
            }
        } else {
            // светлый рассветный ореол
            paint.shader = RadialGradient(
                w * 0.82f, -h * 0.08f, w * 0.95f,
                intArrayOf(0x66F0E7D2, 0x00F0E7D2), null, Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, h, paint)
            paint.shader = RadialGradient(
                w * 0.12f, h * 0.95f, w * 0.6f,
                intArrayOf(0x4CD9EEDC, 0x00D9EEDC), null, Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, h, paint)
            paint.shader = null
            for (s in stars) {
                val tw = ((sin((phase * 6.28 + s.speed).toDouble()) + 1.0) / 2.0).toFloat()
                paint.color = Color.argb((0.16f * tw * 255f).toInt(), 38, 43, 41)
                canvas.drawCircle(s.x * w, s.y * h, s.r, paint)
            }
        }
    }

    override fun onDetachedFromWindow() {
        twinkle?.cancel()
        twinkle = null
        super.onDetachedFromWindow()
    }
}
