package dev.konraditurbe.osmosis.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View

/**
 * Single circular ring split into 5 equal rounded arc segments reflecting BLE signal strength.
 * - 4..5 segments: green (#3DD68C) — Strong signal
 * - 3 segments:    amber (#FF9F2E) — Good signal
 * - 1..2 segments: red   (#FF5A5F) — Weak signal
 */
class SegmentedSignalRingView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val strokePx = 4.5f * density
    private val arcBounds = RectF()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = strokePx
    }

    var segmentsLit: Int = 4
        set(value) {
            field = value.coerceIn(1, 5)
            invalidate()
        }

    var activeColor: Int = 0xFF3DD68C.toInt()
        set(value) {
            field = value
            invalidate()
        }

    private val unlitColor = 0x1FFFFFFF

    override fun onDraw(canvas: Canvas) {
        val inset = strokePx / 2f + 2f * density
        arcBounds.set(inset, inset, width - inset, height - inset)

        val stepDeg = 72f
        val gapHalfDeg = 9f
        val sweepDeg = stepDeg - gapHalfDeg * 2f

        for (i in 0 until 5) {
            val startDeg = -90f + i * stepDeg + gapHalfDeg
            paint.color = if (i < segmentsLit) activeColor else unlitColor
            canvas.drawArc(arcBounds, startDeg, sweepDeg, false, paint)
        }
    }
}
