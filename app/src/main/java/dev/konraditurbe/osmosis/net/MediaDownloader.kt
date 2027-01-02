package dev.konraditurbe.osmosis.net

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.provider.MediaStore
import dev.konraditurbe.osmosis.core.CameraFile
import dev.konraditurbe.osmosis.core.TrimRange
import dev.konraditurbe.osmosis.core.urlPath
import java.io.FileOutputStream
import java.nio.ByteBuffer

/**
 * Downloads camera files into shared media collections (Movies/Pictures/Download → /Osmosis).
 *
 * Whole files stream to a pending MediaStore item with progress + resume (interrupted items reopen,
 * seek to their current length, and Range-request the remainder). Trimmed jobs instead re-mux a time
 * window off the full-res clip with MediaExtractor → MediaMuxer: a keyframe-aligned stream copy (no
 * re-encode) that, because MediaExtractor range-fetches, pulls only the window's bytes off the camera.
 */
class MediaDownloader(
    private val context: Context,
    private val http: HttpClient,
    private val log: (String) -> Unit,
) {
    /** One queued download: a whole file, or a trimmed time window of it. */
    data class Job(val file: CameraFile, val trim: TrimRange? = null)

    interface Progress {
        fun onStart(totalFiles: Int, totalBytes: Long)
        fun onFileStart(index: Int, name: String, fileBytes: Long)
        fun onTick(fileDone: Long, overallDone: Long)
        /** One job finished. [done] is true when it's now on the device (saved OR already-present/skipped) —
         *  i.e. safe to drop from the queue; false only when it failed/paused and should be retried. */
        fun onFileDone(index: Int, done: Boolean)
        /** Called when extra jobs are appended to an already-running queue. */
        fun onQueueExpanded(newTotalFiles: Int, newTotalBytes: Long) {}
        /** Exact per-file outcome (`SAVED`, `SKIPPED`, `FAILED`, `CANCELLED`, `PAUSED`) and bytes actually saved. */
        fun onFileOutcome(index: Int, outcome: String, savedBytes: Long) {}
        fun onComplete(saved: Int, skipped: Int, failed: Int)
    }

    private enum class Result { SAVED, SKIPPED, FAILED, CANCELLED, PAUSED }

    private val prefs get() = context.getSharedPreferences("osmosis_dl", Context.MODE_PRIVATE)

    fun run(
        jobs: List<Job>,
        p: Progress,
        shouldCancel: () -> Boolean = { false },
        isPaused: () -> Boolean = { false },
    ) = runLive(jobs, p, shouldCancel, isPaused) { emptyList() }

    /**
     * Runs [initialJobs] and drains any newly queued jobs from [pollExtraJobs] within the **same**
     * worker loop so adding a second batch mid-transfer never restarts [DownloadService].
     */
    fun runLive(
        initialJobs: List<Job>,
        p: Progress,
        shouldCancel: () -> Boolean = { false },
        isPaused: () -> Boolean = { false },
        pollExtraJobs: () -> List<Job> = { emptyList() },
    ) {
        val queue = ArrayList<Job>(initialJobs)
        val sizes = ArrayList<Long>(initialJobs.map { estimateBytes(it) })
        var totalBytes = sizes.sum()
        p.onStart(queue.size, totalBytes)
        var overallBase = 0L
        var saved = 0; var skipped = 0; var failed = 0
        var i = 0
        while (true) {
            if (shouldCancel()) {
                log(if (isPaused()) "download paused" else "download cancelled")
                break
            }
            val extras = pollExtraJobs()
            if (extras.isNotEmpty()) {
                val extraSizes = extras.map { estimateBytes(it) }
                queue.addAll(extras)
                sizes.addAll(extraSizes)
                totalBytes += extraSizes.sum()
                log("queue expanded by ${extras.size} item(s) (total=${queue.size}, bytes=$totalBytes)")
                p.onQueueExpanded(queue.size, totalBytes)
            }
            if (i >= queue.size) break
            val job = queue[i]
            val sz = sizes[i]
            p.onFileStart(i, displayName(job), sz)
            val tick = { done: Long -> p.onTick(done, overallBase + done) }
            val (r, writtenBytes) = if (job.trim != null) downloadTrimmed(job.file, job.trim, shouldCancel, isPaused, tick)
            else downloadOne(job.file, sz, shouldCancel, isPaused, tick)
            when (r) {
                Result.SAVED -> saved++
                Result.SKIPPED -> skipped++
                Result.FAILED -> failed++
                Result.CANCELLED, Result.PAUSED -> Unit
            }
            val actualBytes = when {
                r != Result.SAVED -> 0L
                writtenBytes > 0L -> writtenBytes
                else -> sz
            }
            p.onFileDone(i, r == Result.SAVED || r == Result.SKIPPED)
            p.onFileOutcome(i, r.name, actualBytes)
            if (r == Result.CANCELLED || r == Result.PAUSED || shouldCancel()) break
            overallBase += if (writtenBytes > 0L) writtenBytes else sz
            i++
        }
        p.onComplete(saved, skipped, failed)
    }

    /** Full remote size for whole jobs; a duration-proportional estimate for trims (for the bars). Both
     *  size and duration come from the DUML manifest; HTTP HEAD only guards a record we couldn't size. */
    private fun estimateBytes(job: Job): Long {
        val full = (if (job.file.sizeBytes > 0) job.file.sizeBytes else http.head(job.file.urlPath())).coerceAtLeast(0L)
        val trim = job.trim ?: return full
        if (full <= 0) return 0L
        val durMs = job.file.durationSec * 1000L
        return if (durMs > 0) (full * trim.durationMs / durMs).coerceAtLeast(1L) else full
    }

    private fun displayName(job: Job): String =
        if (job.trim == null) job.file.name else trimmedName(job.file, job.trim)

    private fun trimmedName(f: CameraFile, trim: TrimRange): String =
        "${f.name.substringBeforeLast('.')}_${trim.startMs / 1000}-${trim.endMs / 1000}s.${f.ext}"

    // ---- whole-file download (resumable) ------------------------------------

    private fun downloadOne(
        f: CameraFile,
        remote: Long,
        shouldCancel: () -> Boolean,
        isPaused: () -> Boolean,
        tick: (Long) -> Unit,
    ): Pair<Result, Long> {
        val resolver = context.contentResolver
        val key = "dl_" + f.path

        val uri: Uri = synchronized(prefsLock) {
            var u = prefs.getString(key, null)?.let { runCatching { Uri.parse(it) }.getOrNull() }
            val tracked = u
            if (tracked != null && runCatching { resolver.openFileDescriptor(tracked, "rw")?.close() }.isFailure) u = null
            if (u == null) {
                if (isAlreadyDownloaded(f)) { log("skip ${f.name} (already saved)"); return Result.SKIPPED to 0L }
                u = createPending(f, f.name) ?: run { log("insert failed: ${f.name}"); return Result.FAILED to 0L }
                prefs.edit().putString(key, u.toString()).apply()
            }
            u
        }

        val initialPfd = runCatching { resolver.openFileDescriptor(uri, "rw") }.getOrNull()
            ?: run {
                log("open failed: ${f.name}")
                synchronized(prefsLock) { prefs.edit().remove(key).apply() }
                return Result.FAILED to 0L
            }
        val startOffset = initialPfd.statSize.coerceAtLeast(0L)

        if (remote > 0 && startOffset >= remote) {
            runCatching { initialPfd.close() }
            if (!markComplete(uri)) {
                log("markComplete failed: ${f.name}")
                return Result.FAILED to 0L
            }
            synchronized(prefsLock) { prefs.edit().remove(key).apply() }
            return Result.SAVED to startOffset
        }
        if (startOffset > 0) log("resuming ${f.name} at ${startOffset / 1_000_000} MB")

        // Resume in a loop rather than handing the user a failure to tap through.
        //
        // The camera closes a long transfer periodically — measured on a Nano reading its dock SD, a
        // 1.4 GB clip died at 438 MB, then at 921 MB, and finished on the third attempt, roughly every
        // ~10 s of streaming. Nothing is wrong: each resume Range-requests the remainder and picks up
        // exactly where it stopped.
        //
        // ⚠️ The retry must WAIT. Reconnecting immediately fails instantly — a 774 MB transfer was cut,
        // the retry 25 ms later moved zero bytes and threw the same "unexpected end of stream", and the
        // loop then read "moved no bytes" as a dead stall and gave up after one of its eight attempts.
        // Tapping Download again seconds later resumed and finished the file, which is the tell: the
        // camera needs a moment to let go of the previous transfer (and the socket it just closed must
        // not be reused — see HttpClient.download). So back off between attempts, and only treat
        // no-progress as terminal after [MAX_BARREN] of them in a row.
        //
        // ⚠️⚠️ DO NOT "optimise" this by failing fast on an HTTP 404 or 500. On this firmware **those
        // statuses are transient and mean "busy", not "gone"** — measured pulling one 1.14 GB file off a
        // Nano's dock SD, all for a URL that had already served the same file in full:
        //
        //     500 @0 MB → 404 @0 MB → 757 MB transferred → 404 → 404 → completed, 1143535883 bytes
        //
        // Treating either as fatal turns a file that downloads fine into a permanent failure. Only a run
        // of [MAX_BARREN] consecutive no-progress attempts is allowed to end the job.
        var offset = startOffset
        var attempt = 0
        var barren = 0                    // consecutive attempts that moved no bytes at all
        while (true) {
            val pfdN = if (attempt == 0) initialPfd else runCatching { resolver.openFileDescriptor(uri, "rw") }.getOrNull()
                ?: run { log("reopen failed: ${f.name}"); return Result.FAILED to 0L }
            if (attempt > 0) offset = pfdN.statSize.coerceAtLeast(0L)

            val outcome: HttpClient.Fetch
            var after: Long
            var fos: FileOutputStream? = null
            try {
                fos = FileOutputStream(pfdN.fileDescriptor)
                fos.channel.position(offset)
                outcome = http.download(f.urlPath(), fos, offset, shouldCancel) { total -> tick(total) }
                runCatching { fos.flush() }
                if (outcome == HttpClient.Fetch.RANGE_IGNORED) {
                    // Truncate directly via the existing channel so we don't close the shared fd prematurely.
                    runCatching {
                        fos.channel.truncate(0L)
                        fos.channel.force(true)
                    }
                    after = 0L
                    offset = 0L
                    barren = 0
                    log("camera ignored the resume range — restarting ${f.name} from 0")
                } else {
                    after = pfdN.statSize.coerceAtLeast(0L)
                }
            } finally {
                runCatching { fos?.close() }
                runCatching { pfdN.close() }
            }

            if (outcome == HttpClient.Fetch.CANCELLED) {
                if (isPaused()) {
                    log("paused ${f.name} at ${after / 1_000_000} MB (kept partial file for resume)")
                    return Result.PAUSED to 0L
                }
                synchronized(prefsLock) {
                    runCatching { resolver.delete(uri, null, null) }
                    prefs.edit().remove(key).apply()
                }
                log("cancelled ${f.name} at ${after / 1_000_000} MB (discarded partial file)")
                return Result.CANCELLED to 0L
            }

            if (outcome == HttpClient.Fetch.DONE || (remote > 0 && after >= remote)) {
                if (!markComplete(uri)) {
                    log("markComplete failed: ${f.name}")
                    return Result.FAILED to 0L
                }
                synchronized(prefsLock) { prefs.edit().remove(key).apply() }
                return Result.SAVED to after
            }

            if (outcome != HttpClient.Fetch.RANGE_IGNORED) {
                if (after > offset) barren = 0 else barren++
            }
            if (shouldCancel()) {
                if (isPaused()) {
                    log("paused ${f.name} at ${after / 1_000_000} MB (kept partial file for resume)")
                    return Result.PAUSED to 0L
                }
                synchronized(prefsLock) {
                    runCatching { resolver.delete(uri, null, null) }
                    prefs.edit().remove(key).apply()
                }
                log("cancelled ${f.name} at ${after / 1_000_000} MB (discarded partial file)")
                return Result.CANCELLED to 0L
            }
            if (barren >= MAX_BARREN || attempt >= MAX_RESUMES) {
                log("paused ${f.name} at ${after / 1_000_000} MB (will resume on next Download)")
                return Result.FAILED to 0L
            }
            attempt++
            val backoff = RESUME_BACKOFF_MS * barren.coerceAtLeast(1)
            // "dropped" vs "refused" matters when reading a log: a mid-stream cut is the camera pacing a
            // long read, whereas a refusal is it declining to start one. Both recover the same way.
            val what = if (outcome == HttpClient.Fetch.INTERRUPTED) "link dropped" else "camera refused"
            log("$what at ${after / 1_000_000} MB — resuming ${f.name} in $backoff ms (attempt ${attempt + 1})")
            var slept = 0L
            while (slept < backoff) {
                if (shouldCancel()) {
                    if (isPaused()) {
                        log("paused ${f.name} during retry backoff at ${after / 1_000_000} MB")
                        return Result.PAUSED to 0L
                    }
                    synchronized(prefsLock) {
                        runCatching { resolver.delete(uri, null, null) }
                        prefs.edit().remove(key).apply()
                    }
                    log("cancelled ${f.name} during retry backoff (discarded partial file)")
                    return Result.CANCELLED to 0L
                }
                val step = (backoff - slept).coerceAtMost(50L)
                runCatching { Thread.sleep(step) }
                slept += step
            }
        }
    }

    // ---- trimmed download (MediaExtractor → MediaMuxer stream copy) ----------

    private fun downloadTrimmed(
        f: CameraFile,
        trim: TrimRange,
        shouldCancel: () -> Boolean = { false },
        isPaused: () -> Boolean = { false },
        tick: (Long) -> Unit,
    ): Pair<Result, Long> {
        if (!trim.isValid) { log("bad trim range: ${f.name}"); return Result.FAILED to 0L }
        val resolver = context.contentResolver
        val name = trimmedName(f, trim)
        val trimKey = "dl_trim_${f.path}_${trim.startMs}_${trim.endMs}"
        // Clean up any orphaned pending trim row from a prior crashed process.
        synchronized(prefsLock) {
            prefs.getString(trimKey, null)?.let { old ->
                runCatching { resolver.delete(Uri.parse(old), null, null) }
                prefs.edit().remove(trimKey).apply()
            }
        }
        val uri = createPending(f, name) ?: run { log("insert failed: $name"); return Result.FAILED to 0L }
        synchronized(prefsLock) { prefs.edit().putString(trimKey, uri.toString()).apply() }
        fun cleanupPending() {
            synchronized(prefsLock) {
                runCatching { resolver.delete(uri, null, null) }
                prefs.edit().remove(trimKey).apply()
            }
        }
        val pfd = runCatching { resolver.openFileDescriptor(uri, "rw") }.getOrNull()
            ?: run { log("open failed: $name"); cleanupPending(); return Result.FAILED to 0L }

        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        try {
            extractor.setDataSource(http.url(f.urlPath()))
            muxer = MediaMuxer(pfd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val trackMap = HashMap<Int, Int>()
            var bufCap = 4 shl 20 // 4 MB floor — a 4K keyframe can be several MB
            for (t in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(t)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (!mime.startsWith("video/") && !mime.startsWith("audio/")) continue
                extractor.selectTrack(t)
                trackMap[t] = muxer.addTrack(fmt)
                if (fmt.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE))
                    bufCap = maxOf(bufCap, fmt.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE))
                if (mime.startsWith("video/") && fmt.containsKey(MediaFormat.KEY_ROTATION))
                    muxer.setOrientationHint(fmt.getInteger(MediaFormat.KEY_ROTATION))
            }
            if (trackMap.isEmpty()) { log("no A/V tracks: $name"); cleanupPending(); return Result.FAILED to 0L }

            val endUs = trim.endMs * 1000
            muxer.start()
            extractor.seekTo(trim.startMs * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val buf = ByteBuffer.allocate(bufCap)
            val info = MediaCodec.BufferInfo()
            var firstPts = -1L
            var written = 0L
            while (true) {
                if (shouldCancel()) {
                    log(if (isPaused()) "trim paused: ${f.name} (will restart on resume)" else "trim cancelled: ${f.name} (discarded partial file)")
                    cleanupPending()
                    return (if (isPaused()) Result.PAUSED else Result.CANCELLED) to 0L
                }
                val tIdx = extractor.sampleTrackIndex
                if (tIdx < 0) break
                val pts = extractor.sampleTime
                if (pts > endUs) break
                val outTrack = trackMap[tIdx]
                if (outTrack == null) { extractor.advance(); continue }
                val size = extractor.readSampleData(buf, 0)
                if (size < 0) break
                if (firstPts < 0) firstPts = pts
                info.offset = 0
                info.size = size
                info.presentationTimeUs = (pts - firstPts).coerceAtLeast(0)
                info.flags = if (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0)
                    MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                muxer.writeSampleData(outTrack, buf, info)
                written += size
                tick(written)
                extractor.advance()
            }
            if (written <= 0L) {
                log("trim produced 0 bytes for ${f.name} (${trim.startMs}-${trim.endMs}ms)")
                cleanupPending()
                return Result.FAILED to 0L
            }
            muxer.stop()
            val finalSize = runCatching { pfd.statSize }.getOrDefault(written).takeIf { it > 0L } ?: written
            if (!markComplete(uri)) {
                log("trim markComplete failed: $name")
                cleanupPending()
                return Result.FAILED to 0L
            }
            synchronized(prefsLock) { prefs.edit().remove(trimKey).apply() }
            log("trimmed ${f.name} → $name (${finalSize / 1_048_576} MB of ${trim.durationMs} ms)")
            return Result.SAVED to finalSize
        } catch (e: Exception) {
            log("trim FAILED ${f.name}: ${e.javaClass.simpleName} ${e.message}")
            cleanupPending()
            return Result.FAILED to 0L
        } finally {
            runCatching { muxer?.release() }
            runCatching { extractor.release() }
            runCatching { pfd.close() }
        }
    }

    // ---- MediaStore plumbing ------------------------------------------------

    // Collection + folder are keyed on isVideo/isImage (a DNG raw counts as an image, so it lands in
    // Pictures next to its JPEG); only the MIME is refined per extension so a raw or an audio-backup
    // sidecar is stored as what it actually is. downloadedUri mirrors the collection/folder choice.
    private fun collectionFor(f: CameraFile): Triple<Uri, String, String> = when {
        f.isVideo -> Triple(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, MEDIA_DIR, "video/mp4")
        f.isImage -> Triple(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, MEDIA_DIR,
            if (f.ext.uppercase() == "DNG") "image/x-adobe-dng" else "image/jpeg")
        else -> Triple(MediaStore.Downloads.EXTERNAL_CONTENT_URI, DOWNLOAD_DIR,
            if (f.ext.uppercase() == "WAV") "audio/x-wav" else "application/octet-stream")
    }

    private fun createPending(f: CameraFile, displayName: String): Uri? {
        val (collection, relPath, mime) = collectionFor(f)
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        return context.contentResolver.insert(collection, values)
    }

    private fun markComplete(uri: Uri): Boolean = runCatching {
        val rows = context.contentResolver.update(
            uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null
        )
        rows > 0
    }.getOrDefault(false)

    companion object {
        const val MEDIA_DIR = "DCIM/TesserSync"
        const val DOWNLOAD_DIR = "Download/TesserSync"

        /**
         * Total attempts allowed per whole-file job, productive or not — a runaway guard, not a budget.
         *
         * Deliberately generous, because [MAX_BARREN] is what actually ends a hopeless transfer and an
         * attempt costs under a second. Measured: a **1.14 GB file off a Nano's dock SD took six
         * attempts** — one genuine mid-stream cut plus four refusals around it. Eight would not have
         * covered a file twice that size.
         */
        private const val MAX_RESUMES = 20

        /**
         * Consecutive zero-byte attempts before the transfer is called stalled. This is the real limit:
         * progress resets it, so only a transfer that has genuinely stopped moving trips it.
         *
         * Must be well above 1. The camera routinely refuses two or three reconnects in a row before
         * serving again — with a limit of 1, a file 66 % downloaded was abandoned outright, and the user
         * tapping Download again completed it.
         */
        private const val MAX_BARREN = 5

        /** Pause before a resume, multiplied by the barren-attempt count (0.75 s, 1.5 s, 2.25 s, …). */
        private const val RESUME_BACKOFF_MS = 750L

        /**
         * True if [file] is already fully saved **in its Osmosis folder**. Matched by display name,
         * relative path and **completed** state (`IS_PENDING=0`) — NOT by exact byte size. A completed
         * row is only ever written after a full transfer, so name + folder is sufficient proof. (An
         * exact-size match false-negatived files whose manifest size disagreed slightly with the stored
         * bytes, re-saving them as duplicates every run.)
         *
         * The relative-path clause matters: this used to match on name alone, across the whole
         * MediaStore, on the assumption that a capture name is globally unique. A camera name
         * (`DJI_20260329115359_0211_D.MP4`) very nearly is — but a **drone**'s DCF name is just
         * `DJI_0554.JPG`, one of the most common filenames there is, so any unrelated DJI photo already
         * on the device made us declare the file downloaded and gray out the button for something never
         * saved. Scoping the query to the folder we write to costs nothing and can't be wrong.
         */
        fun isDownloaded(context: Context, file: CameraFile): Boolean = downloadedUri(context, file) != null

        /**
         * The saved copy's `content://` Uri, or null if it isn't in the gallery yet.
         *
         * The match [isDownloaded] documents — completed row, matched on name **and** our own relative
         * path — but keeping the row id instead of discarding it, so the file can be handed to another
         * app (share / edit). A MediaStore Uri is directly grantable, which a raw path would not be.
         */
        fun downloadedUri(context: Context, file: CameraFile): Uri? {
            val collection = when {
                file.isVideo -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                file.isImage -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                else -> MediaStore.Downloads.EXTERNAL_CONTENT_URI
            }
            // Must agree with createPending's RELATIVE_PATH, or nothing we save is ever found again.
            val relPath = when {
                file.isVideo || file.isImage -> MEDIA_DIR
                else -> DOWNLOAD_DIR
            }
            val proj = arrayOf(MediaStore.MediaColumns._ID)
            val sel = "${MediaStore.MediaColumns.DISPLAY_NAME}=? AND ${MediaStore.MediaColumns.IS_PENDING}=0" +
                " AND ${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
            return runCatching {
                context.contentResolver
                    .query(collection, proj, sel, arrayOf(file.name, "$relPath%"), null)
                    ?.use { c ->
                        if (c.moveToFirst()) ContentUris.withAppendedId(collection, c.getLong(0)) else null
                    }
            }.getOrNull()
        }

        /** Bulk MediaStore lookup: returns all completed display names saved in our folders in 3 queries
         *  total (instead of 1 IPC query per file). */
        fun downloadedNamesSet(context: Context): Triple<Set<String>, Set<String>, Set<String>> {
            fun queryFolder(collection: Uri, relPath: String): Set<String> {
                val out = HashSet<String>()
                val proj = arrayOf(MediaStore.MediaColumns.DISPLAY_NAME)
                val sel = "${MediaStore.MediaColumns.IS_PENDING}=0 AND ${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
                runCatching {
                    context.contentResolver.query(collection, proj, sel, arrayOf("$relPath%"), null)?.use { c ->
                        val col = c.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                        while (c.moveToNext()) if (col >= 0) c.getString(col)?.let { out.add(it) }
                    }
                }
                return out
            }
            val videos = queryFolder(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, MEDIA_DIR)
            val images = queryFolder(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, MEDIA_DIR)
            val downloads = queryFolder(MediaStore.Downloads.EXTERNAL_CONTENT_URI, DOWNLOAD_DIR)
            return Triple(videos, images, downloads)
        }

        /** Shared lock preventing background partial-file discard from racing with a fresh download. */
        private val prefsLock = Any()

        /** Deletes any saved partial MediaStore entries & resume keys when cancelling from a paused state. */
        fun discardPartialFiles(context: Context, paths: Collection<String>) {
            synchronized(prefsLock) {
                val prefs = context.getSharedPreferences("osmosis_dl", Context.MODE_PRIVATE)
                val resolver = context.contentResolver
                val editor = prefs.edit()
                for (path in paths) {
                    val key = "dl_$path"
                    val uriStr = prefs.getString(key, null) ?: continue
                    runCatching { resolver.delete(Uri.parse(uriStr), null, null) }
                    editor.remove(key)
                }
                editor.apply()
            }
        }

        /** MIME for a saved copy, matching what the download wrote (see [collectionFor]). */
        fun mimeOf(file: CameraFile): String = when {
            file.isVideo -> "video/mp4"
            file.isImage -> if (file.ext.uppercase() == "DNG") "image/x-adobe-dng" else "image/jpeg"
            file.ext.uppercase() == "WAV" -> "audio/x-wav"
            else -> "application/octet-stream"
        }
    }

    /** See [isDownloaded]: a completed row with our unique capture-name = already saved (no size match). */
    private fun isAlreadyDownloaded(f: CameraFile): Boolean = isDownloaded(context, f)
}
