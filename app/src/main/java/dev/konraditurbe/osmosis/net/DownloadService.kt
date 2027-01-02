package dev.konraditurbe.osmosis.net

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dev.konraditurbe.osmosis.R
import dev.konraditurbe.osmosis.core.FileLog
import dev.konraditurbe.osmosis.core.TransferStatsStore
import dev.konraditurbe.osmosis.ui.MainActivity
import java.util.Collections
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Shared in-process handoff between [MainActivity] and [DownloadService].
 * Keeps camera HTTP transport & active UI callbacks connected while the foreground service owns
 * process priority and the live progress notification.
 */
object DownloadBridge {
    @Volatile var http: HttpClient? = null
    @Volatile var jobs: List<MediaDownloader.Job> = emptyList()
    @Volatile var cameraModel: String = "DJI Camera"
    @Volatile var sourceLabel: String = "Internal Storage"
    @Volatile var destPath: String = "DCIM/TesserSync"
    @Volatile var listener: MediaDownloader.Progress? = null
    @Volatile var onFinished: (() -> Unit)? = null
    @Volatile var onExtraJobsDrained: ((List<Pair<String, MediaDownloader.Job>>) -> Unit)? = null
    @Volatile var log: (String) -> Unit = { FileLog.write(it) }
    val cancelRequested = AtomicBoolean(false)
    val pauseRequested = AtomicBoolean(false)
    val hasMoreQueued = AtomicBoolean(false)
    @Volatile var running: Boolean = false

    /** Accumulates stats across pause → resume segments so pre-pause files/bytes are never dropped. */
    data class PausedSegment(
        val saved: Int = 0,
        val failed: Int = 0,
        val skipped: Int = 0,
        val durationSec: Long = 0L,
        val bytes: Long = 0L,
        val peakBps: Long = 0L,
        val startedAtMs: Long = 0L,
        val files: List<TransferStatsStore.FileRecord> = emptyList(),
    )
    @Volatile var pausedSegment: PausedSegment? = null

    private val extraLock = Any()
    private val extraQueue = ArrayList<Pair<String, MediaDownloader.Job>>()

    /** Appends new items to an actively running download session. Returns false if no session is active. */
    fun enqueue(items: List<Pair<String, MediaDownloader.Job>>): Boolean {
        if (items.isEmpty()) return false
        synchronized(extraLock) {
            if (!running) return false
            extraQueue.addAll(items)
            return true
        }
    }

    fun drainExtraJobs(): List<Pair<String, MediaDownloader.Job>> = synchronized(extraLock) {
        if (extraQueue.isEmpty()) emptyList()
        else extraQueue.toList().also { extraQueue.clear() }
    }

    fun clearExtraJobs() = synchronized(extraLock) { extraQueue.clear() }

    fun clearCallbacks() {
        listener = null
        onFinished = null
        onExtraJobsDrained = null
    }
}

/**
 * `dataSync`-typed foreground service for resilient media downloads.
 * Keeps large 4K transfers alive when switching apps or locking the phone, shows a live progress
 * notification with speed/ETA, and exposes a Cancel action button.
 */
class DownloadService : Service() {

    private val main = Handler(Looper.getMainLooper())
    private var totalFiles = 0
    private var totalBytes = 0L
    private var lastOverallDone = 0L
    private var savedCount = 0
    private var currentName = ""
    private var startedMs = 0L
    private var startedElapsedMs = 0L
    private var lastNotifMs = 0L
    private val workerRunning = AtomicBoolean(false)
    private val sessionSeq = java.util.concurrent.atomic.AtomicInteger(0)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    private fun ensureForeground(notif: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            DownloadBridge.cancelRequested.set(true)
            DownloadBridge.pauseRequested.set(false)
            DownloadBridge.hasMoreQueued.set(false)
            DownloadBridge.http?.cancelActiveDownload()
            if (!workerRunning.get()) {
                ensureForeground(buildProgressNotification("Cancelling download…", "", 0, indeterminate = true))
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf(startId)
            } else {
                updateNotification("Cancelling download…", "", currentPct(lastOverallDone), indeterminate = true, force = true)
            }
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_PAUSE) {
            DownloadBridge.pauseRequested.set(true)
            DownloadBridge.hasMoreQueued.set(false)
            DownloadBridge.http?.cancelActiveDownload()
            if (!workerRunning.get()) {
                ensureForeground(buildProgressNotification("Download paused", "", currentPct(lastOverallDone), indeterminate = false))
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf(startId)
            } else {
                updateNotification("Download paused", "", currentPct(lastOverallDone), indeterminate = false, force = true)
            }
            return START_NOT_STICKY
        }
        if (!workerRunning.compareAndSet(false, true)) {
            return START_NOT_STICKY
        }

        val http = DownloadBridge.http
        val jobs = DownloadBridge.jobs
        if (http == null || jobs.isEmpty()) {
            ensureForeground(buildProgressNotification("Preparing downloads…", "", 0, indeterminate = true))
            workerRunning.set(false)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf(startId)
            return START_NOT_STICKY
        }

        val mySession = sessionSeq.incrementAndGet()
        DownloadBridge.cancelRequested.set(false)
        DownloadBridge.pauseRequested.set(false)
        DownloadBridge.running = true
        totalFiles = jobs.size
        totalBytes = 0L
        lastOverallDone = 0L
        savedCount = 0
        startedMs = System.currentTimeMillis()
        startedElapsedMs = SystemClock.elapsedRealtime()
        lastNotifMs = 0L
        currentName = jobs.first().file.name

        val prevSeg = DownloadBridge.pausedSegment
        DownloadBridge.pausedSegment = null
        val batchId = UUID.randomUUID().toString()
        val batchCamera = DownloadBridge.cameraModel
        val batchSource = DownloadBridge.sourceLabel
        val batchDest = DownloadBridge.destPath
        val batchStartedAtMs = prevSeg?.startedAtMs?.takeIf { it > 0L } ?: startedMs
        val fileRecords = Collections.synchronizedList(
            jobs.map { j ->
                TransferStatsStore.FileRecord(
                    name = j.file.name,
                    sizeBytes = j.file.sizeBytes,
                    status = if (j.trim != null) TransferStatsStore.FileStatus.TRIMMED else TransferStatsStore.FileStatus.SAVED,
                )
            }.toMutableList()
        )
        val fileOutcomes = ConcurrentHashMap<Int, String>()
        val actualSavedBytes = AtomicLong(0L)
        var peakBps = prevSeg?.peakBps ?: 0L
        var lastTickElapsedMs = startedElapsedMs
        var lastTickBytes = 0L
        var firstTickSeen = false
        var batchRecorded = false

        TransferStatsStore.activeBatch = TransferStatsStore.TransferBatch(
            id = batchId,
            cameraModel = batchCamera,
            startedAtMs = startedMs,
            durationSec = 0L,
            status = TransferStatsStore.BatchStatus.IN_PROGRESS,
            totalSelected = jobs.size,
            savedCount = 0,
            failedCount = 0,
            cancelledCount = 0,
            skippedCount = 0,
            totalBytes = jobs.sumOf { it.file.sizeBytes },
            avgSpeedBps = 0L,
            maxSpeedBps = 0L,
            sourceLabel = batchSource,
            destPath = batchDest,
            files = synchronized(fileRecords) { fileRecords.map { it.copy(status = TransferStatsStore.FileStatus.QUEUED) } },
        )
        TransferStatsStore.notifyChanged()

        ensureForeground(buildProgressNotification("Preparing $totalFiles file(s)…", "", 0, indeterminate = true))

        Thread {
            try {
                val wrapped = object : MediaDownloader.Progress {
                    override fun onStart(totalFiles: Int, totalBytes: Long) {
                        this@DownloadService.totalFiles = totalFiles
                        this@DownloadService.totalBytes = totalBytes
                        this@DownloadService.lastOverallDone = 0L
                        DownloadBridge.listener?.onStart(totalFiles, totalBytes)
                        updateNotification("Downloading 0 / $totalFiles", fmtBytes(totalBytes), 0, false, force = true)
                    }

                    override fun onFileStart(index: Int, name: String, fileBytes: Long) {
                        currentName = name
                        if (fileBytes > 0L) {
                            synchronized(fileRecords) {
                                if (index in fileRecords.indices && fileRecords[index].sizeBytes <= 0L) {
                                    fileRecords[index] = fileRecords[index].copy(sizeBytes = fileBytes)
                                }
                            }
                        }
                        DownloadBridge.listener?.onFileStart(index, name, fileBytes)
                        updateNotification(
                            "Downloading ${(savedCount + 1).coerceAtMost(totalFiles)} / $totalFiles",
                            name,
                            currentPct(lastOverallDone),
                            false,
                            force = true,
                        )
                    }

                    override fun onTick(fileDone: Long, overallDone: Long) {
                        lastOverallDone = overallDone
                        val nowElapsed = SystemClock.elapsedRealtime()
                        if (!firstTickSeen) {
                            // Anchor baseline on the first tick so resumed startOffset bytes never inflate peak speed.
                            firstTickSeen = true
                            lastTickElapsedMs = nowElapsed
                            lastTickBytes = overallDone
                        } else {
                            val dt = (nowElapsed - lastTickElapsedMs) / 1000.0
                            val db = overallDone - lastTickBytes
                            if (dt >= 0.4 && db > 0L) {
                                val instBps = (db / dt).toLong()
                                if (instBps > peakBps) peakBps = instBps
                                lastTickElapsedMs = nowElapsed
                                lastTickBytes = overallDone
                            }
                        }
                        DownloadBridge.listener?.onTick(fileDone, overallDone)
                        val op = currentPct(overallDone)
                        val elapsed = ((nowElapsed - startedElapsedMs) / 1000.0).coerceAtLeast(0.5)
                        val speed = (overallDone / elapsed).toLong().coerceAtLeast(1L)
                        val rem = (totalBytes - overallDone).coerceAtLeast(0L)
                        val eta = rem / speed
                        TransferStatsStore.activeBatch = TransferStatsStore.activeBatch?.copy(
                            durationSec = (prevSeg?.durationSec ?: 0L) + elapsed.toLong(),
                            savedCount = (prevSeg?.saved ?: 0) + savedCount,
                            avgSpeedBps = speed,
                            maxSpeedBps = peakBps,
                        )
                        updateNotification(
                            "Downloading ${(savedCount + 1).coerceAtMost(totalFiles)} / $totalFiles · $op%",
                            "${fmtBytes(speed)}/s · ~${fmtEta(eta)} · $currentName",
                            op,
                            false,
                        )
                    }

                    override fun onFileDone(index: Int, done: Boolean) {
                        if (done) savedCount++
                        DownloadBridge.listener?.onFileDone(index, done)
                    }

                    override fun onFileOutcome(index: Int, outcome: String, savedBytes: Long) {
                        fileOutcomes[index] = outcome
                        if (savedBytes > 0L) actualSavedBytes.addAndGet(savedBytes)
                    }

                    override fun onQueueExpanded(newTotalFiles: Int, newTotalBytes: Long) {
                        this@DownloadService.totalFiles = newTotalFiles
                        this@DownloadService.totalBytes = newTotalBytes
                        TransferStatsStore.activeBatch = TransferStatsStore.activeBatch?.copy(
                            totalSelected = newTotalFiles,
                            totalBytes = newTotalBytes,
                        )
                        DownloadBridge.listener?.onQueueExpanded(newTotalFiles, newTotalBytes)
                    }

                    override fun onComplete(saved: Int, skipped: Int, failed: Int) {
                        val paused = DownloadBridge.pauseRequested.get()
                        val cancelled = DownloadBridge.cancelRequested.get()
                        val moreQueued = DownloadBridge.hasMoreQueued.get() && !paused && !cancelled
                        val segDurSec = ((SystemClock.elapsedRealtime() - startedElapsedMs) / 1000L).coerceAtLeast(1L)
                        val segBytes = if (saved > 0) actualSavedBytes.get().coerceAtLeast(0L) else 0L
                        val recordsSnapshot = synchronized(fileRecords) { fileRecords.toList() }
                        val segFiles = recordsSnapshot.mapIndexed { idx, rec ->
                            when (fileOutcomes[idx]) {
                                "SAVED" -> rec
                                "SKIPPED" -> rec.copy(status = TransferStatsStore.FileStatus.SKIPPED, note = "Already on phone")
                                "FAILED" -> rec.copy(status = TransferStatsStore.FileStatus.FAILED, note = "Download failed")
                                "CANCELLED" -> rec.copy(status = TransferStatsStore.FileStatus.CANCELLED, note = "Stopped by user")
                                else -> if (cancelled) {
                                    rec.copy(status = TransferStatsStore.FileStatus.CANCELLED, note = "Stopped by user")
                                } else {
                                    rec.copy(status = TransferStatsStore.FileStatus.SKIPPED)
                                }
                            }
                        }
                        if (paused) {
                            val completedOnly = segFiles.filterIndexed { idx, _ -> fileOutcomes[idx] in setOf("SAVED", "SKIPPED", "FAILED") }
                            DownloadBridge.pausedSegment = DownloadBridge.PausedSegment(
                                saved = (prevSeg?.saved ?: 0) + saved,
                                failed = (prevSeg?.failed ?: 0) + failed,
                                skipped = (prevSeg?.skipped ?: 0) + skipped,
                                durationSec = (prevSeg?.durationSec ?: 0L) + segDurSec,
                                bytes = (prevSeg?.bytes ?: 0L) + segBytes,
                                peakBps = maxOf(prevSeg?.peakBps ?: 0L, peakBps),
                                startedAtMs = batchStartedAtMs,
                                files = (prevSeg?.files.orEmpty()) + completedOnly,
                            )
                        } else if (!batchRecorded) {
                            batchRecorded = true
                            val totalSaved = (prevSeg?.saved ?: 0) + saved
                            val totalFailed = (prevSeg?.failed ?: 0) + failed
                            val totalSkipped = (prevSeg?.skipped ?: 0) + skipped
                            val durSec = (prevSeg?.durationSec ?: 0L) + segDurSec
                            val recordedBytes = (prevSeg?.bytes ?: 0L) + segBytes
                            val avgBps = if (recordedBytes > 0L && durSec > 0L) recordedBytes / durSec else 0L
                            val finalPeak = if (recordedBytes > 0L) maxOf(peakBps, avgBps) else 0L
                            val allFiles = (prevSeg?.files.orEmpty()) + segFiles
                            val totalCount = allFiles.size.coerceAtLeast(totalSaved + totalSkipped + totalFailed)
                            val cancelledCount = if (cancelled) (totalCount - totalSaved - totalSkipped - totalFailed).coerceAtLeast(0) else 0
                            val batchStatus = when {
                                cancelled && totalSaved == 0 -> TransferStatsStore.BatchStatus.CANCELLED
                                cancelled -> TransferStatsStore.BatchStatus.PARTIAL
                                totalFailed > 0 && totalSaved == 0 -> TransferStatsStore.BatchStatus.FAILED
                                totalFailed > 0 -> TransferStatsStore.BatchStatus.PARTIAL
                                else -> TransferStatsStore.BatchStatus.DONE
                            }
                            val reason = when {
                                cancelled -> {
                                    val extras = buildList {
                                        if (totalFailed > 0) add("$totalFailed failed")
                                        if (totalSkipped > 0) add("$totalSkipped skipped")
                                    }.joinToString(", ")
                                    if (extras.isNotEmpty()) "Cancelled after $totalSaved saved ($extras)."
                                    else "Cancelled by user after $totalSaved file(s)."
                                }
                                totalFailed > 0 && totalSaved == 0 -> "Transfer failed before any file completed."
                                totalFailed > 0 -> "$totalFailed file(s) failed during transfer."
                                totalSkipped > 0 -> "$totalSkipped file(s) already on phone (skipped)."
                                else -> ""
                            }
                            TransferStatsStore.recordBatch(
                                this@DownloadService,
                                TransferStatsStore.TransferBatch(
                                    id = batchId,
                                    cameraModel = batchCamera,
                                    startedAtMs = batchStartedAtMs,
                                    durationSec = durSec,
                                    status = batchStatus,
                                    totalSelected = totalCount,
                                    savedCount = totalSaved,
                                    failedCount = totalFailed,
                                    cancelledCount = cancelledCount,
                                    skippedCount = totalSkipped,
                                    totalBytes = recordedBytes,
                                    avgSpeedBps = avgBps,
                                    maxSpeedBps = finalPeak,
                                    sourceLabel = batchSource,
                                    destPath = batchDest,
                                    reason = reason,
                                    files = allFiles,
                                ),
                            )
                        }
                        DownloadBridge.listener?.onComplete(saved, skipped, failed)
                        if (!paused && !moreQueued) postCompletionNotification(saved, cancelled, failed)
                    }
                }
                MediaDownloader(this, http, DownloadBridge.log).runLive(
                    initialJobs = jobs,
                    p = wrapped,
                    shouldCancel = { DownloadBridge.cancelRequested.get() || DownloadBridge.pauseRequested.get() },
                    isPaused = { DownloadBridge.pauseRequested.get() },
                    pollExtraJobs = {
                        val extras = DownloadBridge.drainExtraJobs()
                        if (extras.isNotEmpty()) {
                            synchronized(fileRecords) {
                                extras.forEach { (_, j) ->
                                    fileRecords.add(
                                        TransferStatsStore.FileRecord(
                                            name = j.file.name,
                                            sizeBytes = j.file.sizeBytes,
                                            status = if (j.trim != null) TransferStatsStore.FileStatus.TRIMMED else TransferStatsStore.FileStatus.SAVED,
                                        )
                                    )
                                }
                            }
                            DownloadBridge.onExtraJobsDrained?.invoke(extras)
                            extras.map { it.second }
                        } else {
                            emptyList()
                        }
                    },
                )
            } finally {
                TransferStatsStore.activeBatch = null
                TransferStatsStore.notifyChanged()
                val finishCb = DownloadBridge.onFinished
                if (sessionSeq.get() == mySession) {
                    DownloadBridge.running = false
                    DownloadBridge.jobs = emptyList()
                    DownloadBridge.http = null
                    DownloadBridge.clearExtraJobs()
                    DownloadBridge.clearCallbacks()
                }
                workerRunning.set(false)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf(startId)
                // Fire after stopSelf + workerRunning release so autoNext starts cleanly.
                if (finishCb != null) main.post { finishCb() }
            }
        }.start()

        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        DownloadBridge.cancelRequested.set(true)
        DownloadBridge.http?.cancelActiveDownload()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf(startId)
    }

    override fun onDestroy() {
        // If Android stops the service unexpectedly (not a user cancel), pause so partial files stay resumable.
        if (workerRunning.get() && !DownloadBridge.cancelRequested.get()) {
            DownloadBridge.pauseRequested.set(true)
            DownloadBridge.http?.cancelActiveDownload()
        }
        DownloadBridge.clearCallbacks()
        super.onDestroy()
    }

    private fun currentPct(overallDone: Long): Int =
        if (totalBytes > 0) (overallDone * 100 / totalBytes).toInt().coerceIn(0, 100) else 0

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val ch = NotificationChannel(
            CHANNEL_ID,
            "Downloads",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Live media download progress from your DJI camera"
            setShowBadge(false)
        }
        nm.createNotificationChannel(ch)
    }

    private fun updateNotification(title: String, text: String, pct: Int, indeterminate: Boolean, force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastNotifMs < 400L) return
        lastNotifMs = now
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching { nm.notify(NOTIF_ID, buildProgressNotification(title, text, pct, indeterminate)) }
    }

    private fun buildProgressNotification(title: String, text: String, pct: Int, indeterminate: Boolean): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPi = PendingIntent.getActivity(
            this, 0, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val pauseIntent = Intent(this, DownloadService::class.java).apply { action = ACTION_PAUSE }
        val pausePi = PendingIntent.getService(
            this, 2, pauseIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val cancelIntent = Intent(this, DownloadService::class.java).apply { action = ACTION_CANCEL }
        val cancelPi = PendingIntent.getService(
            this, 1, cancelIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openPi)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, pct.coerceIn(0, 100), indeterminate)
            .addAction(R.drawable.ic_lucide_pause, "Pause", pausePi)
            .addAction(R.drawable.ic_lucide_x, "Cancel", cancelPi)
            .build()
    }

    private fun postCompletionNotification(saved: Int, cancelled: Boolean, failed: Int) {
        val title = when {
            cancelled -> "Download cancelled"
            failed > 0 -> "Downloaded $saved file(s) ($failed failed)"
            else -> "Downloaded $saved file(s)"
        }
        val body = if (cancelled) "$saved saved before cancelling" else "Saved to DCIM/TesserSync"
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPi = PendingIntent.getActivity(
            this, 0, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notif = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(if (cancelled) R.drawable.ic_lucide_x else R.drawable.ic_check)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(openPi)
            .setAutoCancel(true)
            .build()
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching { nm.notify(DONE_NOTIF_ID, notif) }
    }

    private fun fmtBytes(b: Long): String = when {
        b >= 1_073_741_824L -> "%.2f GB".format(b / 1_073_741_824.0)
        b >= 1_048_576L -> "%.0f MB".format(b / 1_048_576.0)
        b >= 1_024L -> "%.0f KB".format(b / 1_024.0)
        else -> "$b B"
    }

    private fun fmtEta(sec: Long): String = when {
        sec < 60 -> "${sec}s"
        sec < 3600 -> "${sec / 60}m ${sec % 60}s".replace(" 0s", "")
        else -> "${sec / 3600}h ${(sec % 3600) / 60}m"
    }

    companion object {
        private const val CHANNEL_ID = "tessersync_downloads"
        private const val NOTIF_ID = 2041
        private const val DONE_NOTIF_ID = 2042
        const val ACTION_CANCEL = "dev.konraditurbe.osmosis.ACTION_CANCEL_DOWNLOAD"
        const val ACTION_PAUSE = "dev.konraditurbe.osmosis.ACTION_PAUSE_DOWNLOAD"

        fun start(
            ctx: Context,
            http: HttpClient,
            jobs: List<MediaDownloader.Job>,
            listener: MediaDownloader.Progress,
            log: (String) -> Unit,
            cameraModel: String = "DJI Camera",
            sourceLabel: String = "Internal Storage",
            destPath: String = "DCIM/TesserSync",
            onFinished: () -> Unit,
        ) {
            DownloadBridge.http = http
            DownloadBridge.jobs = jobs
            DownloadBridge.cameraModel = cameraModel
            DownloadBridge.sourceLabel = sourceLabel
            DownloadBridge.destPath = destPath
            DownloadBridge.listener = listener
            DownloadBridge.log = log
            DownloadBridge.onFinished = onFinished
            DownloadBridge.clearExtraJobs()
            DownloadBridge.cancelRequested.set(false)
            DownloadBridge.pauseRequested.set(false)
            DownloadBridge.hasMoreQueued.set(false)
            val intent = Intent(ctx, DownloadService::class.java)
            ContextCompat.startForegroundService(ctx, intent)
        }

        fun pause(ctx: Context) {
            DownloadBridge.pauseRequested.set(true)
            val intent = Intent(ctx, DownloadService::class.java).apply { action = ACTION_PAUSE }
            runCatching { ctx.startService(intent) }
        }

        fun cancel(ctx: Context) {
            DownloadBridge.cancelRequested.set(true)
            DownloadBridge.pauseRequested.set(false)
            val intent = Intent(ctx, DownloadService::class.java).apply { action = ACTION_CANCEL }
            runCatching { ctx.startService(intent) }
        }
    }
}
