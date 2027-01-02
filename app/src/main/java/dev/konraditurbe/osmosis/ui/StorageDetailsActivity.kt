package dev.konraditurbe.osmosis.ui

import android.os.Bundle
import android.view.View
import android.widget.ImageButton
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.progressindicator.LinearProgressIndicator
import dev.konraditurbe.osmosis.R
import java.util.Locale

class StorageDetailsActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_storage_details)

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }

        val intTotalMb = intent.getLongExtra(EXTRA_INT_TOTAL_MB, 0L)
        val intUsedMb = intent.getLongExtra(EXTRA_INT_USED_MB, 0L)
        val intFreeMb = intent.getLongExtra(EXTRA_INT_FREE_MB, 0L)
        val intVideos = intent.getStringExtra(EXTRA_INT_VIDEOS) ?: "0 (0 MB)"
        val intPhotos = intent.getStringExtra(EXTRA_INT_PHOTOS) ?: "0 (0 MB)"
        val intFavs = intent.getStringExtra(EXTRA_INT_FAVS) ?: "0 (0 MB)"
        val intSynced = intent.getStringExtra(EXTRA_INT_SYNCED) ?: "0 / 0 (0%)"
        val intOther = intent.getStringExtra(EXTRA_INT_OTHER).orEmpty()

        val sdTotalMb = intent.getLongExtra(EXTRA_SD_TOTAL_MB, 0L)
        val sdUsedMb = intent.getLongExtra(EXTRA_SD_USED_MB, 0L)
        val sdFreeMb = intent.getLongExtra(EXTRA_SD_FREE_MB, 0L)
        val sdVideos = intent.getStringExtra(EXTRA_SD_VIDEOS) ?: "0 (0 MB)"
        val sdPhotos = intent.getStringExtra(EXTRA_SD_PHOTOS) ?: "0 (0 MB)"
        val sdFavs = intent.getStringExtra(EXTRA_SD_FAVS) ?: "0 (0 MB)"
        val sdSynced = intent.getStringExtra(EXTRA_SD_SYNCED) ?: "0 / 0 (0%)"
        val sdOther = intent.getStringExtra(EXTRA_SD_OTHER).orEmpty()

        val combTotalMb = intTotalMb + sdTotalMb
        val combUsedMb = intUsedMb + sdUsedMb
        val combFreeMb = intFreeMb + sdFreeMb
        val combVideos = intent.getStringExtra(EXTRA_COMB_VIDEOS) ?: intVideos
        val combPhotos = intent.getStringExtra(EXTRA_COMB_PHOTOS) ?: intPhotos
        val combFavs = intent.getStringExtra(EXTRA_COMB_FAVS) ?: intFavs
        val combSynced = intent.getStringExtra(EXTRA_COMB_SYNCED) ?: intSynced
        val combOther = intent.getStringExtra(EXTRA_COMB_OTHER).orEmpty()

        bindBar(
            findViewById(R.id.combPct),
            findViewById(R.id.combBar),
            findViewById(R.id.combFree),
            findViewById(R.id.combUsed),
            combTotalMb, combUsedMb, combFreeMb,
        )
        bindGrid(findViewById(R.id.combGrid), combVideos, combPhotos, combFavs, combSynced, combOther)

        bindBar(
            findViewById(R.id.intPct),
            findViewById(R.id.intBar),
            findViewById(R.id.intFree),
            findViewById(R.id.intUsed),
            intTotalMb, intUsedMb, intFreeMb,
        )
        bindGrid(findViewById(R.id.intGrid), intVideos, intPhotos, intFavs, intSynced, intOther)

        bindBar(
            findViewById(R.id.sdPct),
            findViewById(R.id.sdBar),
            findViewById(R.id.sdFree),
            findViewById(R.id.sdUsed),
            sdTotalMb, sdUsedMb, sdFreeMb,
        )
        bindGrid(findViewById(R.id.sdGrid), sdVideos, sdPhotos, sdFavs, sdSynced, sdOther)
    }

    private fun bindBar(
        pctView: TextView,
        bar: LinearProgressIndicator,
        freeView: TextView,
        usedView: TextView,
        totalMb: Long,
        usedMb: Long,
        freeMb: Long,
    ) {
        val pct = if (totalMb > 0L) ((usedMb * 100L) / totalMb).toInt().coerceIn(0, 100) else 0
        val color = ContextCompat.getColor(
            this,
            when {
                pct >= 90 -> R.color.osmo_danger
                pct >= 78 -> R.color.osmo_warn
                else -> R.color.osmo_green
            },
        )
        pctView.text = if (totalMb > 0L) "$pct%" else "—"
        pctView.setTextColor(if (totalMb > 0L && pct >= 78) color else ContextCompat.getColor(this, R.color.osmo_ink))
        bar.progress = pct
        bar.setIndicatorColor(color)
        freeView.text = if (totalMb > 0L) "%.2f GB Free".format(Locale.US, freeMb / 1024.0) else ""
        usedView.text = if (totalMb > 0L) "%.2f GB of %.2f GB used".format(Locale.US, usedMb / 1024.0, totalMb / 1024.0) else ""
    }

    private fun bindGrid(root: View, videos: String, photos: String, favs: String, synced: String, other: String) {
        root.findViewById<TextView>(R.id.kvVideos).text = videos
        root.findViewById<TextView>(R.id.kvPhotos).text = photos
        root.findViewById<TextView>(R.id.kvFavs).text = favs
        root.findViewById<TextView>(R.id.kvSynced).text = synced
        root.findViewById<TextView>(R.id.kvOther).text = other.ifBlank { "—" }
    }

    companion object {
        const val EXTRA_INT_TOTAL_MB = "int_total_mb"
        const val EXTRA_INT_USED_MB = "int_used_mb"
        const val EXTRA_INT_FREE_MB = "int_free_mb"
        const val EXTRA_INT_VIDEOS = "int_videos"
        const val EXTRA_INT_PHOTOS = "int_photos"
        const val EXTRA_INT_FAVS = "int_favs"
        const val EXTRA_INT_SYNCED = "int_synced"
        const val EXTRA_INT_OTHER = "int_other"

        const val EXTRA_SD_TOTAL_MB = "sd_total_mb"
        const val EXTRA_SD_USED_MB = "sd_used_mb"
        const val EXTRA_SD_FREE_MB = "sd_free_mb"
        const val EXTRA_SD_VIDEOS = "sd_videos"
        const val EXTRA_SD_PHOTOS = "sd_photos"
        const val EXTRA_SD_FAVS = "sd_favs"
        const val EXTRA_SD_SYNCED = "sd_synced"
        const val EXTRA_SD_OTHER = "sd_other"

        const val EXTRA_COMB_VIDEOS = "comb_videos"
        const val EXTRA_COMB_PHOTOS = "comb_photos"
        const val EXTRA_COMB_FAVS = "comb_favs"
        const val EXTRA_COMB_SYNCED = "comb_synced"
        const val EXTRA_COMB_OTHER = "comb_other"
    }
}
