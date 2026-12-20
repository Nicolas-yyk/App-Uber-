package br.com.rotalucro.copiloto

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import kotlin.math.abs

class MiniBarChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var points: List<DailyPoint> = emptyList()

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#1B2532")
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#94A3B8")
        textAlign = Paint.Align.CENTER
        textSize = 11f * resources.displayMetrics.scaledDensity
    }
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#CBD5E1")
        textAlign = Paint.Align.CENTER
        textSize = 9.5f * resources.displayMetrics.scaledDensity
    }
    private val rect = RectF()

    fun setData(data: List<DailyPoint>) {
        points = data
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (points.isEmpty()) return

        val d = resources.displayMetrics.density
        val padTop = 20f * d
        val padBottom = 24f * d
        val chartH = (height - padTop - padBottom).coerceAtLeast(12f * d)
        val slotW = width.toFloat() / points.size.toFloat()
        val barW = (slotW * 0.48f).coerceAtMost(28f * d)
        val corner = 6f * d

        val maxAbs = points.maxOfOrNull { abs(it.netProfit) }?.coerceAtLeast(1.0) ?: 1.0

        for (i in points.indices) {
            val pt = points[i]
            val cx = slotW * i + slotW / 2f
            val left = cx - barW / 2f
            val right = cx + barW / 2f

            // Trilho de fundo
            rect.set(left, padTop, right, padTop + chartH)
            canvas.drawRoundRect(rect, corner, corner, trackPaint)

            // Barra de lucro líquido
            val ratio = (abs(pt.netProfit) / maxAbs).toFloat().coerceIn(0f, 1f)
            if (pt.netProfit != 0.0) {
                val filledH = (chartH * ratio).coerceAtLeast(5f * d)
                val top = padTop + chartH - filledH
                barPaint.color = if (pt.netProfit >= 0.0) {
                    Color.parseColor(if (i == points.lastIndex) "#A3E635" else "#10B981")
                } else {
                    Color.parseColor("#EF4444")
                }
                rect.set(left, top, right, padTop + chartH)
                canvas.drawRoundRect(rect, corner, corner, barPaint)

                val valText = if (abs(pt.netProfit) >= 100) {
                    "%.0f".format(pt.netProfit)
                } else {
                    "%.0f".format(pt.netProfit)
                }
                canvas.drawText(valText, cx, top - 5f * d, valuePaint)
            }

            canvas.drawText(pt.label, cx, height - 6f * d, labelPaint)
        }
    }
}
