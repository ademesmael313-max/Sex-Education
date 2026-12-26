package com.sexeducation.app

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.animation.PathInterpolator
import com.google.android.material.color.MaterialColors

/**
 * A calm horizontal effectiveness bar with an animated fill — the
 * animateFloatAsState sibling. The numeric percent label always sits next
 * to it in the row layout, so color and length never carry the meaning
 * alone. Re-animates from its current fraction when the value changes
 * (mode switches); under reduced motion the change is instant.
 */
class EffectivenessBarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = MaterialColors.getColor(
            this@EffectivenessBarView,
            com.google.android.material.R.attr.colorSurfaceContainerHighest,
            0x14384C4C
        )
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = MaterialColors.getColor(
            this@EffectivenessBarView, android.R.attr.colorPrimary, 0xFF52707A.toInt()
        )
    }
    private val rect = RectF()
    private var fraction = 0f
    private var animator: ValueAnimator? = null

    init {
        // 10dp tall, 5dp fully rounded ends.
        minimumHeight = (10 * resources.displayMetrics.density).toInt()
    }

    /**
     * Animates to [percent] (0..100, clamped). [animate] false (or reduced
     * motion) snaps; otherwise a 320ms calm tween from the current value.
     */
    fun setPercent(percent: Float, animate: Boolean) {
        val target = (percent.coerceIn(0f, 100f)) / 100f
        animator?.cancel()
        if (!animate || Motion.isReduced(context)) {
            fraction = target
            invalidate()
            return
        }
        animator = ValueAnimator.ofFloat(fraction, target).apply {
            duration = 320L
            interpolator = CALM
            addUpdateListener { a ->
                fraction = a.animatedValue as Float
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    animator = null
                }
            })
        }.also { it.start() }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = minimumHeight.coerceAtLeast(suggestedMinimumHeight)
        setMeasuredDimension(width, height)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val radius = height / 2f
        rect.set(0f, 0f, width.toFloat(), height.toFloat())
        canvas.drawRoundRect(rect, radius, radius, trackPaint)
        if (fraction > 0f) {
            val right = (width * fraction).coerceAtLeast(height.toFloat())
            rect.set(0f, 0f, right, height.toFloat())
            canvas.drawRoundRect(rect, radius, radius, fillPaint)
        }
    }

    private companion object {
        val CALM = PathInterpolator(0.2f, 0f, 0f, 1f)
    }
}
