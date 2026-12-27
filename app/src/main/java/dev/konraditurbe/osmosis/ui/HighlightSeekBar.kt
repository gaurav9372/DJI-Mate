package dev.konraditurbe.osmosis.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatSeekBar
import androidx.core.content.ContextCompat
import dev.konraditurbe.osmosis.R

/**
 * A SeekBar that draws crisp vector diamond markers on its track, one per highlight timestamp.
 *
 * Drawing inside the SeekBar keeps every marker mathematically aligned with the thumb geometry.
 * [marks] are milliseconds; [max] is the clip duration in ms.
 */
class HighlightSeekBar @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    AppCompatSeekBar(context, attrs) {

    var marks: List<Int> = emptyList()
        set(value) { field = value; invalidate() }

    private val diamondPath = Path()
    private val halfSize = 5.5f * resources.displayMetrics.density

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.osmo_accent)
    }

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.25f * resources.displayMetrics.density
        color = 0xCC0E1013.toInt()
    }

    fun setMarkColor(color: Int) {
        fillPaint.color = color
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val duration = max
        if (duration <= 0 || marks.isEmpty()) return
        val left = paddingLeft.toFloat()
        val track = (width - paddingLeft - paddingRight).toFloat()
        if (track <= 0f) return
        val cy = height / 2f
        val r = halfSize
        for (ms in marks) {
            val frac = (ms.toFloat() / duration).coerceIn(0f, 1f)
            val cx = left + frac * track
            diamondPath.reset()
            diamondPath.moveTo(cx, cy - r)
            diamondPath.lineTo(cx + r, cy)
            diamondPath.lineTo(cx, cy + r)
            diamondPath.lineTo(cx - r, cy)
            diamondPath.close()
            canvas.drawPath(diamondPath, fillPaint)
            canvas.drawPath(diamondPath, strokePaint)
        }
    }
}
