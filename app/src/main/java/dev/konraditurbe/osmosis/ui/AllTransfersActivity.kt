package dev.konraditurbe.osmosis.ui

import android.os.Bundle
import android.widget.ImageButton
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import dev.konraditurbe.osmosis.R
import dev.konraditurbe.osmosis.core.TransferStatsStore

class AllTransfersActivity : AppCompatActivity() {

    private var cameraModel: String? = null
    private var selectedFilter: String = "All"
    private lateinit var filterRow: LinearLayout
    private lateinit var listContainer: LinearLayout

    private val storeListener: () -> Unit = { runOnUiThread { render() } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_all_transfers)

        cameraModel = intent.getStringExtra(EXTRA_CAMERA_MODEL)
        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }
        filterRow = findViewById(R.id.filterChipRow)
        listContainer = findViewById(R.id.txListContainer)
    }

    override fun onResume() {
        super.onResume()
        TransferStatsStore.addListener(storeListener)
        render()
    }

    override fun onPause() {
        TransferStatsStore.removeListener(storeListener)
        super.onPause()
    }

    private fun render() {
        val all = TransferStatsStore.getBatches(this, cameraModel)
        val hasLive = all.any { it.status == TransferStatsStore.BatchStatus.IN_PROGRESS }
        val filters = if (hasLive) listOf("All", "In Progress", "Done", "Partial", "Cancelled", "Failed")
        else listOf("All", "Done", "Partial", "Cancelled", "Failed")
        if (selectedFilter !in filters) selectedFilter = "All"
        filterRow.removeAllViews()
        for (f in filters) {
            filterRow.addView(
                TransferUiHelpers.buildFilterChip(this, f, selectedFilter == f) {
                    selectedFilter = f
                    render()
                },
            )
        }

        val shown = if (selectedFilter == "All") all
        else all.filter { it.status.label == selectedFilter }

        listContainer.removeAllViews()
        if (shown.isEmpty()) {
            listContainer.addView(
                TransferUiHelpers.buildEmptyCard(
                    this,
                    if (selectedFilter == "All") "No transfers yet" else "No ${selectedFilter.lowercase()} transfers",
                    if (selectedFilter == "All") "Download clips from Gallery to see transfer history." else "Try a different status filter.",
                ),
            )
            return
        }
        shown.forEach { listContainer.addView(TransferUiHelpers.buildBatchCard(this, it)) }
    }

    companion object {
        const val EXTRA_CAMERA_MODEL = "camera_model"
    }
}
