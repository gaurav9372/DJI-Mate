package dev.konraditurbe.osmosis.ui

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.snackbar.Snackbar
import dev.konraditurbe.osmosis.R

/**
 * Compact, TesserSync-styled Snackbar helper that anchors above bottom bars/footers
 * so transient feedback never overlaps navigation tabs or action buttons.
 */
object UiFeedback {
    @Volatile private var active: Snackbar? = null

    fun show(
        activity: Activity,
        message: String,
        anchor: View? = null,
        longDuration: Boolean = false,
        anchorProvider: (() -> View?)? = null,
    ) {
        val root = activity.findViewById<View>(android.R.id.content) ?: return
        val msg = message.trim()
        if (msg.isEmpty() || activity.isFinishing || activity.isDestroyed) return

        root.post {
            if (activity.isFinishing || activity.isDestroyed) return@post
            runCatching { active?.dismiss() }
            val duration = if (longDuration) Snackbar.LENGTH_LONG else Snackbar.LENGTH_SHORT
            val sb = Snackbar.make(root, msg, duration)
            val resolvedAnchor = anchorProvider?.invoke() ?: anchor
            if (resolvedAnchor != null && resolvedAnchor.visibility == View.VISIBLE && resolvedAnchor.isAttachedToWindow) {
                sb.anchorView = resolvedAnchor
            }
            val dp = activity.resources.displayMetrics.density
            val sbView = sb.view
            val bgColor = ContextCompat.getColor(activity, R.color.osmo_surface_dim)
            val borderColor = ContextCompat.getColor(activity, R.color.osmo_track)
            val inkColor = ContextCompat.getColor(activity, R.color.osmo_ink)
            sbView.backgroundTintList = null
            sbView.background = GradientDrawable().apply {
                setColor(bgColor)
                setStroke((1 * dp).toInt(), borderColor)
                cornerRadius = 6 * dp
            }
            sbView.elevation = 8 * dp
            sbView.setPadding((14 * dp).toInt(), (10 * dp).toInt(), (14 * dp).toInt(), (10 * dp).toInt())
            (sbView.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                val side = (16 * dp).toInt()
                lp.setMargins(side, lp.topMargin, side, (14 * dp).toInt())
                sbView.layoutParams = lp
            }
            val tv = sbView.findViewById<TextView>(com.google.android.material.R.id.snackbar_text)
            tv?.apply {
                setTextColor(inkColor)
                textSize = 13f
                maxLines = 3
            }
            sb.setActionTextColor(Color.WHITE)
            active = sb
            sb.show()
        }
    }
}
