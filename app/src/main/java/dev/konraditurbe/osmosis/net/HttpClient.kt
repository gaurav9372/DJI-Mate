package dev.konraditurbe.osmosis.net

import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL

/** Thin client for the camera's lighttpd /v2 file API. Process must be bound to the camera net. */
class HttpClient(
    private val ip: String = "192.168.2.1",
    private val log: (String) -> Unit = {},
) {
    @Volatile private var activeConnection: HttpURLConnection? = null

    /** Immediately disconnects any in-flight download connection so blocked reads unblock right away. */
    fun cancelActiveDownload() {
        val c = activeConnection ?: return
        activeConnection = null
        Thread { runCatching { c.disconnect() } }.start()
    }

    /** Absolute URL for a camera path, e.g. for MediaExtractor/MediaPlayer data sources. */
    fun url(path: String): String = "http://$ip$path"

    private fun open(path: String, method: String, rangeStart: Long = -1): HttpURLConnection =
        (URL("http://$ip$path").openConnection() as HttpURLConnection).apply {
            connectTimeout = 5000
            readTimeout = 20000
            requestMethod = method
            setRequestProperty("Accept", "*/*")
            if (rangeStart > 0) setRequestProperty("Range", "bytes=$rangeStart-")
        }

    /**
     * HTTP status code for a HEAD, or -1 on error.
     *
     * Note that on a drone **-1 is the normal answer for a file that isn't there**: that firmware
     * reports a missing file by closing the connection rather than sending a 404, so the request throws
     * instead of returning a status. Callers must not read -1 as "network problem".
     */
    fun headCode(path: String): Int {
        val c = open(path, "HEAD")
        return try {
            c.responseCode
        } catch (e: Exception) {
            log("HEAD $path ERR ${e.javaClass.simpleName}: ${e.message}"); -1
        } finally {
            c.disconnect()
        }
    }

    /** Content-Length of a file, or -1 if missing/not found. */
    fun head(path: String): Long {
        val c = open(path, "HEAD")
        return try {
            if (c.responseCode in 200..299) c.getHeaderField("Content-Length")?.toLongOrNull() ?: -1
            else -1
        } catch (_: Exception) {
            -1
        } finally {
            c.disconnect()
        }
    }

    /** Fetch an inclusive byte range from start to end. Null on error. */
    fun getRange(path: String, start: Long, end: Long): ByteArray? {
        val c = (URL("http://$ip$path").openConnection() as HttpURLConnection).apply {
            connectTimeout = 5000
            readTimeout = 20000
            requestMethod = "GET"
            setRequestProperty("Range", "bytes=$start-$end")
        }
        return try {
            if (c.responseCode in 200..299) c.inputStream.use { it.readBytes() } else null
        } catch (_: Exception) {
            null
        } finally {
            c.disconnect()
        }
    }

    /**
     * Reads up to [maxBytes] from the beginning of [path] (used for JPEG SOF header parsing).
     * Tries a ranged GET first; if the camera rejects or fails Range=0-..., falls back to a normal
     * GET and closes the stream immediately after [maxBytes] bytes.
     */
    fun getHeadBytes(path: String, maxBytes: Int = 524_288): ByteArray? {
        fun readUpTo(useRange: Boolean): ByteArray? {
            val c = (URL("http://$ip$path").openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 10000
                requestMethod = "GET"
                setRequestProperty("Connection", "close")
                if (useRange) setRequestProperty("Range", "bytes=0-${maxBytes - 1}")
            }
            return try {
                val code = c.responseCode
                if (code !in 200..299) {
                    log("getHeadBytes($path, range=$useRange) -> HTTP $code")
                    return null
                }
                val out = java.io.ByteArrayOutputStream(minOf(maxBytes, 65536))
                val buf = ByteArray(16384)
                c.inputStream.use { ins ->
                    while (out.size() < maxBytes) {
                        val want = minOf(buf.size, maxBytes - out.size())
                        val n = ins.read(buf, 0, want)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                    }
                }
                out.toByteArray()
            } catch (e: Exception) {
                log("getHeadBytes($path, range=$useRange) failed: ${e.message}")
                null
            } finally {
                c.disconnect()
            }
        }
        return readUpTo(true) ?: readUpTo(false)
    }

    /** Fetch a whole (small) file, e.g. a thumbnail. Null on error. */
    fun getBytes(path: String): ByteArray? {
        val c = open(path, "GET")
        return try {
            val code = c.responseCode
            if (code !in 200..299) null else c.inputStream.use { it.readBytes() }
        } catch (_: Exception) {
            null
        } finally {
            c.disconnect()
        }
    }

    /** Outcome of a streamed download — see [download]. */
    enum class Fetch {
        /** The server sent the whole (remaining) body and closed cleanly. */
        DONE,
        /** The transfer started but ended early. Whatever arrived is valid; resume from the new length. */
        INTERRUPTED,
        /** A ranged request was answered `200` (whole file) instead of `206`. The body starts at byte 0,
         *  so appending it at the resume offset would corrupt the file — restart from zero instead. */
        RANGE_IGNORED,
        /** No usable response at all (bad status, connect failure). Nothing was written. */
        FAILED,
        /** Caller requested cancellation before the transfer completed. */
        CANCELLED,
    }

    /**
     * Stream a file to [out], starting at [rangeStart] (0 = whole file). [onProgress] gets the
     * running total-bytes-written.
     *
     * `Connection: close` is deliberate: a long transfer the camera cuts leaves a socket that must not
     * be reused, and Android's connection pool will otherwise hand the same dead socket to the very next
     * request — which then fails instantly with "unexpected end of stream" having moved no bytes.
     */
    fun download(
        path: String,
        out: OutputStream,
        rangeStart: Long,
        shouldCancel: () -> Boolean = { false },
        onProgress: (Long) -> Unit,
    ): Fetch {
        if (shouldCancel()) return Fetch.CANCELLED
        val c = open(path, "GET", rangeStart).apply { setRequestProperty("Connection", "close") }
        activeConnection = c
        return try {
            val code = c.responseCode
            if (shouldCancel()) return Fetch.CANCELLED
            if (code !in 200..299) {
                log("download $path -> HTTP $code")
                return Fetch.FAILED
            }
            // A range was asked for and the server answered with the whole file. Writing this body at
            // the resume offset would splice the file's opening bytes into its middle, producing a
            // plausible-sized but corrupt video — so report it and let the caller start over.
            if (rangeStart > 0 && code != 206) {
                log("download $path -> HTTP $code for a ranged request (Range ignored) — restarting at 0")
                return Fetch.RANGE_IGNORED
            }
            val buf = ByteArray(65536)
            var total = rangeStart.coerceAtLeast(0)
            c.inputStream.use { ins ->
                while (true) {
                    if (shouldCancel()) {
                        log("download $path cancelled at $total bytes")
                        return Fetch.CANCELLED
                    }
                    val n = ins.read(buf)
                    if (n < 0) break
                    if (shouldCancel()) {
                        log("download $path cancelled at $total bytes")
                        return Fetch.CANCELLED
                    }
                    out.write(buf, 0, n)
                    total += n
                    onProgress(total)
                }
            }
            if (shouldCancel()) return Fetch.CANCELLED
            out.flush()
            Fetch.DONE
        } catch (e: Exception) {
            if (shouldCancel()) {
                log("download $path cancelled (${e.javaClass.simpleName})")
                return Fetch.CANCELLED
            }
            runCatching { out.flush() }   // keep whatever arrived, so the resume starts from it
            log("download $path ERR ${e.javaClass.simpleName}: ${e.message}")
            Fetch.INTERRUPTED
        } finally {
            if (activeConnection === c) activeConnection = null
            runCatching { c.disconnect() }
        }
    }
}
