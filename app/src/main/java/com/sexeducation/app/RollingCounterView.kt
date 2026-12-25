package com.sexeducation.app

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.LinearLayout

/**
 * Rolling number counter: when the displayed value changes, digits roll
 * vertically like a mechanical odometer — the outgoing digit slides up and
 * out while the incoming one slides in from below, with the fastest
 * (rightmost) column starting first and a small per-column stagger.
 *
 * Non-digit characters (K, M, ., spaces) crossfade the same way, so values
 * like "12.4K" roll naturally. Call [setRollingText] with `animate = true`
 * only when the *same* logical value updated (e.g. a view count after a
 * feed refresh) — never on scroll rebinding, or the odometer would spin on
 * every recycled row.
 */
class RollingCounterView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    private val textSizePx: Float
    private val textColor: Int
    private var displayText: String? = null
    private var animators = mutableListOf<ValueAnimator>()

    init {
        orientation = HORIZONTAL
        val a = context.obtainStyledAttributes(
            attrs, intArrayOf(android.R.attr.textSize, android.R.attr.textColor)
        )
        textSizePx = a.getDimensionPixelSize(0, defaultSize()).toFloat()
        textColor = a.getColor(1, 0xFF49454F.toInt())
        a.recycle()
    }

    /**
     * Shows [value]. When [animate] is true and a previous value is on
     * screen, changed columns roll into place.
     */
    fun setRollingText(value: String?, animate: Boolean = false) {
        if (value == null) {
            displayText = null
            cancelAnimators()
            removeAllViews()
            return
        }
        val old = displayText
        displayText = value
        if (value == old) return

        if (old == null || !animate || Motion.isReduced(context) || width == 0) {
            buildStatic(value)
            return
        }

        cancelAnimators()
        if (old.length == value.length) {
            rollInPlace(old, value)
        } else {
            // Length changed (9.8K -> 10.2K): the whole counter rolls up.
            rollWholeString(value)
        }
    }

    /** Columns for [value], animating only the ones whose char changed. */
    private fun rollInPlace(old: String, value: String) {
        val n = value.length
        for (i in 0 until n) {
            val incoming = value[i]
            val outgoing = old[i]
            if (incoming == outgoing) continue
            val column = columnAt(i)
            column.topChar = outgoing
            column.bottomChar = incoming
            column.roll = 0f
            animateColumn(column, delayForColumn(i, n), ROLL_MS)
        }
    }

    /** Rebuilds every column; all of them slide in from below. */
    private fun rollWholeString(value: String) {
        removeAllViews()
        val n = value.length
        for (i in 0 until n) {
            val column = ColumnView(context, textSizePx, textColor)
            column.bottomChar = value[i]
            column.topChar = null
            column.roll = 0f
            addView(column)
            animateColumn(column, delayForColumn(i, n), ROLL_MS)
        }
    }

    private fun animateColumn(column: ColumnView, delayMs: Long, durationMs: Long) {
        val a = ValueAnimator.ofFloat(0f, 1f)
        a.duration = MotionTokens.durationOr(context, durationMs)
        a.startDelay = delayMs
        a.interpolator = DecelerateInterpolator(1.6f)
        a.addUpdateListener { anim ->
            column.roll = anim.animatedValue as Float
            column.invalidate()
        }
        a.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                column.roll = 1f
                column.topChar = null
                column.invalidate()
            }
        })
        animators.add(a)
        a.start()
    }

    /** Odometer stagger: the fastest (rightmost) digit rolls first. */
    private fun delayForColumn(index: Int, total: Int): Long =
        ((total - 1 - index) * MotionTokens.LIST_STAGGER_MS).coerceAtMost(210L)

    private fun buildStatic(value: String) {
        cancelAnimators()
        removeAllViews()
        for (c in value) {
            val column = ColumnView(context, textSizePx, textColor)
            column.bottomChar = c
            column.roll = 1f
            addView(column)
        }
        requestLayout()
    }

    /** Returns the column at [index], creating it if the value grew. */
    private fun columnAt(index: Int): ColumnView {
        while (childCount <= index) {
            addView(ColumnView(context, textSizePx, textColor))
        }
        return getChildAt(index) as ColumnView
    }

    private fun cancelAnimators() {
        for (a in animators) a.cancel()
        animators.clear()
    }

    private fun defaultSize(): Int =
        (resources.displayMetrics.density * 12f).toInt()

    /** One odometer digit column. */
    private class ColumnView(
        context: Context,
        textSizePx: Float,
        textColor: Int
    ) : View(context) {

        var topChar: Char? = null
        var bottomChar: Char? = null

        /** 0 = outgoing char fully visible, 1 = incoming char settled. */
        var roll: Float = 1f
            set(value) {
                field = value
                alphaForTop = if (field < 1f) 1f - field * 0.6f else 0f
            }

        private var alphaForTop = 0f
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textColor
            textSize = textSizePx
            // Matches TextAppearance.Material3.LabelMedium (sans-serif-medium).
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        private val fontHeight = -paint.fontMetrics.ascent + paint.fontMetrics.descent
        private val columnWidth = measureWidestChar()

        private fun measureWidestChar(): Float {
            var w = 0f
            for (c in "0123456789KM.") {
                w = maxOf(w, paint.measureText(c.toString()))
            }
            return w
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            setMeasuredDimension(
                columnWidth.toInt() + paddingLeft + paddingRight,
                (fontHeight * 1.06f).toInt() + paddingTop + paddingBottom
            )
        }

        override fun onDraw(canvas: Canvas) {
            val h = height.toFloat()
            val ty = roll * h
            // The outgoing char rides up and fades; the incoming one
            // rises in from below, clipped to this column's bounds.
            topChar?.let { drawChar(canvas, it, -ty, alphaForTop) }
            bottomChar?.let { drawChar(canvas, it, h - ty, 1f) }
        }

        private fun drawChar(canvas: Canvas, c: Char, offsetY: Float, alpha: Float) {
            if (alpha <= 0f) return
            canvas.save()
            canvas.clipRect(0f, 0f, width.toFloat(), height.toFloat())
            paint.alpha = (alpha * 255).toInt()
            // Center the glyph horizontally, and vertically by ascent+descent.
            val cx = (width - paint.measureText(c.toString())) / 2f
            val baseline = offsetY + (height - fontHeight) / 2f +
                fontHeight - paint.fontMetrics.descent
            canvas.drawText(c.toString(), cx, baseline, paint)
            canvas.restore()
            paint.alpha = 255
        }
    }

    companion object {
        private val ROLL_MS = MotionTokens.DURATION_LONG
    }
}
