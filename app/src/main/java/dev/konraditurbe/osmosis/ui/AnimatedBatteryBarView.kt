package dev.konraditurbe.osmosis.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.core.content.ContextCompat
import dev.konraditurbe.osmosis.R

/**
 * Rounded progress bar for camera battery.
 * Displays a smooth animated green gradient while charging, or solid green/orange/red otherwise.
 */
class AnimatedBatteryBarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    var progress: Int = 0
        set(value) {
            field = value.coerceIn(0, 100)
            invalidate()
        }

    var charging: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            updateAnimator()
            invalidate()
        }

    var barColor: Int = ContextCompat.getColor(context, R.color.osmo_green)
        set(value) {
            field = value
            invalidate()
        }

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.osmo_track)
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trackRect = RectF()
    private val fillRect = RectF()
    private val shaderMatrix = Matrix()
    private var chargingShader: LinearGradient? = null
    private var lastShaderW = 0f
    private var animPhase = 0f
    private var animator: ValueAnimator? = null

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val r = h / 2f
        trackRect.set(0f, 0f, w, h)
        canvas.drawRoundRect(trackRect, r, r, trackPaint)

        val fillW = (w * (progress / 100f)).coerceIn(0f, w)
        if (fillW <= 0f) return
        fillRect.set(0f, 0f, fillW, h)

        if (charging) {
            if (chargingShader == null || lastShaderW != w) {
                lastShaderW = w
                chargingShader = LinearGradient(
                    0f, 0f, w, 0f,
                    intArrayOf(0xFF16A34A.toInt(), 0xFF34D399.toInt(), 0xFF86EFAC.toInt(), 0xFF34D399.toInt(), 0xFF16A34A.toInt()),
                    floatArrayOf(0f, 0.25f, 0.5f, 0.75f, 1f),
                    Shader.TileMode.REPEAT,
                )
            }
            shaderMatrix.setTranslate(animPhase * w, 0f)
            chargingShader?.setLocalMatrix(shaderMatrix)
            fillPaint.shader = chargingShader
        } else {
            fillPaint.shader = null
            fillPaint.color = barColor
        }
        canvas.drawRoundRect(fillRect, r, r, fillPaint)
    }

    private fun updateAnimator() {
        val shouldRun = charging && isAttachedToWindow && isShown && windowVisibility == VISIBLE
        if (shouldRun) {
            if (animator == null) {
                animator = ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = 1600L
                    repeatCount = ValueAnimator.INFINITE
                    interpolator = LinearInterpolator()
                    addUpdateListener {
                        animPhase = it.animatedValue as Float
                        invalidate()
                    }
                }
            }
            if (animator?.isStarted != true) animator?.start()
        } else {
            animator?.cancel()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updateAnimator()
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        updateAnimator()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        updateAnimator()
    }
}
