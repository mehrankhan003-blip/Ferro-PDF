package com.pdftoolkit.rustapp

import android.content.Intent
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat

/**
 * Whitish premium splash matching the home design: red-coral logo tile with
 * the white document glyph, ink wordmark, and the zero-upload promise.
 */
class SplashActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val bg = Color.parseColor("#FAFAFC")
        val ink = Color.parseColor("#111318")
        val muted = Color.parseColor("#6B7280")
        window.statusBarColor = bg
        window.navigationBarColor = bg
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(bg)
            setPadding(dp(32), dp(32), dp(32), dp(32))
        }

        val logo = FrameLayout(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor("#FF3B30"), Color.parseColor("#FF7A45"))
            ).apply { cornerRadius = dp(30).toFloat() }
            layoutParams = LinearLayout.LayoutParams(dp(112), dp(112))
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(v: View, outline: Outline) {
                    outline.setRoundRect(0, 0, v.width, v.height, dp(30).toFloat())
                }
            }
            elevation = dp(6).toFloat()
            alpha = 0f
            scaleX = 0.86f
            scaleY = 0.86f
            addView(GlyphView(this@SplashActivity, "logo", Color.WHITE, 1.8f).apply {
                layoutParams = FrameLayout.LayoutParams(dp(70), dp(70), Gravity.CENTER)
            })
        }
        val title = TextView(this).apply {
            text = getString(R.string.app_name)
            textSize = 34f
            setTextColor(ink)
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = -0.02f
            gravity = Gravity.CENTER
            includeFontPadding = false
            setPadding(0, dp(26), 0, 0)
            alpha = 0f
        }
        val tagline = TextView(this).apply {
            text = "0% Ads • Files stay on your own device"
            textSize = 15f
            setTextColor(muted)
            gravity = Gravity.CENTER
            includeFontPadding = false
            setPadding(0, dp(9), 0, 0)
            alpha = 0f
        }
        val pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(999).toFloat()
                setColor(Color.WHITE)
                setStroke(dp(1), Color.parseColor("#E8EAF1"))
            }
            setPadding(dp(13), dp(8), dp(14), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(22) }
            alpha = 0f
            addView(View(this@SplashActivity).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor("#16A34A"))
                }
                layoutParams = LinearLayout.LayoutParams(dp(8), dp(8))
            })
            addView(TextView(this@SplashActivity).apply {
                text = "Rust engine • Zero uploads"
                textSize = 12f
                setTextColor(ink)
                typeface = Typeface.DEFAULT_BOLD
                includeFontPadding = false
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = dp(7) }
            })
        }

        root.addView(logo)
        root.addView(title)
        root.addView(tagline)
        root.addView(pill)
        setContentView(root)

        logo.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(550).start()
        title.animate().alpha(1f).setStartDelay(170).setDuration(450).start()
        tagline.animate().alpha(1f).setStartDelay(290).setDuration(450).start()
        pill.animate().alpha(1f).setStartDelay(410).setDuration(450).start()

        Handler(Looper.getMainLooper()).postDelayed({
            if (!isFinishing && !isDestroyed) {
                startActivity(Intent(this, MainActivity::class.java))
                finish()
                @Suppress("DEPRECATION")
                overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
            }
        }, 1050)
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
