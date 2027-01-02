package dev.konraditurbe.osmosis.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import com.google.android.material.bottomsheet.BottomSheetDialog

/**
 * [BottomSheetDialog] that applies real blur behind the sheet on Android 12+ (API 31+).
 *
 * Uses [WindowManager.LayoutParams.FLAG_BLUR_BEHIND] + `blurBehindRadius` when cross-window blur
 * is supported, and falls back to [RenderEffect] on the host Activity's decor view when disabled
 * by the device/OS. API 29–30 falls back cleanly to the theme's dark dim.
 */
class BlurredBottomSheetDialog @JvmOverloads constructor(
    context: Context,
    theme: Int = 0,
    private val blurRadiusDp: Float = 22f,
    private val dimAmount: Float = 0.30f,
) : BottomSheetDialog(context, theme) {

    private var appliedDecorBlur = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            window?.let { w ->
                val radiusPx = (blurRadiusDp * context.resources.displayMetrics.density).toInt().coerceAtLeast(1)
                w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                w.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                w.attributes = w.attributes.apply {
                    blurBehindRadius = radiusPx
                    this.dimAmount = this@BlurredBottomSheetDialog.dimAmount
                }
                val crossEnabled = w.windowManager.isCrossWindowBlurEnabled
                Log.i("Osmosis", "SheetBlur: crossWindowBlur=$crossEnabled radiusPx=$radiusPx dim=$dimAmount")
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val crossEnabled = window?.windowManager?.isCrossWindowBlurEnabled == true
            if (!crossEnabled) {
                val act = findActivity(context)
                if (act != null && !act.isFinishing && !act.isDestroyed && !appliedDecorBlur) {
                    val count = synchronized(blurCounts) {
                        val next = (blurCounts[act] ?: 0) + 1
                        blurCounts[act] = next
                        next
                    }
                    if (count == 1) {
                        val px = 14f * context.resources.displayMetrics.density
                        act.window?.decorView?.setRenderEffect(
                            RenderEffect.createBlurEffect(px, px, Shader.TileMode.CLAMP)
                        )
                    }
                    appliedDecorBlur = true
                }
            }
        }
    }

    override fun onStop() {
        if (appliedDecorBlur && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val act = findActivity(context)
            if (act != null) {
                val remaining = synchronized(blurCounts) {
                    val next = ((blurCounts[act] ?: 1) - 1).coerceAtLeast(0)
                    if (next == 0) blurCounts.remove(act) else blurCounts[act] = next
                    next
                }
                if (remaining == 0) {
                    act.window?.decorView?.setRenderEffect(null)
                }
            }
            appliedDecorBlur = false
        }
        super.onStop()
    }

    companion object {
        private val blurCounts = java.util.WeakHashMap<Activity, Int>()
    }

    private fun findActivity(ctx: Context): Activity? {
        var c: Context? = ctx
        while (c is ContextWrapper) {
            if (c is Activity) return c
            c = c.baseContext
        }
        return null
    }
}
