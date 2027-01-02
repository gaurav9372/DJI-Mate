package dev.konraditurbe.osmosis.ui

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import dev.konraditurbe.osmosis.R

data class SheetDevice(
    val mac: String,
    val model: String,
    val ssid: String,
    val rssi: Int
)

/**
 * Unified "Find My Device" bottom sheet combining Quick Setup and Choose Device.
 * - Shows Quick Setup when Bluetooth, Wi-Fi, or Nearby permissions are missing.
 * - Shows 1-device segmented 5-arc signal ring card when 1 camera is in range.
 * - Shows Flush-Slab rows (signal bars + chevron) when 2+ cameras are in range.
 * - Provides "All Devices" to jump to the full Choose Device page.
 */
class FindDeviceSheetController(
    private val context: Context,
    private val isBtOn: () -> Boolean,
    private val isWifiOn: () -> Boolean,
    private val hasPerms: () -> Boolean,
    private val onFixBt: () -> Unit,
    private val onFixWifi: () -> Unit,
    private val onFixPerms: () -> Unit,
    private val getNearbyDevices: () -> List<SheetDevice>,
    private val onRefresh: () -> Unit,
    private val onOpenAllDevices: () -> Unit,
    private val onPickDevice: (SheetDevice) -> Unit,
    private val onDismiss: () -> Unit = {}
) {
    private var dialog: BottomSheetDialog? = null
    private var root: View? = null

    fun show() {
        val d = dialog ?: BlurredBottomSheetDialog(context).also { sheet ->
            val v = LayoutInflater.from(context).inflate(R.layout.sheet_find_device, null)
            root = v
            sheet.setContentView(v)
            sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
            sheet.behavior.skipCollapsed = true
            sheet.setOnDismissListener {
                dialog = null
                root = null
                onDismiss()
            }
            dialog = sheet
        }
        bindListeners()
        refresh()
        if (!d.isShowing) d.show()
    }

    fun dismiss() {
        dialog?.dismiss()
        dialog = null
        root = null
    }

    fun isShowing(): Boolean = dialog?.isShowing == true

    private fun bindListeners() {
        val v = root ?: return
        v.findViewById<View>(R.id.fdBtRow).setOnClickListener { onFixBt() }
        v.findViewById<View>(R.id.fdWifiRow).setOnClickListener { onFixWifi() }
        v.findViewById<View>(R.id.fdPermsRow).setOnClickListener { onFixPerms() }
        v.findViewById<View>(R.id.fdBtnContinue).setOnClickListener { refresh() }
        v.findViewById<View>(R.id.fdBtnRefresh).setOnClickListener { onRefresh() }
        v.findViewById<View>(R.id.fdBtnAllDevices).setOnClickListener {
            dismiss()
            onOpenAllDevices()
        }
    }

    fun refresh() {
        val v = root ?: return
        val bt = isBtOn()
        val wifi = isWifiOn()
        val perms = hasPerms()
        val ready = bt && wifi && perms
        val contBtn = v.findViewById<View>(R.id.fdBtnContinue)
        contBtn.isEnabled = ready

        val setupSec = v.findViewById<View>(R.id.fdSetupSection)
        val devicesSec = v.findViewById<View>(R.id.fdDevicesSection)

        if (!ready) {
            setupSec.visibility = View.VISIBLE
            devicesSec.visibility = View.GONE
            bindSetupRow(
                v.findViewById(R.id.fdBtRow),
                v.findViewById(R.id.fdBtIcon),
                v.findViewById(R.id.fdBtDesc),
                v.findViewById(R.id.fdBtPill),
                bt,
                context.getString(R.string.setup_bt_on),
                context.getString(R.string.setup_bt_off),
                context.getString(R.string.turn_on)
            )
            bindSetupRow(
                v.findViewById(R.id.fdWifiRow),
                v.findViewById(R.id.fdWifiIcon),
                v.findViewById(R.id.fdWifiDesc),
                v.findViewById(R.id.fdWifiPill),
                wifi,
                context.getString(R.string.setup_wifi_on),
                context.getString(R.string.setup_wifi_off),
                context.getString(R.string.turn_on)
            )
            bindSetupRow(
                v.findViewById(R.id.fdPermsRow),
                v.findViewById(R.id.fdPermsIcon),
                v.findViewById(R.id.fdPermsDesc),
                v.findViewById(R.id.fdPermsPill),
                perms,
                context.getString(R.string.setup_perms_on),
                context.getString(R.string.setup_perms_off),
                context.getString(R.string.setup_pill_allow)
            )
            v.findViewById<View>(R.id.fdBtnContinue).isEnabled = false
            return
        }

        setupSec.visibility = View.GONE
        devicesSec.visibility = View.VISIBLE

        val nearby = getNearbyDevices()
        val statusText = v.findViewById<TextView>(R.id.fdStatusText)
        val singleCard = v.findViewById<View>(R.id.fdSingleCard)
        val multiList = v.findViewById<LinearLayout>(R.id.fdMultiList)
        val emptyText = v.findViewById<View>(R.id.fdEmptyText)

        when (nearby.size) {
            0 -> {
                statusText.text = context.getString(R.string.auto_scanning)
                singleCard.visibility = View.GONE
                multiList.visibility = View.GONE
                emptyText.visibility = View.VISIBLE
            }
            1 -> {
                val dev = nearby[0]
                statusText.text = context.getString(R.string.one_device_found)
                singleCard.visibility = View.VISIBLE
                multiList.visibility = View.GONE
                emptyText.visibility = View.GONE

                val segments = rssiToSegments(dev.rssi)
                val (label, colorRes, bgRes) = when {
                    segments >= 4 -> Triple(
                        context.getString(R.string.signal_strong),
                        R.color.osmo_green,
                        R.drawable.bg_pill_green
                    )
                    segments == 3 -> Triple(
                        context.getString(R.string.signal_good),
                        R.color.osmo_accent,
                        R.drawable.bg_home_icon_badge
                    )
                    else -> Triple(
                        context.getString(R.string.signal_weak),
                        R.color.osmo_danger,
                        R.drawable.bg_chip_red
                    )
                }

                val ring = v.findViewById<SegmentedSignalRingView>(R.id.fdSingleRing)
                ring.segmentsLit = segments
                ring.activeColor = ContextCompat.getColor(context, colorRes)

                v.findViewById<TextView>(R.id.fdSingleModel).text = dev.model
                v.findViewById<TextView>(R.id.fdSingleSsid).text = dev.ssid

                val chip = v.findViewById<TextView>(R.id.fdSingleChip)
                chip.text = label
                chip.setTextColor(ContextCompat.getColor(context, colorRes))
                chip.setBackgroundResource(bgRes)

                v.findViewById<View>(R.id.fdSingleConnect).setOnClickListener {
                    dismiss()
                    onPickDevice(dev)
                }
            }
            else -> {
                statusText.text = context.getString(R.string.n_devices_found, nearby.size)
                singleCard.visibility = View.GONE
                multiList.visibility = View.VISIBLE
                emptyText.visibility = View.GONE
                multiList.removeAllViews()
                val inflater = LayoutInflater.from(context)
                for (dev in nearby) {
                    val row = inflater.inflate(R.layout.item_sheet_device, multiList, false)
                    row.findViewById<TextView>(R.id.sdModel).text = dev.model
                    row.findViewById<TextView>(R.id.sdSsid).text = dev.ssid
                    row.findViewById<ImageView>(R.id.sdSignal).setImageResource(rssiToBarsDrawable(dev.rssi))
                    row.setOnClickListener {
                        dismiss()
                        onPickDevice(dev)
                    }
                    multiList.addView(row)
                }
            }
        }
    }

    private fun bindSetupRow(
        row: View,
        icon: ImageView,
        desc: TextView,
        pill: TextView,
        done: Boolean,
        doneText: String,
        offText: String,
        ctaText: String
    ) {
        row.setBackgroundResource(if (done) R.drawable.bg_card_ready else R.drawable.bg_card_neutral)
        icon.setColorFilter(ContextCompat.getColor(context, if (done) R.color.osmo_green else R.color.osmo_ink))
        desc.text = if (done) doneText else offText
        pill.text = if (done) context.getString(R.string.ready_label) else ctaText
        pill.setBackgroundResource(if (done) R.drawable.bg_pill_green else R.drawable.bg_pill_amber)
        pill.setTextColor(ContextCompat.getColor(context, if (done) R.color.osmo_green else R.color.osmo_on_accent))
    }

    private fun rssiToSegments(rssi: Int): Int = when {
        rssi >= -60 -> 5
        rssi >= -70 -> 4
        rssi >= -78 -> 3
        rssi >= -86 -> 2
        else -> 1
    }

    private fun rssiToBarsDrawable(rssi: Int): Int = when {
        rssi >= -65 -> R.drawable.ic_signal_bars_4
        rssi >= -75 -> R.drawable.ic_signal_bars_3
        rssi >= -85 -> R.drawable.ic_signal_bars_2
        rssi >= -95 -> R.drawable.ic_signal_bars_1
        else -> R.drawable.ic_signal_bars_0
    }
}
