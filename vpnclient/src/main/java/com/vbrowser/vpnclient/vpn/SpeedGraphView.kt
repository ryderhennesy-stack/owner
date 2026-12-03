package com.vbrowser.vpnclient.vpn

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View

/**
 * Живой график скорости (down/up) за последнюю минуту, сэмпл раз в секунду.
 * Рисуется двумя линиями с заливкой; цвет задаётся активностью под тему.
 */
class SpeedGraphView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val maxSamples = 60
    private val down = FloatArray(maxSamples)
    private val up = FloatArray(maxSamples)
    private var head = 0
    private var filled = 0

    var downColor: Int = 0xFF3D8BFF.toInt()
    var upColor: Int = 0x80FFFFFF.toInt()

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        strokeCap = Paint.Cap.ROUND
    }

    /** Добавляет сэмпл скорости в байтах/сек. */
    @Synchronized
    fun addSample(downBps: Float, upBps: Float) {
        down[head] = downBps.coerceAtLeast(0f)
        up[head] = upBps.coerceAtLeast(0f)
        head = (head + 1) % maxSamples
        if (filled < maxSamples) filled++
        invalidate()
    }

    @Synchronized
    fun maxDownBps(): Float {
        var m = 0f
        for (i in 0 until filled) if (down[i] > m) m = down[i]
        return m
    }

    @Synchronized
    fun maxUpBps(): Float {
        var m = 0f
        for (i in 0 until filled) if (up[i] > m) m = up[i]
        return m
    }

    /**
     * Рисует текущие данные графика в bitmap произвольного размера —
     * независимо от того, была ли view разложена на экране (для PNG-экспорта).
     */
    @Synchronized
    fun renderBitmap(width: Int, height: Int, background: Int, labelColor: Int, header: String, stats: String, emptyText: String): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(background)
        val w = width.toFloat()
        val h = height.toFloat()
        var peak = 1f
        for (i in 0 until filled) {
            if (down[i] > peak) peak = down[i]
            if (up[i] > peak) peak = up[i]
        }
        drawSeries(canvas, up, w, h, peak, upColor, withFill = true)
        drawSeries(canvas, up, w, h, peak, upColor, withFill = false)
        drawSeries(canvas, down, w, h, peak, downColor, withFill = true)
        drawSeries(canvas, down, w, h, peak, downColor, withFill = false)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = labelColor
            textSize = 30f
        }
        canvas.drawText(header, 28f, 46f, paint)
        if (filled > 0) {
            canvas.drawText(stats, 28f, 88f, paint)
        } else {
            val center = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = labelColor
                textSize = 34f
                textAlign = Paint.Align.CENTER
                alpha = 140
            }
            canvas.drawText(emptyText, w / 2f, h / 2f, center)
        }
        return bitmap
    }

    @Synchronized
    fun clear() {
        java.util.Arrays.fill(down, 0f)
        java.util.Arrays.fill(up, 0f)
        head = 0
        filled = 0
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return
        var peak = 1f
        for (i in 0 until filled) {
            if (down[i] > peak) peak = down[i]
            if (up[i] > peak) peak = up[i]
        }
        drawSeries(canvas, up, w, h, peak, upColor, withFill = true)
        drawSeries(canvas, up, w, h, peak, upColor, withFill = false)
        drawSeries(canvas, down, w, h, peak, downColor, withFill = true)
        drawSeries(canvas, down, w, h, peak, downColor, withFill = false)
    }

    private fun drawSeries(
        canvas: Canvas,
        data: FloatArray,
        w: Float,
        h: Float,
        peak: Float,
        color: Int,
        withFill: Boolean
    ) {
        if (filled == 0) return
        val step = w / (maxSamples - 1).coerceAtLeast(1)
        val path = Path()
        var started = false
        for (i in 0 until filled) {
            val idx = (head - filled + i + maxSamples * 2) % maxSamples
            val x = i * step
            val y = h - (data[idx] / peak) * (h - 6f) - 3f
            if (!started) {
                path.moveTo(x, y)
                started = true
            } else {
                path.lineTo(x, y)
            }
        }
        if (!started) return
        if (withFill) {
            val fill = Path(path)
            fill.lineTo((filled - 1) * step, h)
            fill.lineTo(0f, h)
            fill.close()
            fillPaint.color = color
            fillPaint.alpha = 40
            canvas.drawPath(fill, fillPaint)
        }
        linePaint.color = color
        linePaint.alpha = 230
        canvas.drawPath(path, linePaint)
    }
}
