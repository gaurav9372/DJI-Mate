package dev.konraditurbe.osmosis.ui

import android.graphics.Typeface
import android.os.Bundle
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import dev.konraditurbe.osmosis.R
import dev.konraditurbe.osmosis.core.TransferStatsStore

class TransferDetailsActivity : AppCompatActivity() {

    private var batchId: String = ""
    private var batch: TransferStatsStore.TransferBatch? = null
    private var infoExpanded = false
    private var fileFilter = "All"

    private lateinit var filesContainer: LinearLayout
    private lateinit var fileFilterScroll: HorizontalScrollView
    private lateinit var fileFilterRow: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_transfer_details)

        batchId = intent.getStringExtra(EXTRA_BATCH_ID) ?: ""
        val b = TransferStatsStore.getBatchById(this, batchId)
        if (b == null) {
            Toast.makeText(this, "Transfer record no longer available", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        batch = b

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }
        val btnDelete = findViewById<TextView>(R.id.btnDelete)
        if (b.status == TransferStatsStore.BatchStatus.IN_PROGRESS) {
            btnDelete.visibility = View.GONE
        } else {
            btnDelete.setOnClickListener { confirmDelete() }
        }

        findViewById<TextView>(R.id.tvDate).text = TransferStatsStore.fmtRelativeDate(b.startedAtMs)

        val tvReason = findViewById<TextView>(R.id.tvReason)
        if (b.reason.isNotBlank()) {
            tvReason.visibility = View.VISIBLE
            tvReason.text = b.reason
            when (b.status) {
                TransferStatsStore.BatchStatus.FAILED -> {
                    tvReason.setBackgroundResource(R.drawable.bg_reason_red)
                    tvReason.setTextColor(0xFFFCA5A5.toInt())
                }
                TransferStatsStore.BatchStatus.CANCELLED -> {
                    tvReason.setBackgroundResource(R.drawable.bg_reason_muted)
                    tvReason.setTextColor(0xFFCBD5E1.toInt())
                }
                else -> {
                    tvReason.setBackgroundResource(R.drawable.bg_reason_amber)
                    tvReason.setTextColor(0xFFFCD34D.toInt())
                }
            }
        }

        val tvStatus = findViewById<TextView>(R.id.tvStatus)
        tvStatus.text = b.status.label
        tvStatus.setTextColor(TransferUiHelpers.statusColor(this, b.status))

        findViewById<TextView>(R.id.tvFilesCount).text = "${b.savedCount} / ${b.totalSelected}"
        findViewById<TextView>(R.id.tvSize).text = TransferStatsStore.fmtBytes(b.totalBytes)
        findViewById<TextView>(R.id.tvDuration).text = TransferStatsStore.fmtDuration(b.durationSec)
        findViewById<TextView>(R.id.tvAvgSpeed).text = TransferStatsStore.fmtSpeed(b.avgSpeedBps)
        findViewById<TextView>(R.id.tvMaxSpeed).text = TransferStatsStore.fmtSpeed(b.maxSpeedBps)

        findViewById<LinearLayout>(R.id.cardFilesBreakdown).setOnClickListener { showFilesBreakdown(b) }

        findViewById<TextView>(R.id.tvCamera).text = b.cameraModel
        findViewById<TextView>(R.id.tvSource).text = b.sourceLabel
        findViewById<TextView>(R.id.tvDest).text = b.destPath

        val accBody = findViewById<LinearLayout>(R.id.accInfoBody)
        if (b.retries > 0) {
            accBody.addView(TransferUiHelpers.buildDivider(this))
            accBody.addView(TransferUiHelpers.buildInfoRow(this, "Retries recovered", "${b.retries}"))
        }
        val accChev = findViewById<ImageView>(R.id.accInfoChevron)
        findViewById<LinearLayout>(R.id.accInfoHeader).setOnClickListener {
            infoExpanded = !infoExpanded
            accBody.visibility = if (infoExpanded) View.VISIBLE else View.GONE
            accChev.animate().rotation(if (infoExpanded) -90f else 90f).setDuration(150).start()
        }

        filesContainer = findViewById(R.id.filesContainer)
        fileFilterScroll = findViewById(R.id.fileFilterScroll)
        fileFilterRow = findViewById(R.id.fileFilterRow)
        renderFiles()
    }

    private fun showFilesBreakdown(b: TransferStatsStore.TransferBatch) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                TransferUiHelpers.dp(this@TransferDetailsActivity, 8),
                TransferUiHelpers.dp(this@TransferDetailsActivity, 8),
                TransferUiHelpers.dp(this@TransferDetailsActivity, 8),
                0,
            )
        }
        val rows = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_card_neutral)
        }
        rows.addView(TransferUiHelpers.buildInfoRow(this, "Total selected", "${b.totalSelected}"))
        rows.addView(TransferUiHelpers.buildDivider(this))
        rows.addView(
            TransferUiHelpers.buildInfoRow(
                this,
                "Transferred",
                "${b.savedCount}",
                ContextCompat.getColor(this, R.color.osmo_green),
            ),
        )
        rows.addView(TransferUiHelpers.buildDivider(this))
        rows.addView(
            TransferUiHelpers.buildInfoRow(
                this,
                "Failed",
                "${b.failedCount}",
                if (b.failedCount > 0) ContextCompat.getColor(this, R.color.osmo_danger) else null,
            ),
        )
        rows.addView(TransferUiHelpers.buildDivider(this))
        rows.addView(TransferUiHelpers.buildInfoRow(this, "Cancelled", "${b.cancelledCount}"))
        rows.addView(TransferUiHelpers.buildDivider(this))
        rows.addView(TransferUiHelpers.buildInfoRow(this, "Skipped", "${b.skippedCount}"))
        box.addView(rows)

        AlertDialog.Builder(this)
            .setTitle("Files Breakdown")
            .setView(box)
            .setPositiveButton("Close", null)
            .show()
    }

    private fun confirmDelete() {
        AlertDialog.Builder(this)
            .setTitle("Delete Transfer?")
            .setMessage("This will remove this transfer record from your history. Saved photos and videos on your phone will not be deleted.")
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.delete) { _, _ ->
                TransferStatsStore.deleteBatch(this, batchId)
                Toast.makeText(this, "Transfer record deleted", Toast.LENGTH_SHORT).show()
                finish()
            }
            .show()
    }

    private fun renderFiles() {
        val b = batch ?: return
        val order = listOf(
            TransferStatsStore.FileStatus.SAVED,
            TransferStatsStore.FileStatus.TRIMMED,
            TransferStatsStore.FileStatus.FAILED,
            TransferStatsStore.FileStatus.CANCELLED,
            TransferStatsStore.FileStatus.SKIPPED,
            TransferStatsStore.FileStatus.IN_PROGRESS,
            TransferStatsStore.FileStatus.QUEUED,
        )
        val present = order.filter { s -> b.files.any { it.status == s } }.map { it.label }
        if (fileFilter != "All" && !present.contains(fileFilter)) fileFilter = "All"

        if (present.size > 1) {
            fileFilterScroll.visibility = View.VISIBLE
            fileFilterRow.removeAllViews()
            (listOf("All") + present).forEach { label ->
                fileFilterRow.addView(
                    TransferUiHelpers.buildFilterChip(this, label, fileFilter == label) {
                        fileFilter = label
                        renderFiles()
                    },
                )
            }
        } else {
            fileFilterScroll.visibility = View.GONE
        }

        val shown = if (fileFilter == "All") b.files else b.files.filter { it.status.label == fileFilter }
        filesContainer.removeAllViews()
        shown.forEachIndexed { idx, f ->
            if (idx > 0) filesContainer.addView(TransferUiHelpers.buildDivider(this))
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(
                    TransferUiHelpers.dp(this@TransferDetailsActivity, 14),
                    TransferUiHelpers.dp(this@TransferDetailsActivity, 11),
                    TransferUiHelpers.dp(this@TransferDetailsActivity, 14),
                    TransferUiHelpers.dp(this@TransferDetailsActivity, 11),
                )
            }
            val left = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = TransferUiHelpers.dp(this@TransferDetailsActivity, 10)
                }
            }
            left.addView(TextView(this).apply {
                text = f.name
                setTextColor(ContextCompat.getColor(this@TransferDetailsActivity, R.color.osmo_ink))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                typeface = Typeface.DEFAULT_BOLD
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.MIDDLE
            })
            left.addView(TextView(this).apply {
                text = TransferStatsStore.fmtBytes(f.sizeBytes)
                setTextColor(ContextCompat.getColor(this@TransferDetailsActivity, R.color.osmo_muted))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = TransferUiHelpers.dp(this@TransferDetailsActivity, 2) }
            })
            if (f.note.isNotBlank()) {
                left.addView(TextView(this).apply {
                    text = f.note
                    setTextColor(ContextCompat.getColor(this@TransferDetailsActivity, R.color.osmo_muted))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                })
            }
            val pill = TextView(this).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                typeface = Typeface.DEFAULT_BOLD
                setPadding(
                    TransferUiHelpers.dp(this@TransferDetailsActivity, 9),
                    TransferUiHelpers.dp(this@TransferDetailsActivity, 3),
                    TransferUiHelpers.dp(this@TransferDetailsActivity, 9),
                    TransferUiHelpers.dp(this@TransferDetailsActivity, 3),
                )
                TransferUiHelpers.applyFilePill(this, f.status)
            }
            row.addView(left)
            row.addView(pill)
            filesContainer.addView(row)
        }
    }

    companion object {
        const val EXTRA_BATCH_ID = "batch_id"
    }
}
