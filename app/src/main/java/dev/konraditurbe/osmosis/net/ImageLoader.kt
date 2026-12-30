package dev.konraditurbe.osmosis.net

import android.content.Context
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
import okio.Buffer

/**
 * Thumbnail loader backed by **Coil** with a custom [Fetcher] that delegates to our [HttpClient].
 *
 * Delegating through [HttpClient] preserves Android's `bindProcessToNetwork` routing to the
 * camera AP (`192.168.2.1`), the `.scr` → `.thm` fallback, and DCF [CameraFile.EXIF_THUMB] header
 * range-fetches — while Coil adds automatic downsampling, bitmap pooling, memory + disk caching,
 * request cancellation on RecyclerView scroll/recycle, and smooth crossfade transitions.
 */
class ImageLoader(private val http: HttpClient, private val log: (String) -> Unit) {
    private val loggedFailurePaths = java.util.Collections.synchronizedSet(HashSet<String>())

    fun load(thumbUrlPath: String, view: ImageView) {
        val ctx = view.context.applicationContext
        if (thumbUrlPath.isEmpty()) {
            CoilUtils.dispose(view)
            view.setImageDrawable(null)
            return
        }
        val req = ImageRequest.Builder(ctx)
            .data(CameraThumbRequest(http, thumbUrlPath, ::logDecodeFailure))
            .memoryCacheKey(thumbUrlPath)
            .diskCacheKey(thumbUrlPath)
            .placeholder(dev.konraditurbe.osmosis.R.color.osmo_surface_dim)
            .error(dev.konraditurbe.osmosis.R.color.osmo_surface_dim)
            .bitmapConfig(android.graphics.Bitmap.Config.RGB_565)
            .crossfade(120)
            .target(view)
            .build()
        ensureCoil(ctx).enqueue(req)
    }

    /** Coil automatically cancels requests when targets are recycled/detached; keep this safe no-op. */
    fun shutdown() = Unit

    private fun logDecodeFailure(path: String, msg: String) {
        if (loggedFailurePaths.size < 5 && loggedFailurePaths.add(path)) {
            log(msg)
        }
    }

    private data class CameraThumbRequest(
        val http: HttpClient,
        val thumbUrlPath: String,
        val onFailure: (String, String) -> Unit,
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

            // 3. Fetch over our process-bound HttpClient.
            val exif = CameraFile.EXIF_THUMB
            var bytes = if (path.startsWith(exif)) {
                data.http.getRange(
                    path.removePrefix(exif),
                    0,
                    (EmbeddedJpeg.HEAD_BYTES - 1).toLong(),
                )?.let { EmbeddedJpeg.fromHeader(it) }
            } else {
                data.http.getBytes(path)
            }
            if (bytes == null && path.endsWith(".scr")) {
                bytes = data.http.getBytes(path.removeSuffix(".scr") + ".thm")
            }
            if (bytes == null || bytes.isEmpty()) return null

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
