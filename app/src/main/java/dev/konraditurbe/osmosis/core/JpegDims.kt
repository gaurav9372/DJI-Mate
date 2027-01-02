package dev.konraditurbe.osmosis.core

import kotlin.math.abs

/**
 * Lightweight, zero-dependency parser for JPEG pixel dimensions (SOF marker)
 * and human-friendly aspect ratio labels (`16:9`, `4:3`, `3:2`, `1:1`, etc.).
 */
object JpegDims {

    /**
     * Reads the top-level image width×height from the opening bytes of a JPEG file.
     * Skips APP* metadata segments (including EXIF thumbnails) safely by jumping segment lengths.
     * Returns `"WxH"` (e.g. `"4000x3000"`) or null if no SOF marker is found in [bytes].
     */
    fun parseDimensions(bytes: ByteArray): String? {
        if (bytes.size < 4) return null
        if ((bytes[0].toInt() and 0xFF) != 0xFF || (bytes[1].toInt() and 0xFF) != 0xD8) return null
        var i = 2
        while (i + 3 < bytes.size) {
            if ((bytes[i].toInt() and 0xFF) != 0xFF) {
                i++
                continue
            }
            while (i < bytes.size && (bytes[i].toInt() and 0xFF) == 0xFF) i++
            if (i >= bytes.size) return null
            val marker = bytes[i].toInt() and 0xFF
            i++
            if (marker == 0xD9 || marker == 0xDA) return null // EOI / SOS before SOF
            if (marker == 0x01 || marker in 0xD0..0xD7) continue // standalone markers
            if (i + 2 > bytes.size) return null
            val segLen = ((bytes[i].toInt() and 0xFF) shl 8) or (bytes[i + 1].toInt() and 0xFF)
            if (segLen < 2) return null
            val isSof = marker in 0xC0..0xC3 || marker in 0xC5..0xC7 ||
                marker in 0xC9..0xCB || marker in 0xCD..0xCF
            if (isSof) {
                if (i + 7 > bytes.size) return null
                val h = ((bytes[i + 3].toInt() and 0xFF) shl 8) or (bytes[i + 4].toInt() and 0xFF)
                val w = ((bytes[i + 5].toInt() and 0xFF) shl 8) or (bytes[i + 6].toInt() and 0xFF)
                if (w in 1..65535 && h in 1..65535) return "${w}x${h}"
                return null
            }
            i += segLen
        }
        return null
    }

    /** Formats `"4000x3000"` as `"4000×3000"`. */
    fun formatWxH(resolution: String?): String? {
        val parts = resolution?.trim()?.split('x') ?: return null
        if (parts.size != 2) return null
        val w = parts[0].toIntOrNull() ?: return null
        val h = parts[1].toIntOrNull() ?: return null
        if (w <= 0 || h <= 0) return null
        return "$w×$h"
    }

    /** Maps `"8000x4512"` or `"8000×4512"` → `"Landscape"`, `"1512x2688"` → `"Portrait"`, `"3072x3072"` → `"Square"`. */
    fun orientationLabel(resolution: String?): String? {
        val parts = resolution?.trim()?.split('x', '×') ?: return null
        if (parts.size != 2) return null
        val w = parts[0].toIntOrNull() ?: return null
        val h = parts[1].toIntOrNull() ?: return null
        if (w <= 0 || h <= 0) return null
        return when {
            w > h -> "Landscape"
            h > w -> "Portrait"
            else -> "Square"
        }
    }

    private val COMMON_RATIOS = listOf(
        "1:1" to 1.0,
        "4:3" to 4.0 / 3.0,
        "3:4" to 3.0 / 4.0,
        "3:2" to 3.0 / 2.0,
        "2:3" to 2.0 / 3.0,
        "16:9" to 16.0 / 9.0,
        "9:16" to 9.0 / 16.0,
        "21:9" to 21.0 / 9.0,
        "2:1" to 2.0,
        "1:2" to 0.5,
    )

    /** Maps `"4000x3000"` → `"4:3"`, `"3840x2160"` → `"16:9"`, etc. */
    fun aspectRatioLabel(resolution: String?): String? {
        val parts = resolution?.trim()?.split('x') ?: return null
        if (parts.size != 2) return null
        val w = parts[0].toIntOrNull() ?: return null
        val h = parts[1].toIntOrNull() ?: return null
        if (w <= 0 || h <= 0) return null
        val r = w.toDouble() / h.toDouble()
        val best = COMMON_RATIOS.minByOrNull { abs(it.second - r) }
        if (best != null && abs(best.second - r) / best.second <= 0.03) return best.first
        val g = gcd(w, h)
        val rw = w / g
        val rh = h / g
        return if (rw <= 25 && rh <= 25) "$rw:$rh" else null
    }

    private fun gcd(a: Int, b: Int): Int {
        var x = abs(a)
        var y = abs(b)
        while (y != 0) {
            val t = x % y
            x = y
            y = t
        }
        return if (x == 0) 1 else x
    }
}
