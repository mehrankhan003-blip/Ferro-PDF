package com.pdftoolkit.rustapp

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.text.Editable
import android.text.Spannable
import android.text.SpannableString
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.core.graphics.ColorUtils
import androidx.core.view.WindowCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Whitish premium UI built natively in Kotlin — Apple/iLovePDF clarity:
 * near-white background (#FAFAFC), white cards with soft shadows, one
 * red-coral brand gradient, colourful gradient icon tiles with real
 * vector glyphs (see [GlyphView]), floating pill bottom navigation
 * (Home / Tools / Recent / About), a gradient privacy hero, quick-tool
 * rail, recent-files history (stored only on this phone), a processing
 * overlay with an animated progress ring and a celebratory success card.
 *
 * All document work runs in the Rust pdfcore engine via [PdfNative] on a
 * background thread. The app declares no INTERNET permission: files
 * physically cannot leave the device.
 */
class MainActivity : AppCompatActivity() {

    // Design system — whitish premium
    private val bg = Color.parseColor("#FAFAFC")
    private val surface = Color.WHITE
    private val surface2 = Color.parseColor("#F3F4F8")
    private val stroke = Color.parseColor("#E8EAF1")
    private val textMain = Color.parseColor("#111318")   // ink
    private val textMuted = Color.parseColor("#6B7280")
    private val textFaint = Color.parseColor("#9AA1B1")
    private val brandStart = Color.parseColor("#FF3B30")
    private val brandEnd = Color.parseColor("#FF7A45")
    private val brandTint = Color.parseColor("#FFF0EC")
    private val rustDot = Color.parseColor("#E85D1F")
    private val green = Color.parseColor("#16A34A")
    private val greenTint = Color.parseColor("#EAF7EF")
    private val redTint = Color.parseColor("#FDECEA")
    private val infoTint = Color.parseColor("#EDF2FF")

    private val executor = Executors.newSingleThreadExecutor()

    private enum class Tab { HOME, TOOLS, RECENT, ABOUT }

    private var currentTab = Tab.HOME
    private var currentTool: Tool? = null
    private var selectedCategory = "All"
    private var searchQuery = ""

    private data class PickedFile(val uri: Uri, val name: String, val size: Long)
    private data class OutputFile(val name: String, val bytes: ByteArray, val mime: String)
    private data class HistoryItem(
        val toolTitle: String, val fileName: String, val size: Long, val time: Long
    )

    private var picked: List<PickedFile> = emptyList()
    private var outputs: List<OutputFile> = emptyList()
    private var fieldViews: Map<String, EditText> = emptyMap()

    // Tool-screen widgets kept for updates
    private var filesContainer: LinearLayout? = null
    private var infoLabel: TextView? = null
    private var overlay: FrameLayout? = null
    private var statusLabel: TextView? = null
    private var resultCard: LinearLayout? = null
    private var resultCheck: FrameLayout? = null
    private var resultLabel: TextView? = null
    private var resultSubLabel: TextView? = null
    private var resultText: TextView? = null
    private var runButton: LinearLayout? = null
    private var busy = false

    private val pickMultiple =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isNotEmpty()) onFilesPicked(uris)
        }
    private val pickSingle =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) onFilesPicked(listOf(uri))
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    busy -> Unit // never interrupt the Rust engine mid-job
                    currentTool != null -> showTab(currentTab)
                    currentTab != Tab.HOME -> showTab(Tab.HOME)
                    else -> finish()
                }
            }
        })
        showTab(Tab.HOME)
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }

    // ------------------------------------------------------------- helpers

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun dpF(v: Float): Float = v * resources.displayMetrics.density

    private fun rounded(fill: Int, radiusDp: Int, strokeColor: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radiusDp).toFloat()
            setColor(fill)
            if (strokeColor != null) setStroke(dp(1), strokeColor)
        }

    private fun gradient(start: Int, end: Int, radiusDp: Int = 0): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(start, end)).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radiusDp).toFloat()
        }

    private fun brandGradient(radiusDp: Int): GradientDrawable =
        gradient(brandStart, brandEnd, radiusDp)

    private fun circle(fill: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(fill)
    }

    /** Soft, correctly-shaped shadow for a rounded card. */
    private fun shadow(view: View, radiusDp: Int, elevationDp: Float = 2f) {
        view.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) {
                val r = minOf(dp(radiusDp).toFloat(), minOf(v.width, v.height) / 2f)
                outline.setRoundRect(0, 0, v.width, v.height, r)
            }
        }
        view.elevation = dpF(elevationDp)
    }

    /** Material ripple clipped to the same rounded shape as the content. */
    private fun ripple(content: GradientDrawable, radiusDp: Int): RippleDrawable =
        RippleDrawable(
            ColorStateList.valueOf(ColorUtils.setAlphaComponent(textMain, 22)),
            content,
            rounded(Color.WHITE, radiusDp)
        )

    /** Gentle press-scale feedback; returns false so clicks still fire. */
    @SuppressLint("ClickableViewAccessibility")
    private fun pressScale(view: View, scale: Float = 0.97f) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN ->
                    v.animate().scaleX(scale).scaleY(scale).setDuration(90).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    v.animate().scaleX(1f).scaleY(1f).setDuration(150).start()
            }
            false
        }
    }

    private fun label(
        text: String, sizeSp: Float, color: Int, bold: Boolean = false
    ): TextView = TextView(this).apply {
        this.text = text
        textSize = sizeSp
        setTextColor(color)
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        includeFontPadding = false
    }

    private fun lp(
        width: Int = ViewGroup.LayoutParams.MATCH_PARENT,
        height: Int = ViewGroup.LayoutParams.WRAP_CONTENT,
        top: Int = 0, bottom: Int = 0, start: Int = 0, end: Int = 0
    ): LinearLayout.LayoutParams = LinearLayout.LayoutParams(width, height).apply {
        setMargins(dp(start), dp(top), dp(end), dp(bottom))
    }

    private fun glyph(name: String, sizeDp: Int, color: Int, strokeUnits: Float = 2f): GlyphView =
        GlyphView(this, name, color, strokeUnits).apply {
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
        }

    /** Vivid gradient tile with the tool's real white glyph centred in it. */
    private fun toolTile(tool: Tool, sizeDp: Int, radiusDp: Int, glyphDp: Int): FrameLayout =
        FrameLayout(this).apply {
            background = gradient(tool.colorStart, tool.colorEnd, radiusDp)
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
            shadow(this, radiusDp, 3f)
            addView(GlyphView(this@MainActivity, tool.icon, Color.WHITE, 1.9f).apply {
                layoutParams = FrameLayout.LayoutParams(dp(glyphDp), dp(glyphDp), Gravity.CENTER)
            })
        }

    private fun logoTile(sizeDp: Int, radiusDp: Int): FrameLayout =
        FrameLayout(this).apply {
            background = brandGradient(radiusDp)
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
            shadow(this, radiusDp, 4f)
            addView(GlyphView(this@MainActivity, "logo", Color.WHITE, 1.9f).apply {
                val g = (sizeDp * 0.62f).toInt()
                layoutParams = FrameLayout.LayoutParams(dp(g), dp(g), Gravity.CENTER)
            })
            // Tiny green shield badge — the zero-upload promise, in the mark.
            addView(FrameLayout(this@MainActivity).apply {
                background = gradient(Color.parseColor("#22C55E"), green, 999)
                layoutParams = FrameLayout.LayoutParams(
                    dp(sizeDp / 3), dp(sizeDp / 3), Gravity.BOTTOM or Gravity.END
                ).apply { setMargins(0, 0, dp(2), dp(2)) }
                addView(GlyphView(this@MainActivity, "shield", Color.WHITE, 2.6f).apply {
                    val g = sizeDp / 5
                    layoutParams = FrameLayout.LayoutParams(dp(g), dp(g), Gravity.CENTER)
                })
            })
        }

    private fun toast(message: String) =
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    private fun formatSize(bytes: Long): String = when {
        bytes < 0 -> ""
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${bytes / 1024} KB"
        else -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    }

    private fun setStatus(text: String, color: Int, fill: Int) {
        statusLabel?.apply {
            visibility = View.VISIBLE
            this.text = text
            setTextColor(color)
            background = rounded(fill, 14)
        }
    }

    /** Staggered fade-and-rise entrance. */
    private fun entrance(view: View, index: Int) {
        view.alpha = 0f
        view.translationY = dp(20).toFloat()
        view.animate().alpha(1f).translationY(0f)
            .setStartDelay((index % 10) * 45L).setDuration(340)
            .setInterpolator(DecelerateInterpolator()).start()
    }

    // --------------------------------------------------------------- shell

    /**
     * App shell: scrolling content + floating pill bottom navigation.
     * Tool screens hide the nav so the job gets full focus.
     */
    private fun setShell(content: View, showNav: Boolean) {
        val shell = FrameLayout(this).apply { setBackgroundColor(bg) }
        shell.addView(content, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        if (showNav) {
            shell.addView(bottomNav(), FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(72), Gravity.BOTTOM
            ).apply { setMargins(dp(16), 0, dp(16), dp(14)) })
        }
        // Processing overlay lives above everything on tool screens.
        overlay?.let { shell.addView(it) }
        setContentView(shell)
        content.alpha = 0f
        content.translationY = dp(10).toFloat()
        content.animate().alpha(1f).translationY(0f).setDuration(260)
            .setInterpolator(DecelerateInterpolator()).start()
    }

    private fun bottomNav(): View {
        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(surface, 999, stroke)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            shadow(this, 999, 10f)
        }
        val items = listOf(
            Tab.HOME to ("home" to "Home"),
            Tab.TOOLS to ("grid" to "Tools"),
            Tab.RECENT to ("clock" to "Recent"),
            Tab.ABOUT to ("info" to "About")
        )
        for ((tab, iconLabel) in items) {
            val (icon, text) = iconLabel
            val selected = tab == currentTab
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = if (selected) rounded(brandTint, 999) else null
                layoutParams = LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, 1f
                )
                isClickable = true
                isFocusable = true
                contentDescription = text
                pressScale(this, 0.94f)
                setOnClickListener { if (tab != currentTab) showTab(tab) }
                if (selected) {
                    scaleX = 0.92f; scaleY = 0.92f
                    animate().scaleX(1f).scaleY(1f).setDuration(260)
                        .setInterpolator(OvershootInterpolator(1.6f)).start()
                }
            }
            item.addView(glyph(
                icon, 23, if (selected) brandStart else textFaint, 2f
            ))
            item.addView(label(
                text, 11f, if (selected) brandStart else textMuted, bold = selected
            ).apply {
                layoutParams = lp(width = ViewGroup.LayoutParams.WRAP_CONTENT, top = 3)
            })
            nav.addView(item)
        }
        return nav
    }

    private fun showTab(tab: Tab) {
        currentTab = tab
        currentTool = null
        picked = emptyList()
        outputs = emptyList()
        overlay = null
        when (tab) {
            Tab.HOME -> showHome()
            Tab.TOOLS -> showTools()
            Tab.RECENT -> showRecent()
            Tab.ABOUT -> showAbout()
        }
    }

    private fun scrollRoot(bottomPad: Int = 112): Pair<ScrollView, LinearLayout> {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(bg)
            isVerticalScrollBarEnabled = false
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(bottomPad))
        }
        scroll.addView(root)
        return scroll to root
    }

    private fun sectionHeader(
        title: String, actionText: String? = null, action: (() -> Unit)? = null
    ): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = lp(top = 26, bottom = 12)
        }
        row.addView(label(title, 18f, textMain, bold = true).apply {
            letterSpacing = -0.01f
        })
        row.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        })
        if (actionText != null && action != null) {
            val link = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                isClickable = true
                isFocusable = true
                pressScale(this, 0.95f)
                setOnClickListener { action() }
            }
            link.addView(label(actionText, 13f, brandStart, bold = true))
            link.addView(glyph("arrow-right", 15, brandStart, 2.2f).apply {
                (layoutParams as LinearLayout.LayoutParams).marginStart = dp(3)
            })
            row.addView(link)
        }
        return row
    }

    // ---------------------------------------------------------------- home

    private fun greeting(): String {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return when (hour) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            in 17..20 -> "Good evening"
            else -> "Good night"
        }
    }

    private fun showHome() {
        val (scroll, root) = scrollRoot()
        var step = 0

        // Brand header: logo + name (strings.xml — one place to rename)
        // + elegant engine pill.
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        headerRow.addView(logoTile(46, 14))
        val brandTexts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = lp(width = ViewGroup.LayoutParams.WRAP_CONTENT, start = 12)
        }
        brandTexts.addView(label(getString(R.string.app_name), 19f, textMain, bold = true)
            .apply { letterSpacing = -0.01f })
        brandTexts.addView(label("0% Ads • Rust engine on-device", 12f, textMuted).apply {
            layoutParams = lp(top = 2)
        })
        headerRow.addView(brandTexts)
        headerRow.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        })
        val enginePill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(surface, 999, stroke)
            setPadding(dp(10), dp(7), dp(12), dp(7))
            shadow(this, 999, 1.5f)
        }
        enginePill.addView(View(this).apply {
            background = circle(green)
            layoutParams = LinearLayout.LayoutParams(dp(7), dp(7))
        })
        enginePill.addView(label("0% Ads", 11.5f, textMain, bold = true).apply {
            layoutParams = lp(width = ViewGroup.LayoutParams.WRAP_CONTENT, start = 6)
        })
        headerRow.addView(enginePill)
        root.addView(headerRow)
        entrance(headerRow, step++)

        // Greeting + headline
        root.addView(label(greeting(), 14f, textMuted, bold = true).apply {
            layoutParams = lp(top = 26)
        })
        val headline = SpannableString("Every PDF tool.\nZero uploads.").apply {
            setSpan(
                ForegroundColorSpan(brandStart),
                indexOf("Zero"), length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        val headlineView = TextView(this).apply {
            text = headline
            textSize = 33f
            setTextColor(textMain)
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = -0.02f
            setLineSpacing(0f, 1.08f)
            includeFontPadding = false
            layoutParams = lp(top = 6)
        }
        root.addView(headlineView)
        entrance(headlineView, step++)

        // Gradient privacy hero with decorative glass circles
        val hero = FrameLayout(this).apply {
            background = brandGradient(28)
            layoutParams = lp(top = 20)
            shadow(this, 28, 8f)
            isClickable = true
            isFocusable = true
            pressScale(this, 0.99f)
            setOnClickListener { showTab(Tab.ABOUT) }
        }
        // Decorative translucent circles, top-right, clipped by card shape
        shadow(hero, 28, 8f)
        hero.clipToOutline = true
        hero.addView(View(this).apply {
            background = circle(ColorUtils.setAlphaComponent(Color.WHITE, 36))
            layoutParams = FrameLayout.LayoutParams(dp(170), dp(170), Gravity.TOP or Gravity.END)
                .apply { setMargins(0, dp(-70), dp(-46), 0) }
        })
        hero.addView(View(this).apply {
            background = circle(ColorUtils.setAlphaComponent(Color.WHITE, 26))
            layoutParams = FrameLayout.LayoutParams(dp(104), dp(104), Gravity.TOP or Gravity.END)
                .apply { setMargins(0, dp(-24), dp(34), 0) }
        })
        val heroContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(22), dp(22), dp(38))
        }
        val heroTop = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        heroTop.addView(FrameLayout(this).apply {
            background = circle(ColorUtils.setAlphaComponent(Color.WHITE, 52))
            layoutParams = LinearLayout.LayoutParams(dp(60), dp(60))
            addView(GlyphView(this@MainActivity, "shield", Color.WHITE, 2f).apply {
                layoutParams = FrameLayout.LayoutParams(dp(33), dp(33), Gravity.CENTER)
            })
        })
        heroTop.addView(label(
            "Files stay on\nyour own device", 21f, Color.WHITE, bold = true
        ).apply {
            letterSpacing = -0.01f
            setLineSpacing(0f, 1.18f)
            layoutParams = LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
            ).apply { marginStart = dp(16) }
        })
        heroContent.addView(heroTop)
        heroContent.addView(label(
            "0% Ads • Rust engine on-device • No account • Offline",
            13.5f, ColorUtils.setAlphaComponent(Color.WHITE, 225)
        ).apply {
            setLineSpacing(0f, 1.35f)
            layoutParams = lp(top = 16)
        })
        val heroChips = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = lp(top = 16)
        }
        for ((icon, text) in listOf(
            "shield" to "0% Ads", "lock" to "AES-256", "infinity" to "Unlimited"
        )) {
            val chip = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = rounded(ColorUtils.setAlphaComponent(Color.WHITE, 40), 999)
                setPadding(dp(10), dp(6), dp(12), dp(6))
                layoutParams = lp(width = ViewGroup.LayoutParams.WRAP_CONTENT, end = 8)
            }
            chip.addView(GlyphView(this, icon, Color.WHITE, 2.1f).apply {
                layoutParams = LinearLayout.LayoutParams(dp(15), dp(15))
            })
            chip.addView(label(text, 12f, Color.WHITE, bold = true).apply {
                layoutParams = lp(width = ViewGroup.LayoutParams.WRAP_CONTENT, start = 6)
            })
            heroChips.addView(chip)
        }
        heroContent.addView(heroChips)
        hero.addView(heroContent)
        root.addView(hero)
        entrance(hero, step++)

        // Floating search pill — jumps to the Tools tab
        val searchPill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = ripple(rounded(surface, 999, stroke), 999)
            setPadding(dp(18), 0, dp(18), 0)
            layoutParams = lp(top = -28, height = dp(56), start = 8, end = 8)
            shadow(this, 999, 4f)
            isClickable = true
            isFocusable = true
            pressScale(this, 0.99f)
            setOnClickListener { showTab(Tab.TOOLS) }
        }
        searchPill.addView(glyph("search", 21, textFaint, 2f))
        searchPill.addView(label("Search ${Tools.all.size} tools…", 15.5f, textFaint)
            .apply {
                layoutParams = LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                ).apply { marginStart = dp(11) }
            })
        searchPill.addView(FrameLayout(this).apply {
            background = brandGradient(999)
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(36))
            addView(GlyphView(this@MainActivity, "spark", Color.WHITE, 2f).apply {
                layoutParams = FrameLayout.LayoutParams(dp(19), dp(19), Gravity.CENTER)
            })
        })
        root.addView(searchPill)
        entrance(searchPill, step++)

        // Quick tools rail
        root.addView(sectionHeader("Quick tools", "See all") { showTab(Tab.TOOLS) })
        val quickScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = lp(start = -20, end = -20)
        }
        val quickRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(20), dp(2), dp(20), dp(6))
        }
        val quickIds = listOf("merge", "pdf-to-word", "protect", "split", "watermark", "word-to-pdf")
        for ((i, id) in quickIds.withIndex()) {
            val tool = Tools.all.first { it.id == id }
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                background = ripple(rounded(surface, 22, stroke), 22)
                setPadding(dp(15), dp(15), dp(15), dp(14))
                layoutParams = LinearLayout.LayoutParams(dp(112), dp(128))
                    .apply { if (i < quickIds.size - 1) marginEnd = dp(12) }
                isClickable = true
                isFocusable = true
                shadow(this, 22, 3f)
                pressScale(this, 0.96f)
                setOnClickListener { showTool(tool) }
            }
            card.addView(toolTile(tool, 46, 15, 27))
            card.addView(label(tool.title, 13.5f, textMain, bold = true).apply {
                gravity = Gravity.CENTER
                maxLines = 2
                setLineSpacing(0f, 1.15f)
                layoutParams = lp(top = 11)
            })
            quickRow.addView(card)
            entrance(card, step + i)
        }
        quickScroll.addView(quickRow)
        root.addView(quickScroll)
        step += quickIds.size

        // Recent preview (only when there is history)
        val history = loadHistory()
        if (history.isNotEmpty()) {
            root.addView(sectionHeader("Recent", "See all") { showTab(Tab.RECENT) })
            for (item in history.take(3)) {
                root.addView(historyCard(item))
            }
        }

        // Popular tools grid
        root.addView(sectionHeader("Popular tools", "See all") { showTab(Tab.TOOLS) })
        val popular = listOf("merge", "pdf-to-word", "word-to-pdf", "protect", "split", "rotate")
            .map { id -> Tools.all.first { it.id == id } }
        root.addView(toolGrid(popular, step))

        // Footer promise
        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(16), dp(28), dp(16), dp(8))
        }
        footer.addView(glyph("shield", 22, brandStart, 1.9f))
        footer.addView(label(
            "${engineLine()}\n0% Ads • Files stay on your own device.",
            12.5f, textMuted
        ).apply {
            gravity = Gravity.CENTER
            setLineSpacing(0f, 1.35f)
            layoutParams = lp(width = ViewGroup.LayoutParams.WRAP_CONTENT, top = 8)
        })
        root.addView(footer)

        setShell(scroll, showNav = true)
    }

    private fun engineLine(): String =
        if (PdfNative.available) {
            try { PdfNative.nativeVersion() } catch (e: Exception) { "Rust engine ready" }
        } else {
            "Rust engine library missing — build via GitHub Actions"
        }

    // --------------------------------------------------------------- tools

    private fun showTools() {
        val (scroll, root) = scrollRoot()

        root.addView(label("All tools", 30f, textMain, bold = true).apply {
            letterSpacing = -0.02f
        })
        root.addView(label(
            "${Tools.all.size} pro tools • 0% Ads • Files stay on your own device",
            14f, textMuted
        ).apply { layoutParams = lp(top = 6) })

        // Search field
        val searchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(surface, 999, stroke)
            setPadding(dp(18), 0, dp(18), 0)
            layoutParams = lp(top = 18, height = dp(54))
            shadow(this, 999, 3f)
        }
        searchRow.addView(glyph("search", 20, textFaint, 2f))
        val search = EditText(this).apply {
            hint = "Search tools…"
            setHintTextColor(textFaint)
            setTextColor(textMain)
            textSize = 15.5f
            background = null
            isSingleLine = true
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                .apply { marginStart = dp(10) }
            if (searchQuery.isNotEmpty()) setText(searchQuery)
        }
        searchRow.addView(search)
        root.addView(searchRow)

        // Category chips
        val chipScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = lp(top = 16, start = -20, end = -20)
        }
        val chipRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(20), dp(2), dp(20), dp(6))
        }
        chipScroll.addView(chipRow)
        root.addView(chipScroll)

        val gridHolder = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = lp(top = 10)
        }
        root.addView(gridHolder)

        fun renderGrid() {
            gridHolder.removeAllViews()
            val tools = Tools.all.filter { tool ->
                (selectedCategory == "All" || tool.category == selectedCategory) &&
                    (searchQuery.isEmpty() ||
                        tool.title.lowercase().contains(searchQuery) ||
                        tool.subtitle.lowercase().contains(searchQuery) ||
                        tool.category.lowercase().contains(searchQuery))
            }
            if (tools.isEmpty()) {
                gridHolder.addView(emptyState(
                    "search", "No tools found",
                    "Try a different search or category."
                ))
            } else {
                gridHolder.addView(toolGrid(tools, 0))
            }
        }

        fun renderChips() {
            chipRow.removeAllViews()
            for (category in Tools.categories) {
                val selected = category == selectedCategory
                val chip = label(
                    category, 13.5f, if (selected) Color.WHITE else textMuted, bold = true
                ).apply {
                    background = ripple(
                        if (selected) brandGradient(999)
                        else rounded(surface, 999, stroke),
                        999
                    )
                    setPadding(dp(17), dp(10), dp(17), dp(10))
                    layoutParams = lp(width = ViewGroup.LayoutParams.WRAP_CONTENT, end = 8)
                    isClickable = true
                    isFocusable = true
                    if (selected) shadow(this, 999, 4f)
                    pressScale(this, 0.95f)
                    setOnClickListener {
                        selectedCategory = category
                        renderChips()
                        renderGrid()
                    }
                }
                chipRow.addView(chip)
            }
        }

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {
                searchQuery = s?.toString()?.trim()?.lowercase() ?: ""
                renderGrid()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        renderChips()
        renderGrid()
        setShell(scroll, showNav = true)
    }

    private fun toolGrid(tools: List<Tool>, startIndex: Int): LinearLayout {
        val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        var index = 0
        while (index < tools.size) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = lp(bottom = 12)
            }
            row.addView(toolCard(tools[index], startIndex + index, leftColumn = true))
            if (index + 1 < tools.size) {
                row.addView(toolCard(tools[index + 1], startIndex + index + 1, leftColumn = false))
            } else {
                row.addView(View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
                })
            }
            grid.addView(row)
            index += 2
        }
        return grid
    }

    private fun toolCard(tool: Tool, index: Int, leftColumn: Boolean): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = ripple(rounded(surface, 24, stroke), 24)
            setPadding(dp(17), dp(17), dp(17), dp(16))
            minimumHeight = dp(176)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                .apply { if (leftColumn) marginEnd = dp(12) }
            isClickable = true
            isFocusable = true
            shadow(this, 24, 3f)
            pressScale(this)
            setOnClickListener { showTool(tool) }
        }
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topRow.addView(toolTile(tool, 52, 16, 30))
        topRow.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        })
        topRow.addView(glyph("chevron-right", 18, Color.parseColor("#C4C9D4"), 2.2f))
        card.addView(topRow)
        card.addView(label(tool.title, 15.5f, textMain, bold = true).apply {
            letterSpacing = -0.01f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            layoutParams = lp(top = 14)
        })
        card.addView(label(tool.subtitle, 12.5f, textMuted).apply {
            setLineSpacing(0f, 1.3f)
            minLines = 2
            layoutParams = lp(top = 4)
        })
        val rustRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = lp(top = 10)
        }
        rustRow.addView(View(this).apply {
            background = circle(rustDot)
            layoutParams = LinearLayout.LayoutParams(dp(6), dp(6))
        })
        rustRow.addView(label("Rust", 10.5f, textMuted, bold = true).apply {
            layoutParams = lp(width = ViewGroup.LayoutParams.WRAP_CONTENT, start = 5)
        })
        card.addView(rustRow)
        entrance(card, index)
        return card
    }

    // -------------------------------------------------------------- recent

    private fun loadHistory(): List<HistoryItem> {
        return try {
            val raw = getSharedPreferences("history", Context.MODE_PRIVATE)
                .getString("items", "[]") ?: "[]"
            val array = JSONArray(raw)
            (0 until array.length()).map { i ->
                val o = array.getJSONObject(i)
                HistoryItem(
                    o.optString("tool"), o.optString("file"),
                    o.optLong("size"), o.optLong("time")
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun recordHistory(tool: Tool, outputs: List<OutputFile>) {
        try {
            val items = outputs.map {
                HistoryItem(tool.title, it.name, it.bytes.size.toLong(), System.currentTimeMillis())
            } + loadHistory()
            val array = JSONArray()
            for (item in items.take(30)) {
                array.put(JSONObject().apply {
                    put("tool", item.toolTitle)
                    put("file", item.fileName)
                    put("size", item.size)
                    put("time", item.time)
                })
            }
            getSharedPreferences("history", Context.MODE_PRIVATE)
                .edit().putString("items", array.toString()).apply()
        } catch (e: Exception) {
            // History is a nicety — never fail a job over it.
        }
    }

    private fun clearHistory() {
        getSharedPreferences("history", Context.MODE_PRIVATE).edit().clear().apply()
    }

    private fun historyCard(item: HistoryItem): View {
        val tool = Tools.all.firstOrNull { it.title == item.toolTitle }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(surface, 20, stroke)
            setPadding(dp(14), dp(13), dp(16), dp(13))
            layoutParams = lp(bottom = 10)
            shadow(this, 20, 2f)
            if (tool != null) {
                isClickable = true
                isFocusable = true
                pressScale(this, 0.99f)
                setOnClickListener { showTool(tool) }
            }
        }
        if (tool != null) {
            card.addView(toolTile(tool, 44, 14, 26))
        } else {
            card.addView(FrameLayout(this).apply {
                background = rounded(surface2, 14)
                layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
                addView(GlyphView(this@MainActivity, "file", textMuted, 2f).apply {
                    layoutParams = FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER)
                })
            })
        }
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                .apply { marginStart = dp(13) }
        }
        texts.addView(label(item.fileName, 14.5f, textMain, bold = true).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
        })
        val date = SimpleDateFormat("d MMM, h:mm a", Locale.US).format(Date(item.time))
        texts.addView(label(
            "${item.toolTitle}  •  ${formatSize(item.size)}  •  $date",
            12f, textMuted
        ).apply { layoutParams = lp(top = 3) })
        card.addView(texts)
        card.addView(glyph("chevron-right", 17, Color.parseColor("#C4C9D4"), 2.2f))
        return card
    }

    private fun emptyState(icon: String, title: String, message: String): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(28), dp(44), dp(28), dp(44))
        }
        // Concentric soft circles with the glyph in the middle
        val art = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(132), dp(132))
        }
        art.addView(View(this).apply {
            background = circle(brandTint)
            layoutParams = FrameLayout.LayoutParams(dp(132), dp(132), Gravity.CENTER)
        })
        art.addView(View(this).apply {
            background = circle(ColorUtils.setAlphaComponent(brandStart, 26))
            layoutParams = FrameLayout.LayoutParams(dp(94), dp(94), Gravity.CENTER)
        })
        art.addView(FrameLayout(this).apply {
            background = circle(surface)
            layoutParams = FrameLayout.LayoutParams(dp(62), dp(62), Gravity.CENTER)
            shadow(this, 999, 4f)
            addView(GlyphView(this@MainActivity, icon, brandStart, 1.9f).apply {
                layoutParams = FrameLayout.LayoutParams(dp(30), dp(30), Gravity.CENTER)
            })
        })
        box.addView(art)
        box.addView(label(title, 18f, textMain, bold = true).apply {
            gravity = Gravity.CENTER
            layoutParams = lp(width = ViewGroup.LayoutParams.WRAP_CONTENT, top = 22)
        })
        box.addView(label(message, 13.5f, textMuted).apply {
            gravity = Gravity.CENTER
            setLineSpacing(0f, 1.4f)
            layoutParams = lp(width = ViewGroup.LayoutParams.WRAP_CONTENT, top = 7)
        })
        return box
    }

    private fun showRecent() {
        val (scroll, root) = scrollRoot()
        root.addView(label("Recent", 30f, textMain, bold = true).apply {
            letterSpacing = -0.02f
        })
        root.addView(label(
            "Files you processed — this list lives only on this phone.",
            14f, textMuted
        ).apply {
            setLineSpacing(0f, 1.35f)
            layoutParams = lp(top = 6)
        })

        val history = loadHistory()
        if (history.isEmpty()) {
            root.addView(emptyState(
                "folder", "Nothing here yet",
                "Process a PDF with any tool and it will\nshow up here for quick access."
            ).apply { layoutParams = lp(top = 30) })
            val cta = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                background = ripple(brandGradient(16), 16)
                layoutParams = lp(top = 6, height = dp(54))
                isClickable = true
                isFocusable = true
                shadow(this, 16, 5f)
                pressScale(this, 0.98f)
                setOnClickListener { showTab(Tab.TOOLS) }
                addView(label("Browse tools", 15.5f, Color.WHITE, bold = true))
                addView(glyph("arrow-right", 18, Color.WHITE, 2.2f).apply {
                    (layoutParams as LinearLayout.LayoutParams).marginStart = dp(8)
                })
            }
            root.addView(cta)
        } else {
            root.addView(sectionHeader(
                "${history.size} file${if (history.size == 1) "" else "s"}",
                "Clear all"
            ) {
                clearHistory()
                showTab(Tab.RECENT)
            })
            for ((i, item) in history.withIndex()) {
                val card = historyCard(item)
                root.addView(card)
                entrance(card, i)
            }
            root.addView(label(
                "Results are saved in your Downloads folder.",
                12.5f, textFaint
            ).apply {
                gravity = Gravity.CENTER
                layoutParams = lp(top = 14)
            })
        }
        setShell(scroll, showNav = true)
    }

    // --------------------------------------------------------------- about

    private fun showAbout() {
        val (scroll, root) = scrollRoot()

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(14), 0, 0)
        }
        header.addView(logoTile(88, 26))
        header.addView(label(getString(R.string.app_name), 27f, textMain, bold = true)
            .apply {
                letterSpacing = -0.02f
                layoutParams = lp(width = ViewGroup.LayoutParams.WRAP_CONTENT, top = 18)
            })
        header.addView(label("0% Ads • Files stay on your own device", 14.5f, textMuted).apply {
            layoutParams = lp(width = ViewGroup.LayoutParams.WRAP_CONTENT, top = 6)
        })
        header.addView(label("Version 1.0.0  •  ${Tools.all.size} tools", 12f, textFaint, bold = true)
            .apply {
                background = rounded(surface, 999, stroke)
                setPadding(dp(12), dp(6), dp(12), dp(6))
                layoutParams = lp(width = ViewGroup.LayoutParams.WRAP_CONTENT, top = 14)
                shadow(this, 999, 1.5f)
            })
        root.addView(header)
        entrance(header, 0)

        // Privacy proof card
        val proof = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(surface, 24, stroke)
            setPadding(dp(20), dp(20), dp(20), dp(8))
            layoutParams = lp(top = 26)
            shadow(this, 24, 3f)
        }
        proof.addView(label("Privacy, proven", 17f, textMain, bold = true))
        val proofRows = listOf(
            "no-upload" to ("Files stay on your own device" to
                "Every tool runs in a Rust engine on this phone. Zero uploads."),
            "lock" to ("No internet permission" to
                "Android itself blocks this app from the network."),
            "user-check" to ("0% Ads, no tracking" to
                "No signup, no analytics, 0% Ads. Ever."),
            "infinity" to ("Unlimited & offline" to
                "No file-size caps from a server — there is no server.")
        )
        for ((icon, texts) in proofRows) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(14), 0, dp(14))
            }
            row.addView(FrameLayout(this).apply {
                background = rounded(brandTint, 13)
                layoutParams = LinearLayout.LayoutParams(dp(42), dp(42))
                addView(GlyphView(this@MainActivity, icon, brandStart, 2f).apply {
                    layoutParams = FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER)
                })
            })
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                ).apply { marginStart = dp(13) }
            }
            col.addView(label(texts.first, 14.5f, textMain, bold = true))
            col.addView(label(texts.second, 12.5f, textMuted).apply {
                setLineSpacing(0f, 1.3f)
                layoutParams = lp(top = 3)
            })
            row.addView(col)
            proof.addView(row)
        }
        root.addView(proof)
        entrance(proof, 1)

        // Engine card
        val engine = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(surface, 24, stroke)
            setPadding(dp(20), dp(18), dp(20), dp(18))
            layoutParams = lp(top = 14)
            shadow(this, 24, 3f)
        }
        engine.addView(View(this).apply {
            background = circle(if (PdfNative.available) green else brandStart)
            layoutParams = LinearLayout.LayoutParams(dp(10), dp(10))
        })
        val engineTexts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                .apply { marginStart = dp(13) }
        }
        engineTexts.addView(label("Rust engine", 15f, textMain, bold = true))
        engineTexts.addView(label(engineLine(), 12.5f, textMuted).apply {
            layoutParams = lp(top = 3)
        })
        engine.addView(engineTexts)
        engine.addView(label("AES-256", 11f, brandStart, bold = true).apply {
            background = rounded(brandTint, 999)
            setPadding(dp(10), dp(5), dp(10), dp(5))
        })
        root.addView(engine)
        entrance(engine, 2)

        root.addView(label(
            "Made for people who don't want their documents\non someone else's server.",
            13f, textFaint
        ).apply {
            gravity = Gravity.CENTER
            setLineSpacing(0f, 1.4f)
            layoutParams = lp(top = 26)
        })
        val creditRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            contentDescription = "Developed by Jerryx on GitHub"
            layoutParams = lp(top = 18)
            setOnClickListener {
                try {
                    startActivity(Intent(Intent.ACTION_VIEW,
                        Uri.parse("https://github.com/mehrankhan003-blip")))
                } catch (e: Exception) { /* no browser available */ }
            }
        }
        creditRow.addView(label("Developed by", 12f, textFaint))
        creditRow.addView(GlyphView(this, "github", textMain, 1.9f).apply {
            layoutParams = LinearLayout.LayoutParams(dp(17), dp(17))
                .apply { marginStart = dp(7) }
        })
        creditRow.addView(label("Jerryx", 12.5f, textMain, bold = true).apply {
            layoutParams = lp(width = ViewGroup.LayoutParams.WRAP_CONTENT, start = 5)
        })
        root.addView(creditRow)

        setShell(scroll, showNav = true)
    }

    // ---------------------------------------------------------- tool screen

    /** Animated progress ring: soft track + rotating brand arc. */
    private inner class RingView(context: Context) : View(context) {
        private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            color = ColorUtils.setAlphaComponent(brandStart, 36)
        }
        private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            color = brandStart
        }
        var angle = 0f
            set(value) { field = value; invalidate() }
        private var animator: ObjectAnimator? = null

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            animator = ObjectAnimator.ofFloat(this, "angle", 0f, 360f).apply {
                duration = 900
                repeatCount = ValueAnimator.INFINITE
                interpolator = android.view.animation.LinearInterpolator()
                start()
            }
        }

        override fun onDetachedFromWindow() {
            animator?.cancel()
            super.onDetachedFromWindow()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val strokeW = dpF(5f)
            track.strokeWidth = strokeW
            arc.strokeWidth = strokeW
            val inset = strokeW / 2 + dpF(2f)
            val rect = RectF(inset, inset, width - inset, height - inset)
            canvas.drawArc(rect, 0f, 360f, false, track)
            canvas.drawArc(rect, angle - 90f, 110f, false, arc)
        }
    }

    private fun showTool(tool: Tool) {
        currentTool = tool
        picked = emptyList()
        outputs = emptyList()
        busy = false

        val (scroll, root) = scrollRoot(bottomPad = 36)

        // Back button + category pill
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val back = FrameLayout(this).apply {
            background = ripple(rounded(surface, 999, stroke), 999)
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
            isClickable = true
            isFocusable = true
            contentDescription = "Back"
            shadow(this, 999, 2f)
            pressScale(this, 0.93f)
            setOnClickListener { showTab(currentTab) }
            addView(GlyphView(this@MainActivity, "chevron-left", textMain, 2.2f).apply {
                layoutParams = FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER)
            })
        }
        topRow.addView(back)
        topRow.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        })
        topRow.addView(label("${tool.category} • Rust", 11.5f, textMuted, bold = true).apply {
            background = rounded(surface, 999, stroke)
            setPadding(dp(12), dp(7), dp(12), dp(7))
            shadow(this, 999, 1.5f)
        })
        root.addView(topRow)

        // Centred gradient-circle icon header
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = lp(top = 26)
        }
        val halo = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(118), dp(118))
        }
        halo.addView(View(this).apply {
            background = circle(ColorUtils.setAlphaComponent(tool.colorStart, 22))
            layoutParams = FrameLayout.LayoutParams(dp(118), dp(118), Gravity.CENTER)
        })
        halo.addView(View(this).apply {
            background = circle(ColorUtils.setAlphaComponent(tool.colorStart, 34))
            layoutParams = FrameLayout.LayoutParams(dp(96), dp(96), Gravity.CENTER)
        })
        halo.addView(FrameLayout(this).apply {
            background = gradient(tool.colorStart, tool.colorEnd, 999)
            layoutParams = FrameLayout.LayoutParams(dp(76), dp(76), Gravity.CENTER)
            shadow(this, 999, 6f)
            addView(GlyphView(this@MainActivity, tool.icon, Color.WHITE, 1.9f).apply {
                layoutParams = FrameLayout.LayoutParams(dp(40), dp(40), Gravity.CENTER)
            })
        })
        header.addView(halo)
        header.addView(label(tool.title, 27f, textMain, bold = true).apply {
            letterSpacing = -0.02f
            gravity = Gravity.CENTER
            layoutParams = lp(width = ViewGroup.LayoutParams.WRAP_CONTENT, top = 18)
        })
        header.addView(label(tool.subtitle, 14.5f, textMuted).apply {
            gravity = Gravity.CENTER
            layoutParams = lp(width = ViewGroup.LayoutParams.WRAP_CONTENT, top = 6)
        })
        root.addView(header)
        entrance(header, 0)

        // Dashed drop zone
        val drop = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(26).toFloat()
                setColor(Color.parseColor("#FFF9F6"))
                setStroke(dp(2), Color.parseColor("#FFC9B8"), dpF(8f), dpF(6f))
            }
            setPadding(dp(20), dp(30), dp(20), dp(28))
            layoutParams = lp(top = 26)
            isClickable = true
            isFocusable = true
            pressScale(this, 0.985f)
            setOnClickListener { launchPicker(tool) }
        }
        drop.addView(FrameLayout(this).apply {
            background = circle(ColorUtils.setAlphaComponent(tool.colorStart, 28))
            layoutParams = LinearLayout.LayoutParams(dp(80), dp(80))
            addView(GlyphView(this@MainActivity, "upload", tool.colorStart, 1.9f).apply {
                layoutParams = FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER)
            })
        })
        drop.addView(label(tool.pickLabel, 16.5f, textMain, bold = true).apply {
            gravity = Gravity.CENTER
            layoutParams = lp(width = ViewGroup.LayoutParams.WRAP_CONTENT, top = 17)
        })
        drop.addView(label(
            "Processed on this phone — never uploaded", 13f, textMuted
        ).apply {
            gravity = Gravity.CENTER
            layoutParams = lp(width = ViewGroup.LayoutParams.WRAP_CONTENT, top = 6)
        })
        val formatText = when {
            tool.multipleFiles -> "Multiple PDF files"
            tool.acceptMime.contains("wordprocessingml") -> "DOCX file"
            else -> "PDF file"
        }
        drop.addView(label(formatText, 11f, brandStart, bold = true).apply {
            background = rounded(ColorUtils.setAlphaComponent(brandStart, 22), 999)
            setPadding(dp(12), dp(6), dp(12), dp(6))
            layoutParams = lp(width = ViewGroup.LayoutParams.WRAP_CONTENT, top = 15)
        })
        root.addView(drop)
        entrance(drop, 1)

        // Picked-file chips (filled by onFilesPicked)
        filesContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = lp(top = 14)
            visibility = View.GONE
        }
        root.addView(filesContainer)

        infoLabel = label("", 13.5f, Color.parseColor("#2B4ACB"), bold = true).apply {
            gravity = Gravity.CENTER
            background = rounded(infoTint, 16)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            layoutParams = lp(top = 12)
            visibility = View.GONE
        }
        root.addView(infoLabel)

        // Options card
        if (tool.fields.isNotEmpty()) {
            val options = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = rounded(surface, 24, stroke)
                setPadding(dp(20), dp(20), dp(20), dp(20))
                layoutParams = lp(top = 16)
                shadow(this, 24, 3f)
            }
            options.addView(label("Options", 16.5f, textMain, bold = true).apply {
                letterSpacing = -0.01f
            })
            val views = mutableMapOf<String, EditText>()
            for (field in tool.fields) {
                options.addView(label(field.label.uppercase(), 11f, textMuted, bold = true)
                    .apply {
                        letterSpacing = 0.05f
                        layoutParams = lp(top = 17, bottom = 8)
                    })
                val input = EditText(this).apply {
                    hint = field.hint
                    setHintTextColor(textFaint)
                    setTextColor(textMain)
                    textSize = 15.5f
                    minimumHeight = dp(54)
                    inputType = field.inputType or
                        (if (field.password) 0
                        else android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
                    background = rounded(surface2, 15, stroke)
                    setPadding(dp(15), dp(13), dp(15), dp(13))
                    if (field.default.isNotEmpty()) setText(field.default)
                }
                views[field.key] = input
                options.addView(input)
            }
            fieldViews = views
            root.addView(options)
            entrance(options, 2)
        } else {
            fieldViews = emptyMap()
        }

        // Big gradient action button
        runButton = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = ripple(brandGradient(18), 18)
            layoutParams = lp(top = 20, height = dp(58))
            isClickable = true
            isFocusable = true
            shadow(this, 18, 6f)
            pressScale(this, 0.98f)
            setOnClickListener { runTool(tool) }
            addView(GlyphView(this@MainActivity, tool.icon, Color.WHITE, 2f).apply {
                layoutParams = LinearLayout.LayoutParams(dp(22), dp(22))
            })
            addView(label(tool.actionLabel, 16.5f, Color.WHITE, bold = true).apply {
                layoutParams = lp(width = ViewGroup.LayoutParams.WRAP_CONTENT, start = 9)
            })
        }
        root.addView(runButton)
        entrance(runButton!!, 3)

        statusLabel = label("", 13.5f, textMuted, bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(12), dp(16), dp(12))
            layoutParams = lp(top = 14)
            visibility = View.GONE
        }
        root.addView(statusLabel)

        // Success card
        resultCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = rounded(surface, 26, stroke)
            setPadding(dp(22), dp(26), dp(22), dp(22))
            layoutParams = lp(top = 18)
            visibility = View.GONE
            shadow(this, 26, 5f)
        }
        resultCheck = FrameLayout(this).apply {
            background = gradient(Color.parseColor("#22C55E"), green, 999)
            layoutParams = LinearLayout.LayoutParams(dp(92), dp(92))
            shadow(this, 999, 6f)
            addView(GlyphView(this@MainActivity, "check", Color.WHITE, 2.4f).apply {
                layoutParams = FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER)
            })
        }
        resultCard!!.addView(resultCheck)
        resultCard!!.addView(label("Done!", 22f, textMain, bold = true).apply {
            letterSpacing = -0.01f
            gravity = Gravity.CENTER
            layoutParams = lp(width = ViewGroup.LayoutParams.WRAP_CONTENT, top = 16)
        })
        resultLabel = label("", 15f, textMain, bold = true).apply {
            gravity = Gravity.CENTER
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
            layoutParams = lp(top = 6)
        }
        resultCard!!.addView(resultLabel)
        resultSubLabel = label("", 13f, textMuted).apply {
            gravity = Gravity.CENTER
            layoutParams = lp(width = ViewGroup.LayoutParams.WRAP_CONTENT, top = 5)
        }
        resultCard!!.addView(resultSubLabel)

        resultText = label("", 13.5f, textMain).apply {
            background = rounded(surface2, 15)
            setPadding(dp(15), dp(13), dp(15), dp(13))
            setTextIsSelectable(true)
            setLineSpacing(0f, 1.35f)
            visibility = View.GONE
        }
        val resultScroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(240)
            ).apply { topMargin = dp(16) }
            visibility = View.GONE
        }
        resultScroll.addView(resultText)
        resultCard!!.addView(resultScroll)
        resultCard!!.tag = resultScroll

        // Share full-width, then Open / Save side by side
        resultCard!!.addView(actionButton("share", "Share", primary = true) {
            shareOutputs()
        }.apply {
            layoutParams = lp(top = 20, height = dp(56))
        })
        val resultButtons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = lp(top = 12)
        }
        resultButtons.addView(actionButton("eye", "Open", primary = false) {
            openOutputs()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(52), 1f)
                .apply { marginEnd = dp(10) }
        })
        resultButtons.addView(actionButton("download", "Save", primary = false) {
            if (outputs.isEmpty()) return@actionButton
            executor.execute {
                val saved = outputs.map { saveToDownloads(it) }
                runOnUiThread {
                    toast(if (saved.all { it }) "Saved to Downloads"
                    else "Could not save — try Share instead")
                }
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(52), 1f)
        })
        resultCard!!.addView(resultButtons)

        val privacyLine = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = lp(top = 16)
        }
        privacyLine.addView(glyph("shield", 16, green, 2f))
        privacyLine.addView(label(
            "Processed on this phone — nothing was uploaded",
            12f, textMuted, bold = true
        ).apply {
            layoutParams = lp(width = ViewGroup.LayoutParams.WRAP_CONTENT, start = 7)
        })
        resultCard!!.addView(privacyLine)
        root.addView(resultCard)

        // Processing overlay (hidden until a job runs)
        overlay = buildOverlay(tool)

        setShell(scroll, showNav = false)
    }

    private fun actionButton(
        icon: String, text: String, primary: Boolean, onClick: () -> Unit
    ): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        background = ripple(
            if (primary) brandGradient(15) else rounded(surface, 15, stroke), 15
        )
        isClickable = true
        isFocusable = true
        if (primary) shadow(this, 15, 4f)
        pressScale(this, 0.97f)
        setOnClickListener { onClick() }
        addView(GlyphView(
            this@MainActivity, icon, if (primary) Color.WHITE else textMain, 2f
        ).apply {
            layoutParams = LinearLayout.LayoutParams(dp(18), dp(18))
        })
        addView(label(text, 14.5f, if (primary) Color.WHITE else textMain, bold = true)
            .apply {
                layoutParams = lp(width = ViewGroup.LayoutParams.WRAP_CONTENT, start = 7)
            })
    }

    private fun buildOverlay(tool: Tool): FrameLayout {
        val box = FrameLayout(this).apply {
            setBackgroundColor(ColorUtils.setAlphaComponent(bg, 238))
            visibility = View.GONE
            isClickable = true // swallow taps while the engine works
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        val centre = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        }
        val ringBox = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(104), dp(104))
        }
        ringBox.addView(RingView(this).apply {
            layoutParams = FrameLayout.LayoutParams(dp(104), dp(104), Gravity.CENTER)
        })
        ringBox.addView(FrameLayout(this).apply {
            background = gradient(tool.colorStart, tool.colorEnd, 999)
            layoutParams = FrameLayout.LayoutParams(dp(64), dp(64), Gravity.CENTER)
            shadow(this, 999, 5f)
            addView(GlyphView(this@MainActivity, tool.icon, Color.WHITE, 1.9f).apply {
                layoutParams = FrameLayout.LayoutParams(dp(34), dp(34), Gravity.CENTER)
            })
        })
        centre.addView(ringBox)
        centre.addView(label("Working…", 19f, textMain, bold = true).apply {
            gravity = Gravity.CENTER
            layoutParams = lp(width = ViewGroup.LayoutParams.WRAP_CONTENT, top = 22)
        })
        centre.addView(label(
            "Rust engine on this phone — nothing is uploaded",
            13f, textMuted
        ).apply {
            gravity = Gravity.CENTER
            layoutParams = lp(width = ViewGroup.LayoutParams.WRAP_CONTENT, top = 7)
        })
        box.addView(centre)
        return box
    }

    private fun launchPicker(tool: Tool) {
        if (busy) return
        if (tool.multipleFiles) {
            pickMultiple.launch(arrayOf(tool.acceptMime))
        } else {
            pickSingle.launch(arrayOf(tool.acceptMime))
        }
    }

    private fun onFilesPicked(uris: List<Uri>) {
        val tool = currentTool ?: return
        picked = uris.map { uri ->
            var name = "document.pdf"
            var size = -1L
            contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (cursor.moveToFirst()) {
                    if (nameIdx >= 0) cursor.getString(nameIdx)?.let { name = it }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                }
            }
            PickedFile(uri, name, size)
        }
        outputs = emptyList()
        resultCard?.visibility = View.GONE
        statusLabel?.visibility = View.GONE

        // One clean chip per picked file: glyph tile, name, size, tick.
        filesContainer?.apply {
            removeAllViews()
            visibility = View.VISIBLE
            for ((i, file) in picked.withIndex()) {
                val chip = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = rounded(surface, 18, stroke)
                    setPadding(dp(13), dp(12), dp(15), dp(12))
                    layoutParams = lp(bottom = 8)
                    shadow(this, 18, 2f)
                }
                chip.addView(FrameLayout(this@MainActivity).apply {
                    background = rounded(
                        ColorUtils.setAlphaComponent(tool.colorStart, 28), 12
                    )
                    layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
                    addView(
                        GlyphView(this@MainActivity, "file", tool.colorStart, 2f).apply {
                            layoutParams = FrameLayout.LayoutParams(
                                dp(22), dp(22), Gravity.CENTER
                            )
                        }
                    )
                })
                val chipTexts = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                    ).apply { marginStart = dp(12) }
                }
                chipTexts.addView(label(file.name, 14f, textMain, bold = true).apply {
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
                })
                if (file.size >= 0) {
                    chipTexts.addView(label(formatSize(file.size), 12f, textMuted).apply {
                        layoutParams = lp(top = 2)
                    })
                }
                chip.addView(chipTexts)
                chip.addView(FrameLayout(this@MainActivity).apply {
                    background = circle(green)
                    layoutParams = LinearLayout.LayoutParams(dp(26), dp(26))
                    addView(GlyphView(this@MainActivity, "check", Color.WHITE, 2.6f).apply {
                        layoutParams = FrameLayout.LayoutParams(dp(15), dp(15), Gravity.CENTER)
                    })
                })
                addView(chip)
                entrance(chip, i)
            }
        }

        // For single PDFs, read info in the background: shows page count and
        // prefills the metadata editor with current values.
        if (!tool.multipleFiles && tool.acceptMime == "application/pdf" && PdfNative.available) {
            val file = picked.first()
            executor.execute {
                try {
                    val bytes = readBytes(file.uri)
                    val json = JSONObject(PdfNative.info(bytes, ""))
                    runOnUiThread {
                        if (currentTool != tool) return@runOnUiThread
                        val pages = json.optInt("pageCount")
                        val version = json.optString("version")
                        val encrypted = json.optBoolean("encrypted")
                        val sizes = json.optJSONArray("pageSizes")
                        val firstSize = if (sizes != null && sizes.length() > 0) {
                            val s = sizes.optJSONArray(0)
                            if (s != null) "  •  ${s.optDouble(0).toInt()}×${s.optDouble(1).toInt()} pt"
                            else ""
                        } else ""
                        infoLabel?.apply {
                            visibility = View.VISIBLE
                            text = "$pages page${if (pages == 1) "" else "s"}  •  PDF $version" +
                                firstSize + if (encrypted) "  •  password protected" else ""
                        }
                        if (tool.id == "metadata") {
                            fun prefill(key: String, jsonKey: String) {
                                val value = json.optString(jsonKey)
                                if (value.isNotEmpty() && value != "null") {
                                    fieldViews[key]?.setText(value)
                                }
                            }
                            prefill("title", "title")
                            prefill("author", "author")
                            prefill("subject", "subject")
                            prefill("keywords", "keywords")
                        }
                    }
                } catch (e: Exception) {
                    runOnUiThread {
                        if (currentTool != tool) return@runOnUiThread
                        infoLabel?.apply {
                            visibility = View.VISIBLE
                            text = "Could not read PDF info — the file may be " +
                                "password protected or damaged. You can still try the tool."
                        }
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------- running

    /** Parse "1, 3-5, 8" into 1-based page numbers. */
    private fun parsePages(spec: String): IntArray {
        if (spec.isBlank()) return intArrayOf()
        val pages = mutableListOf<Int>()
        for (part in spec.split(",")) {
            val token = part.trim()
            if (token.isEmpty()) continue
            if (token.contains("-")) {
                val bounds = token.split("-").map { it.trim().toIntOrNull() }
                require(bounds.size == 2 && bounds.all { it != null }) {
                    "Invalid page range: $token"
                }
                val (from, to) = bounds[0]!! to bounds[1]!!
                require(from in 1..to) { "Invalid page range: $token" }
                for (p in from..to) pages.add(p)
            } else {
                val page = token.toIntOrNull()
                    ?: throw IllegalArgumentException("Invalid page number: $token")
                require(page >= 1) { "Page numbers start at 1" }
                pages.add(page)
            }
        }
        return pages.toIntArray()
    }

    private fun baseName(name: String): String =
        name.substringBeforeLast('.', name).ifBlank { "document" }

    private fun readBytes(uri: Uri): ByteArray =
        contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("Could not open the selected file")

    private fun runTool(tool: Tool) {
        if (busy) return
        if (!PdfNative.available) {
            toast("Rust engine library missing — install the APK built by GitHub Actions")
            return
        }
        if (picked.isEmpty()) {
            toast(if (tool.multipleFiles) "Choose at least two PDFs first"
            else "Choose a file first")
            launchPicker(tool)
            return
        }
        if (tool.id == "merge" && picked.size < 2) {
            toast("Merge needs at least two PDFs")
            return
        }

        // Capture option values on the UI thread.
        val values = fieldViews.mapValues { it.value.text.toString().trim() }
        val files = picked

        busy = true
        runButton?.alpha = 0.55f
        statusLabel?.visibility = View.GONE
        resultCard?.visibility = View.GONE
        overlay?.apply {
            visibility = View.VISIBLE
            alpha = 0f
            animate().alpha(1f).setDuration(200).start()
        }

        executor.execute {
            try {
                val result = executeTool(tool, files, values)
                // Auto-save to Downloads, then show the success card.
                val saved = result.map { saveToDownloads(it) }
                runOnUiThread {
                    busy = false
                    runButton?.alpha = 1f
                    overlay?.visibility = View.GONE
                    outputs = result
                    recordHistory(tool, result)
                    val allSaved = saved.all { it }
                    resultLabel?.text = if (result.size == 1) {
                        result[0].name
                    } else {
                        "${result.size} files created"
                    }
                    resultSubLabel?.text = buildString {
                        if (result.size == 1) {
                            append(formatSize(result[0].bytes.size.toLong()))
                            append("  •  ")
                        }
                        append(
                            if (allSaved) "Saved to Downloads"
                            else "Use Share to save the result"
                        )
                    }
                    // Text tools also preview their content.
                    val preview = if (tool.outputExtension == "txt" && result.isNotEmpty()) {
                        String(result[0].bytes, Charsets.UTF_8)
                    } else null
                    val scroll = resultCard?.tag as? ScrollView
                    if (!preview.isNullOrBlank()) {
                        resultText?.apply {
                            text = preview.take(20000)
                            visibility = View.VISIBLE
                        }
                        scroll?.visibility = View.VISIBLE
                    } else {
                        resultText?.visibility = View.GONE
                        scroll?.visibility = View.GONE
                    }
                    resultCard?.visibility = View.VISIBLE
                    // Celebratory pop for the check circle + card rise.
                    resultCheck?.apply {
                        scaleX = 0.4f; scaleY = 0.4f; alpha = 0f
                        animate().scaleX(1f).scaleY(1f).alpha(1f)
                            .setDuration(480)
                            .setInterpolator(OvershootInterpolator(2.2f)).start()
                    }
                    resultCard?.apply {
                        alpha = 0f
                        translationY = dp(24).toFloat()
                        animate().alpha(1f).translationY(0f).setDuration(380)
                            .setInterpolator(DecelerateInterpolator()).start()
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    busy = false
                    runButton?.alpha = 1f
                    overlay?.visibility = View.GONE
                    setStatus(
                        e.message ?: "Something went wrong with this file",
                        Color.parseColor("#C81E1E"), redTint
                    )
                }
            }
        }
    }

    /** Runs on the background executor. Throws with a user-facing message. */
    private fun executeTool(
        tool: Tool, files: List<PickedFile>, v: Map<String, String>
    ): List<OutputFile> {
        fun outName(file: PickedFile, suffix: String = tool.outputSuffix): String =
            "${baseName(file.name)}-$suffix.${tool.outputExtension}"

        if (tool.id == "merge") {
            val inputs = files.map { readBytes(it.uri) }.toTypedArray()
            val merged = PdfNative.merge(inputs)
            return listOf(OutputFile("merged.pdf", merged, tool.outputMime))
        }

        val file = files.first()
        val bytes = readBytes(file.uri)
        fun single(result: ByteArray, suffix: String = tool.outputSuffix) =
            listOf(OutputFile(outName(file, suffix), result, tool.outputMime))

        return when (tool.id) {
            "split" -> {
                val pages = parsePages(v["pages"] ?: "")
                if (pages.isEmpty()) {
                    PdfNative.splitEach(bytes).mapIndexed { i, part ->
                        OutputFile(
                            "${baseName(file.name)}-page-${i + 1}.pdf", part, tool.outputMime
                        )
                    }
                } else {
                    single(PdfNative.extractPages(bytes, pages))
                }
            }
            "delete" -> {
                val pages = parsePages(v["pages"] ?: "")
                require(pages.isNotEmpty()) { "Enter the pages to delete, e.g. 2, 4-6" }
                single(PdfNative.deletePages(bytes, pages))
            }
            "reorder" -> {
                val order = parsePages(v["order"] ?: "")
                require(order.isNotEmpty()) { "Enter the new order, e.g. 3, 1, 2" }
                single(PdfNative.reorderPages(bytes, order))
            }
            "rotate" -> {
                val degrees = (v["degrees"] ?: "90").toIntOrNull()
                    ?: throw IllegalArgumentException("Rotation must be 90, 180 or 270")
                single(PdfNative.rotate(bytes, parsePages(v["pages"] ?: ""), degrees))
            }
            "watermark" -> single(
                PdfNative.watermark(
                    bytes,
                    v["text"]?.ifBlank { "CONFIDENTIAL" } ?: "CONFIDENTIAL",
                    (v["size"]?.toIntOrNull() ?: 48).coerceIn(8, 200),
                    (v["opacity"]?.toIntOrNull() ?: 25).coerceIn(5, 100),
                    v["rotation"]?.toIntOrNull() ?: 45,
                    (v["tile"] ?: "no").lowercase() in setOf("yes", "y", "true", "1")
                )
            )
            "page-numbers" -> single(
                PdfNative.pageNumbers(
                    bytes,
                    v["format"]?.ifBlank { "Page {n} of {total}" } ?: "Page {n} of {total}",
                    (v["start"]?.toIntOrNull() ?: 1).coerceAtLeast(0),
                    (v["size"]?.toIntOrNull() ?: 11).coerceIn(6, 72)
                )
            )
            "metadata" -> single(
                PdfNative.setMetadata(
                    bytes, v["title"] ?: "", v["author"] ?: "",
                    v["subject"] ?: "", v["keywords"] ?: ""
                )
            )
            "protect" -> {
                val user = v["user"] ?: ""
                require(user.isNotEmpty()) { "Enter a password to protect the PDF" }
                single(PdfNative.protect(bytes, user, v["owner"] ?: ""))
            }
            "unlock" -> {
                val password = v["password"] ?: ""
                require(password.isNotEmpty()) { "Enter the current PDF password" }
                single(PdfNative.unlock(bytes, password))
            }
            "extract-text" -> {
                val text = PdfNative.extractText(bytes, v["password"] ?: "")
                require(text.isNotBlank()) {
                    "No text layer found — this looks like a scanned PDF (OCR is on the roadmap)"
                }
                single(text.toByteArray(Charsets.UTF_8))
            }
            "info" -> {
                val json = JSONObject(PdfNative.info(bytes, v["password"] ?: ""))
                fun line(labelText: String, key: String): String {
                    val value = json.optString(key)
                    return if (value.isNotEmpty() && value != "null") "$labelText: $value\n" else ""
                }
                val sizes = json.optJSONArray("pageSizes")
                val sizeText = if (sizes != null && sizes.length() > 0) {
                    val s = sizes.optJSONArray(0)
                    if (s != null) "First page: ${s.optDouble(0).toInt()} × " +
                        "${s.optDouble(1).toInt()} pt\n" else ""
                } else ""
                val report = buildString {
                    append("File: ${file.name}\n")
                    append("Size: ${formatSize(bytes.size.toLong())}\n")
                    append("PDF version: ${json.optString("version")}\n")
                    append("Pages: ${json.optInt("pageCount")}\n")
                    append("Encrypted: ${if (json.optBoolean("encrypted")) "yes" else "no"}\n")
                    append(sizeText)
                    append(line("Title", "title"))
                    append(line("Author", "author"))
                    append(line("Subject", "subject"))
                    append(line("Keywords", "keywords"))
                    append(line("Creator", "creator"))
                    append(line("Producer", "producer"))
                }
                single(report.toByteArray(Charsets.UTF_8))
            }
            "repair" -> single(PdfNative.repair(bytes))
            "pdf-to-word" -> single(PdfNative.pdfToWord(bytes, v["password"] ?: ""))
            "word-to-pdf" -> single(PdfNative.wordToPdf(bytes))
            else -> throw IllegalStateException("Unknown tool: ${tool.id}")
        }
    }

    // -------------------------------------------------------- save & share

    /** Save to the public Downloads folder via MediaStore (no permission
     *  needed on Android 10+; app-specific Downloads on older versions). */
    private fun saveToDownloads(output: OutputFile): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, output.name)
                    put(MediaStore.Downloads.MIME_TYPE, output.mime)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = contentResolver.insert(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI, values
                ) ?: return false
                contentResolver.openOutputStream(uri)?.use { it.write(output.bytes) }
                    ?: return false
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                contentResolver.update(uri, values, null, null)
                true
            } else {
                val dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                    ?: return false
                File(dir, output.name).writeBytes(output.bytes)
                true
            }
        } catch (e: Exception) {
            false
        }
    }

    private fun outputUri(output: OutputFile): Uri {
        val dir = File(cacheDir, "shared").apply { mkdirs() }
        val file = File(dir, output.name)
        file.writeBytes(output.bytes)
        return FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
    }

    private fun shareOutputs() {
        if (outputs.isEmpty()) return
        try {
            val uris = outputs.map { outputUri(it) }
            val intent = if (uris.size == 1) {
                Intent(Intent.ACTION_SEND).apply {
                    type = outputs[0].mime
                    putExtra(Intent.EXTRA_STREAM, uris[0])
                }
            } else {
                Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                    type = outputs[0].mime
                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
                }
            }
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(Intent.createChooser(intent, "Share result"))
        } catch (e: Exception) {
            toast("Could not open the share sheet: ${e.message}")
        }
    }

    private fun openOutputs() {
        if (outputs.isEmpty()) return
        try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(outputUri(outputs[0]), outputs[0].mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Open result"))
        } catch (e: Exception) {
            toast("No app found to open this file — it is saved in Downloads")
        }
    }
}
