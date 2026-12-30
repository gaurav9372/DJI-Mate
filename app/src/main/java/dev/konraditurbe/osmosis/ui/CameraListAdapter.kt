package dev.konraditurbe.osmosis.ui

import android.bluetooth.BluetoothDevice
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import dev.konraditurbe.osmosis.R
import dev.konraditurbe.osmosis.ble.CameraModel

/**
 * One discovered or saved camera row for **Choose Device**.
 * [signalLevel] maps EMA-smoothed BLE RSSI to 0..4 vertical bars.
 */
data class CamRow(
    val mac: String,
    val name: String?,
    val model: CameraModel,
    val inRange: Boolean,
    val saved: Boolean,
    val device: BluetoothDevice?,
    val signalLevel: Int = if (inRange) 3 else 0,
)

sealed class CamListItem {
    data class Header(val title: String, val count: Int) : CamListItem()
    data class Row(val row: CamRow) : CamListItem()
}

/**
 * Grouped Flush-Slab list for **Choose Device** (`New Devices` / `Previously Connected`).
 * Cards stay monochrome (white icon when in range, muted when offline) with 4-level vertical BLE
 * signal bars and a crisp chevron — tapping an online card connects straight to **Gallery**.
 */
class CameraListAdapter(
    private val onTap: (CamRow) -> Unit,
    private val onLongPress: (CamRow) -> Unit = {},
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private class HeaderHolder(v: View) : RecyclerView.ViewHolder(v) {
        val label: TextView = v.findViewById(R.id.camSectionLabel)
        val count: TextView = v.findViewById(R.id.camSectionCount)
    }

    private class RowHolder(v: View) : RecyclerView.ViewHolder(v) {
        val card: View = v.findViewById(R.id.camCard)
        val iconSlab: View = v.findViewById(R.id.camIconSlab)
        val icon: ImageView = v.findViewById(R.id.camIcon)
        val text: View = v.findViewById(R.id.camText)
        val type: TextView = v.findViewById(R.id.camType)
        val name: TextView = v.findViewById(R.id.camName)
        val liveTag: TextView = v.findViewById(R.id.camLive)
        val status: ImageView = v.findViewById(R.id.camStatus)
        val chevron: ImageView = v.findViewById(R.id.camChevron)
        var row: CamRow? = null
    }

    private var items: List<CamListItem> = emptyList()
    private var list: RecyclerView? = null

    var locked = false
        set(value) {
            if (field == value) return
            field = value
            forEachRowHolder { applyLock(it) }
        }

    var liveMac: String? = null
        set(value) {
            if (field == value) return
            field = value
            forEachRowHolder { applyLock(it) }
        }

    fun submit(newItems: List<CamListItem>) {
        val old = items
        val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize() = old.size
            override fun getNewListSize() = newItems.size
            override fun areItemsTheSame(o: Int, n: Int): Boolean {
                val a = old[o]; val b = newItems[n]
                return when {
                    a is CamListItem.Header && b is CamListItem.Header -> a.title == b.title
                    a is CamListItem.Row && b is CamListItem.Row -> a.row.mac == b.row.mac
                    else -> false
                }
            }
            override fun areContentsTheSame(o: Int, n: Int) = old[o] == newItems[n]
        })
        items = newItems
        diff.dispatchUpdatesTo(this)
    }

    override fun getItemCount() = items.size

    override fun getItemViewType(position: Int): Int = when (items[position]) {
        is CamListItem.Header -> TYPE_HEADER
        is CamListItem.Row -> TYPE_ROW
    }

    override fun onAttachedToRecyclerView(rv: RecyclerView) { list = rv }
    override fun onDetachedFromRecyclerView(rv: RecyclerView) { list = null }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inf = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_HEADER) {
            HeaderHolder(inf.inflate(R.layout.item_camera_header, parent, false))
        } else {
            val h = RowHolder(inf.inflate(R.layout.item_camera, parent, false))
            h.card.setOnClickListener { h.row?.let(onTap) }
            h.card.setOnLongClickListener {
                val r = h.row ?: return@setOnLongClickListener false
                if (r.saved) { onLongPress(r); true } else false
            }
            h
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = items[position]) {
            is CamListItem.Header -> {
                val h = holder as HeaderHolder
                h.label.text = item.title
                h.count.text = item.count.toString()
            }
            is CamListItem.Row -> bindRow(holder as RowHolder, item.row)
        }
    }

    private fun bindRow(h: RowHolder, r: CamRow) {
        val ctx = h.itemView.context
        h.row = r
        h.type.text = r.model.name
        if (!r.model.verified) {
            val d = ContextCompat.getDrawable(ctx, R.drawable.ic_unverified_model)?.mutate()
            if (d != null) {
                val s = (15 * ctx.resources.displayMetrics.density).toInt()
                d.setBounds(0, 0, s, s)
                h.type.setCompoundDrawablesRelative(null, null, d, null)
                h.type.compoundDrawablePadding = (6 * ctx.resources.displayMetrics.density).toInt()
            } else {
                h.type.setCompoundDrawablesRelative(null, null, null, null)
            }
        } else {
            h.type.setCompoundDrawablesRelative(null, null, null, null)
        }
        h.name.text = r.name ?: r.mac

        h.iconSlab.setBackgroundResource(if (r.inRange) R.drawable.bg_slab_online else R.drawable.bg_slab_offline)
        h.icon.imageTintList = android.content.res.ColorStateList.valueOf(
            ContextCompat.getColor(ctx, if (r.inRange) R.color.white else R.color.osmo_muted)
        )

        val barsRes = when (if (r.inRange) r.signalLevel.coerceIn(1, 4) else 0) {
            4 -> R.drawable.ic_signal_bars_4
            3 -> R.drawable.ic_signal_bars_3
            2 -> R.drawable.ic_signal_bars_2
            1 -> R.drawable.ic_signal_bars_1
            else -> R.drawable.ic_signal_bars_0
        }
        h.status.setImageResource(barsRes)
        h.status.contentDescription = ctx.getString(
            when (if (r.inRange) r.signalLevel else 0) {
                4 -> R.string.signal_strong
                3 -> R.string.signal_good
                2 -> R.string.signal_fair
                1 -> R.string.signal_weak
                else -> R.string.signal_offline
            }
        )

        // Dim content on offline cameras, but keep the chevron crisp so users know they can tap to Forget.
        val dim = if (r.inRange) 1f else 0.5f
        h.icon.alpha = dim
        h.text.alpha = dim
        h.status.alpha = dim
        h.chevron.alpha = 1f
        applyLock(h)
    }

    private fun applyLock(h: RowHolder) {
        val live = liveMac != null && h.row?.mac == liveMac
        h.card.alpha = if (locked && !live) LOCKED_ALPHA else 1f
        h.liveTag.visibility = if (live) View.VISIBLE else View.GONE
    }

    private fun forEachRowHolder(f: (RowHolder) -> Unit) {
        val rv = list ?: return
        for (i in 0 until rv.childCount) (rv.getChildViewHolder(rv.getChildAt(i)) as? RowHolder)?.let(f)
    }

    companion object {
        private const val TYPE_HEADER = 0
        private const val TYPE_ROW = 1
        private const val LOCKED_ALPHA = 0.45f

        /** Map BLE RSSI (dBm) to 1..4 vertical bars matching UX_SPEC.md. */
        fun rssiToLevel(rssi: Int): Int = when {
            rssi >= -60 -> 4
            rssi >= -72 -> 3
            rssi >= -84 -> 2
            else -> 1
        }
    }
}
