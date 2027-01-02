package dev.konraditurbe.osmosis.ui

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import dev.konraditurbe.osmosis.R

/**
 * Clean bottom sheet shown when the camera disconnects unexpectedly while browsing Gallery/Queue/Info.
 * Replaces abrupt silent redirects or raw AlertDialogs.
 */
object DisconnectedSheet {
    private var activeSheet: BottomSheetDialog? = null

    fun show(
        activity: Activity,
        modelName: String,
        hadActiveDownload: Boolean,
        onDismissed: () -> Unit = {},
    ) {
        if (activity.isFinishing || activity.isDestroyed) return
        activeSheet?.let { runCatching { it.dismiss() } }

        val dlg = BlurredBottomSheetDialog(activity)
        val dp = activity.resources.displayMetrics.density
        fun px(v: Int) = (v * dp).toInt()

        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ContextCompat.getColor(activity, R.color.osmo_surface))
            setPadding(px(20), px(22), px(20), px(24))
        }

        val badge = ImageView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(px(48), px(48)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            }
            background = ContextCompat.getDrawable(activity, R.drawable.bg_btn_danger_soft)
            setImageResource(R.drawable.ic_lucide_wifi)
            imageTintList = ColorStateList.valueOf(ContextCompat.getColor(activity, R.color.osmo_danger))
            setPadding(px(12), px(12), px(12), px(12))
        }
        box.addView(badge)

        box.addView(TextView(activity).apply {
            text = "Camera disconnected"
            gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(activity, R.color.osmo_ink))
            textSize = 19f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, px(14), 0, px(4))
        })

        box.addView(TextView(activity).apply {
            text = "$modelName turned off or moved out of range."
            gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(activity, R.color.osmo_muted))
            textSize = 13f
            setPadding(0, 0, 0, px(14))
        })

        val note = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = ContextCompat.getDrawable(activity, R.drawable.bg_card_neutral)
            setPadding(px(14), px(11), px(14), px(11))
        }
        note.addView(TextView(activity).apply {
            text = if (hadActiveDownload) {
                "Your active download was stopped. Any files already saved remain in DCIM/TesserSync."
            } else {
                "Power the camera back on near your phone to reconnect automatically."
            }
            setTextColor(ContextCompat.getColor(activity, R.color.osmo_muted))
            textSize = 12.5f
            gravity = Gravity.CENTER
        })
        box.addView(note)

        val btn = MaterialButton(activity).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                px(48),
            ).apply { topMargin = px(16) }
            text = "Back to Choose Device"
            isAllCaps = false
            cornerRadius = px(6)
            setTextColor(ContextCompat.getColor(activity, R.color.osmo_on_accent))
            backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(activity, R.color.osmo_accent))
            setOnClickListener { dlg.dismiss() }
        }
        box.addView(btn)

        dlg.setContentView(box)
        dlg.setOnDismissListener {
            if (activeSheet === dlg) activeSheet = null
            onDismissed()
        }
        activeSheet = dlg
        dlg.show()
    }
}
