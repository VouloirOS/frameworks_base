/*
 * Copyright (C) 2026 VouloirOS
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.miuix

import android.app.Dialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Picture
import android.graphics.drawable.GradientDrawable
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.ViewOutlineProvider
import android.view.Window
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.android.systemui.res.R
import java.lang.ref.WeakReference
import kotlin.math.roundToInt

/**
 * MIUI 13 long-press popover: the background is dimmed and blurred, a snapshot of the pressed
 * notification stays in place and two round buttons appear right below it.
 */
object MiuixNotificationPopover {
    private const val TAG = "MiuixPopover"
    private const val BLUE = 0xFF0D84FF.toInt()
    private const val TRANSLUCENT = 0x33FFFFFF

    private var current = WeakReference<Dialog>(null)

    /**
     * Shows the popover for [row].
     *
     * @param allowed whether the notification's channel currently alerts
     * @param onAllowedChanged applies a new value, or null if the channel can't be changed
     * @param onMore opens the app's notification settings
     * @return false if the popover couldn't be shown
     */
    @JvmStatic
    fun show(
        row: View,
        rowHeight: Int,
        allowed: Boolean,
        onAllowedChanged: ((Boolean) -> Unit)?,
        onMore: Runnable,
    ): Boolean {
        dismiss()
        val width = row.width
        val height = if (rowHeight > 0) rowHeight else row.height
        if (width <= 0 || height <= 0) return false
        val snapshot = snapshot(row, width, height) ?: return false

        val context = row.context
        fun dp(value: Int) =
            TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_DIP,
                    value.toFloat(),
                    context.resources.displayMetrics,
                )
                .roundToInt()

        val location = IntArray(2)
        row.getLocationOnScreen(location)
        val screenHeight = context.resources.displayMetrics.heightPixels
        val buttonsHeight = dp(88)
        // Lift the card if the buttons would end up off screen.
        val top = minOf(location[1], screenHeight - height - buttonsHeight - dp(56)).coerceAtLeast(0)

        val dialog = Dialog(context, android.R.style.Theme_Translucent_NoTitleBar)
        val root = FrameLayout(context)
        root.setOnClickListener { dialog.dismiss() }

        val card =
            ImageView(context).apply {
                setImageBitmap(snapshot)
                clipToOutline = true
                outlineProvider =
                    object : ViewOutlineProvider() {
                        override fun getOutline(view: View, outline: Outline) {
                            outline.setRoundRect(0, 0, view.width, view.height, dp(18).toFloat())
                        }
                    }
                isClickable = true
            }
        root.addView(
            card,
            FrameLayout.LayoutParams(width, height).apply {
                leftMargin = location[0]
                topMargin = top
                gravity = Gravity.TOP or Gravity.LEFT
            },
        )

        fun button(icon: ImageView, label: TextView, onClick: () -> Unit): LinearLayout {
            icon.apply {
                imageTintList = ColorStateList.valueOf(Color.WHITE)
                scaleType = ImageView.ScaleType.CENTER
            }
            label.apply {
                setTextColor(Color.WHITE)
                textSize = 12f
                gravity = Gravity.CENTER
                setPadding(0, dp(6), 0, 0)
            }
            return LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                addView(icon, LinearLayout.LayoutParams(dp(52), dp(52)))
                addView(label, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
                setOnClickListener { onClick() }
            }
        }

        fun circle(color: Int) =
            GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(color)
            }

        val bell = ImageView(context)
        val bellLabel = TextView(context)
        var isAllowed = allowed
        fun renderBell() {
            bell.setImageResource(
                if (isAllowed) R.drawable.ic_miuix_bell else R.drawable.ic_miuix_bell_off
            )
            bell.background = circle(if (isAllowed) BLUE else TRANSLUCENT)
            bellLabel.setText(if (isAllowed) R.string.miuix_allow else R.string.miuix_mute)
        }
        renderBell()
        val bellButton =
            button(bell, bellLabel) {
                onAllowedChanged?.let {
                    isAllowed = !isAllowed
                    it(isAllowed)
                    renderBell()
                }
            }
        bellButton.isEnabled = onAllowedChanged != null
        bellButton.alpha = if (onAllowedChanged != null) 1f else 0.4f

        val more = ImageView(context)
        more.setImageResource(R.drawable.ic_miuix_more)
        more.background = circle(TRANSLUCENT)
        val moreLabel = TextView(context)
        moreLabel.setText(R.string.miuix_more)
        val moreButton =
            button(more, moreLabel) {
                dialog.dismiss()
                onMore.run()
            }

        val buttons =
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_HORIZONTAL
                addView(bellButton, LinearLayout.LayoutParams(dp(88), WRAP_CONTENT))
                addView(moreButton, LinearLayout.LayoutParams(dp(88), WRAP_CONTENT))
            }
        root.addView(
            buttons,
            FrameLayout.LayoutParams(width, WRAP_CONTENT).apply {
                leftMargin = location[0]
                topMargin = top + height + dp(14)
                gravity = Gravity.TOP or Gravity.LEFT
            },
        )

        // Close together with the screen or the shade row.
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(c: Context, intent: Intent) = dialog.dismiss()
            }
        val detachListener =
            object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {}

                override fun onViewDetachedFromWindow(v: View) = dialog.dismiss()
            }

        return try {
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
            dialog.setContentView(root, ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            dialog.window!!.apply {
                setType(WindowManager.LayoutParams.TYPE_STATUS_BAR_SUB_PANEL)
                setLayout(MATCH_PARENT, MATCH_PARENT)
                setDecorFitsSystemWindows(false)
                addFlags(
                    WindowManager.LayoutParams.FLAG_DIM_BEHIND or
                        WindowManager.LayoutParams.FLAG_BLUR_BEHIND or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                )
                attributes =
                    attributes.apply {
                        dimAmount = 0.6f
                        blurBehindRadius = dp(24)
                        fitInsetsTypes = 0
                        layoutInDisplayCutoutMode =
                            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                        title = TAG
                    }
            }
            context.registerReceiver(
                receiver,
                IntentFilter(Intent.ACTION_SCREEN_OFF),
                Context.RECEIVER_NOT_EXPORTED,
            )
            row.addOnAttachStateChangeListener(detachListener)
            dialog.setOnDismissListener {
                context.unregisterReceiver(receiver)
                row.removeOnAttachStateChangeListener(detachListener)
            }
            dialog.show()
            current = WeakReference(dialog)
            true
        } catch (e: RuntimeException) {
            Log.e(TAG, "Unable to show the notification popover", e)
            false
        }
    }

    @JvmStatic
    fun dismiss() {
        current.get()?.takeIf { it.isShowing }?.dismiss()
        current.clear()
    }

    /** A [Picture] based snapshot, which also copes with hardware bitmaps inside the row. */
    private fun snapshot(row: View, width: Int, height: Int): Bitmap? =
        try {
            val picture = Picture()
            val canvas = picture.beginRecording(width, height)
            row.draw(canvas)
            picture.endRecording()
            Bitmap.createBitmap(picture, width, height, Bitmap.Config.HARDWARE)
        } catch (e: RuntimeException) {
            Log.e(TAG, "Unable to snapshot the notification", e)
            null
        }
}
