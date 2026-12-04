package com.vbrowser.vpnclient

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.widget.FrameLayout

/**
 * Кнопка питания-«орб»: под ядром рисуется мягкое радиальное свечение.
 * В подключённом состоянии свечение зелёное и пульсирует сильнее.
 * Фон (кольцо + градиентное ядро) задаётся стандартным setBackgroundResource.
 */
class PowerOrbView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private var connected = false
    private var pulse = 0f
    private var anim: ValueAnimator? = null

    init {
        if (ThemeKit.animMs(context) > 0L) {
            anim = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 2200L
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.REVERSE
                addUpdateListener {
                    pulse = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }
    }

    fun setConnected(value: Boolean) {
        if (connected != value) {
            connected = value
            invalidate()
        }
    }

    override fun draw(canvas: Canvas) {
        val r = width / 2f
        if (r > 0f) {
            val cxs = r
            val spread = 1.06f + pulse * (if (connected) 0.20f else 0.07f)
            val color = if (connected) ThemeKit.connected(context) else ThemeKit.accent(context)
            val alpha = ((if (connected) 76 else 40) + pulse * (if (connected) 60 else 22))
                .toInt().coerceIn(0, 150)
            glow.shader = RadialGradient(
                cxs, cxs, r * spread,
                intArrayOf(color, Color.TRANSPARENT), null, Shader.TileMode.CLAMP
            )
            glow.alpha = alpha
            canvas.drawCircle(cxs, cxs, r * spread, glow)
            glow.shader = null
            glow.alpha = 255
        }
        super.draw(canvas)
    }

    override fun onDetachedFromWindow() {
        anim?.cancel()
        anim = null
        super.onDetachedFromWindow()
    }
}
