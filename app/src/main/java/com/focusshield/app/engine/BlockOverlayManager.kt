package com.focusshield.app.engine

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class BlockOverlayManager(private val context: Context) {

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var overlayView: View? = null

    fun show(title: String, reason: String) {
        if (!Settings.canDrawOverlays(context)) return
        if (overlayView != null) {
            dismiss()
        }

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

        val subtitle = TextView(context).apply {
            text = reason
            textSize = 16f
            setTextColor(Color.parseColor("#9BA3B4"))
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 48)
        }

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

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }

        // Allow button clicks on the overlay
        params.flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN

        try {
            windowManager.addView(container, params)
            overlayView = container
        } catch (_: Exception) {
            overlayView = null
        }
    }

    fun dismiss() {
        val view = overlayView ?: return
        try {
            windowManager.removeView(view)
        } catch (_: Exception) {
        } finally {
            overlayView = null
        }
    }
}
