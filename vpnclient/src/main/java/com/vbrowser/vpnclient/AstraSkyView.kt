package com.vbrowser.vpnclient

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View

/**
 * Фон Astra в стиле Symbian Belle: плоская вертикальная заливка — глубокий
 * графитово-синий (ночь) или светло-серый (день). Никаких пятен, аврор и бликов —
 * чистая плоская подложка под плоские скруглённые виджеты.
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
            if (dark) 0xFF101820.toInt() else 0xFFEDF1F6.toInt(),
            if (dark) 0xFF1A2534.toInt() else 0xFFDCE2EB.toInt(),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.shader = null
    }
}
