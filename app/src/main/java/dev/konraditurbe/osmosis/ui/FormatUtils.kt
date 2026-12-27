package dev.konraditurbe.osmosis.ui

import android.content.Context
import dev.konraditurbe.osmosis.R

/** Shared display formatting helpers for byte sizes and transfer ETAs. */
object FormatUtils {
    fun fmtBytes(ctx: Context, b: Long): String = when {
        b >= 1_000_000_000 -> ctx.getString(R.string.fmt_bytes_gb, b / 1e9)
        b >= 1_000_000 -> ctx.getString(R.string.fmt_bytes_mb, b / 1e6)
        b >= 1_000 -> ctx.getString(R.string.fmt_bytes_kb, b / 1e3)
        else -> ctx.getString(R.string.fmt_bytes_b, b)
    }

    fun fmtEta(sec: Long): String = when {
        sec < 60 -> "${sec}s"
        sec < 3600 -> "${sec / 60}m ${sec % 60}s".replace(" 0s", "")
        else -> "${sec / 3600}h ${(sec % 3600) / 60}m"
    }
}
