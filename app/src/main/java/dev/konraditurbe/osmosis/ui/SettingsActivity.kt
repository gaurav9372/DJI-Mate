package dev.konraditurbe.osmosis.ui

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.core.content.FileProvider
import java.io.File
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.materialswitch.MaterialSwitch
import dev.konraditurbe.osmosis.R
import dev.konraditurbe.osmosis.core.FileLog

/**
 * Settings activity implementing the approved TesserSync prototype structure:
 * - Main Settings (SETTINGS · ABOUT · CREATOR) with consistent Flush-Slab cards
 * - General Settings (Download Folder, Default Gallery View bottom sheet)
 * - About App (Logo, version, requirements, Why TesserSync?, Source & Credits)
 * - Supported Devices (Verified · In Progress · Untested & Notes + Xtra rebadges)
 * - Contributors & Credits (Special Thanks + verified upstream & hardware testers)
 * - Privacy & Legal (online links + offline Open Source Licenses)
 */
class SettingsActivity : AppCompatActivity() {

    enum class Page { MAIN, GENERAL, ABOUT, DEVICES, CONTRIBUTORS, LEGAL, LICENSES }

    private var currentPage = Page.MAIN
    private val backStack = ArrayDeque<Page>()

    private lateinit var titleView: TextView
    private lateinit var content: LinearLayout
    private lateinit var scroll: ScrollView

    private val prefs by lazy { getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_settings)

        val root = findViewById<View>(R.id.settingsRoot)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        titleView = findViewById(R.id.settingsTitle)
        content = findViewById(R.id.settingsContent)
        scroll = findViewById(R.id.settingsScroll)

        findViewById<ImageButton>(R.id.settingsBackBtn).setOnClickListener { navigateBack() }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                navigateBack()
            }
        })

        render(Page.MAIN)
    }

    private fun navigateTo(page: Page) {
        if (page == currentPage) return
        backStack.addLast(currentPage)
        render(page)
    }

    private fun navigateBack() {
        val prev = backStack.removeLastOrNull()
        if (prev != null) {
            render(prev)
        } else {
            finish()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, R.anim.slide_in_left, R.anim.slide_out_right)
            } else {
                @Suppress("DEPRECATION")
                overridePendingTransition(R.anim.slide_in_left, R.anim.slide_out_right)
            }
        }
    }

    private fun render(page: Page) {
        currentPage = page
        content.removeAllViews()
        scroll.scrollTo(0, 0)
        when (page) {
            Page.MAIN -> renderMain()
            Page.GENERAL -> renderGeneral()
            Page.ABOUT -> renderAbout()
            Page.DEVICES -> renderDevices()
            Page.CONTRIBUTORS -> renderContributors()
            Page.LEGAL -> renderLegal()
            Page.LICENSES -> renderLicenses()
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun addSectionLabel(text: String, topMarginDp: Int = 12) {
        val tv = TextView(this).apply {
            this.text = text.uppercase()
            setTextColor(ContextCompat.getColor(context, R.color.osmo_muted))
            textSize = 11f
            setTypeface(typeface, Typeface.BOLD)
            letterSpacing = 0.07f
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = if (content.childCount == 0) 0 else dp(topMarginDp)
                bottomMargin = dp(8)
            }
        }
        content.addView(tv)
    }

    private fun addSlabCard(
        iconRes: Int,
        title: String,
        subtitle: String,
        trailingIconRes: Int? = R.drawable.ic_lucide_chevron_right,
        trailingView: View? = null,
        onClick: (() -> Unit)? = null
    ) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(R.drawable.bg_card_neutral)
            clipToOutline = true
            minimumHeight = dp(60)
            setPadding(0, 0, dp(12), 0)
            if (onClick != null) {
                isClickable = true
                isFocusable = true
                foreground = ContextCompat.getDrawable(context, R.drawable.card_ripple)
                setOnClickListener { onClick() }
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }

        val iconBox = FrameLayout(this).apply {
            setBackgroundResource(R.drawable.bg_slab_online)
            layoutParams = LinearLayout.LayoutParams(dp(54), dp(60))
        }
        val iv = ImageView(this).apply {
            setImageResource(iconRes)
            setColorFilter(ContextCompat.getColor(context, R.color.osmo_ink))
            layoutParams = FrameLayout.LayoutParams(dp(19), dp(19), Gravity.CENTER)
        }
        iconBox.addView(iv)
        card.addView(iconBox)

        val meta = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(12)
                marginEnd = dp(10)
            }
        }
        meta.addView(TextView(this).apply {
            text = title
            setTextColor(ContextCompat.getColor(context, R.color.osmo_ink))
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
        })
        meta.addView(TextView(this).apply {
            text = subtitle
            setTextColor(ContextCompat.getColor(context, R.color.osmo_muted))
            textSize = 12f
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(2) }
        })
        card.addView(meta)

        if (trailingView != null) {
            card.addView(trailingView)
        } else if (trailingIconRes != null) {
            card.addView(ImageView(this).apply {
                setImageResource(trailingIconRes)
                setColorFilter(ContextCompat.getColor(context, R.color.osmo_muted))
                layoutParams = LinearLayout.LayoutParams(dp(16), dp(16))
            })
        }
        content.addView(card)
    }

    private fun makeGroupedCard(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundResource(R.drawable.bg_card_neutral)
        clipToOutline = true
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) }
    }

    private fun addGroupedRow(
        container: LinearLayout,
        title: String,
        subtitle: String? = null,
        trailingText: String? = null,
        trailingIconRes: Int? = null,
        badgeText: String? = null,
        badgeColorRes: Int = R.color.osmo_muted,
        badgeBgRes: Int = R.drawable.bg_chip_muted,
        isLast: Boolean = false,
        onClick: (() -> Unit)? = null
    ) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(13), dp(14), dp(13))
            if (onClick != null) {
                isClickable = true
                isFocusable = true
                foreground = ContextCompat.getDrawable(context, R.drawable.card_ripple)
                setOnClickListener { onClick() }
            }
        }
        val meta = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(10)
            }
        }
        meta.addView(TextView(this).apply {
            text = title
            setTextColor(ContextCompat.getColor(context, R.color.osmo_ink))
            textSize = 13.5f
            setTypeface(typeface, Typeface.BOLD)
        })
        if (!subtitle.isNullOrEmpty()) {
            meta.addView(TextView(this).apply {
                text = subtitle
                setTextColor(ContextCompat.getColor(context, R.color.osmo_muted))
                textSize = 12f
                setLineSpacing(dp(2).toFloat(), 1f)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(2) }
            })
        }
        row.addView(meta)

        if (badgeText != null) {
            row.addView(TextView(this).apply {
                text = badgeText
                setTextColor(ContextCompat.getColor(context, badgeColorRes))
                setBackgroundResource(badgeBgRes)
                textSize = 10.5f
                setTypeface(typeface, Typeface.BOLD)
                setPadding(dp(9), dp(4), dp(9), dp(4))
            })
        } else {
            if (trailingText != null) {
                row.addView(TextView(this).apply {
                    text = trailingText
                    setTextColor(ContextCompat.getColor(context, R.color.osmo_ink))
                    textSize = 12.5f
                    setTypeface(typeface, Typeface.BOLD)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { marginEnd = dp(6) }
                })
            }
            if (trailingIconRes != null) {
                row.addView(ImageView(this).apply {
                    setImageResource(trailingIconRes)
                    setColorFilter(ContextCompat.getColor(context, R.color.osmo_muted))
                    layoutParams = LinearLayout.LayoutParams(dp(16), dp(16))
                })
            }
        }
        container.addView(row)
        if (!isLast) {
            container.addView(View(this).apply {
                setBackgroundColor(ContextCompat.getColor(context, R.color.osmo_track))
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
            })
        }
    }

    private fun addInfoCard(title: String?, body: String, bottomMarginDp: Int = 12, centered: Boolean = false) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            if (centered) gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundResource(R.drawable.bg_card_neutral)
            setPadding(dp(14), dp(14), dp(14), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(bottomMarginDp) }
        }
        if (!title.isNullOrEmpty()) {
            card.addView(TextView(this).apply {
                text = title
                setTextColor(ContextCompat.getColor(context, R.color.osmo_ink))
                textSize = 13.5f
                setTypeface(typeface, Typeface.BOLD)
                if (centered) gravity = Gravity.CENTER_HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(6) }
            })
        }
        card.addView(TextView(this).apply {
            text = body
            setTextColor(ContextCompat.getColor(context, R.color.osmo_muted))
            textSize = 12.5f
            if (centered) gravity = Gravity.CENTER_HORIZONTAL
            setLineSpacing(dp(3).toFloat(), 1f)
        })
        content.addView(card)
    }

    private fun makeLogToggleButton(): View {
        val recording = FileLog.isOn()
        val btn = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(if (recording) R.drawable.bg_btn_log_stop else R.drawable.bg_btn_tonal_sm)
            setPadding(dp(11), dp(7), dp(11), dp(7))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                val logPrefs = getSharedPreferences("osmosis", Context.MODE_PRIVATE)
                if (FileLog.isOn()) {
                    val saved = FileLog.currentFile()
                    FileLog.stop()
                    logPrefs.edit().putBoolean("save_logs", false).apply()
                    if (saved != null && saved.exists() && saved.length() > 0) {
                        shareLogFile(saved)
                    } else {
                        UiFeedback.show(this@SettingsActivity, getString(R.string.logs_saved))
                    }
                } else {
                    logPrefs.edit().putBoolean("save_logs", true).apply()
                    FileLog.start(this@SettingsActivity)
                }
                render(Page.MAIN)
            }
        }
        val fg = ContextCompat.getColor(this, if (recording) R.color.osmo_danger else R.color.osmo_ink)
        btn.addView(ImageView(this).apply {
            setImageResource(if (recording) R.drawable.ic_lucide_stop else R.drawable.ic_lucide_play)
            setColorFilter(fg)
            layoutParams = LinearLayout.LayoutParams(dp(13), dp(13)).apply { marginEnd = dp(5) }
        })
        btn.addView(TextView(this).apply {
            text = getString(if (recording) R.string.btn_stop else R.string.btn_start)
            setTextColor(fg)
            textSize = 12.5f
            setTypeface(typeface, Typeface.BOLD)
        })
        return btn
    }

    private fun renderMain() {
        titleView.text = getString(R.string.settings_title)
        val versionName = try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: "1.0"
        } catch (_: Exception) {
            "1.0"
        }

        addSectionLabel(getString(R.string.settings_title))
        addSlabCard(
            R.drawable.ic_lucide_sliders,
            getString(R.string.general_settings),
            getString(R.string.general_settings_sub),
            onClick = { navigateTo(Page.GENERAL) }
        )
        addSlabCard(
            R.drawable.ic_lucide_file_text,
            getString(R.string.diagnostic_logs),
            if (FileLog.isOn()) getString(R.string.logs_recording_sub) else getString(R.string.logs_tap_start_sub),
            trailingView = makeLogToggleButton()
        )

        addSectionLabel(getString(R.string.section_about))
        addSlabCard(
            R.drawable.ic_lucide_info,
            getString(R.string.about_app_short),
            getString(R.string.version_label, versionName),
            onClick = { navigateTo(Page.ABOUT) }
        )
        addSlabCard(
            R.drawable.ic_lucide_camera,
            getString(R.string.supported_devices),
            getString(R.string.supported_devices_sub),
            onClick = { navigateTo(Page.DEVICES) }
        )
        addSlabCard(
            R.drawable.ic_lucide_shield,
            getString(R.string.privacy_and_legal),
            getString(R.string.privacy_and_legal_sub),
            onClick = { navigateTo(Page.LEGAL) }
        )

        addSectionLabel(getString(R.string.section_creator))
        addSlabCard(
            R.drawable.ic_lucide_user,
            getString(R.string.creator_about_me),
            getString(R.string.creator_about_me_sub),
            trailingIconRes = R.drawable.ic_lucide_external_link,
            onClick = { openUrl("https://solidbilla.com/about/") }
        )
        addSlabCard(
            R.drawable.ic_lucide_layers,
            getString(R.string.creator_other_apps),
            getString(R.string.creator_other_apps_sub),
            trailingIconRes = R.drawable.ic_lucide_external_link,
            onClick = { openUrl("https://solidbilla.com/foundry/") }
        )
        addSlabCard(
            R.drawable.ic_lucide_coffee,
            getString(R.string.creator_kofi),
            getString(R.string.creator_kofi_sub),
            trailingIconRes = R.drawable.ic_lucide_external_link,
            onClick = { openUrl("https://ko-fi.com/shreyanshgaurav") }
        )
    }

    private fun renderGeneral() {
        titleView.text = getString(R.string.general_settings)

        val isList = prefs.getString(KEY_DEFAULT_VIEW, "grid") == "list"
        val sortKey = prefs.getString(KEY_DEFAULT_SORT, "date_desc") ?: "date_desc"
        val sortLabel = when (sortKey) {
            "date_asc" -> getString(R.string.sort_oldest)
            "size_desc" -> getString(R.string.sort_largest)
            "name_asc" -> getString(R.string.sort_name_az)
            else -> getString(R.string.sort_newest)
        }
        addSectionLabel(getString(R.string.tab_gallery))
        makeGroupedCard().also { card ->
            addGroupedRow(
                card,
                getString(R.string.default_gallery_view),
                trailingText = getString(if (isList) R.string.view_list else R.string.view_grid),
                trailingIconRes = R.drawable.ic_lucide_chevron_right,
                onClick = { showDefaultViewSheet() }
            )
            addGroupedRow(
                card,
                getString(R.string.default_sort_order),
                trailingText = sortLabel,
                trailingIconRes = R.drawable.ic_lucide_chevron_right,
                isLast = true,
                onClick = { showDefaultSortSheet() }
            )
            content.addView(card)
        }

        val hapticsOn = prefs.getBoolean(KEY_HAPTIC_FEEDBACK, true)
        val loopVideoOn = prefs.getBoolean(KEY_LOOP_VIDEO, true)
        addSectionLabel(getString(R.string.section_preferences), topMarginDp = 4)
        makeGroupedCard().also { card ->
            fun addToggleRow(title: String, subtitle: String, checked: Boolean, isLast: Boolean, onToggle: (View) -> Unit) {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(14), dp(12), dp(12), dp(12))
                    isClickable = true
                    isFocusable = true
                    foreground = ContextCompat.getDrawable(context, R.drawable.card_ripple)
                }
                val meta = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginEnd = dp(10)
                    }
                }
                meta.addView(TextView(this).apply {
                    text = title
                    setTextColor(ContextCompat.getColor(context, R.color.osmo_ink))
                    textSize = 13.5f
                    setTypeface(typeface, Typeface.BOLD)
                })
                meta.addView(TextView(this).apply {
                    text = subtitle
                    setTextColor(ContextCompat.getColor(context, R.color.osmo_muted))
                    textSize = 12f
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = dp(2) }
                })
                val sw = MaterialSwitch(this).apply {
                    isChecked = checked
                    isClickable = false
                    isFocusable = false
                    scaleX = 0.85f
                    scaleY = 0.85f
                    thumbTintList = android.content.res.ColorStateList.valueOf(
                        ContextCompat.getColor(context, if (checked) R.color.osmo_on_accent else R.color.osmo_ink)
                    )
                    trackTintList = android.content.res.ColorStateList.valueOf(
                        ContextCompat.getColor(context, if (checked) R.color.osmo_accent else R.color.osmo_track)
                    )
                }
                row.addView(meta)
                row.addView(sw)
                row.setOnClickListener { onToggle(row) }
                card.addView(row)
                if (!isLast) {
                    card.addView(View(this).apply {
                        setBackgroundColor(ContextCompat.getColor(context, R.color.osmo_track))
                        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
                    })
                }
            }
            addToggleRow(
                getString(R.string.haptic_feedback),
                getString(R.string.haptic_feedback_sub),
                hapticsOn,
                isLast = false
            ) { row ->
                val next = !prefs.getBoolean(KEY_HAPTIC_FEEDBACK, true)
                prefs.edit().putBoolean(KEY_HAPTIC_FEEDBACK, next).apply()
                if (next) row.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                render(Page.GENERAL)
            }
            addToggleRow(
                getString(R.string.loop_video),
                getString(R.string.loop_video_sub),
                loopVideoOn,
                isLast = true
            ) { row ->
                val next = !prefs.getBoolean(KEY_LOOP_VIDEO, true)
                prefs.edit().putBoolean(KEY_LOOP_VIDEO, next).apply()
                if (prefs.getBoolean(KEY_HAPTIC_FEEDBACK, true)) {
                    row.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                }
                render(Page.GENERAL)
            }
            content.addView(card)
        }

        addSectionLabel(getString(R.string.section_storage), topMarginDp = 4)
        val cacheSizeView = TextView(this).apply {
            text = "…"
            setTextColor(ContextCompat.getColor(context, R.color.osmo_ink))
            textSize = 12.5f
            setTypeface(typeface, Typeface.BOLD)
        }
        makeGroupedCard().also { card ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(13), dp(14), dp(13))
                isClickable = true
                isFocusable = true
                foreground = ContextCompat.getDrawable(context, R.drawable.card_ripple)
            }
            val meta = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(10)
                }
            }
            meta.addView(TextView(this).apply {
                text = getString(R.string.clear_thumb_cache)
                setTextColor(ContextCompat.getColor(context, R.color.osmo_ink))
                textSize = 13.5f
                setTypeface(typeface, Typeface.BOLD)
            })
            meta.addView(TextView(this).apply {
                text = getString(R.string.clear_thumb_cache_sub)
                setTextColor(ContextCompat.getColor(context, R.color.osmo_muted))
                textSize = 12f
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(2) }
            })
            row.addView(meta)
            row.addView(cacheSizeView)
            row.setOnClickListener {
                if (prefs.getBoolean(KEY_HAPTIC_FEEDBACK, true)) {
                    row.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                }
                Thread {
                    dev.konraditurbe.osmosis.net.ImageLoader.clearCaches(applicationContext)
                    runOnUiThread {
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        cacheSizeView.text = formatBytesShort(0L)
                        UiFeedback.show(this@SettingsActivity, getString(R.string.thumb_cache_cleared))
                    }
                }.start()
            }
            card.addView(row)
            content.addView(card)
        }
        Thread {
            val bytes = dirSizeBytes(cacheDir)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                cacheSizeView.text = formatBytesShort(bytes)
            }
        }.start()
    }

    private fun showDefaultSortSheet() {
        val d = BlurredBottomSheetDialog(this)
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ContextCompat.getColor(context, R.color.osmo_bar_bg))
            setPadding(dp(18), dp(10), dp(18), dp(22))
        }
        wrap.addView(View(this).apply {
            setBackgroundColor(ContextCompat.getColor(context, R.color.osmo_track))
            layoutParams = LinearLayout.LayoutParams(dp(38), dp(4)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(16)
            }
        })
        wrap.addView(TextView(this).apply {
            text = getString(R.string.default_sort_order)
            setTextColor(ContextCompat.getColor(context, R.color.osmo_ink))
            textSize = 18f
            setTypeface(typeface, Typeface.BOLD)
        })
        wrap.addView(TextView(this).apply {
            text = getString(R.string.default_sort_order_sub)
            setTextColor(ContextCompat.getColor(context, R.color.osmo_muted))
            textSize = 12.5f
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(4)
                bottomMargin = dp(14)
            }
        })

        val current = prefs.getString(KEY_DEFAULT_SORT, "date_desc") ?: "date_desc"
        val options = listOf(
            "date_desc" to getString(R.string.sort_newest),
            "date_asc" to getString(R.string.sort_oldest),
            "size_desc" to getString(R.string.sort_largest),
            "name_asc" to getString(R.string.sort_name_az)
        )
        options.forEachIndexed { idx, (key, label) ->
            val active = key == current
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundResource(if (active) R.drawable.bg_card_option_active else R.drawable.bg_card_option_idle)
                setPadding(dp(14), dp(13), dp(14), dp(13))
                isClickable = true
                isFocusable = true
                foreground = ContextCompat.getDrawable(context, R.drawable.card_ripple)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { if (idx < options.lastIndex) bottomMargin = dp(8) }
                setOnClickListener {
                    prefs.edit().putString(KEY_DEFAULT_SORT, key).apply()
                    if (prefs.getBoolean(KEY_HAPTIC_FEEDBACK, true)) {
                        performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                    }
                    d.dismiss()
                    render(Page.GENERAL)
                }
            }
            row.addView(TextView(this).apply {
                text = label
                setTextColor(ContextCompat.getColor(context, R.color.osmo_ink))
                textSize = 14f
                setTypeface(typeface, Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            if (active) {
                row.addView(ImageView(this).apply {
                    setImageResource(R.drawable.ic_check)
                    setColorFilter(ContextCompat.getColor(context, R.color.osmo_accent))
                    layoutParams = LinearLayout.LayoutParams(dp(18), dp(18))
                })
            }
            wrap.addView(row)
        }
        d.setContentView(wrap)
        d.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        d.behavior.skipCollapsed = true
        d.show()
    }

    private fun dirSizeBytes(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        var total = 0L
        dir.listFiles()?.forEach { f ->
            total += if (f.isDirectory) dirSizeBytes(f) else f.length()
        }
        return total
    }

    private fun deleteDirContents(dir: File?) {
        if (dir == null || !dir.exists()) return
        dir.listFiles()?.forEach { f ->
            if (f.isDirectory) f.deleteRecursively() else f.delete()
        }
    }

    private fun formatBytesShort(bytes: Long): String = when {
        bytes >= 1_073_741_824L -> String.format(java.util.Locale.US, "%.2f GB", bytes / 1_073_741_824.0)
        bytes >= 1_048_576L -> String.format(java.util.Locale.US, "%.0f MB", bytes / 1_048_576.0)
        bytes >= 1_024L -> String.format(java.util.Locale.US, "%.0f KB", bytes / 1_024.0)
        else -> "$bytes B"
    }

    private fun showDefaultViewSheet() {
        val d = BlurredBottomSheetDialog(this)
        val v = LayoutInflater.from(this).inflate(R.layout.sheet_default_view, null)
        d.setContentView(v)
        d.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        d.behavior.skipCollapsed = true

        val current = prefs.getString(KEY_DEFAULT_VIEW, "grid")
        val isGrid = current != "list"

        fun applyChoice(gridSelected: Boolean) {
            v.findViewById<View>(R.id.optGrid).setBackgroundResource(
                if (gridSelected) R.drawable.bg_card_option_active else R.drawable.bg_card_option_idle
            )
            v.findViewById<View>(R.id.optList).setBackgroundResource(
                if (!gridSelected) R.drawable.bg_card_option_active else R.drawable.bg_card_option_idle
            )
            v.findViewById<ImageView>(R.id.optGridIcon).setColorFilter(
                ContextCompat.getColor(this, if (gridSelected) R.color.osmo_accent else R.color.osmo_ink)
            )
            v.findViewById<ImageView>(R.id.optListIcon).setColorFilter(
                ContextCompat.getColor(this, if (!gridSelected) R.color.osmo_accent else R.color.osmo_ink)
            )
            v.findViewById<View>(R.id.optGridCheck).visibility = if (gridSelected) View.VISIBLE else View.INVISIBLE
            v.findViewById<View>(R.id.optListCheck).visibility = if (!gridSelected) View.VISIBLE else View.INVISIBLE
        }

        applyChoice(isGrid)

        v.findViewById<View>(R.id.optGrid).setOnClickListener {
            prefs.edit().putString(KEY_DEFAULT_VIEW, "grid").apply()
            d.dismiss()
            render(Page.GENERAL)
        }
        v.findViewById<View>(R.id.optList).setOnClickListener {
            prefs.edit().putString(KEY_DEFAULT_VIEW, "list").apply()
            d.dismiss()
            render(Page.GENERAL)
        }
        d.show()
    }

    private fun renderAbout() {
        titleView.text = getString(R.string.about_app_short)
        val versionName = try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: "1.0"
        } catch (_: Exception) {
            "1.0"
        }

        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(16), 0, dp(20))
        }
        val logoBadge = FrameLayout(this).apply {
            setBackgroundResource(R.drawable.bg_about_logo_badge)
            layoutParams = LinearLayout.LayoutParams(dp(72), dp(72)).apply { bottomMargin = dp(12) }
        }
        logoBadge.addView(ImageView(this).apply {
            setImageResource(R.drawable.tessersync_logo)
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = FrameLayout.LayoutParams(dp(50), dp(50), Gravity.CENTER)
        })
        hero.addView(logoBadge)
        hero.addView(TextView(this).apply {
            text = getString(R.string.app_name)
            setTextColor(ContextCompat.getColor(context, R.color.osmo_ink))
            textSize = 20f
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        })
        hero.addView(TextView(this).apply {
            text = getString(R.string.version_label, versionName)
            setTextColor(ContextCompat.getColor(context, R.color.osmo_muted))
            setBackgroundResource(R.drawable.bg_chip_muted)
            textSize = 11.5f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(10), dp(4), dp(10), dp(4))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
        })
        hero.addView(TextView(this).apply {
            text = getString(R.string.about_req_line)
            setTextColor(ContextCompat.getColor(context, R.color.osmo_muted))
            textSize = 11.5f
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        })
        content.addView(hero)

        addInfoCard(
            getString(R.string.about_why_title),
            getString(R.string.about_why_body),
            bottomMarginDp = 4,
            centered = true
        )

        addSectionLabel(getString(R.string.section_source_credits), topMarginDp = 14)
        addSlabCard(
            R.drawable.ic_lucide_layers,
            getString(R.string.tessersync_github),
            "gaurav9372/TesserSync",
            trailingIconRes = R.drawable.ic_lucide_external_link,
            onClick = { openUrl("https://github.com/gaurav9372/TesserSync") }
        )
        addSlabCard(
            R.drawable.ic_lucide_heart,
            getString(R.string.forked_from_osmosis),
            "KonradIT/osmosis (MIT License)",
            trailingIconRes = R.drawable.ic_lucide_external_link,
            onClick = { openUrl("https://github.com/KonradIT/osmosis") }
        )
        addSlabCard(
            R.drawable.ic_lucide_user,
            getString(R.string.contributors_and_credits),
            getString(R.string.contributors_sub),
            onClick = { navigateTo(Page.CONTRIBUTORS) }
        )
    }

    private fun renderDevices() {
        titleView.text = getString(R.string.supported_devices)

        addSectionLabel("Verified on Hardware")
        makeGroupedCard().also { card ->
            val items = listOf(
                "Osmo Action 5 Pro" to "Also Xtra Edge Pro",
                "Osmo Action 6" to "Camera",
                "Osmo Action 4" to "Camera",
                "Osmo Nano" to "Camera",
                "Osmo Pocket 3" to "Also Xtra Muse",
                "Osmo Pocket 4 / 4 Pro" to "Camera",
                "DJI Mavic 3" to "QuickTransfer drone"
            )
            items.forEachIndexed { idx, (name, sub) ->
                addGroupedRow(
                    card, name, sub,
                    badgeText = "Verified",
                    badgeColorRes = R.color.osmo_green,
                    badgeBgRes = R.drawable.bg_pill_green,
                    isLast = idx == items.lastIndex
                )
            }
            content.addView(card)
        }

        addSectionLabel("In Progress", topMarginDp = 4)
        makeGroupedCard().also { card ->
            val items = listOf(
                "Osmo Action 2 / 3" to "Camera",
                "DJI Neo 2" to "QuickTransfer drone",
                "DJI Mini 3" to "QuickTransfer drone"
            )
            items.forEachIndexed { idx, (name, sub) ->
                addGroupedRow(
                    card, name, sub,
                    badgeText = "Started",
                    badgeColorRes = R.color.osmo_accent,
                    badgeBgRes = R.drawable.bg_home_icon_badge,
                    isLast = idx == items.lastIndex
                )
            }
            content.addView(card)
        }

        addSectionLabel("Untested & Notes", topMarginDp = 4)
        makeGroupedCard().also { card ->
            val items = listOf(
                Triple("Xtra Atto / Edge", "Should work", "Untested"),
                Triple("Osmo 360", "Needs Mimo for 360° rendering", "Unplanned"),
                Triple("Osmo Action 1", "Uses a different offload protocol", "Separate")
            )
            items.forEachIndexed { idx, (name, sub, badge) ->
                addGroupedRow(
                    card, name, sub,
                    badgeText = badge,
                    badgeColorRes = R.color.osmo_muted,
                    badgeBgRes = R.drawable.bg_chip_muted,
                    isLast = idx == items.lastIndex
                )
            }
            content.addView(card)
        }

        addInfoCard(
            "Xtra Rebadges",
            "Edge Pro = Action 5 Pro · Atto = Nano · Edge = Action 4 · Muse = Pocket 3."
        )
    }

    private fun renderContributors() {
        titleView.text = getString(R.string.contributors_and_credits)

        addInfoCard(
            getString(R.string.special_thanks_title),
            getString(R.string.special_thanks_body)
        )

        addSectionLabel("Maintainers", topMarginDp = 4)
        makeGroupedCard().also { card ->
            val items = listOf(
                Triple("Shreyansh Gaurav", "TesserSync maintainer & redesign", "https://github.com/gaurav9372/TesserSync"),
                Triple("KonradIT", "Creator of osmosis (upstream MIT repo)", "https://github.com/KonradIT/osmosis")
            )
            items.forEachIndexed { i, (n, r, u) ->
                addGroupedRow(card, n, r, trailingIconRes = R.drawable.ic_lucide_external_link, isLast = i == items.lastIndex) { openUrl(u) }
            }
            content.addView(card)
        }

        addSectionLabel("Upstream Code Contributors", topMarginDp = 4)
        makeGroupedCard().also { card ->
            val items = listOf(
                Triple("@helemazuba-boop", "Upstream osmosis contributor", "https://github.com/helemazuba-boop"),
                Triple("@balazstanka", "Upstream osmosis contributor", "https://github.com/balazstanka"),
                Triple("@ImaginaryResources", "Upstream osmosis contributor", "https://github.com/ImaginaryResources"),
                Triple("@MrYogurt", "Upstream osmosis contributor", "https://github.com/MrYogurt"),
                Triple("@aveao", "Upstream osmosis contributor · Action 4", "https://github.com/aveao")
            )
            items.forEachIndexed { i, (n, r, u) ->
                addGroupedRow(card, n, r, trailingIconRes = R.drawable.ic_lucide_external_link, isLast = i == items.lastIndex) { openUrl(u) }
            }
            content.addView(card)
        }

        addSectionLabel("Reverse Engineering & Protocol", topMarginDp = 4)
        makeGroupedCard().also { card ->
            val items = listOf(
                Triple("o-gs (DJI OGs)", "Original DUML reverse engineering", "https://github.com/o-gs"),
                Triple("dimadesu/dji-remote", "DjiCrc implementation", "https://github.com/dimadesu/dji-remote"),
                Triple("xaionaro-go/djictl", "RTMP livestream commands", "https://github.com/xaionaro-go/djictl"),
                Triple("dji-sdk/Osmo-GPS-Controller-Demo", "R-SDK accessory & GPS Sync reference", "https://github.com/dji-sdk/Osmo-GPS-Controller-Demo"),
                Triple("SemiConscious/osmo-download", "Protocol research", "https://github.com/SemiConscious/osmo-download"),
                Triple("sniffingpickles/DJI-Wifi-Connect", "Wi-Fi connection research", "https://github.com/sniffingpickles/DJI-Wifi-Connect"),
                Triple("yigitkonur/lib-osmo-ble", "BLE protocol research", "https://github.com/yigitkonur/lib-osmo-ble"),
                Triple("samuelsadok/dji_protocol", "Protocol research", "https://github.com/samuelsadok/dji_protocol"),
                Triple("xaionaro/reverse-engineering-dji", "Reverse engineering notes", "https://github.com/xaionaro/reverse-engineering-dji")
            )
            items.forEachIndexed { i, (n, r, u) ->
                addGroupedRow(card, n, r, trailingIconRes = R.drawable.ic_lucide_external_link, isLast = i == items.lastIndex) { openUrl(u) }
            }
            content.addView(card)
        }

        addSectionLabel("Hardware Testers", topMarginDp = 4)
        makeGroupedCard().also { card ->
            val items = listOf(
                Triple("Rhoenschrat", "Early hardware tester", "https://www.rhoenschrat.de/"),
                Triple("Juan Irache", "Early hardware tester", "https://github.com/JuanIrache"),
                Triple("GetHypoxic", "Early hardware tester", "https://gethypoxic.com/"),
                Triple("@aveao", "Osmo Action 4 verification", "https://github.com/aveao"),
                Triple("@qdt2k2", "Osmo Action 1 testing", "https://github.com/qdt2k2"),
                Triple("@matthewgrzegorczyk", "Osmo Action 1 testing", "https://github.com/matthewgrzegorczyk")
            )
            items.forEachIndexed { i, (n, r, u) ->
                addGroupedRow(card, n, r, trailingIconRes = R.drawable.ic_lucide_external_link, isLast = i == items.lastIndex) { openUrl(u) }
            }
            content.addView(card)
        }
    }

    private fun renderLegal() {
        titleView.text = getString(R.string.privacy_and_legal)
        makeGroupedCard().also { card ->
            addGroupedRow(
                card,
                getString(R.string.privacy_policy),
                getString(R.string.opens_online_policy),
                trailingIconRes = R.drawable.ic_lucide_external_link,
                onClick = { openUrl(PRIVACY_URL) }
            )
            addGroupedRow(
                card,
                getString(R.string.terms_disclaimer),
                getString(R.string.opens_online_terms),
                trailingIconRes = R.drawable.ic_lucide_external_link,
                onClick = { openUrl(TERMS_URL) }
            )
            addGroupedRow(
                card,
                getString(R.string.open_source_licenses),
                getString(R.string.open_source_licenses_sub),
                trailingIconRes = R.drawable.ic_lucide_chevron_right,
                isLast = true,
                onClick = { navigateTo(Page.LICENSES) }
            )
            content.addView(card)
        }
    }

    private fun renderLicenses() {
        titleView.text = getString(R.string.open_source_licenses)
        addInfoCard(
            "KonradIT / osmosis (MIT License)",
            "TesserSync is a redesigned fork based on the open-source osmosis project by KonradIT. Original copyright and MIT License terms apply to inherited protocol and codebase components."
        )
        addInfoCard(
            "UI & Media Libraries",
            "• AndroidX & Material Components (Apache 2.0)\n" +
                "• Kotlin Coroutines (Apache 2.0)\n" +
                "• OkHttp (Apache 2.0)\n" +
                "• Coil (Apache 2.0)\n" +
                "• Media3 / ExoPlayer (Apache 2.0)\n" +
                "• Lucide Icons (ISC License)"
        )
    }

    private fun shareLogFile(file: File) {
        Thread {
            runCatching {
                val baseCache = externalCacheDir ?: cacheDir
                val dir = File(baseCache, "shared_logs").apply { mkdirs() }
                // Keep only the latest staged archive so cache never piles up.
                dir.listFiles()?.forEach { it.delete() }
                val gz = File(dir, "${file.name}.gz")
                java.util.zip.GZIPOutputStream(gz.outputStream().buffered()).use { out ->
                    file.inputStream().buffered().use { it.copyTo(out) }
                }
                val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", gz)
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "application/gzip"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, getString(R.string.logs_email_subject, file.name))
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    startActivity(Intent.createChooser(intent, getString(R.string.share_logs_chooser)))
                }
            }.onFailure { t ->
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    UiFeedback.show(this, getString(R.string.share_logs_failed, t.message ?: "error"), longDuration = true)
                }
            }
        }.start()
    }

    private fun openUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            UiFeedback.show(this, "Could not open link")
        }
    }

    companion object {
        const val PREFS_NAME = "tessersync_prefs"
        const val KEY_DEFAULT_VIEW = "default_gallery_view"
        const val KEY_DEFAULT_SORT = "default_sort_order"
        const val KEY_HAPTIC_FEEDBACK = "haptic_feedback"
        const val KEY_LOOP_VIDEO = "loop_video"
        const val PRIVACY_URL = "https://tessersync.vercel.app/privacy"
        const val TERMS_URL = "https://tessersync.vercel.app/terms"
    }
}
