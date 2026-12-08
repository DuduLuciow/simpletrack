package com.simpletrack

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import java.util.Locale

/** Gráfico de barras simples (distância dos últimos dias). */
class BarChartView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {

    private var values: List<Double> = emptyList()
    private var labels: List<String> = emptyList()
    private val d = resources.displayMetrics.density
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE8590C.toInt() }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF555555.toInt()
        textSize = 11f * resources.displayMetrics.density
        textAlign = Paint.Align.CENTER
    }

    fun setData(v: List<Double>, l: List<String>) {
        values = v
        labels = l
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (values.isEmpty()) return
        val w = width.toFloat()
        val h = height.toFloat()
        val top = 20f * d
        val bottom = 22f * d
        val maxV = (values.maxOrNull() ?: 0.0).coerceAtLeast(0.001)
        val slot = w / values.size
        val barW = slot * 0.55f
        for (i in values.indices) {
            val bh = ((h - top - bottom) * (values[i] / maxV)).toFloat()
            val cx = slot * i + slot / 2f
            val rect = RectF(cx - barW / 2f, h - bottom - bh, cx + barW / 2f, h - bottom)
            canvas.drawRoundRect(rect, 6f * d, 6f * d, barPaint)
            if (values[i] > 0) {
                val t = String.format(Locale.forLanguageTag("pt-BR"), "%.1f", values[i])
                canvas.drawText(t, cx, h - bottom - bh - 4f * d, textPaint)
            }
            canvas.drawText(labels[i], cx, h - 6f * d, textPaint)
        }
    }
}
