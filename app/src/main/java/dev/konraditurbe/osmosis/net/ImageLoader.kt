package dev.konraditurbe.osmosis.net

import android.animation.ValueAnimator
import android.content.Context
import android.view.View
import android.widget.ImageView
import coil.Coil
import coil.ImageLoader as CoilImageLoader
import coil.decode.DataSource
import coil.decode.ImageSource
import coil.disk.DiskCache
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.fetch.SourceResult
import coil.key.Keyer
import coil.memory.MemoryCache
import coil.request.ImageRequest
import coil.request.Options
import coil.util.CoilUtils
import dev.konraditurbe.osmosis.core.CameraFile
import dev.konraditurbe.osmosis.core.EmbeddedJpeg
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okio.Buffer

/**
 * Thumbnail loader backed by **Coil** with a custom [Fetcher] that delegates to our [HttpClient].
 *
 * Delegating through [HttpClient] preserves Android's `bindProcessToNetwork` routing to the
 * camera AP (`192.168.2.1`), the `.scr` → `.thm` fallback, and DCF [CameraFile.EXIF_THUMB] header
 * range-fetches — while Coil adds automatic downsampling, bitmap pooling, memory + disk caching,
 * request cancellation on RecyclerView scroll/recycle, and smooth crossfade transitions.
 *
 * Network fetches over the camera Wi-Fi are strictly capped at 2 concurrent requests so tiles
 * stream in smoothly without saturating the AP. Disk-cache hits bypass the cap and stay instant.
 */
class ImageLoader(private val http: HttpClient, private val log: (String) -> Unit) {
    private val loggedFailurePaths = java.util.Collections.synchronizedSet(HashSet<String>())

    /** Optional progress callback invoked on the main thread: (pending, completed, total). */
    var onLoadProgress: ((pending: Int, completed: Int, total: Int) -> Unit)? = null
    private var inFlight = 0
    private var batchDone = 0
    private var batchTotal = 0

    fun load(thumbUrlPath: String, view: ImageView, skeletonView: View? = null) {
        val ctx = view.context.applicationContext
        stopSkeleton(skeletonView)
        if (thumbUrlPath.isEmpty()) {
            CoilUtils.dispose(view)
            view.setImageDrawable(null)
            return
        }
        val req = ImageRequest.Builder(ctx)
            .data(CameraThumbRequest(http, thumbUrlPath, ::logDecodeFailure, log))
            .memoryCacheKey(thumbUrlPath)
            .diskCacheKey(thumbUrlPath)
            .placeholder(dev.konraditurbe.osmosis.R.color.osmo_surface_dim)
            .error(dev.konraditurbe.osmosis.R.color.osmo_surface_dim)
            .bitmapConfig(android.graphics.Bitmap.Config.RGB_565)
            .crossfade(120)
            .listener(
                onStart = {
                    if (inFlight == 0) {
                        batchDone = 0
                        batchTotal = 0
                    }
                    inFlight++
                    batchTotal++
                    onLoadProgress?.invoke(inFlight, batchDone, batchTotal)
                    startSkeleton(skeletonView)
                },
                onSuccess = { _, _ ->
                    inFlight = (inFlight - 1).coerceAtLeast(0)
                    batchDone++
                    onLoadProgress?.invoke(inFlight, batchDone, batchTotal)
                    stopSkeleton(skeletonView)
                },
                onError = { _, _ ->
                    inFlight = (inFlight - 1).coerceAtLeast(0)
                    batchDone++
                    onLoadProgress?.invoke(inFlight, batchDone, batchTotal)
                    stopSkeleton(skeletonView)
                },
                onCancel = {
                    inFlight = (inFlight - 1).coerceAtLeast(0)
                    batchTotal = (batchTotal - 1).coerceAtLeast(batchDone)
                    onLoadProgress?.invoke(inFlight, batchDone, batchTotal)
                    stopSkeleton(skeletonView)
                },
            )
            .target(view)
            .build()
        ensureCoil(ctx).enqueue(req)
    }

    private fun startSkeleton(v: View?) {
        if (v == null) return
        v.visibility = View.VISIBLE
        val existing = v.getTag(TAG_SKELETON_ANIM) as? ValueAnimator
        if (existing?.isRunning == true) return
        val anim = existing ?: ValueAnimator.ofFloat(0.42f, 0.90f).apply {
            duration = 720L
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener { a -> v.alpha = a.animatedValue as Float }
        }
        v.setTag(TAG_SKELETON_ANIM, anim)
        anim.start()
    }

    private fun stopSkeleton(v: View?) {
        if (v == null) return
        (v.getTag(TAG_SKELETON_ANIM) as? ValueAnimator)?.cancel()
        v.alpha = 1f
        v.visibility = View.GONE
    }

    /** Coil automatically cancels requests when targets are recycled/detached; keep this safe no-op. */
    fun shutdown() {
        inFlight = 0
        batchDone = 0
        batchTotal = 0
        onLoadProgress = null
    }

    private fun logDecodeFailure(path: String, msg: String) {
        if (loggedFailurePaths.size < 5 && loggedFailurePaths.add(path)) {
            log(msg)
        }
    }

    private data class CameraThumbRequest(
        val http: HttpClient,
        val thumbUrlPath: String,
        val onFailure: (String, String) -> Unit,
        val onLog: (String) -> Unit,
    )

    private class CameraThumbKeyer : Keyer<CameraThumbRequest> {
        override fun key(data: CameraThumbRequest, options: Options): String = data.thumbUrlPath
    }

    private class CameraThumbFetcher(
        private val data: CameraThumbRequest,
        private val options: Options,
        private val diskCache: DiskCache?,
    ) : Fetcher {
        @OptIn(coil.annotation.ExperimentalCoilApi::class)
        override suspend fun fetch(): FetchResult? {
            val path = data.thumbUrlPath
            // 1. Check Coil's disk cache first so re-scrolling or reopening skips the slow camera Wi-Fi.
            // Stream directly from the snapshot file instead of allocating a full ByteArray in heap.
            diskCache?.openSnapshot(path)?.let { snapshot ->
                val size = runCatching { snapshot.data.toFile().length() }.getOrDefault(0L)
                if (size > 0L) {
                    return SourceResult(
                        source = ImageSource(
                            file = snapshot.data,
                            fileSystem = diskCache.fileSystem,
                            diskCacheKey = path,
                            closeable = snapshot,
                        ),
                        mimeType = "image/jpeg",
                        dataSource = DataSource.DISK,
                    )
                }
                snapshot.close()
            }

            // 2. Skip network thumbnail fetches while a foreground download batch owns the AP.
            if (DownloadBridge.running) return null

            // 3. Fetch over our process-bound HttpClient, strictly capped at 2 concurrent requests.
            val bytes: ByteArray = networkSemaphore.withPermit {
                if (DownloadBridge.running) return@withPermit null
                val active = activeNetworkCount.incrementAndGet()
                val t0 = System.nanoTime()
                var b: ByteArray? = null
                try {
                    val exif = CameraFile.EXIF_THUMB
                    b = if (path.startsWith(exif)) {
                        data.http.getRange(
                            path.removePrefix(exif),
                            0,
                            (EmbeddedJpeg.HEAD_BYTES - 1).toLong(),
                        )?.let { EmbeddedJpeg.fromHeader(it) }
                    } else {
                        data.http.getBytes(path)
                    }
                    if (b == null && path.endsWith(".scr")) {
                        b = data.http.getBytes(path.removeSuffix(".scr") + ".thm")
                    }
                    b
                } finally {
                    val ms = (System.nanoTime() - t0) / 1_000_000
                    activeNetworkCount.decrementAndGet()
                    val tag = b?.let { "${it.size}B" } ?: "MISS"
                    data.onLog("thumb $tag ${ms}ms (active=$active/2) path=$path")
                }
            } ?: return null
            if (bytes.isEmpty()) return null

            val looksLikeImage = bytes.size >= 4 && (
                (bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()) || // JPEG
                    (bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte()) // PNG
                )
            if (!looksLikeImage) {
                val head = bytes.take(16).joinToString("") { "%02x".format(it) }
                data.onFailure(path, "thumb: ${bytes.size}B did not decode; head=$head (path=$path)")
                return null
            }
            // Persist valid thumbnails to Coil's disk cache.
            runCatching {
                diskCache?.openEditor(path)?.let { editor ->
                    try {
                        editor.data.toFile().writeBytes(bytes)
                        editor.commit()
                    } catch (_: Throwable) {
                        editor.abort()
                    }
                }
            }

            val buf = Buffer().write(bytes)
            return SourceResult(
                source = ImageSource(buf, options.context),
                mimeType = "image/jpeg",
                dataSource = DataSource.NETWORK,
            )
        }

        class Factory : Fetcher.Factory<CameraThumbRequest> {
            override fun create(
                data: CameraThumbRequest,
                options: Options,
                imageLoader: CoilImageLoader,
            ): Fetcher = CameraThumbFetcher(data, options, imageLoader.diskCache)
        }
    }

    companion object {
        private val TAG_SKELETON_ANIM = dev.konraditurbe.osmosis.R.id.thumbSkeleton
        /** Strictly cap live camera Wi-Fi thumbnail HTTP requests to 2 at a time. */
        private val networkSemaphore = Semaphore(2)
        private val activeNetworkCount = java.util.concurrent.atomic.AtomicInteger(0)
        @Volatile private var coilInstance: CoilImageLoader? = null

        /** Release in-memory thumbnails only under genuine critical memory pressure. */
        fun trimMemory(level: Int) {
            val coil = coilInstance ?: return
            @Suppress("DEPRECATION")
            val critical = level == android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
                level >= android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE
            if (critical) {
                coil.memoryCache?.clear()
            }
        }

        /** Safely clears both Coil memory and disk caches without corrupting an open DiskLruCache journal. */
        @OptIn(coil.annotation.ExperimentalCoilApi::class)
        fun clearCaches(context: Context) {
            val coil = ensureCoil(context)
            coil.memoryCache?.clear()
            coil.diskCache?.clear()
        }

        /** App-wide Coil singleton so memory and disk caches are shared across gallery & preview. */
        fun ensureCoil(context: Context): CoilImageLoader {
            coilInstance?.let { return it }
            return synchronized(this) {
                coilInstance ?: CoilImageLoader.Builder(context.applicationContext)
                    .components {
                        add(CameraThumbKeyer())
                        add(CameraThumbFetcher.Factory())
                    }
                    .memoryCache {
                        MemoryCache.Builder(context.applicationContext)
                            .maxSizePercent(0.15)
                            .build()
                    }
                    .bitmapConfig(android.graphics.Bitmap.Config.RGB_565)
                    .diskCache {
                        DiskCache.Builder()
                            .directory(context.applicationContext.cacheDir.resolve("thumb_cache"))
                            .maxSizeBytes(64L * 1024 * 1024)
                            .build()
                    }
                    .respectCacheHeaders(false)
                    .crossfade(true)
                    .build()
                    .also {
                        coilInstance = it
                        Coil.setImageLoader(it)
                    }
            }
        }
    }
}
