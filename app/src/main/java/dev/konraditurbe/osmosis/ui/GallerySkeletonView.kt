package dev.konraditurbe.osmosis.ui

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import dev.konraditurbe.osmosis.R

/**
 * Lightweight native skeleton grid shown in Gallery while the camera manifest loads.
 * Renders a faux date header bar plus pulsing 1:1 square tiles matching [cols] with 1px gaps.
 */
class GallerySkeletonView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : LinearLayout(context, attrs) {

    private var pulseAnim: ObjectAnimator? = null
    private var builtCols = -1

    init {
        orientation = VERTICAL
        setBackgroundColor(ContextCompat.getColor(context, R.color.osmo_bg))
    }

    fun show(cols: Int) {
        val safeCols = cols.coerceIn(2, 7)
        if (builtCols != safeCols || childCount == 0) {
            buildGrid(safeCols)
        }
        visibility = View.VISIBLE
        if (pulseAnim == null) {
            pulseAnim = ObjectAnimator.ofFloat(this, View.ALPHA, 0.42f, 0.90f).apply {
                duration = 720L
                repeatMode = ValueAnimator.REVERSE
                repeatCount = ValueAnimator.INFINITE
            }
        }
        if (pulseAnim?.isRunning != true) pulseAnim?.start()
    }

    fun hide() {
        pulseAnim?.cancel()
        alpha = 1f
        visibility = View.GONE
    }

    override fun onDetachedFromWindow() {
        pulseAnim?.cancel()
        super.onDetachedFromWindow()
    }

    private fun buildGrid(cols: Int) {
        builtCols = cols
        removeAllViews()
        val dp = resources.displayMetrics.density
        val gap = (dp * 0.9f).toInt().coerceAtLeast(1)
        val tileColor = ContextCompat.getColor(context, R.color.osmo_surface_dim)
        val headerColor = ContextCompat.getColor(context, R.color.osmo_surface)

        // Subtle date-header bar placeholder
        addView(View(context).apply {
            setBackgroundColor(headerColor)
            layoutParams = LayoutParams((84 * dp).toInt(), (12 * dp).toInt()).apply {
                setMargins((12 * dp).toInt(), (12 * dp).toInt(), 0, (10 * dp).toInt())
            }
        })

        // 5 rows of crisp 1:1 square tiles spanning full width with 1px gaps
        val rows = 6
        for (r in 0 until rows) {
            val row = LinearLayout(context).apply {
                orientation = HORIZONTAL
                layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = gap
                }
            }
            for (c in 0 until cols) {
                val cell = SquareView(context).apply {
                    setBackgroundColor(tileColor)
                    layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (c < cols - 1) marginEnd = gap
                    }
                }
                row.addView(cell)
            }
            addView(row)
        }
    }

    private class SquareView(context: Context) : View(context) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            super.onMeasure(widthMeasureSpec, widthMeasureSpec)
        }
    }
}
