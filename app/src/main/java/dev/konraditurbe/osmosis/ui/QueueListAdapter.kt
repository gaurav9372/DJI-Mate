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
)

/**
 * Flush-Slab Queue tab adapter: upper row shows filename (left) + size (right), bottom row shows
 * live per-item amber progress bar. Remove (`×`) button appears only when idle.
 */
class QueueListAdapter(
    private val loader: ImageLoader?,
    private val fmtBytes: (Long) -> String,
    private val onRemove: (String) -> Unit,
) : RecyclerView.Adapter<QueueListAdapter.VH>() {

    private var rows: List<QueueRow> = emptyList()
    private var downloading: Boolean = false

    fun submit(newRows: List<QueueRow>, isDownloading: Boolean) {
        rows = newRows
        downloading = isDownloading
        notifyDataSetChanged()
    }

    fun updateProgress(key: String, pct: Int) {
        val idx = rows.indexOfFirst { it.key == key }
        if (idx < 0) return
        rows = rows.toMutableList().also { it[idx] = it[idx].copy(progressPct = pct.coerceIn(0, 100)) }
        notifyItemChanged(idx, PAYLOAD_PROGRESS)
    }

    override fun getItemCount() = rows.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_queue, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val r = rows[position]
        holder.name.text = r.file.name
        holder.size.text = fmtBytes(r.sizeBytes)
        holder.bar.progress = r.progressPct
        holder.remove.visibility = if (downloading) View.GONE else View.VISIBLE
        holder.remove.setOnClickListener { onRemove(r.key) }
        loader?.load(r.file.thumbUrlPath(), holder.thumb)
    }

    override fun onBindViewHolder(holder: VH, position: Int, payloads: MutableList<Any>) {
        if (payloads.contains(PAYLOAD_PROGRESS)) {
            holder.bar.progress = rows[position].progressPct
        } else {
            super.onBindViewHolder(holder, position, payloads)
        }
    }

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val thumb: ImageView = v.findViewById(R.id.qThumb)
        val name: TextView = v.findViewById(R.id.qName)
        val size: TextView = v.findViewById(R.id.qSize)
        val bar: LinearProgressIndicator = v.findViewById(R.id.qItemBar)
        val remove: ImageButton = v.findViewById(R.id.qRemove)
    }

    companion object {
        private const val PAYLOAD_PROGRESS = "progress"
    }
}
