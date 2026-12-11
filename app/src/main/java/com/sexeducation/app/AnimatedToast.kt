package com.sexeducation.app

import android.app.Activity
import android.content.Context
import android.graphics.drawable.AnimatedVectorDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.drawable.DrawableCompat

/**
 * In-app toast feedback with motion: slides down from the top with a soft
 * bounce, auto-dismisses with fade + slide after ~2.3s. Success toasts show
 * a self-drawing checkmark (AnimatedVectorDrawable, SVG stroke-trim style).
 *
 * Falls back to a plain system toast when called from a non-activity context.
 * Respects reduced motion (no slide/bounce, quick auto-dismiss).
 */
object AnimatedToast {

    enum class Type { NEUTRAL, SUCCESS }

    private const val TAG = "animated_toast"
    private const val SHOW_MS = 2300L

    fun show(context: Context, textRes: Int, type: Type = Type.NEUTRAL) {
        show(context, context.getString(textRes), type)
    }

    fun show(context: Context, text: String, type: Type = Type.NEUTRAL) {
        val activity = context as? Activity
        if (activity == null || activity.isFinishing || activity.isDestroyed) {
            Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
            return
        }
        activity.runOnUiThread { attach(activity, text, type) }
    }

    private fun attach(activity: Activity, text: String, type: Type) {
        val decor = activity.window.decorView as? ViewGroup ?: return
        val lp = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.CENTER_HORIZONTAL
        )
        lp.topMargin = statusBarInset(activity, decor) + dp(activity, 14)

        // Remove any previous toast instantly (no stacking).
        for (i in (decor.childCount - 1) downTo 0) {
            val child = decor.getChildAt(i)
            if (child.tag == TAG) decor.removeView(child)
        }

        val content = buildView(activity, text, type)
        content.tag = TAG
        content.alpha = 0f
        content.translationY = -dp(activity, 30).toFloat()
        decor.addView(content, lp)

        content.post {
            if (Motion.isReduced(activity)) {
                content.alpha = 1f
                content.translationY = 0f
                content.postDelayed({ decor.removeView(content) }, 1600)
                return@post
            }
            content.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(320)
                .setInterpolator(android.view.animation.OvershootInterpolator(1.1f))
                .start()
            content.postDelayed({ dismiss(decor, content) }, SHOW_MS)
        }
    }

    private fun dismiss(decor: ViewGroup, content: android.view.View) {
        content.animate()
            .alpha(0f)
            .translationY(-dp(decor.context, 26).toFloat())
            .setDuration(240)
            .withEndAction {
                if (content.parent === decor) decor.removeView(content)
            }
            .start()
    }

    private fun buildView(activity: Activity, text: String, type: Type): LinearLayout {
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(R.drawable.bg_animated_toast)
            val h = dp(activity, 18)
            val v = dp(activity, 10)
            setPadding(h, v, h, v)
        }
        if (type == Type.SUCCESS) {
            val icon = ImageView(activity).apply {
                layoutParams = LinearLayout.LayoutParams(dp(activity, 20), dp(activity, 20)).apply {
                    marginEnd = dp(activity, 10)
                }
                setImageResource(R.drawable.avd_check_success)
            }
            row.addView(icon)
            (icon.drawable as? AnimatedVectorDrawable)?.start()
        }
        val label = TextView(activity).apply {
            this.text = text
            textSize = 14f
            setTextColor(android.graphics.Color.WHITE)
            typeface = ResourcesCompat.getFont(activity, R.font.inter_medium)
        }
        row.addView(label)
        return row
    }

    private fun statusBarInset(activity: Activity, decor: android.view.View): Int {
        val insets = decor.rootWindowInsets
        if (insets != null && insets.systemWindowInsetTop > 0) return insets.systemWindowInsetTop
        val id = activity.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) activity.resources.getDimensionPixelSize(id) else dp(activity, 24)
    }

    private fun dp(context: Context, value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), context.resources.displayMetrics
        ).toInt()
}
