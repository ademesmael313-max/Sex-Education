package com.sexeducation.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.View
import com.google.android.material.color.MaterialColors

/**
 * A tiny 18dp hairline progress ring for the collapsed TOC pill —
 * track at 40% outline variant, arc in the theme primary. The reading
 * progress (0..1) drives the arc sweep; updates are cheap invalidations.
 */
class TocRingView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = strokePx
        strokeCap = Paint.Cap.ROUND
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = strokePx
        strokeCap = Paint.Cap.ROUND
    }
    private val rect = RectF()
    private val strokePx = 2.5f * resources.displayMetrics.density

    init {
        trackPaint.color = (outlineVariant() and 0x00FFFFFF) or 0x66000000
        arcPaint.color = primary()
    }

    private var sweep = 0f

    fun setProgress(fraction: Float) {
        sweep = 360f * fraction.coerceIn(0f, 1f)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val inset = strokePx / 2f + 0.5f
        rect.set(inset, inset, width - inset, height - inset)
        canvas.drawArc(rect, 0f, 360f, false, trackPaint)
        if (sweep > 0f) canvas.drawArc(rect, -90f, sweep, false, arcPaint)
    }

    private fun primary(): Int = MaterialColors.getColor(
        this, com.google.android.material.R.attr.colorPrimary, 0xFF52707A.toInt()
    )

    private fun outlineVariant(): Int = MaterialColors.getColor(
        this, com.google.android.material.R.attr.colorOutlineVariant, 0xFF79747E.toInt()
    )
}
