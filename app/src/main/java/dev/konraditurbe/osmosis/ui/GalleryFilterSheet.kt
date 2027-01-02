package dev.konraditurbe.osmosis.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.widget.NestedScrollView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.slider.RangeSlider
import dev.konraditurbe.osmosis.R

/**
 * Scrollable Material 3 Filter bottom sheet for Gallery (all local CameraFile metadata).
 * Automatically hides the Storage filter row on single-store cameras (e.g. Pocket 3).
 */
object GalleryFilterSheet {

    fun show(
        ctx: Context,
        adapter: MediaGridAdapter,
        hasDualStorage: Boolean,
        onApply: (MediaGridAdapter.FilterOptions) -> Unit,
    ) {
        val dlg = BlurredBottomSheetDialog(ctx)
        val dp = ctx.resources.displayMetrics.density
        fun px(v: Int) = (v * dp).toInt()

        val (maxSizeCap, maxDurCap) = adapter.rangeCaps()
        var draft = adapter.filterOptions
        val files = adapter.allFilesSnapshot()

        val accent = ContextCompat.getColor(ctx, R.color.osmo_accent)
        val onAccent = ContextCompat.getColor(ctx, R.color.osmo_on_accent)
        val surface = ContextCompat.getColor(ctx, R.color.osmo_surface)
        val surfaceDim = ContextCompat.getColor(ctx, R.color.osmo_surface_dim)
        val ink = ContextCompat.getColor(ctx, R.color.osmo_ink)
        val muted = ContextCompat.getColor(ctx, R.color.osmo_muted)
        val track = ContextCompat.getColor(ctx, R.color.osmo_track)

        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(surface)
        }

        val scroll = NestedScrollView(ctx).apply {
            isNestedScrollingEnabled = true
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(440))
        }
        val body = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(18), px(16), px(18), px(12))
        }
        scroll.addView(body)

        val footer = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(surface)
            setPadding(px(18), px(12), px(18), px(20))
        }
        val btnReset = MaterialButton(ctx).apply {
            text = ctx.getString(R.string.reset_label)
            isAllCaps = false
            setTextColor(ink)
            backgroundTintList = ColorStateList.valueOf(surfaceDim)
            strokeColor = ColorStateList.valueOf(track)
            strokeWidth = px(1)
            cornerRadius = px(6)
            layoutParams = LinearLayout.LayoutParams(0, px(46), 1f).apply { marginEnd = px(6) }
        }
        val btnApply = MaterialButton(ctx).apply {
            isAllCaps = false
            setTextColor(onAccent)
            backgroundTintList = ColorStateList.valueOf(accent)
            cornerRadius = px(6)
            layoutParams = LinearLayout.LayoutParams(0, px(46), 1f).apply { marginStart = px(6) }
        }
        footer.addView(btnReset)
        footer.addView(btnApply)

        val divider = View(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(1))
            setBackgroundColor(track)
        }
        root.addView(scroll)
        root.addView(divider)
        root.addView(footer)

        fun updateApplyCount() {
            val count = files.count { adapter.matches(it, opts = draft, quickType = MediaGridAdapter.TypeFilter.ALL, quickFav = false) }
            btnApply.text = ctx.getString(R.string.show_n_items, count)
        }

        fun fmtDur(s: Int) = "%d:%02d".format(s / 60, s % 60)
        fun fmtMb(mb: Int) = if (mb >= 1000) "%.1f GB".format(mb / 1000f) else "$mb MB"

        fun addSectionLabel(label: String): TextView = TextView(ctx).apply {
            text = label.uppercase()
            letterSpacing = 0.06f
            setTextColor(muted)
            textSize = 11f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, px(14), 0, px(8))
        }

        fun addPillRow(label: String, options: List<Pair<String, String>>, isSelected: (String) -> Boolean, onPick: (String) -> Unit) {
            body.addView(addSectionLabel(label))
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            val wrap = android.widget.HorizontalScrollView(ctx).apply {
                isHorizontalScrollBarEnabled = false
                addView(row)
            }
            options.forEach { (key, title) ->
                val sel = isSelected(key)
                val pill = TextView(ctx).apply {
                    text = title
                    textSize = 12.5f
                    setTypeface(typeface, if (sel) Typeface.BOLD else Typeface.NORMAL)
                    setTextColor(if (sel) onAccent else ink)
                    setBackgroundResource(if (sel) R.drawable.bg_pill_amber else R.drawable.bg_card_neutral)
                    setPadding(px(13), px(8), px(13), px(8))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { marginEnd = px(7) }
                    setOnClickListener { onPick(key) }
                }
                row.addView(pill)
            }
            body.addView(wrap)
        }

        fun draw() {
            body.removeAllViews()
            body.addView(TextView(ctx).apply {
                text = "Filter media"
                setTextColor(ink)
                textSize = 17f
                setTypeface(typeface, Typeface.BOLD)
            })
            body.addView(TextView(ctx).apply {
                text = "All filters run locally from camera metadata."
                setTextColor(muted)
                textSize = 12f
                setPadding(0, px(2), 0, px(4))
            })

            addPillRow(
                "Type",
                listOf("all" to "All", "photo" to "Photo", "burst" to "Burst", "panorama" to "Panorama", "video" to "Video"),
                isSelected = { k -> if (k == "all") draft.types.isEmpty() else k in draft.types },
                onPick = { k ->
                    draft = if (k == "all") draft.copy(types = emptySet())
                    else {
                        val next = draft.types.toMutableSet()
                        if (!next.add(k)) next.remove(k)
                        draft.copy(types = next)
                    }
                    draw()
                }
            )

            addPillRow(
                "Status",
                listOf("all" to "All", "pending" to "Pending", "downloaded" to "Downloaded"),
                isSelected = { k ->
                    when (k) {
                        "pending" -> draft.status == MediaGridAdapter.StatusFilter.PENDING
                        "downloaded" -> draft.status == MediaGridAdapter.StatusFilter.DOWNLOADED
                        else -> draft.status == MediaGridAdapter.StatusFilter.ALL
                    }
                },
                onPick = { k ->
                    draft = draft.copy(status = when (k) {
                        "pending" -> MediaGridAdapter.StatusFilter.PENDING
                        "downloaded" -> MediaGridAdapter.StatusFilter.DOWNLOADED
                        else -> MediaGridAdapter.StatusFilter.ALL
                    })
                    draw()
                }
            )

            addPillRow(
                "Favorites",
                listOf("all" to "All", "only" to "Favorites only"),
                isSelected = { k -> if (k == "only") draft.favOnly else !draft.favOnly },
                onPick = { k -> draft = draft.copy(favOnly = k == "only"); draw() }
            )

            // Dual-thumb Size range slider
            val sizeHead = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, px(14), 0, px(4))
            }
            sizeHead.addView(TextView(ctx).apply {
                text = "SIZE RANGE"
                letterSpacing = 0.06f
                setTextColor(muted)
                textSize = 11f
                setTypeface(typeface, Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            val sizeActive = draft.sizeMinMb > 0 || draft.sizeMaxMb < maxSizeCap
            val sizeReadout = TextView(ctx).apply {
                text = if (!sizeActive) "Any" else "${fmtMb(draft.sizeMinMb)} – ${fmtMb(draft.sizeMaxMb)}"
                setTextColor(if (sizeActive) accent else muted)
                textSize = 12f
                setTypeface(typeface, Typeface.BOLD)
            }
            sizeHead.addView(sizeReadout)
            body.addView(sizeHead)
            body.addView(RangeSlider(ctx).apply {
                valueFrom = 0f
                valueTo = maxSizeCap.toFloat().coerceAtLeast(20f)
                stepSize = 20f
                val lo = (draft.sizeMinMb / 20 * 20).toFloat().coerceIn(valueFrom, valueTo)
                val hi = ((draft.sizeMaxMb / 20 * 20).toFloat()).coerceIn(lo, valueTo)
                values = listOf(lo, hi)
                trackActiveTintList = ColorStateList.valueOf(accent)
                trackInactiveTintList = ColorStateList.valueOf(track)
                thumbTintList = ColorStateList.valueOf(accent)
                setLabelFormatter { v -> fmtMb(v.toInt()) }
                addOnChangeListener { s, _, _ ->
                    val v0 = s.values[0].toInt()
                    val v1 = s.values[1].toInt()
                    val storedMax = if (v1 >= maxSizeCap) Int.MAX_VALUE else v1
                    draft = draft.copy(sizeMinMb = v0, sizeMaxMb = storedMax)
                    val act = v0 > 0 || storedMax < maxSizeCap
                    sizeReadout.text = if (!act) "Any" else "${fmtMb(v0)} – ${fmtMb(v1)}"
                    sizeReadout.setTextColor(if (act) accent else muted)
                    updateApplyCount()
                }
            })

            addPillRow(
                "Resolution",
                listOf("all" to "All", "4K" to "4K", "2.7K" to "2.7K", "1080p" to "1080p"),
                isSelected = { k -> draft.res == k },
                onPick = { k -> draft = draft.copy(res = k); draw() }
            )

            val availableFps = files
                .filter { it.isVideo }
                .mapNotNull { it.resLabel?.filter { ch -> ch.isDigit() }?.toIntOrNull() }
                .distinct()
                .sorted()
                .map { it.toString() }
            val fpsKeys = (if (availableFps.isNotEmpty()) availableFps else listOf("25", "30", "50", "60", "120"))
                .let { list -> if (draft.fps != "all" && draft.fps !in list) (list + draft.fps).sortedBy { it.toIntOrNull() ?: 0 } else list }
            val fpsOptions = listOf("all" to "All") + fpsKeys.map { it to "${it}fps" }
            addPillRow(
                "Frame rate",
                fpsOptions,
                isSelected = { k -> draft.fps == k },
                onPick = { k -> draft = draft.copy(fps = k); draw() }
            )

            addPillRow(
                "Orientation",
                listOf("all" to "All", "landscape" to "Landscape", "portrait" to "Portrait"),
                isSelected = { k -> draft.orientation == k },
                onPick = { k -> draft = draft.copy(orientation = k); draw() }
            )

            // Dual-thumb Duration range slider (videos)
            val durHead = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, px(14), 0, px(4))
            }
            durHead.addView(TextView(ctx).apply {
                text = "DURATION (VIDEOS)"
                letterSpacing = 0.06f
                setTextColor(muted)
                textSize = 11f
                setTypeface(typeface, Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            val durActive = draft.durMinSec > 0 || draft.durMaxSec < maxDurCap
            val durReadout = TextView(ctx).apply {
                text = if (!durActive) "Any" else "${fmtDur(draft.durMinSec)} – ${fmtDur(draft.durMaxSec)}"
                setTextColor(if (durActive) accent else muted)
                textSize = 12f
                setTypeface(typeface, Typeface.BOLD)
            }
            durHead.addView(durReadout)
            body.addView(durHead)
            body.addView(RangeSlider(ctx).apply {
                valueFrom = 0f
                valueTo = maxDurCap.toFloat().coerceAtLeast(30f)
                stepSize = 5f
                val lo = (draft.durMinSec / 5 * 5).toFloat().coerceIn(valueFrom, valueTo)
                val hi = (draft.durMaxSec / 5 * 5).toFloat().coerceIn(lo, valueTo)
                values = listOf(lo, hi)
                trackActiveTintList = ColorStateList.valueOf(accent)
                trackInactiveTintList = ColorStateList.valueOf(track)
                thumbTintList = ColorStateList.valueOf(accent)
                setLabelFormatter { v -> fmtDur(v.toInt()) }
                addOnChangeListener { s, _, _ ->
                    val v0 = s.values[0].toInt()
                    val v1 = s.values[1].toInt()
                    val storedMax = if (v1 >= maxDurCap) Int.MAX_VALUE else v1
                    draft = draft.copy(durMinSec = v0, durMaxSec = storedMax)
                    val act = v0 > 0 || storedMax < maxDurCap
                    durReadout.text = if (!act) "Any" else "${fmtDur(v0)} – ${fmtDur(v1)}"
                    durReadout.setTextColor(if (act) accent else muted)
                    updateApplyCount()
                }
            })

            addPillRow(
                "Date range",
                listOf("all" to "All", "today" to "Today", "week" to "Last 7 days", "month" to "Last 30 days"),
                isSelected = { k ->
                    when (k) {
                        "today" -> draft.dateRange == MediaGridAdapter.DateRange.TODAY
                        "week" -> draft.dateRange == MediaGridAdapter.DateRange.WEEK
                        "month" -> draft.dateRange == MediaGridAdapter.DateRange.MONTH
                        else -> draft.dateRange == MediaGridAdapter.DateRange.ALL
                    }
                },
                onPick = { k ->
                    draft = draft.copy(dateRange = when (k) {
                        "today" -> MediaGridAdapter.DateRange.TODAY
                        "week" -> MediaGridAdapter.DateRange.WEEK
                        "month" -> MediaGridAdapter.DateRange.MONTH
                        else -> MediaGridAdapter.DateRange.ALL
                    })
                    draw()
                }
            )

            if (hasDualStorage) {
                addPillRow(
                    "Storage",
                    listOf("-1" to "All", "0" to "SD card", "1" to "Internal"),
                    isSelected = { k -> draft.storage == k.toInt() },
                    onPick = { k -> draft = draft.copy(storage = k.toInt()); draw() }
                )
            }

            updateApplyCount()
        }

        btnReset.setOnClickListener {
            draft = MediaGridAdapter.FilterOptions()
            draw()
        }
        btnApply.setOnClickListener {
            dlg.dismiss()
            onApply(draft)
        }

        draw()
        dlg.setContentView(root)
        dlg.behavior.skipCollapsed = true
        dlg.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        dlg.show()
    }
}
