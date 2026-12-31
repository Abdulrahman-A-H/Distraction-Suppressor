package com.focusshield.app.engine

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.CountDownTimer
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils

data class AllowedAppEntry(
    val packageName: String,
    val appName: String,
    val icon: Drawable?
)

class BlockOverlayManager(private val context: Context) {

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var overlayView: View? = null
    @Volatile var isShowingTakeBreak: Boolean = false
        private set
    private var currentTakeBreakUntilMs: Long = 0L
    private var activeTimer: CountDownTimer? = null

    private var headlineView: TextView? = null
    private var subtitleView: TextView? = null

    fun show(title: String, reason: String) {
        if (!Settings.canDrawOverlays(context)) return

        // Update existing standard overlay in-place to completely eliminate flicker
        if (!isShowingTakeBreak && overlayView != null && headlineView != null && subtitleView != null) {
            if (headlineView?.text?.toString() != title) headlineView?.text = title
            if (subtitleView?.text?.toString() != reason) subtitleView?.text = reason
            return
        }

        dismiss()

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#F50D1117"))
            setPadding(72, 72, 72, 72)
        }

        val badge = TextView(context).apply {
            text = "FOCUSSHIELD"
            textSize = 13f
            letterSpacing = 0.18f
            setTextColor(Color.parseColor("#58A6FF"))
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }

        val headline = TextView(context).apply {
            text = title
            textSize = 26f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, 28, 0, 16)
        }
        headlineView = headline

        val subtitle = TextView(context).apply {
            text = reason
            textSize = 16f
            setTextColor(Color.parseColor("#9BA3B4"))
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 48)
        }
        subtitleView = subtitle

        val closeBtn = Button(context).apply {
            text = "Back to Focus"
            textSize = 16f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#2563EB"))
            setPadding(48, 28, 48, 28)
            setOnClickListener {
                dismiss()
                val homeIntent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_HOME)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                context.startActivity(homeIntent)
            }
        }

        container.addView(badge)
        container.addView(headline)
        container.addView(subtitle)
        container.addView(closeBtn)

        attachOverlay(container, takeBreak = false)
    }

    /**
     * Full-screen sealed phone shield for Take a Break Mode.
     * Uses SYSTEM_ALERT_WINDOW so OEM Background Activity Launch restrictions cannot bypass it.
     */
    fun showTakeBreakShield(
        untilEpochMs: Long,
        allowedApps: List<AllowedAppEntry>
    ) {
        if (!Settings.canDrawOverlays(context)) return
        if (isShowingTakeBreak && overlayView != null && currentTakeBreakUntilMs == untilEpochMs) {
            if (overlayView?.isAttachedToWindow == true) return
        }
        dismiss()

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(Color.parseColor("#FA090D16"))
            setPadding(56, 120, 56, 64)
        }

        val badge = TextView(context).apply {
            text = "TAKE A BREAK • PHONE SEALED"
            textSize = 13f
            letterSpacing = 0.14f
            setTextColor(Color.parseColor("#EF4444"))
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }

        val countdownText = TextView(context).apply {
            textSize = 42f
            setTextColor(Color.parseColor("#3B82F6"))
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, 24, 0, 12)
        }

        val subtitle = TextView(context).apply {
            text = "Only essential & whitelisted apps are accessible until the timer ends."
            textSize = 14f
            setTextColor(Color.parseColor("#94A3B4"))
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 32)
        }

        val sectionLabel = TextView(context).apply {
            text = "App Whitelist"
            textSize = 15f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 8, 0, 20)
        }

        val gridContainer = GridLayout(context).apply {
            columnCount = 4
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val pm = context.packageManager
        for (entry in allowedApps) {
            val pkg = entry.packageName
            val appName = entry.appName
            val cell = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(8, 12, 8, 20)
                layoutParams = GridLayout.LayoutParams().apply {
                    width = 0
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                }
                setOnClickListener {
                    val launchIntent = pm.getLaunchIntentForPackage(pkg)
                    if (launchIntent != null) {
                        dismiss()
                        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(launchIntent)
                    }
                }
            }

            val iconBox = LinearLayout(context).apply {
                gravity = Gravity.CENTER
                val bg = GradientDrawable().apply {
                    setColor(Color.parseColor("#1E293B"))
                    cornerRadius = 32f
                }
                background = bg
                layoutParams = LinearLayout.LayoutParams(132, 132)
            }

            entry.icon?.let { iconDrawable ->
                val iconView = ImageView(context).apply {
                    setImageDrawable(iconDrawable)
                    layoutParams = LinearLayout.LayoutParams(84, 84)
                }
                iconBox.addView(iconView)
            }

            val label = TextView(context).apply {
                text = appName
                textSize = 11f
                setTextColor(Color.parseColor("#CBD5E1"))
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(4, 10, 4, 0)
            }

            cell.addView(iconBox)
            cell.addView(label)
            gridContainer.addView(cell)
        }

        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            addView(gridContainer)
        }

        root.addView(badge)
        root.addView(countdownText)
        root.addView(subtitle)
        root.addView(sectionLabel)
        root.addView(scroll)

        val remainingMs = (untilEpochMs - System.currentTimeMillis()).coerceAtLeast(1_000L)
        activeTimer = object : CountDownTimer(remainingMs, 1_000L) {
            override fun onTick(millisUntilFinished: Long) {
                val totalSec = millisUntilFinished / 1000L
                val h = totalSec / 3600
                val m = (totalSec % 3600) / 60
                val s = totalSec % 60
                countdownText.text = "%02d:%02d:%02d".format(h, m, s)
            }

            override fun onFinish() {
                dismiss()
            }
        }.start()

        attachOverlay(root, takeBreak = true)
        if (isShowingTakeBreak) {
            currentTakeBreakUntilMs = untilEpochMs
        }
    }

    fun dismissTakeBreakIfShowing() {
        if (isShowingTakeBreak) {
            dismiss()
        }
    }

    fun dismissStandardIfShowing() {
        if (!isShowingTakeBreak && overlayView != null) {
            dismiss()
        }
    }

    private fun attachOverlay(view: View, takeBreak: Boolean) {
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }

        try {
            windowManager.addView(view, params)
            overlayView = view
            isShowingTakeBreak = takeBreak
        } catch (_: Exception) {
            overlayView = null
            isShowingTakeBreak = false
        }
    }

    fun dismiss() {
        activeTimer?.cancel()
        activeTimer = null
        headlineView = null
        subtitleView = null
        currentTakeBreakUntilMs = 0L
        val view = overlayView
        isShowingTakeBreak = false
        overlayView = null
        if (view != null) {
            try {
                windowManager.removeView(view)
            } catch (_: Exception) {
            }
        }
    }
}
