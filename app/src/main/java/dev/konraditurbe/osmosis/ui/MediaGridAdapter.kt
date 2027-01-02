package dev.konraditurbe.osmosis.ui

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.card.MaterialCardView
import com.google.android.material.progressindicator.CircularProgressIndicator
import dev.konraditurbe.osmosis.R
import dev.konraditurbe.osmosis.core.CameraFile
import dev.konraditurbe.osmosis.core.JpegDims
import dev.konraditurbe.osmosis.core.TrimRange
import dev.konraditurbe.osmosis.core.VideoFormats
import dev.konraditurbe.osmosis.core.thumbUrlPath
import dev.konraditurbe.osmosis.net.ImageLoader
import dev.konraditurbe.osmosis.net.MediaDownloader
import dev.konraditurbe.osmosis.net.MetaLoader
import java.util.Calendar
import java.util.concurrent.Executors

/**
 * Gallery RecyclerView adapter supporting sharp edge-to-edge **Grid** (0dp tiles) and Flush-Slab
 * **List** rows, separate press-and-hold **Multi-Select** vs **Download Queue**, local metadata
 * filters & sorting, cached downloaded status badges, and live per-tile circular download rings.
 */
class MediaGridAdapter(
    private val context: Context,
    initial: List<CameraFile>,
    private val loader: ImageLoader,
    private val meta: MetaLoader,
    private var spanCount: Int,
    private val onOpen: (CameraFile) -> Unit,
    private val onBurstSkipped: () -> Unit = {},
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    enum class TypeFilter { ALL, PHOTOS, VIDEOS }
    enum class ViewMode { GRID, LIST }
    enum class SortBy { DATE, NAME, SIZE, DURATION }
    enum class StatusFilter { ALL, PENDING, DOWNLOADED }
    enum class DateRange { ALL, TODAY, WEEK, MONTH }

    data class FilterOptions(
        val types: Set<String> = emptySet(), // 'photo' | 'burst' | 'panorama' | 'video'
        val status: StatusFilter = StatusFilter.ALL,
        val favOnly: Boolean = false,
        val sizeMinMb: Int = 0,
        val sizeMaxMb: Int = Int.MAX_VALUE,
        val res: String = "all",
        val fps: String = "all",
        val orientation: String = "all", // 'all' | 'landscape' | 'portrait'
        val durMinSec: Int = 0,
        val durMaxSec: Int = Int.MAX_VALUE,
        val dateRange: DateRange = DateRange.ALL,
        val storage: Int = -1, // -1 all, 0 sd, 1 internal
    ) {
        fun activeCount(maxSizeMb: Int, maxDurSec: Int): Int {
            var n = 0
            if (types.isNotEmpty()) n++
            if (status != StatusFilter.ALL) n++
            if (favOnly) n++
            if (sizeMinMb > 0 || sizeMaxMb < maxSizeMb) n++
            if (res != "all") n++
            if (fps != "all") n++
            if (orientation != "all") n++
            if (durMinSec > 0 || durMaxSec < maxDurSec) n++
            if (dateRange != DateRange.ALL) n++
            if (storage != -1) n++
            return n
        }
    }

    private val months: Array<String> = context.resources.getStringArray(R.array.month_abbreviations)
    private val accentColor = ContextCompat.getColor(context, R.color.osmo_accent)
    private val outlineColor = ContextCompat.getColor(context, R.color.osmo_track)
    private val strokeSelectedPx = (1.5f * context.resources.displayMetrics.density).toInt()
    private val strokeIdlePx = (1f * context.resources.displayMetrics.density).toInt()

    private val mainHandler = Handler(Looper.getMainLooper())
    private val bgExec = Executors.newSingleThreadExecutor()
    private var diffGen = 0

    private val all: MutableList<CameraFile> = initial.toMutableList()
    private val downloadedPaths: MutableSet<String> = HashSet()
    private val dlProgress: MutableMap<String, Int> = HashMap()
    private val burstFrames: MutableMap<String, List<CameraFile>> = HashMap()

    var typeFilter: TypeFilter = TypeFilter.ALL; private set
    var favedOnly: Boolean = false; private set
    var viewMode: ViewMode = ViewMode.GRID; private set

    fun setSpanCount(cols: Int) {
        spanCount = cols
    }
    var sortBy: SortBy = SortBy.DATE; private set
    var sortAsc: Boolean = false; private set
    var filterOptions: FilterOptions = FilterOptions(); private set

    // Press-and-hold Multi-Select (separate from Download Queue)
    var selectMode: Boolean = false; private set
    private val multiSelected = LinkedHashSet<String>()

    // Download Queue: path -> optional trim
    private val selected = LinkedHashMap<String, TrimRange?>()
    private val selectedMember = HashMap<String, CameraFile>()

    var onQueueChanged: (() -> Unit)? = null
    var onSelectionChanged: (() -> Unit)? = null
    var onVisibleCountChanged: ((Int) -> Unit)? = null

    private sealed class Row {
        data class Header(val label: String) : Row()
        data class Item(val file: CameraFile) : Row()
    }
    private var rows: List<Row> = emptyList()

    init {
        rows = buildRows()
        refreshDownloadedCache(all.toList())
    }

    /** Bulk MediaStore lookup off-UI (3 folder queries total, never 1 IPC query per file). */
    fun refreshDownloadedCache(files: List<CameraFile> = all.toList()) {
        if (files.isEmpty() || bgExec.isShutdown) return
        val burstSnapshot = synchronized(burstFrames) { burstFrames.toMap() }
        bgExec.execute {
            val (videos, images, downloads) = MediaDownloader.downloadedNamesSet(context)
            val found = HashSet<String>()
            for (f in files) {
                val frames = f.groupKey?.let { burstSnapshot[it] }
                val present = if (f.isBurst && frames != null && frames.size > 1) {
                    frames.all { fr ->
                        when {
                            fr.isVideo -> fr.name in videos
                            fr.isImage -> fr.name in images
                            else -> fr.name in downloads
                        }
                    }
                } else {
                    when {
                        f.isVideo -> f.name in videos
                        f.isImage -> f.name in images
                        else -> f.name in downloads
                    }
                }
                if (present) found.add(f.path)
            }
            mainHandler.post {
                val changed = ArrayList<String>()
                for (f in files) {
                    val now = f.path in found
                    val was = f.path in downloadedPaths
                    if (now != was) {
                        if (now) downloadedPaths.add(f.path) else downloadedPaths.remove(f.path)
                        changed.add(f.path)
                    }
                }
                if (filterOptions.status != StatusFilter.ALL) {
                    setRows(buildRows())
                } else if (changed.isNotEmpty()) {
                    for (p in changed) rowIndexOfPath(p).takeIf { it >= 0 }?.let { notifyItemChanged(it, PAYLOAD_BADGE) }
                }
                onSelectionChanged?.invoke()
            }
        }
    }

    fun markDownloaded(path: String) {
        if (downloadedPaths.add(path)) {
            dlProgress.remove(path)
            if (filterOptions.status == StatusFilter.PENDING) {
                multiSelected.remove(path)
                if (multiSelected.isEmpty()) selectMode = false
            }
            if (filterOptions.status != StatusFilter.ALL) {
                setRows(buildRows())
                onSelectionChanged?.invoke()
            } else rowIndexOfPath(path).takeIf { it >= 0 }?.let {
                notifyItemChanged(it, PAYLOAD_BADGE)
                notifyItemChanged(it, PAYLOAD_DL)
            }
        }
    }

    fun unmarkDownloaded(paths: Collection<String>) {
        var changed = false
        for (p in paths) {
            if (downloadedPaths.remove(p)) changed = true
        }
        if (!changed) return
        if (filterOptions.status != StatusFilter.ALL) {
            setRows(buildRows())
            onSelectionChanged?.invoke()
        } else {
            for (p in paths) {
                rowIndexOfPath(p).takeIf { it >= 0 }?.let {
                    notifyItemChanged(it, PAYLOAD_BADGE)
                    notifyItemChanged(it, PAYLOAD_DL)
                }
            }
        }
    }

    fun isDownloaded(path: String): Boolean = path in downloadedPaths

    fun setDownloadProgress(path: String, pct: Int?) {
        if (pct == null) dlProgress.remove(path) else dlProgress[path] = pct.coerceIn(0, 100)
        rowIndexOfPath(path).takeIf { it >= 0 }?.let { notifyItemChanged(it, PAYLOAD_DL) }
    }

    fun clearAllDownloadProgress() {
        val keys = dlProgress.keys.toList()
        dlProgress.clear()
        for (p in keys) rowIndexOfPath(p).takeIf { it >= 0 }?.let { notifyItemChanged(it, PAYLOAD_DL) }
    }

    fun rangeCaps(): Pair<Int, Int> {
        val rawSizeMb = all.maxOfOrNull { (it.sizeBytes / 1_048_576L).toInt() } ?: 100
        val maxSize = (((rawSizeMb.coerceAtLeast(100) + 99) / 100) * 100)
        val rawDur = all.maxOfOrNull { it.durationSec } ?: 60
        val maxDur = (((rawDur.coerceAtLeast(60) + 29) / 30) * 30)
        return maxSize to maxDur
    }

    // ---- filtering / sorting -----------------------------------------------

    fun matches(f: CameraFile, opts: FilterOptions = filterOptions, quickType: TypeFilter = typeFilter, quickFav: Boolean = favedOnly): Boolean {
        if ((quickFav || opts.favOnly) && !f.starred) return false
        if (opts.types.isNotEmpty()) {
            val ok = (opts.types.contains("photo") && !f.isVideo && !f.isBurst) ||
                (opts.types.contains("burst") && f.isBurst) ||
                (opts.types.contains("panorama") && f.isPanorama) ||
                (opts.types.contains("video") && f.isVideo)
            if (!ok) return false
        } else {
            when (quickType) {
                TypeFilter.PHOTOS -> if (f.isVideo) return false
                TypeFilter.VIDEOS -> if (!f.isVideo) return false
                TypeFilter.ALL -> {}
            }
        }
        val saved = f.path in downloadedPaths
        if (opts.status == StatusFilter.DOWNLOADED && !saved) return false
        if (opts.status == StatusFilter.PENDING && saved) return false
        val sizeMb = (f.sizeBytes / 1_048_576L).toInt()
        val (maxSize, maxDur) = rangeCaps()
        if ((opts.sizeMinMb > 0 || opts.sizeMaxMb < maxSize) && f.sizeBytes > 0) {
            if (sizeMb < opts.sizeMinMb || sizeMb > opts.sizeMaxMb) return false
        }
        val resLabel = VideoFormats.label(f.resolution).orEmpty()
        if (opts.res != "all" && !resLabel.contains(opts.res, ignoreCase = true)) return false
        if (opts.fps != "all") {
            if (!f.isVideo) return false
            val fileFps = f.resLabel?.filter { it.isDigit() }.orEmpty()
            if (fileFps != opts.fps) return false
        }
        if (opts.orientation != "all") {
            val orient = JpegDims.orientationLabel(f.resolution)?.lowercase() ?: return false
            if (orient != opts.orientation) return false
        }
        if (opts.durMinSec > 0 || opts.durMaxSec < maxDur) {
            if (!f.isVideo) return false
            if (f.durationSec < opts.durMinSec || f.durationSec > opts.durMaxSec) return false
        }
        if (opts.dateRange != DateRange.ALL) {
            val days = daysAgo(f.ymd)
            when (opts.dateRange) {
                DateRange.TODAY -> if (days != 0) return false
                DateRange.WEEK -> if (days < 0 || days > 7) return false
                DateRange.MONTH -> if (days < 0 || days > 30) return false
                DateRange.ALL -> {}
            }
        }
        if (opts.storage != -1 && f.storage != opts.storage) return false
        return true
    }

    private fun daysAgo(ymd: String): Int {
        if (ymd.length != 8) return -1
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        val itemCal = Calendar.getInstance().apply {
            set(ymd.substring(0, 4).toIntOrNull() ?: return -1,
                (ymd.substring(4, 6).toIntOrNull() ?: return -1) - 1,
                ymd.substring(6, 8).toIntOrNull() ?: return -1, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return kotlin.math.round((cal.timeInMillis - itemCal.timeInMillis) / 86_400_000.0).toInt()
    }

    private fun sortedFiltered(): List<CameraFile> {
        val list = all.filter { matches(it) }
        val cmp: Comparator<CameraFile> = when (sortBy) {
            SortBy.DATE -> compareBy<CameraFile> { it.timestamp.ifEmpty { "0" } }.thenBy { it.seq }
            SortBy.NAME -> compareBy { it.name.lowercase() }
            SortBy.SIZE -> compareBy { it.sizeBytes }
            SortBy.DURATION -> compareBy { it.durationSec }
        }
        return if (sortAsc) list.sortedWith(cmp) else list.sortedWith(cmp.reversed())
    }

    private fun buildRows(): List<Row> {
        val list = sortedFiltered()
        val out = ArrayList<Row>(list.size + 16)
        if (sortBy == SortBy.DATE) {
            var lastYmd: String? = null
            for (f in list) {
                val ymd = f.ymd
                if (ymd != lastYmd) { out.add(Row.Header(headerLabel(ymd))); lastYmd = ymd }
                out.add(Row.Item(f))
            }
        } else {
            val label = when (sortBy) {
                SortBy.NAME -> context.getString(R.string.sort_name)
                SortBy.SIZE -> context.getString(R.string.sort_size)
                SortBy.DURATION -> context.getString(R.string.sort_duration)
                SortBy.DATE -> context.getString(R.string.sort_date)
            }
            val arrow = if (sortAsc) "↑" else "↓"
            if (list.isNotEmpty()) out.add(Row.Header("${label.uppercase()} · $arrow"))
            list.forEach { out.add(Row.Item(it)) }
        }
        return out
    }

    private fun setRows(newRows: List<Row>) {
        val old = rows
        val gen = ++diffGen
        val visCount = newRows.count { it is Row.Item }
        if (old.size + newRows.size <= 140 || bgExec.isShutdown) {
            val diff = computeDiff(old, newRows)
            rows = newRows
            diff.dispatchUpdatesTo(this)
            onVisibleCountChanged?.invoke(visCount)
            return
        }
        bgExec.execute {
            val diff = computeDiff(old, newRows)
            mainHandler.post {
                if (gen != diffGen) return@post
                rows = newRows
                diff.dispatchUpdatesTo(this)
                onVisibleCountChanged?.invoke(visCount)
            }
        }
    }

    private fun computeDiff(old: List<Row>, newRows: List<Row>): DiffUtil.DiffResult =
        DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize() = old.size
            override fun getNewListSize() = newRows.size
            override fun areItemsTheSame(o: Int, n: Int): Boolean {
                val a = old[o]; val b = newRows[n]
                return when {
                    a is Row.Header && b is Row.Header -> a.label == b.label
                    a is Row.Item && b is Row.Item -> a.file.path == b.file.path
                    else -> false
                }
            }
            override fun areContentsTheSame(o: Int, n: Int): Boolean {
                val a = old[o]; val b = newRows[n]
                return (a is Row.Item && b is Row.Item && a.file == b.file) ||
                    (a is Row.Header && b is Row.Header && a.label == b.label)
            }
        })

    private fun headerLabel(ymd: String): String {
        if (ymd.length != 8) return context.getString(R.string.date_unknown)
        val now = Calendar.getInstance()
        val today = ymdOf(now)
        now.add(Calendar.DAY_OF_YEAR, -1)
        val yesterday = ymdOf(now)
        return when (ymd) {
            today -> context.getString(R.string.today)
            yesterday -> context.getString(R.string.yesterday)
            else -> {
                val day = ymd.substring(6, 8).trimStart('0').ifEmpty { "0" }
                val month = ymd.substring(4, 6).toIntOrNull() ?: 0
                val mon = months.getOrElse(month - 1) { "?" }
                context.getString(R.string.date_header, day, mon, ymd.substring(0, 4))
            }
        }
    }

    private fun ymdOf(c: Calendar): String =
        "%04d%02d%02d".format(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))

    // ---- RecyclerView plumbing ---------------------------------------------

    override fun getItemCount() = rows.size
    override fun getItemViewType(position: Int): Int = when {
        rows[position] is Row.Header -> TYPE_HEADER
        viewMode == ViewMode.LIST -> TYPE_LIST
        else -> TYPE_GRID
    }

    fun isHeader(position: Int) = position in rows.indices && rows[position] is Row.Header

    /** Explicitly release the background executor when MainActivity discards this adapter. */
    fun release() {
        bgExec.shutdown()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inf = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_HEADER -> HeaderVH(inf.inflate(R.layout.item_media_header, parent, false))
            TYPE_LIST -> ItemVH(inf.inflate(R.layout.item_media_list, parent, false), isList = true)
            else -> ItemVH(inf.inflate(R.layout.item_media, parent, false), isList = false)
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = rows[position]) {
            is Row.Header -> bindHeader(holder as HeaderVH, position, row.label)
            is Row.Item -> (holder as ItemVH).bind(row.file)
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int, payloads: MutableList<Any>) {
        if (payloads.isEmpty()) {
            super.onBindViewHolder(holder, position, payloads)
            return
        }
        if (holder is HeaderVH) {
            val row = rows.getOrNull(position) as? Row.Header ?: return
            if (payloads.contains(PAYLOAD_SELECTION)) bindHeaderSelection(holder, position)
            else bindHeader(holder, position, row.label)
            return
        }
        if (holder !is ItemVH) {
            super.onBindViewHolder(holder, position, payloads)
            return
        }
        val row = rows[position] as? Row.Item ?: return
        for (p in payloads) {
            when (p) {
                PAYLOAD_SELECTION -> holder.bindSelection(row.file)
                PAYLOAD_BADGE -> holder.bindBadges(row.file)
                PAYLOAD_DL -> holder.bindDownloadOverlay(row.file)
            }
        }
    }

    private fun sectionItems(headerPos: Int): List<CameraFile> {
        val out = ArrayList<CameraFile>()
        for (i in (headerPos + 1) until rows.size) {
            when (val r = rows[i]) {
                is Row.Header -> break
                is Row.Item -> out.add(r.file)
            }
        }
        return out
    }

    private fun sectionHeaderIndexFor(itemPos: Int): Int {
        for (i in itemPos - 1 downTo 0) {
            if (rows[i] is Row.Header) return i
        }
        return -1
    }

    private fun bindHeader(holder: HeaderVH, position: Int, label: String) {
        holder.label.text = label
        bindHeaderSelection(holder, position)
        holder.itemView.setOnClickListener {
            if (!selectMode) return@setOnClickListener
            val pos = holder.bindingAdapterPosition
            if (pos != RecyclerView.NO_POSITION) toggleSectionSelect(pos)
        }
    }

    private fun bindHeaderSelection(holder: HeaderVH, position: Int) {
        val items = sectionItems(position)
        val show = selectMode && items.isNotEmpty()
        holder.check.visibility = if (show) View.VISIBLE else View.GONE
        holder.itemView.isClickable = show
        if (!show) return
        val allSelected = items.all { it.path in multiSelected }
        holder.check.setBackgroundResource(if (allSelected) R.drawable.bg_select_ring_checked else R.drawable.bg_select_ring)
        holder.checkIcon.visibility = if (allSelected) View.VISIBLE else View.GONE
    }

    private fun toggleSectionSelect(headerPos: Int) {
        val items = sectionItems(headerPos)
        if (items.isEmpty()) return
        val allSelected = items.all { it.path in multiSelected }
        if (allSelected) {
            for (f in items) multiSelected.remove(f.path)
            if (multiSelected.isEmpty()) {
                selectMode = false
                notifyItemRangeChanged(0, rows.size, PAYLOAD_SELECTION)
                onSelectionChanged?.invoke()
                return
            }
        } else {
            for (f in items) multiSelected.add(f.path)
        }
        // Refresh this header and all its child rows in-place.
        notifyItemChanged(headerPos, PAYLOAD_SELECTION)
        for (i in (headerPos + 1) until rows.size) {
            if (rows[i] is Row.Header) break
            notifyItemChanged(i, PAYLOAD_SELECTION)
        }
        onSelectionChanged?.invoke()
    }

    private class HeaderVH(v: View) : RecyclerView.ViewHolder(v) {
        val check: View = v.findViewById(R.id.headerCheck)
        val checkIcon: ImageView = v.findViewById(R.id.headerCheckIcon)
        val label: TextView = v.findViewById(R.id.headerLabel)
    }

    inner class ItemVH(v: View, private val isList: Boolean) : RecyclerView.ViewHolder(v) {
        private val card: MaterialCardView = v.findViewById(R.id.mediaCard)
        private val thumb: ImageView = v.findViewById(R.id.thumb)
        private val thumbSkeleton: View? = v.findViewById(R.id.thumbSkeleton)
        private val name: TextView = v.findViewById(R.id.name)
        private val listTitle: TextView? = v.findViewById(R.id.listTitle)
        private val listSize: TextView? = v.findViewById(R.id.listSize)
        private val badgeSaved: ImageView = v.findViewById(R.id.badgeSaved)
        private val badgeQueued: ImageView = v.findViewById(R.id.badgeQueued)
        private val badgeFav: ImageView = v.findViewById(R.id.badgeFav)
        private val badgeTrim: TextView? = v.findViewById(R.id.badgeTrim)
        private val badgeVideo: ImageView? = v.findViewById(R.id.badgeVideo)
        private val checkWrap: View = v.findViewById(R.id.checkWrap)
        private val checkIcon: View = v.findViewById(R.id.checkIcon)
        private val selBorder: View? = v.findViewById(R.id.selBorder)
        private val dlRingWrap: View = v.findViewById(R.id.dlRingWrap)
        private val dlRing: CircularProgressIndicator = v.findViewById(R.id.dlRing)
        private val dlRingPct: TextView = v.findViewById(R.id.dlRingPct)
        private var file: CameraFile? = null

        init {
            v.setOnClickListener {
                val f = file ?: return@setOnClickListener
                if (selectMode) {
                    toggleMultiSelect(f)
                } else {
                    onOpen(f)
                }
            }
            v.setOnLongClickListener {
                val f = file ?: return@setOnLongClickListener true
                selectMode = true
                multiSelected.add(f.path)
                notifyItemRangeChanged(0, rows.size, PAYLOAD_SELECTION)
                onSelectionChanged?.invoke()
                true
            }
        }

        fun bind(f: CameraFile) {
            file = f
            loader.load(f.thumbUrlPath(), thumb, thumbSkeleton)
            if (isList) {
                listTitle?.text = f.name
                listSize?.text = formatSize(f.sizeBytes)
                if (f.isVideo) {
                    val parts = mutableListOf(formatDur(f.durationSec))
                    val rawRes = VideoFormats.label(f.resolution)
                    if (rawRes != VideoFormats.UNKNOWN) {
                        parts.add(rawRes.replace(TRAILING_RATIO_RE, ""))
                    }
                    JpegDims.aspectRatioLabel(f.resolution)?.let { parts.add(it) }
                    f.resLabel?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
                    name.text = parts.joinToString(" · ")
                } else {
                    val kind = when {
                        f.isBurst -> "Burst"
                        f.isPanorama -> "Panorama"
                        else -> "Image"
                    }
                    val parts = mutableListOf(kind)
                    if (f.ext.isNotBlank()) parts.add(f.ext.uppercase())
                    JpegDims.formatWxH(f.resolution)?.let { parts.add(it) }
                    JpegDims.aspectRatioLabel(f.resolution)?.let { parts.add(it) }
                    name.text = parts.joinToString(" · ")
                }
            } else {
                when {
                    f.isVideo -> {
                        name.visibility = View.VISIBLE
                        name.text = formatDur(f.durationSec)
                    }
                    f.isBurst -> {
                        name.visibility = View.VISIBLE
                        name.text = "Burst"
                    }
                    else -> {
                        name.visibility = View.GONE
                        name.text = ""
                    }
                }
            }
            bindBadges(f)
            bindSelection(f)
            bindDownloadOverlay(f)
        }

        fun bindBadges(f: CameraFile) {
            val saved = f.path in downloadedPaths
            val queued = selected.containsKey(f.path)
            val pct = dlProgress[f.path]
            badgeSaved.visibility = if (saved) View.VISIBLE else View.GONE
            badgeQueued.visibility = if (!selectMode && queued && !saved && pct == null) View.VISIBLE else View.GONE
            badgeFav.visibility = if (f.starred) View.VISIBLE else View.GONE
            badgeTrim?.visibility = if (!isList && selected[f.path] != null) View.VISIBLE else View.GONE
            badgeVideo?.visibility = if (isList && f.isVideo) View.VISIBLE else View.GONE
        }

        fun bindSelection(f: CameraFile) {
            val isSel = selectMode && f.path in multiSelected
            checkWrap.visibility = if (selectMode) View.VISIBLE else View.GONE
            checkWrap.setBackgroundResource(if (isSel) R.drawable.bg_select_ring_checked else R.drawable.bg_select_ring)
            checkIcon.visibility = if (isSel) View.VISIBLE else View.GONE
            selBorder?.visibility = if (isSel) View.VISIBLE else View.GONE
            if (isList) {
                card.strokeColor = if (isSel) accentColor else outlineColor
                card.strokeWidth = if (isSel) strokeSelectedPx else strokeIdlePx
            }
            bindBadges(f)
        }

        fun bindDownloadOverlay(f: CameraFile) {
            val pct = dlProgress[f.path]
            if (pct != null) {
                dlRingWrap.visibility = View.VISIBLE
                dlRing.progress = pct
                dlRingPct.text = "$pct%"
            } else {
                dlRingWrap.visibility = View.GONE
            }
            bindBadges(f)
        }
    }

    private fun formatDur(sec: Int): String {
        if (sec <= 0) return "0:01"
        val m = sec / 60
        val s = sec % 60
        return "%d:%02d".format(m, s)
    }

    private fun formatSize(bytes: Long): String = when {
        bytes <= 0L -> "—"
        bytes >= 1_073_741_824L -> "%.2f GB".format(bytes / 1_073_741_824.0)
        bytes >= 1_048_576L -> "%.0f MB".format(bytes / 1_048_576.0)
        else -> "%.0f KB".format(bytes / 1_024.0)
    }

    // ---- multi-select ------------------------------------------------------

    private fun toggleMultiSelect(f: CameraFile) {
        if (!multiSelected.remove(f.path)) multiSelected.add(f.path)
        if (multiSelected.isEmpty()) {
            selectMode = false
            notifyItemRangeChanged(0, rows.size, PAYLOAD_SELECTION)
        } else {
            val idx = rowIndexOfPath(f.path)
            if (idx >= 0) {
                notifyItemChanged(idx, PAYLOAD_SELECTION)
                val hdr = sectionHeaderIndexFor(idx)
                if (hdr >= 0) notifyItemChanged(hdr, PAYLOAD_SELECTION)
            }
        }
        onSelectionChanged?.invoke()
    }

    fun exitSelectMode() {
        if (!selectMode && multiSelected.isEmpty()) return
        selectMode = false
        multiSelected.clear()
        notifyItemRangeChanged(0, rows.size, PAYLOAD_SELECTION)
        onSelectionChanged?.invoke()
    }

    fun setBurstFrames(groupKey: String, frames: List<CameraFile>) {
        if (frames.isEmpty()) return
        synchronized(burstFrames) { burstFrames[groupKey] = frames }
        val leads = all.filter { it.groupKey == groupKey }
        if (leads.isNotEmpty()) refreshDownloadedCache(leads)
        onSelectionChanged?.invoke()
    }

    fun hasUnexpandedBurstInSelection(): Boolean =
        multiSelectedFiles().any { f ->
            val key = f.groupKey
            f.isBurst && key != null && synchronized(burstFrames) { !burstFrames.containsKey(key) }
        }

    fun multiSelectedFiles(): List<CameraFile> =
        multiSelected.mapNotNull { path -> all.firstOrNull { it.path == path } }

    fun multiSelectedCount(): Int = multiSelected.size

    fun multiSelectedBytes(): Long = multiSelectedFiles().sumOf { f ->
        val key = f.groupKey
        val expanded = if (f.isBurst && key != null) synchronized(burstFrames) { burstFrames[key] } else null
        if (expanded != null && expanded.any { it.sizeBytes > 0L }) {
            expanded.sumOf { it.sizeBytes.coerceAtLeast(0L) }
        } else {
            f.sizeBytes.coerceAtLeast(0L)
        }
    }

    fun hasSavedInMultiSelection(): Boolean = multiSelected.any { it in downloadedPaths }

    fun allVisibleSelectableSelected(): Boolean {
        val visible = rows.mapNotNull { (it as? Row.Item)?.file }
        return visible.isNotEmpty() && visible.all { it.path in multiSelected }
    }

    fun allVisiblePendingSelected(): Boolean {
        val pending = rows.mapNotNull { (it as? Row.Item)?.file }.filter { it.path !in downloadedPaths }
        if (pending.isEmpty()) return true
        return !hasSavedInMultiSelection() && pending.all { it.path in multiSelected }
    }

    fun selectAllVisibleMulti(): Int {
        val changed = ArrayList<String>()
        for (r in rows) if (r is Row.Item) {
            if (multiSelected.add(r.file.path)) changed.add(r.file.path)
        }
        if (changed.isNotEmpty()) notifySelectionChanged(changed)
        onSelectionChanged?.invoke()
        return 0
    }

    fun selectAllVisiblePendingMulti() {
        multiSelected.clear()
        for (r in rows) if (r is Row.Item && r.file.path !in downloadedPaths) {
            multiSelected.add(r.file.path)
        }
        notifyItemRangeChanged(0, rows.size, PAYLOAD_SELECTION)
        onSelectionChanged?.invoke()
    }

    fun enqueueFiles(files: List<CameraFile>): List<CameraFile> {
        val added = ArrayList<CameraFile>(files.size)
        val inAll = all.mapTo(HashSet()) { it.path }
        for (f in files) {
            if (f.path in downloadedPaths) continue
            if (!selected.containsKey(f.path)) {
                selected[f.path] = null
                if (f.path !in inAll) selectedMember[f.path] = f
                added.add(f)
            }
        }
        if (added.isNotEmpty()) {
            for (f in added) rowIndexOfPath(f.path).takeIf { it >= 0 }?.let { notifyItemChanged(it, PAYLOAD_BADGE) }
            onQueueChanged?.invoke()
        }
        return added
    }

    fun queueMultiSelectedAndExit(): List<CameraFile> {
        val picked = multiSelectedFiles().filter { it.path !in downloadedPaths }
        for (f in picked) {
            if (!selected.containsKey(f.path)) selected[f.path] = null
        }
        exitSelectMode()
        onQueueChanged?.invoke()
        return picked
    }

    // ---- download queue ----------------------------------------------------

    private fun rowIndexOfPath(path: String): Int =
        rows.indexOfFirst { it is Row.Item && it.file.path == path }

    private fun notifySelectionChanged(paths: Collection<String>) {
        for (p in paths) rowIndexOfPath(p).takeIf { it >= 0 }?.let { notifyItemChanged(it, PAYLOAD_SELECTION) }
    }

    fun isQueuedPath(path: String): Boolean = selected.containsKey(path)
    fun trimForPath(path: String): TrimRange? = selected[path]
    fun fileForPath(path: String): CameraFile? = all.firstOrNull { it.path == path }

    fun setQueuedByPath(path: String, queued: Boolean, trim: TrimRange? = null, member: CameraFile? = null) {
        if (queued) {
            selected[path] = trim
            if (member != null) selectedMember[path] = member else selectedMember.remove(path)
        } else {
            selected.remove(path); selectedMember.remove(path)
        }
        rowIndexOfPath(path).takeIf { it >= 0 }?.let { notifyItemChanged(it, PAYLOAD_BADGE) }
        onQueueChanged?.invoke()
    }

    fun setStarredByPath(path: String, starred: Boolean) {
        val idx = all.indexOfFirst { it.path == path }
        if (idx < 0 || all[idx].starred == starred) return
        all[idx] = all[idx].copy(starred = starred)
        if (favedOnly || filterOptions.favOnly) { setRows(buildRows()); return }
        val i = rowIndexOfPath(path).takeIf { it >= 0 } ?: return
        rows = rows.toMutableList().also { it[i] = Row.Item(all[idx]) }
        notifyItemChanged(i, PAYLOAD_BADGE)
    }

    fun visibleFiles(): List<CameraFile> = rows.mapNotNull { (it as? Row.Item)?.file }
    fun visibleIndexOf(path: String): Int = visibleFiles().indexOfFirst { it.path == path }

    fun selectedEntries(): List<Pair<CameraFile, TrimRange?>> =
        selected.entries.mapNotNull { e ->
            val f = selectedMember[e.key] ?: fileForPath(e.key) ?: return@mapNotNull null
            f to e.value
        }

    fun selectedEntriesWithKeys(): List<Triple<String, CameraFile, TrimRange?>> =
        selected.entries.mapNotNull { e ->
            val f = selectedMember[e.key] ?: fileForPath(e.key) ?: return@mapNotNull null
            Triple(e.key, f, e.value)
        }

    fun selectedKeys(): List<String> = selected.keys.toList()
    fun selectedCount() = selected.size
    fun totalFiles() = all.size
    fun allFilesSnapshot(): List<CameraFile> = all.toList()

    /** Backfills HTTP Content-Length size and/or JPEG pixel dimensions for files missing manifest metadata. */
    fun updateFileMeta(path: String, sizeBytes: Long, resolution: String? = null) {
        val idx = all.indexOfFirst { it.path == path }
        if (idx < 0) return
        val cur = all[idx]
        val newSize = if (sizeBytes > 0L) sizeBytes else cur.sizeBytes
        val newRes = if (!resolution.isNullOrBlank()) resolution else cur.resolution
        if (newSize == cur.sizeBytes && newRes == cur.resolution) return
        val updated = cur.copy(sizeBytes = newSize, resolution = newRes)
        all[idx] = updated
        val rowIdx = rowIndexOfPath(path)
        if (rowIdx >= 0) {
            val row = rows.getOrNull(rowIdx) as? Row.Item
            if (row != null) {
                rows = rows.toMutableList().also { it[rowIdx] = row.copy(file = updated) }
                notifyItemChanged(rowIdx)
            }
        }
    }

    fun updateFileSize(path: String, sizeBytes: Long) = updateFileMeta(path, sizeBytes, null)

    fun clearQueue() {
        val keys = selected.keys.toList()
        selected.clear(); selectedMember.clear()
        for (p in keys) rowIndexOfPath(p).takeIf { it >= 0 }?.let { notifyItemChanged(it, PAYLOAD_BADGE) }
        onQueueChanged?.invoke()
    }

    fun dequeuePaths(paths: Collection<String>) {
        val removed = ArrayList<String>()
        for (p in paths) if (selected.containsKey(p)) {
            selected.remove(p); selectedMember.remove(p); removed.add(p)
        }
        if (removed.isNotEmpty()) {
            for (p in removed) rowIndexOfPath(p).takeIf { it >= 0 }?.let { notifyItemChanged(it, PAYLOAD_BADGE) }
            onQueueChanged?.invoke()
        }
    }

    /** Refresh the camera file list in-place while preserving viewMode, sort, filters, queue, badges, and scroll position. */
    fun replaceFiles(fresh: List<CameraFile>) {
        val validPaths = fresh.mapTo(HashSet()) { it.path }
        all.clear()
        all.addAll(fresh)
        multiSelected.retainAll(validPaths)
        downloadedPaths.retainAll(validPaths)
        selected.keys.retainAll(validPaths)
        selectedMember.keys.retainAll(validPaths)
        dlProgress.keys.retainAll(validPaths)
        setRows(buildRows())
        refreshDownloadedCache(all.toList())
        onQueueChanged?.invoke()
        onSelectionChanged?.invoke()
    }

    /** Remove deleted files in-place while preserving viewMode, sort, filters, and active download rings. */
    fun removePaths(paths: Set<String>) {
        if (paths.isEmpty()) return
        all.removeAll { it.path in paths }
        multiSelected.removeAll(paths)
        downloadedPaths.removeAll(paths)
        for (p in paths) {
            selected.remove(p)
            selectedMember.remove(p)
            dlProgress.remove(p)
        }
        setRows(buildRows())
        onQueueChanged?.invoke()
        onSelectionChanged?.invoke()
    }

    fun append(more: List<CameraFile>) {
        if (more.isEmpty()) return
        all.addAll(more)
        refreshDownloadedCache(more)
        setRows(buildRows())
    }

    // ---- view / filter / sort controls ------------------------------------

    fun setTypeFilter(f: TypeFilter) {
        if (typeFilter == f) return
        typeFilter = f
        setRows(buildRows())
        onSelectionChanged?.invoke()
    }

    fun setFavedOnly(on: Boolean) {
        if (favedOnly == on) return
        favedOnly = on
        setRows(buildRows())
        onSelectionChanged?.invoke()
    }

    fun setViewMode(mode: ViewMode) {
        if (viewMode == mode) return
        viewMode = mode
        notifyDataSetChanged()
    }

    fun setSort(by: SortBy, asc: Boolean) {
        if (sortBy == by && sortAsc == asc) return
        sortBy = by; sortAsc = asc
        setRows(buildRows())
    }

    fun setFilterOptions(opts: FilterOptions) {
        filterOptions = opts
        typeFilter = TypeFilter.ALL
        favedOnly = opts.favOnly
        setRows(buildRows())
        onSelectionChanged?.invoke()
    }

    fun resetAllFilters() {
        typeFilter = TypeFilter.ALL
        favedOnly = false
        filterOptions = FilterOptions()
        setRows(buildRows())
        onSelectionChanged?.invoke()
    }

    companion object {
        private const val TYPE_HEADER = 0
        private const val TYPE_GRID = 1
        private const val TYPE_LIST = 2
        private const val PAYLOAD_SELECTION = "selection"
        private const val PAYLOAD_BADGE = "badge"
        private const val PAYLOAD_DL = "dl"
        private val TRAILING_RATIO_RE = Regex("\\s+\\d+:\\d+$")
    }
}
