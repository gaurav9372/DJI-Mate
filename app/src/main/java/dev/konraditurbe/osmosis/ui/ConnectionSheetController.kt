package dev.konraditurbe.osmosis.ui

import android.app.Activity
import android.view.View
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.bottomsheet.BottomSheetDialog
import dev.konraditurbe.osmosis.R

/**
 * Owns the 4-step Connection Bottom Sheet shown over Choose Device until the media list is ready:
 * pairing -> Wi-Fi -> camera session -> media library. Gallery opens directly populated with real tiles.
 */
class ConnectionSheetController(
    private val activity: Activity,
    private val onCancel: () -> Unit,
) {
    private var sheet: BottomSheetDialog? = null
    private var contentView: View? = null
    private val timeoutHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val timeoutRunnable = Runnable {
        if (sheet != null) {
            android.widget.Toast.makeText(
                activity,
                "Connection timed out. Make sure the camera is on and nearby.",
                android.widget.Toast.LENGTH_LONG
            ).show()
            sheet?.cancel()
        }
    }

    val isShowing: Boolean get() = contentView != null

    fun show(modelName: String, ssid: String) {
        dismiss()
        val view = activity.layoutInflater.inflate(R.layout.sheet_connecting, null)
        view.findViewById<TextView>(R.id.connSheetTitle).text = "Connecting to $modelName"
        view.findViewById<TextView>(R.id.connSheetSub).text = "$ssid · Keep phone & camera close together"
        view.findViewById<TextView>(R.id.connDesc1).text = "Tap Accept on camera screen if prompted"
        val dlg = BlurredBottomSheetDialog(activity)
        dlg.setContentView(view)
        dlg.setCancelable(true)
        view.findViewById<View>(R.id.btnConnCancel).setOnClickListener { dlg.cancel() }
        dlg.setOnCancelListener {
            timeoutHandler.removeCallbacks(timeoutRunnable)
            sheet = null
            contentView = null
            onCancel()
        }
        sheet = dlg
        contentView = view
        dlg.show()
        updateSteps(3)
        timeoutHandler.postDelayed(timeoutRunnable, 45_000L)
    }

    fun dismiss() {
        timeoutHandler.removeCallbacks(timeoutRunnable)
        val dlg = sheet ?: return
        sheet = null
        contentView = null
        dlg.setOnCancelListener(null)
        runCatching { dlg.dismiss() }
    }

    fun updateSteps(pct: Int) {
        val v = contentView ?: return
        val activeIdx = when {
            pct < 35 -> 0
            pct < 58 -> 1
            pct < 79 -> 2
            else -> 3
        }
        val stepIds = intArrayOf(R.id.connStep1, R.id.connStep2, R.id.connStep3, R.id.connStep4)
        val circleIds = intArrayOf(R.id.connCircle1, R.id.connCircle2, R.id.connCircle3, R.id.connCircle4)
        val onAccent = ContextCompat.getColor(activity, R.color.osmo_on_accent)
        val ink = ContextCompat.getColor(activity, R.color.osmo_ink)
        for (i in stepIds.indices) {
            val row = v.findViewById<View>(stepIds[i])
            val circle = v.findViewById<TextView>(circleIds[i])
            when {
                i < activeIdx -> {
                    row.alpha = 1f
                    row.setBackgroundResource(R.drawable.bg_card_ready)
                    circle.setBackgroundResource(R.drawable.bg_step_done)
                    circle.text = "✓"
                    circle.setTextColor(onAccent)
                }
                i == activeIdx -> {
                    row.alpha = 1f
                    row.setBackgroundResource(R.drawable.bg_lock_gps)
                    circle.setBackgroundResource(R.drawable.bg_step_active)
                    circle.text = "${i + 1}"
                    circle.setTextColor(onAccent)
                }
                else -> {
                    row.alpha = 0.55f
                    row.setBackgroundResource(R.drawable.bg_card_neutral)
                    circle.setBackgroundResource(R.drawable.bg_step_pending)
                    circle.text = "${i + 1}"
                    circle.setTextColor(ink)
                }
            }
        }
    }
}
