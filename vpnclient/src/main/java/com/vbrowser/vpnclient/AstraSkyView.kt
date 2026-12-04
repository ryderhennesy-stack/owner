package com.vbrowser.vpnclient

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.math.sin
import kotlin.random.Random

/**
 * Фон Astra в стиле классических обоев: днём — синее небо, плывущие облака и зелёный холм,
 * ночью — звёздное небо над тёмным холмом. Рисуется за всем контентом.
 * При отключённых системных анимациях статично.
 */
class AstraSkyView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private data class Puff(val x: Float, val y: Float, val s: Float, val speed: Float)
    private data class Star(val x: Float, val y: Float, val r: Float, val speed: Float)

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var puffs: List<Puff> = emptyList()
    private var stars: List<Star> = emptyList()
    private var phase = 0f
    private var animator: ValueAnimator? = null
    private val dark = ThemeKit.isDark(context)

    init {
        if (ThemeKit.animMs(context) > 0L) {
            animator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = if (dark) 4200L else 24000L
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
        val rnd = Random(7)
        puffs = if (dark) emptyList() else List(5) {
            Puff(
                rnd.nextFloat(),
                0.10f + rnd.nextFloat() * 0.30f,
                0.55f + rnd.nextFloat() * 0.75f,
                0.05f + rnd.nextFloat() * 0.09f
            )
        }
        stars = if (dark) List(90) {
            Star(
                rnd.nextFloat(),
                rnd.nextFloat() * 0.78f,
                (rnd.nextFloat() * 1.6f + 0.6f),
                rnd.nextFloat() * 6.28f
            )
        } else emptyList()
    }

    private fun drawCloud(canvas: Canvas, cx: Float, cy: Float, s: Float) {
        paint.shader = null
        paint.color = Color.argb(215, 255, 255, 255)
        canvas.drawCircle(cx, cy, 26f * s, paint)
        canvas.drawCircle(cx + 30f * s, cy + 6f * s, 20f * s, paint)
        canvas.drawCircle(cx - 30f * s, cy + 8f * s, 18f * s, paint)
        canvas.drawCircle(cx + 10f * s, cy - 14f * s, 18f * s, paint)
        canvas.drawCircle(cx - 12f * s, cy - 10f * s, 15f * s, paint)
    }

    private fun drawHill(canvas: Canvas, w: Float, h: Float, top: Float, lightTop: Int, lightBottom: Int, darkTop: Int, darkBottom: Int) {
        val path = Path()
        path.moveTo(0f, h * top)
        path.cubicTo(w * 0.28f, h * (top - 0.10f), w * 0.55f, h * (top + 0.14f), w, h * (top + 0.02f))
        path.lineTo(w, h)
        path.lineTo(0f, h)
        path.close()
        paint.shader = LinearGradient(
            0f, h * top, 0f, h,
            lightTop, lightBottom, Shader.TileMode.CLAMP
        )
        canvas.drawPath(path, paint)
        // тень на правом склоне
        val shade = Path()
        shade.moveTo(w * 0.55f, h * (top + 0.02f))
        shade.cubicTo(w * 0.72f, h * (top + 0.09f), w * 0.86f, h * (top + 0.05f), w, h * (top + 0.02f))
        shade.lineTo(w, h)
        shade.lineTo(w * 0.55f, h)
        shade.close()
        paint.shader = LinearGradient(
            0f, h * top, w, h,
            darkTop, darkBottom, Shader.TileMode.CLAMP
        )
        canvas.drawPath(shade, paint)
        paint.shader = null
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        if (dark) {
            // ночное небо
            paint.shader = LinearGradient(
                0f, 0f, 0f, h,
                0xFF050B1C.toInt(), 0xFF16295A.toInt(), Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, h, paint)
            paint.shader = null
            for (s in stars) {
                val tw = ((sin((phase * 6.28 + s.speed).toDouble()) + 1.0) / 2.0).toFloat()
                val a = 0.30f + 0.62f * tw
                paint.color = Color.argb((a * 255f).toInt(), 232, 238, 255)
                canvas.drawCircle(s.x * w, s.y * h, s.r, paint)
            }
            // тонкий месяц
            paint.color = Color.argb(230, 240, 244, 255)
            canvas.drawCircle(w * 0.80f, h * 0.10f, w * 0.035f, paint)
            paint.color = Color.argb(255, 5, 11, 28)
            canvas.drawCircle(w * 0.815f, h * 0.092f, w * 0.030f, paint)
            drawHill(canvas, w, h, 0.82f, 0xFF14260F.toInt(), 0xFF0A140A.toInt(), 0x33120E08, 0x66120E08)
        } else {
            // дневное небо
            paint.shader = LinearGradient(
                0f, 0f, 0f, h * 0.9f,
                0xFF2B5FC7.toInt(), 0xFF9DBCED.toInt(), Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, h, paint)
            // солнечный ореол
            paint.shader = RadialGradient(
                w * 0.78f, h * 0.06f, w * 0.6f,
                intArrayOf(0x59FFFFFF, 0x00FFFFFF), null, Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, h, paint)
            paint.shader = null
            for (c in puffs) {
                val drift = (c.x + phase * c.speed) % 1.15f
                drawCloud(canvas, (drift - 0.08f) * w, c.y * h, c.s * (w / 360f).coerceIn(0.8f, 1.6f))
            }
            // дымка у горизонта
            paint.shader = LinearGradient(
                0f, h * 0.55f, 0f, h * 0.85f,
                0x00D7E5F8.toInt(), 0xFFD7E5F8.toInt(), Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, h * 0.55f, w, h * 0.85f, paint)
            paint.shader = null
            drawHill(canvas, w, h, 0.80f, 0xFF96CC5B.toInt(), 0xFF3E8E1F.toInt(), 0x402E5C12, 0x88244A0E.toInt())
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }
}
