package dev.konraditurbe.osmosis.ui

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

    private var pulseAnim: ValueAnimator? = null
    private var builtCols = -1
    private val tileViews = ArrayList<View>()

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
        startPulse()
    }

    fun hide() {
        stopPulse(resetAlpha = true)
        visibility = View.GONE
    }

    private fun startPulse() {
        if (visibility != View.VISIBLE || !isAttachedToWindow) return
        if (pulseAnim == null) {
            pulseAnim = ValueAnimator.ofFloat(0.42f, 0.90f).apply {
                duration = 720L
                repeatMode = ValueAnimator.REVERSE
                repeatCount = ValueAnimator.INFINITE
                addUpdateListener { anim ->
                    val a = anim.animatedValue as Float
                    for (i in 0 until tileViews.size) {
                        tileViews[i].alpha = a
                    }
                }
            }
        }
        if (pulseAnim?.isRunning != true) pulseAnim?.start()
    }

    private fun stopPulse(resetAlpha: Boolean) {
        pulseAnim?.cancel()
        if (resetAlpha) {
            for (i in 0 until tileViews.size) {
                tileViews[i].alpha = 1f
            }
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (visibility == View.VISIBLE) startPulse()
    }

    override fun onDetachedFromWindow() {
        stopPulse(resetAlpha = false)
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == View.VISIBLE && isAttachedToWindow) {
            startPulse()
        } else {
            stopPulse(resetAlpha = true)
        }
    }

    private fun buildGrid(cols: Int) {
        builtCols = cols
        tileViews.clear()
        removeAllViews()
        val dm = resources.displayMetrics
        val dp = dm.density
        val gap = (dp * 0.9f).toInt().coerceAtLeast(1)
        val tileColor = ContextCompat.getColor(context, R.color.osmo_surface_dim)
        val headerColor = ContextCompat.getColor(context, R.color.osmo_surface)

        // Subtle date-header bar placeholder
        val headerBar = View(context).apply {
            setBackgroundColor(headerColor)
            layoutParams = LayoutParams((84 * dp).toInt(), (12 * dp).toInt()).apply {
                setMargins((12 * dp).toInt(), (12 * dp).toInt(), 0, (10 * dp).toInt())
            }
        }
        addView(headerBar)
        tileViews.add(headerBar)

        // Fill the full viewport height cleanly regardless of column count (2–7)
        val cellSizePx = (dm.widthPixels / cols).coerceAtLeast(1)
        val rows = ((dm.heightPixels / cellSizePx) + 2).coerceIn(6, 18)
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
                tileViews.add(cell)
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
