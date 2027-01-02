package dev.konraditurbe.osmosis.ui

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch
import dev.konraditurbe.osmosis.R

/** Overflow popup menu and About TesserSync bottom sheet for the Choose Device screen. */
object ChooseDeviceDialogs {

    fun showOverflowMenu(
        activity: Activity,
        anchor: View,
        onToggleLogs: (Boolean) -> Unit,
        onAbout: () -> Unit,
    ): PopupWindow {
        val prefs = activity.getSharedPreferences("osmosis", Context.MODE_PRIVATE)
        val view = activity.layoutInflater.inflate(R.layout.popup_choose_device, null)
        val sw = view.findViewById<MaterialSwitch>(R.id.menuLogsSwitch)
        sw.isChecked = prefs.getBoolean("save_logs", false)
        val tintSwitch = { on: Boolean ->
            val track = ContextCompat.getColor(activity, if (on) R.color.osmo_accent else R.color.osmo_track)
            val thumb = ContextCompat.getColor(activity, if (on) R.color.osmo_on_accent else R.color.osmo_ink)
            sw.trackTintList = ColorStateList.valueOf(track)
            sw.thumbTintList = ColorStateList.valueOf(thumb)
        }
        tintSwitch(sw.isChecked)

        val popup = PopupWindow(
            view,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            true,
        ).apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            elevation = 12f
        }
        view.findViewById<View>(R.id.menuLogsRow).setOnClickListener {
            val next = !sw.isChecked
            sw.isChecked = next
            tintSwitch(next)
            prefs.edit().putBoolean("save_logs", next).apply()
            onToggleLogs(next)
        }
        view.findViewById<View>(R.id.menuAboutRow).setOnClickListener {
            popup.dismiss()
            onAbout()
        }
        popup.showAsDropDown(anchor, 0, (4 * activity.resources.displayMetrics.density).toInt(), Gravity.END)
        return popup
    }

    fun showAboutSheet(activity: Activity) {
        val dlg = BlurredBottomSheetDialog(activity)
        val dp = activity.resources.displayMetrics.density
        val pad = (20 * dp).toInt()
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ContextCompat.getColor(activity, R.color.osmo_surface))
            setPadding(pad, (18 * dp).toInt(), pad, (24 * dp).toInt())
        }
        box.addView(TextView(activity).apply {
            text = activity.getString(R.string.app_name)
            setTextColor(ContextCompat.getColor(activity, R.color.osmo_ink))
            textSize = 18f
            setTypeface(typeface, Typeface.BOLD)
        })
        box.addView(TextView(activity).apply {
            text = activity.getString(R.string.about_body)
            setTextColor(ContextCompat.getColor(activity, R.color.osmo_muted))
            textSize = 12.5f
            setPadding(0, (4 * dp).toInt(), 0, (14 * dp).toInt())
        })
        fun infoRow(label: String, value: String) {
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                setBackgroundResource(R.drawable.bg_card_neutral)
                setPadding((12 * dp).toInt(), (10 * dp).toInt(), (12 * dp).toInt(), (10 * dp).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { bottomMargin = (8 * dp).toInt() }
            }
            row.addView(TextView(activity).apply {
                text = label
                setTextColor(ContextCompat.getColor(activity, R.color.osmo_muted))
                textSize = 13f
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            row.addView(TextView(activity).apply {
                text = value
                setTextColor(ContextCompat.getColor(activity, R.color.osmo_ink))
                textSize = 13f
                setTypeface(typeface, Typeface.BOLD)
            })
            box.addView(row)
        }
        val ver = runCatching {
            activity.packageManager.getPackageInfo(activity.packageName, 0).versionName
        }.getOrDefault("1.6.1-rc2")
        infoRow(activity.getString(R.string.about_version_label), ver ?: "1.6.1-rc2")
        infoRow(activity.getString(R.string.about_network_label), activity.getString(R.string.about_network_value))
        box.addView(MaterialButton(activity).apply {
            text = activity.getString(android.R.string.ok)
            isAllCaps = false
            setTextColor(ContextCompat.getColor(activity, R.color.osmo_on_accent))
            backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(activity, R.color.osmo_accent))
            cornerRadius = (6 * dp).toInt()
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (48 * dp).toInt(),
            ).apply { topMargin = (6 * dp).toInt() }
            setOnClickListener { dlg.dismiss() }
        })
        dlg.setContentView(box)
        dlg.show()
    }
}
