package dev.konraditurbe.osmosis.ui

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import dev.konraditurbe.osmosis.R
import dev.konraditurbe.osmosis.core.TransferStatsStore

object TransferUiHelpers {

    fun dp(ctx: Context, v: Int): Int = (v * ctx.resources.displayMetrics.density).toInt()

    fun statusColor(ctx: Context, status: TransferStatsStore.BatchStatus): Int = when (status) {
        TransferStatsStore.BatchStatus.DONE -> ContextCompat.getColor(ctx, R.color.osmo_green)
        TransferStatsStore.BatchStatus.PARTIAL -> ContextCompat.getColor(ctx, R.color.osmo_accent)
        TransferStatsStore.BatchStatus.FAILED -> ContextCompat.getColor(ctx, R.color.osmo_danger)
        TransferStatsStore.BatchStatus.IN_PROGRESS -> 0xFF60A5FA.toInt()
        TransferStatsStore.BatchStatus.CANCELLED -> ContextCompat.getColor(ctx, R.color.osmo_muted)
    }

    fun applyBatchPill(tv: TextView, status: TransferStatsStore.BatchStatus) {
        val ctx = tv.context
        tv.text = status.label
        when (status) {
            TransferStatsStore.BatchStatus.DONE -> {
                tv.setBackgroundResource(R.drawable.bg_pill_ok)
                tv.setTextColor(ContextCompat.getColor(ctx, R.color.osmo_green))
            }
            TransferStatsStore.BatchStatus.PARTIAL -> {
                tv.setBackgroundResource(R.drawable.bg_pill_warn_outline)
                tv.setTextColor(ContextCompat.getColor(ctx, R.color.osmo_accent))
            }
            TransferStatsStore.BatchStatus.FAILED -> {
                tv.setBackgroundResource(R.drawable.bg_pill_bad)
                tv.setTextColor(ContextCompat.getColor(ctx, R.color.osmo_danger))
            }
            TransferStatsStore.BatchStatus.IN_PROGRESS -> {
                tv.setBackgroundResource(R.drawable.bg_pill_blue)
                tv.setTextColor(0xFF60A5FA.toInt())
            }
            TransferStatsStore.BatchStatus.CANCELLED -> {
                tv.setBackgroundResource(R.drawable.bg_pill_muted)
                tv.setTextColor(ContextCompat.getColor(ctx, R.color.osmo_muted))
            }
        }
    }

    fun applyFilePill(tv: TextView, status: TransferStatsStore.FileStatus) {
        val ctx = tv.context
        tv.text = status.label
        when (status) {
            TransferStatsStore.FileStatus.SAVED -> {
                tv.setBackgroundResource(R.drawable.bg_pill_ok)
                tv.setTextColor(ContextCompat.getColor(ctx, R.color.osmo_green))
            }
            TransferStatsStore.FileStatus.TRIMMED -> {
                tv.setBackgroundResource(R.drawable.bg_pill_warn_outline)
                tv.setTextColor(ContextCompat.getColor(ctx, R.color.osmo_accent))
            }
            TransferStatsStore.FileStatus.FAILED -> {
                tv.setBackgroundResource(R.drawable.bg_pill_bad)
                tv.setTextColor(ContextCompat.getColor(ctx, R.color.osmo_danger))
            }
            TransferStatsStore.FileStatus.IN_PROGRESS -> {
                tv.setBackgroundResource(R.drawable.bg_pill_blue)
                tv.setTextColor(0xFF60A5FA.toInt())
            }
            TransferStatsStore.FileStatus.CANCELLED,
            TransferStatsStore.FileStatus.SKIPPED,
            TransferStatsStore.FileStatus.QUEUED -> {
                tv.setBackgroundResource(R.drawable.bg_pill_muted)
                tv.setTextColor(ContextCompat.getColor(ctx, R.color.osmo_muted))
            }
        }
    }

    /** Option B 2-row compact transfer card; `In Progress` cards are non-clickable with no chevron. */
    fun buildBatchCard(ctx: Context, b: TransferStatsStore.TransferBatch): View {
        val isLive = b.status == TransferStatsStore.BatchStatus.IN_PROGRESS
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(R.drawable.bg_card_neutral)
            setPadding(dp(ctx, 13), dp(ctx, 11), dp(ctx, 12), dp(ctx, 11))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(ctx, 8) }
        }

        val left = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val itemsLabel = if (b.totalSelected == 1) "1 item" else "${b.totalSelected} items"
        val title = TextView(ctx).apply {
            text = "$itemsLabel · ${TransferStatsStore.fmtBytes(b.totalBytes)}"
            setTextColor(ContextCompat.getColor(ctx, R.color.osmo_ink))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.DEFAULT_BOLD
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
        }
        val sub = TextView(ctx).apply {
            val datePart = if (isLive) "Now · Downloading…" else TransferStatsStore.fmtRelativeDate(b.startedAtMs)
            text = "$datePart · ${TransferStatsStore.fmtDuration(b.durationSec)}"
            setTextColor(ContextCompat.getColor(ctx, R.color.osmo_muted))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(ctx, 2) }
        }
        left.addView(title)
        left.addView(sub)

        val pill = TextView(ctx).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(ctx, 9), dp(ctx, 3), dp(ctx, 9), dp(ctx, 3))
            applyBatchPill(this, b.status)
        }

        card.addView(left)
        card.addView(pill)

        if (!isLive) {
            val chev = ImageView(ctx).apply {
                setImageResource(R.drawable.ic_lucide_chevron_right)
                setColorFilter(ContextCompat.getColor(ctx, R.color.osmo_muted))
                layoutParams = LinearLayout.LayoutParams(dp(ctx, 16), dp(ctx, 16)).apply {
                    marginStart = dp(ctx, 6)
                }
            }
            card.addView(chev)
            card.isClickable = true
            card.isFocusable = true
            card.setOnClickListener {
                ctx.startActivity(
                    Intent(ctx, TransferDetailsActivity::class.java)
                        .putExtra(TransferDetailsActivity.EXTRA_BATCH_ID, b.id),
                )
            }
        }
        return card
    }

    fun buildFilterChip(ctx: Context, label: String, active: Boolean, onClick: () -> Unit): TextView {
        return TextView(ctx).apply {
            text = label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(ctx, 12), dp(ctx, 6), dp(ctx, 12), dp(ctx, 6))
            if (active) {
                setBackgroundResource(R.drawable.bg_pill_warn_outline)
                setTextColor(ContextCompat.getColor(ctx, R.color.osmo_accent))
            } else {
                setBackgroundResource(R.drawable.bg_pill_muted)
                setTextColor(ContextCompat.getColor(ctx, R.color.osmo_muted))
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { marginEnd = dp(ctx, 6) }
            setOnClickListener { onClick() }
        }
    }

    fun buildInfoRow(ctx: Context, label: String, value: String, valueColor: Int? = null): View {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(ctx, 13), dp(ctx, 10), dp(ctx, 13), dp(ctx, 10))
        }
        val tvL = TextView(ctx).apply {
            text = label
            setTextColor(ContextCompat.getColor(ctx, R.color.osmo_muted))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val tvV = TextView(ctx).apply {
            text = value
            setTextColor(valueColor ?: ContextCompat.getColor(ctx, R.color.osmo_ink))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
        }
        row.addView(tvL)
        row.addView(tvV)
        return row
    }

    fun buildDivider(ctx: Context): View = View(ctx).apply {
        setBackgroundColor(ContextCompat.getColor(ctx, R.color.osmo_track))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 1))
    }

    fun buildEmptyCard(ctx: Context, title: String, desc: String): View {
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_card_neutral)
            setPadding(dp(ctx, 14), dp(ctx, 14), dp(ctx, 14), dp(ctx, 14))
        }
        box.addView(TextView(ctx).apply {
            text = title
            setTextColor(ContextCompat.getColor(ctx, R.color.osmo_ink))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
        })
        box.addView(TextView(ctx).apply {
            text = desc
            setTextColor(ContextCompat.getColor(ctx, R.color.osmo_muted))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(ctx, 3) }
        })
        return box
    }
}
