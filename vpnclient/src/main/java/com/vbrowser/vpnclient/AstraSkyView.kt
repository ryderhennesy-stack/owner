package com.vbrowser.vpnclient

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View

/**
 * Фон Astra Aurora: мягкий вертикальный градиент — глубокий сине-индиговый
 * (ночь) или светлый рассветный (день). Чистая подложка под скруглённые виджеты.
 */
class AstraSkyView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val dark = ThemeKit.isDark(context)

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        paint.shader = LinearGradient(
            0f, 0f, 0f, h,
            if (dark) 0xFF0A0E20.toInt() else 0xFFF7F9FF.toInt(),
            if (dark) 0xFF172045.toInt() else 0xFFDCE3F7.toInt(),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.shader = null
    }
}
