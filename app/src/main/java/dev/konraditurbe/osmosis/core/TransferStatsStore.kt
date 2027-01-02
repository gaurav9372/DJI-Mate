package dev.konraditurbe.osmosis.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Local-only persistence for camera transfer statistics and history.
 * Backed by SharedPreferences JSON (max 100 batches) — zero protocol dependencies.
 */
object TransferStatsStore {

    enum class BatchStatus(val label: String) {
        DONE("Done"),
        PARTIAL("Partial"),
        CANCELLED("Cancelled"),
        FAILED("Failed"),
        IN_PROGRESS("In Progress"),
    }

    enum class FileStatus(val label: String) {
        SAVED("Saved"),
        TRIMMED("Trimmed"),
        FAILED("Failed"),
        CANCELLED("Cancelled"),
        SKIPPED("Skipped"),
        IN_PROGRESS("In Progress"),
        QUEUED("Queued"),
    }

    enum class Range(val label: String) {
        ALL("All Time"),
        TODAY("Today"),
        YESTERDAY("Yesterday"),
        WEEK("This Week"),
        MONTH("This Month"),
        YEAR("This Year"),
        CUSTOM("Custom"),
    }

    data class FileRecord(
        val name: String,
        val sizeBytes: Long,
        val status: FileStatus,
        val note: String = "",
    ) {
        fun toJson(): JSONObject = JSONObject().apply {
            put("name", name)
            put("sizeBytes", sizeBytes)
            put("status", status.name)
            put("note", note)
        }

        companion object {
            fun fromJson(o: JSONObject): FileRecord = FileRecord(
                name = o.optString("name", ""),
                sizeBytes = o.optLong("sizeBytes", 0L),
                status = runCatching { FileStatus.valueOf(o.optString("status", "SAVED")) }
                    .getOrDefault(FileStatus.SAVED),
                note = o.optString("note", ""),
            )
        }
    }

    data class TransferBatch(
        val id: String,
        val cameraModel: String,
        val startedAtMs: Long,
        val durationSec: Long,
        val status: BatchStatus,
        val totalSelected: Int,
        val savedCount: Int,
        val failedCount: Int,
        val cancelledCount: Int,
        val skippedCount: Int,
        val totalBytes: Long,
        val avgSpeedBps: Long,
        val maxSpeedBps: Long,
        val sourceLabel: String,
        val destPath: String,
        val retries: Int = 0,
        val reason: String = "",
        val files: List<FileRecord> = emptyList(),
    ) {
        fun toJson(): JSONObject = JSONObject().apply {
            put("id", id)
            put("cameraModel", cameraModel)
            put("startedAtMs", startedAtMs)
            put("durationSec", durationSec)
            put("status", status.name)
            put("totalSelected", totalSelected)
            put("savedCount", savedCount)
            put("failedCount", failedCount)
            put("cancelledCount", cancelledCount)
            put("skippedCount", skippedCount)
            put("totalBytes", totalBytes)
            put("avgSpeedBps", avgSpeedBps)
            put("maxSpeedBps", maxSpeedBps)
            put("sourceLabel", sourceLabel)
            put("destPath", destPath)
            put("retries", retries)
            put("reason", reason)
            put("files", JSONArray().apply { files.forEach { put(it.toJson()) } })
        }

        companion object {
            fun fromJson(o: JSONObject): TransferBatch {
                val arr = o.optJSONArray("files") ?: JSONArray()
                val files = ArrayList<FileRecord>(arr.length())
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { files.add(FileRecord.fromJson(it)) }
                }
                return TransferBatch(
                    id = o.optString("id", UUID.randomUUID().toString()),
                    cameraModel = o.optString("cameraModel", "DJI Camera"),
                    startedAtMs = o.optLong("startedAtMs", 0L),
                    durationSec = o.optLong("durationSec", 0L),
                    status = runCatching { BatchStatus.valueOf(o.optString("status", "DONE")) }
                        .getOrDefault(BatchStatus.DONE),
                    totalSelected = o.optInt("totalSelected", files.size),
                    savedCount = o.optInt("savedCount", 0),
                    failedCount = o.optInt("failedCount", 0),
                    cancelledCount = o.optInt("cancelledCount", 0),
                    skippedCount = o.optInt("skippedCount", 0),
                    totalBytes = o.optLong("totalBytes", 0L),
                    avgSpeedBps = o.optLong("avgSpeedBps", 0L),
                    maxSpeedBps = o.optLong("maxSpeedBps", 0L),
                    sourceLabel = o.optString("sourceLabel", "Internal Storage"),
                    destPath = o.optString("destPath", "DCIM/TesserSync"),
                    retries = o.optInt("retries", 0),
                    reason = o.optString("reason", ""),
                    files = files,
                )
            }
        }
    }

    data class OverviewStats(
        val filesCount: Int,
        val totalBytes: Long,
        val maxSpeedBps: Long,
        val avgSpeedBps: Long,
        val batchCount: Int,
    )

    private const val PREFS = "tessersync_stats"
    private const val KEY_BATCHES = "batches_json"
    private const val MAX_BATCHES = 100

    @Volatile var activeBatch: TransferBatch? = null
    private val listeners = CopyOnWriteArrayList<() -> Unit>()

    fun addListener(l: () -> Unit) { listeners.addIfAbsent(l) }
    fun removeListener(l: () -> Unit) { listeners.remove(l) }
    fun notifyChanged() { listeners.forEach { runCatching { it() } } }

    @Synchronized
    fun recordBatch(ctx: Context, batch: TransferBatch) {
        val current = loadAll(ctx).toMutableList()
        current.add(0, batch)
        while (current.size > MAX_BATCHES) current.removeAt(current.lastIndex)
        saveAll(ctx, current)
        notifyChanged()
    }

    @Synchronized
    fun getBatches(ctx: Context, cameraModel: String? = null, includeActive: Boolean = true): List<TransferBatch> {
        val stored = loadAll(ctx)
        val filtered = if (cameraModel.isNullOrBlank()) stored
        else stored.filter { it.cameraModel.equals(cameraModel, ignoreCase = true) }
        val active = activeBatch
        return if (includeActive && active != null &&
            (cameraModel.isNullOrBlank() || active.cameraModel.equals(cameraModel, ignoreCase = true))
        ) {
            listOf(active) + filtered
        } else {
            filtered
        }
    }

    @Synchronized
    fun getBatchById(ctx: Context, id: String): TransferBatch? {
        activeBatch?.takeIf { it.id == id }?.let { return it }
        return loadAll(ctx).firstOrNull { it.id == id }
    }

    @Synchronized
    fun deleteBatch(ctx: Context, id: String) {
        val updated = loadAll(ctx).filterNot { it.id == id }
        saveAll(ctx, updated)
        notifyChanged()
    }

    @Synchronized
    fun resetForCamera(ctx: Context, cameraModel: String?) {
        val updated = if (cameraModel.isNullOrBlank()) emptyList()
        else loadAll(ctx).filterNot { it.cameraModel.equals(cameraModel, ignoreCase = true) }
        saveAll(ctx, updated)
        notifyChanged()
    }

    fun computeOverview(
        ctx: Context,
        cameraModel: String?,
        range: Range,
        customFromMs: Long = 0L,
        customToMs: Long = 0L,
    ): OverviewStats {
        val bounds = rangeBoundsMs(range, customFromMs, customToMs)
        val batches = getBatches(ctx, cameraModel, includeActive = false).filter { b ->
            val inFrom = bounds.first <= 0L || b.startedAtMs >= bounds.first
            val inTo = bounds.second <= 0L || b.startedAtMs <= bounds.second
            inFrom && inTo
        }
        var totalFiles = 0
        var totalBytes = 0L
        var totalSec = 0L
        var maxSpeed = 0L
        for (b in batches) {
            totalFiles += b.savedCount
            totalBytes += b.totalBytes
            if (b.totalBytes > 0L && b.durationSec > 0L) totalSec += b.durationSec
            if (b.maxSpeedBps > maxSpeed) maxSpeed = b.maxSpeedBps
        }
        val weightedAvg = if (totalSec > 0L && totalBytes > 0L) totalBytes / totalSec else 0L
        return OverviewStats(
            filesCount = totalFiles,
            totalBytes = totalBytes,
            maxSpeedBps = maxSpeed,
            avgSpeedBps = weightedAvg,
            batchCount = batches.size,
        )
    }

    private fun rangeBoundsMs(range: Range, customFromMs: Long, customToMs: Long): Pair<Long, Long> {
        if (range == Range.ALL) return 0L to 0L
        if (range == Range.CUSTOM) return customFromMs to customToMs
        val cal = Calendar.getInstance()
        val endMs = cal.timeInMillis
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return when (range) {
            Range.TODAY -> cal.timeInMillis to endMs
            Range.YESTERDAY -> {
                val endYest = cal.timeInMillis - 1L
                cal.add(Calendar.DAY_OF_YEAR, -1)
                cal.timeInMillis to endYest
            }
            Range.WEEK -> {
                cal.set(Calendar.DAY_OF_WEEK, cal.firstDayOfWeek)
                cal.timeInMillis to endMs
            }
            Range.MONTH -> {
                cal.set(Calendar.DAY_OF_MONTH, 1)
                cal.timeInMillis to endMs
            }
            Range.YEAR -> {
                cal.set(Calendar.DAY_OF_YEAR, 1)
                cal.timeInMillis to endMs
            }
            else -> 0L to 0L
        }
    }

    private fun loadAll(ctx: Context): List<TransferBatch> {
        val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_BATCHES, null)
            ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val list = ArrayList<TransferBatch>(arr.length())
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { list.add(TransferBatch.fromJson(it)) }
            }
            list
        }.getOrDefault(emptyList())
    }

    private fun saveAll(ctx: Context, batches: List<TransferBatch>) {
        val arr = JSONArray()
        batches.forEach { arr.put(it.toJson()) }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_BATCHES, arr.toString())
            .apply()
    }

    fun fmtBytes(b: Long): String = when {
        b >= 1_073_741_824L -> "%.2f GB".format(Locale.US, b / 1_073_741_824.0)
        b >= 1_048_576L -> "%.0f MB".format(Locale.US, b / 1_048_576.0)
        b >= 1_024L -> "%.0f KB".format(Locale.US, b / 1_024.0)
        else -> "$b B"
    }

    fun fmtSpeed(bps: Long): String {
        if (bps <= 0L) return "—"
        val mbps = bps / 1_048_576.0
        return if (mbps >= 0.1) "%.1f MB/s".format(Locale.US, mbps)
        else "%.0f KB/s".format(Locale.US, bps / 1_024.0)
    }

    fun fmtDuration(sec: Long): String {
        val s = sec.coerceAtLeast(0L)
        if (s < 60L) return "${s}s"
        val m = s / 60L
        val rs = s % 60L
        if (m < 60L) return if (rs > 0L) "${m}m ${rs}s" else "${m}m"
        val h = m / 60L
        val rm = m % 60L
        return if (rm > 0L) "${h}h ${rm}m" else "${h}h"
    }

    fun fmtEstimate(bytes: Long, avgSpeedBps: Long): String {
        if (bytes <= 0L || avgSpeedBps <= 0L) return "—"
        val sec = (bytes / avgSpeedBps).coerceAtLeast(1L)
        return "~${fmtDuration(sec)}"
    }

    fun fmtRelativeDate(epochMs: Long): String {
        if (epochMs <= 0L) return "—"
        val timeFmt = SimpleDateFormat("h:mm a", Locale.US)
        val dateFmt = SimpleDateFormat("d MMM yyyy", Locale.US)
        val nowMid = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val thenMid = Calendar.getInstance().apply {
            timeInMillis = epochMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val dayDiff = ((nowMid.timeInMillis - thenMid.timeInMillis) / 86_400_000L).toInt()
        val dayLabel = when (dayDiff) {
            0 -> "Today"
            1 -> "Yesterday"
            else -> dateFmt.format(Date(epochMs))
        }
        return "$dayLabel · ${timeFmt.format(Date(epochMs))}"
    }
}
