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
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dev.konraditurbe.osmosis.R
import dev.konraditurbe.osmosis.core.FileLog
import dev.konraditurbe.osmosis.ui.MainActivity
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Shared in-process handoff between [MainActivity] and [DownloadService].
 * Keeps camera HTTP transport & active UI callbacks connected while the foreground service owns
 * process priority and the live progress notification.
 */
object DownloadBridge {
    @Volatile var http: HttpClient? = null
    @Volatile var jobs: List<MediaDownloader.Job> = emptyList()
    @Volatile var listener: MediaDownloader.Progress? = null
    @Volatile var onFinished: (() -> Unit)? = null
    @Volatile var onExtraJobsDrained: ((List<Pair<String, MediaDownloader.Job>>) -> Unit)? = null
    @Volatile var log: (String) -> Unit = { FileLog.write(it) }
    val cancelRequested = AtomicBoolean(false)
    val pauseRequested = AtomicBoolean(false)
    val hasMoreQueued = AtomicBoolean(false)
    @Volatile var running: Boolean = false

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
        lastNotifMs = 0L
        currentName = jobs.first().file.name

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
                        DownloadBridge.listener?.onTick(fileDone, overallDone)
                        val op = currentPct(overallDone)
                        val elapsed = ((System.currentTimeMillis() - startedMs) / 1000.0).coerceAtLeast(0.5)
                        val speed = (overallDone / elapsed).toLong().coerceAtLeast(1L)
                        val rem = (totalBytes - overallDone).coerceAtLeast(0L)
                        val eta = rem / speed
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

                    override fun onQueueExpanded(newTotalFiles: Int, newTotalBytes: Long) {
                        this@DownloadService.totalFiles = newTotalFiles
                        this@DownloadService.totalBytes = newTotalBytes
                        DownloadBridge.listener?.onQueueExpanded(newTotalFiles, newTotalBytes)
                    }

                    override fun onComplete(saved: Int, skipped: Int, failed: Int) {
                        val paused = DownloadBridge.pauseRequested.get()
                        val cancelled = DownloadBridge.cancelRequested.get()
                        val moreQueued = DownloadBridge.hasMoreQueued.get() && !paused && !cancelled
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
                            DownloadBridge.onExtraJobsDrained?.invoke(extras)
                            extras.map { it.second }
                        } else {
                            emptyList()
                        }
                    },
                )
            } finally {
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
        if (!DownloadBridge.pauseRequested.get()) {
            DownloadBridge.cancelRequested.set(true)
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
        nm.notify(NOTIF_ID, buildProgressNotification(title, text, pct, indeterminate))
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
        b >= 1_000_000_000 -> "%.1f GB".format(b / 1e9)
        b >= 1_000_000 -> "%.0f MB".format(b / 1e6)
        b >= 1_000 -> "%.0f KB".format(b / 1e3)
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
            onFinished: () -> Unit,
        ) {
            DownloadBridge.http = http
            DownloadBridge.jobs = jobs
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
