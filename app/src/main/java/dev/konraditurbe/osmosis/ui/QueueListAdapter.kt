package dev.konraditurbe.osmosis.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.progressindicator.LinearProgressIndicator
import dev.konraditurbe.osmosis.R
import dev.konraditurbe.osmosis.core.CameraFile
import dev.konraditurbe.osmosis.core.TrimRange
import dev.konraditurbe.osmosis.core.thumbUrlPath
import dev.konraditurbe.osmosis.net.ImageLoader

data class QueueRow(
    val key: String,
    val file: CameraFile,
    val trim: TrimRange?,
    val sizeBytes: Long,
    val progressPct: Int,
    val done: Boolean = false,
)

/**
 * Flush-Slab Queue tab adapter: upper row shows filename (left) + size (right), bottom row shows
 * live per-item progress bar (amber while downloading, green at 100% with thumbnail check badge).
 * Remove (`×`) button appears only when idle and not completed.
 */
class QueueListAdapter(
    private val loader: ImageLoader?,
    private val fmtBytes: (Long) -> String,
    private val onRemove: (String) -> Unit,
) : RecyclerView.Adapter<QueueListAdapter.VH>() {

    private var rows: List<QueueRow> = emptyList()
    private var downloading: Boolean = false
    private var paused: Boolean = false

    fun submit(newRows: List<QueueRow>, isDownloading: Boolean, isPaused: Boolean = false) {
        val oldRows = rows
        val oldDl = downloading
        val oldPaused = paused
        rows = newRows
        downloading = isDownloading
        paused = isPaused
        if (oldRows.isEmpty() && newRows.isEmpty()) return
        if (oldDl != isDownloading || oldPaused != isPaused) {
            notifyDataSetChanged()
            return
        }
        val diff = androidx.recyclerview.widget.DiffUtil.calculateDiff(object : androidx.recyclerview.widget.DiffUtil.Callback() {
            override fun getOldListSize() = oldRows.size
            override fun getNewListSize() = newRows.size
            override fun areItemsTheSame(o: Int, n: Int) = oldRows[o].key == newRows[n].key
            override fun areContentsTheSame(o: Int, n: Int) = oldRows[o] == newRows[n]
        })
        diff.dispatchUpdatesTo(this)
    }

    fun updateProgress(key: String, pct: Int) {
        val idx = rows.indexOfFirst { it.key == key }
        if (idx < 0) return
        val cur = rows[idx]
        if (cur.done) return
        rows = rows.toMutableList().also { it[idx] = cur.copy(progressPct = pct.coerceIn(0, 100)) }
        notifyItemChanged(idx, PAYLOAD_PROGRESS)
    }

    fun markDone(key: String) {
        val idx = rows.indexOfFirst { it.key == key }
        if (idx < 0) return
        rows = rows.toMutableList().also { it[idx] = it[idx].copy(progressPct = 100, done = true) }
        notifyItemChanged(idx, PAYLOAD_PROGRESS)
    }

    override fun getItemCount() = rows.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_queue, parent, false)
        return VH(v)
    }

    private fun applyBarAndBadge(holder: VH, r: QueueRow) {
        val ctx = holder.itemView.context
        val colorRes = when {
            r.done -> R.color.osmo_green
            paused -> R.color.osmo_muted
            else -> R.color.osmo_accent
        }
        holder.bar.setIndicatorColor(androidx.core.content.ContextCompat.getColor(ctx, colorRes))
        holder.bar.progress = if (r.done) 100 else r.progressPct
        holder.savedBadge.visibility = if (r.done) View.VISIBLE else View.GONE
        holder.remove.visibility = if (downloading || r.done) View.GONE else View.VISIBLE
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val r = rows[position]
        holder.name.text = r.file.name
        holder.size.text = fmtBytes(r.sizeBytes)
        applyBarAndBadge(holder, r)
        holder.remove.setOnClickListener { onRemove(r.key) }
        loader?.load(r.file.thumbUrlPath(), holder.thumb)
    }

    override fun onBindViewHolder(holder: VH, position: Int, payloads: MutableList<Any>) {
        if (payloads.contains(PAYLOAD_PROGRESS)) {
            applyBarAndBadge(holder, rows[position])
        } else {
            super.onBindViewHolder(holder, position, payloads)
        }
    }

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val thumb: ImageView = v.findViewById(R.id.qThumb)
        val savedBadge: ImageView = v.findViewById(R.id.qSavedBadge)
        val name: TextView = v.findViewById(R.id.qName)
        val size: TextView = v.findViewById(R.id.qSize)
        val bar: LinearProgressIndicator = v.findViewById(R.id.qItemBar)
        val remove: ImageButton = v.findViewById(R.id.qRemove)
    }

    companion object {
        private const val PAYLOAD_PROGRESS = "progress"
    }
}
