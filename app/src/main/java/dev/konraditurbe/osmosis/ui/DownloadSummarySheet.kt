package dev.konraditurbe.osmosis.ui

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import dev.konraditurbe.osmosis.R

/**
 * Bottom sheet shown when all queued files finish downloading.
 * Displays files downloaded, total size, and elapsed time; [onDismissed] clears the Queue.
 */
object DownloadSummarySheet {
    fun show(
        activity: Activity,
        savedCount: Int,
        totalBytes: Long,
        elapsedSec: Long,
        cancelled: Boolean = false,
        totalQueued: Int = savedCount,
        onDismissed: () -> Unit,
    ) {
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
            if (cancelled) {
                background = ContextCompat.getDrawable(activity, R.drawable.bg_chip_muted)
                setImageResource(R.drawable.ic_lucide_x)
                imageTintList = ColorStateList.valueOf(
                    ContextCompat.getColor(activity, if (savedCount > 0) R.color.osmo_accent else R.color.osmo_danger)
                )
            } else {
                background = ContextCompat.getDrawable(activity, R.drawable.bg_badge_saved)
                setImageResource(R.drawable.ic_check)
                imageTintList = ColorStateList.valueOf(ContextCompat.getColor(activity, R.color.white))
            }
            setPadding(px(12), px(12), px(12), px(12))
        }
        box.addView(badge)
        box.addView(TextView(activity).apply {
            text = if (cancelled) "Download cancelled" else "All files downloaded"
            gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(activity, R.color.osmo_ink))
            textSize = 19f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, px(14), 0, px(4))
        })
        box.addView(TextView(activity).apply {
            text = if (cancelled) {
                if (savedCount > 0) "$savedCount of $totalQueued files saved to DCIM/TesserSync."
                else "No files were transferred."
            } else {
                "Saved to DCIM/TesserSync on your phone."
            }
            gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(activity, R.color.osmo_muted))
            textSize = 13f
            setPadding(0, 0, 0, px(16))
        })

        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = ContextCompat.getDrawable(activity, R.drawable.bg_card_neutral)
            setPadding(px(14), px(4), px(14), px(4))
        }
        fun addRow(label: String, value: String, last: Boolean = false) {
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, px(10), 0, px(10))
            }
            row.addView(TextView(activity).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                text = label
                setTextColor(ContextCompat.getColor(activity, R.color.osmo_muted))
                textSize = 13f
            })
            row.addView(TextView(activity).apply {
                text = value
                setTextColor(ContextCompat.getColor(activity, R.color.osmo_ink))
                textSize = 13.5f
                setTypeface(typeface, Typeface.BOLD)
                fontFeatureSettings = "tnum"
            })
            card.addView(row)
            if (!last) {
                card.addView(View(activity).apply {
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(1))
                    setBackgroundColor(ContextCompat.getColor(activity, R.color.osmo_track))
                })
            }
        }
        addRow("Files downloaded", savedCount.toString())
        if (cancelled) {
            addRow("Not transferred", (totalQueued - savedCount).coerceAtLeast(0).toString())
        }
        addRow("Total size", FormatUtils.fmtBytes(activity, totalBytes))
        addRow("Time taken", FormatUtils.fmtEta(elapsedSec), last = true)
        box.addView(card)

        val doneBtn = MaterialButton(activity).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                px(48),
            ).apply { topMargin = px(16) }
            text = "Done"
            cornerRadius = px(6)
            setTextColor(ContextCompat.getColor(activity, R.color.osmo_on_accent))
            backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(activity, R.color.osmo_accent))
            setOnClickListener { dlg.dismiss() }
        }
        box.addView(doneBtn)

        dlg.setContentView(box)
        dlg.setOnDismissListener { onDismissed() }
        dlg.show()
    }
}
