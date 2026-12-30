package dev.konraditurbe.osmosis.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Full-height ambient dot-grid background for the Home screen.
 * Randomly lights up soft Action Amber and slate dot clusters, fading smoothly back to rest.
 * Automatically stops invalidating when hidden or detached to keep CPU/battery usage minimal.
 */
class PolkaDotGridView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private class Cluster(
        val x: Float,
        val y: Float,
        val radius: Float,
        val startMs: Long,
        val durationMs: Long,
        val amber: Boolean,
        val peak: Float
    )

    private val density = resources.displayMetrics.density
    private val spacingPx = 22f * density
    private val baseRadiusPx = 1.45f * density
    private val maxGrowPx = 1.15f * density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val clusters = ArrayList<Cluster>(6)
    private var lastSpawnMs = 0L
    private var running = false

    private val frameRunnable = object : Runnable {
        override fun run() {
            if (!running) return
            invalidate()
            postOnAnimationDelayed(this, 32L)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updateRunningState()
    }

    override fun onDetachedFromWindow() {
        running = false
        removeCallbacks(frameRunnable)
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        updateRunningState()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        updateRunningState()
    }

    private fun animationsEnabled(): Boolean =
        try {
            android.animation.ValueAnimator.areAnimatorsEnabled()
        } catch (_: Throwable) {
            true
        }

    private fun updateRunningState() {
        val shouldRun = isAttachedToWindow && visibility == VISIBLE && windowVisibility == VISIBLE && animationsEnabled()
        if (shouldRun == running) {
            if (!shouldRun && isAttachedToWindow && visibility == VISIBLE) invalidate()
            return
        }
        running = shouldRun
        removeCallbacks(frameRunnable)
        if (running) {
            val now = SystemClock.uptimeMillis()
            if (clusters.isEmpty() && width > 0 && height > 0) {
                spawnCluster(now)
                spawnCluster(now - 900L)
                lastSpawnMs = now
            }
            postOnAnimation(frameRunnable)
        }
    }

    private fun spawnCluster(now: Long) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val marginX = 24f * density
        val marginY = 28f * density
        val isAmber = Random.nextFloat() < 0.65f
        val x = marginX + Random.nextFloat() * max(1f, w - marginX * 2f)
        val y = marginY + Random.nextFloat() * max(1f, h - marginY * 2f)
        val radius = (58f + Random.nextFloat() * 52f) * density
        val duration = 2800L + Random.nextLong(1800L)
        clusters.add(Cluster(x, y, radius, now, duration, isAmber, if (isAmber) 0.85f else 0.52f))
        if (clusters.size > 5) clusters.removeAt(0)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val now = SystemClock.uptimeMillis()
        if (lastSpawnMs == 0L) {
            spawnCluster(now)
            spawnCluster(now - 900L)
            lastSpawnMs = now
        } else if (now - lastSpawnMs > 1150L) {
            spawnCluster(now)
            lastSpawnMs = now
        }

        var idx = clusters.size - 1
        while (idx >= 0) {
            if (now - clusters[idx].startMs >= clusters[idx].durationMs) {
                clusters.removeAt(idx)
            }
            idx--
        }

        val offsetX = (w % spacingPx) / 2f
        val offsetY = (h % spacingPx) / 2f

        var y = offsetY
        while (y <= h) {
            var x = offsetX
            while (x <= w) {
                var amberGlow = 0f
                var slateGlow = 0f

                for (i in 0 until clusters.size) {
                    val c = clusters[i]
                    val dist = hypot(x - c.x, y - c.y)
                    if (dist >= c.radius) continue
                    val progress = ((now - c.startMs).toFloat() / c.durationMs.toFloat()).coerceIn(0f, 1f)
                    val timeEnv = sin(progress * PI).toFloat()
                    val falloff = 1f - dist / c.radius
                    val strength = falloff * falloff * timeEnv * c.peak
                    if (c.amber) {
                        if (strength > amberGlow) amberGlow = strength
                    } else if (strength > slateGlow) {
                        slateGlow = strength
                    }
                }

                val totalGlow = min(1f, amberGlow + slateGlow)
                val r = baseRadiusPx + totalGlow * maxGrowPx

                paint.color = when {
                    amberGlow > 0.02f && amberGlow >= slateGlow ->
                        Color.argb(((0.14f + amberGlow * 0.86f) * 255f).toInt().coerceIn(0, 255), 255, 159, 46)
                    slateGlow > 0.02f ->
                        Color.argb(((0.14f + slateGlow * 0.7f) * 255f).toInt().coerceIn(0, 255), 182, 194, 210)
                    else ->
                        Color.argb(36, 154, 168, 186)
                }

                canvas.drawCircle(x, y, r, paint)
                x += spacingPx
            }
            y += spacingPx
        }
    }
}
