package com.sexeducation.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.View
import androidx.core.graphics.ColorUtils
import com.google.android.material.color.MaterialColors

/**
 * The diagram canvas: draws the base illustration plus one overlay
 * drawable per active concept layer, each with its own animated alpha —
 * the View-system equivalent of Compose `AnimatedVisibility` +
 * `fadeIn/fadeOut` inside an `aspectRatio` container.
 *
 * The view enforces the diagram's aspect ratio from its measured width
 * (rounded 24dp tonal background, like `RoundedCornerShape(24.dp)` over a
 * `colorPrimary`-washed surface), and is clipped to that outline.
 * Vector geometry carries generous inner margins, so nothing bleeds past
 * the rounded corners on any density.
 */
class DiagramStageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var base: android.graphics.drawable.Drawable? = null
    private val layerDrawables = LinkedHashMap<String, android.graphics.drawable.Drawable>()
    private var aspectRatio = 1f
    private val cornerRadiusPx = 24f * resources.displayMetrics.density

    init {
        // Tonal stage: the theme surface washed with ~5% of colorPrimary —
        // theme-aware, so it stays calm in both light and dark mode.
        val surface = MaterialColors.getColor(
            this, com.google.android.material.R.attr.colorSurface, Color.WHITE
        )
        val primary = MaterialColors.getColor(this, android.R.attr.colorPrimary, surface)
        background = GradientDrawable().apply {
            cornerRadius = cornerRadiusPx
            setColor(ColorUtils.blendARGB(surface, primary, 0.05f))
        }
        clipToOutline = true
    }

    /** Installs the diagram content; layer ids map to their overlay drawables. */
    fun setDiagram(
        baseRes: Int,
        layers: List<Pair<String, Int>>,
        aspect: Float
    ) {
        base = context.getDrawable(baseRes)?.mutate()
        layerDrawables.clear()
        for ((id, res) in layers) {
            layerDrawables[id] = context.getDrawable(res)?.mutate()
                ?: android.graphics.drawable.ColorDrawable(0) // never crash on a missing res
        }
        aspectRatio = aspect.coerceIn(0.4f, 3f)
        requestLayout()
        invalidate()
    }

    /** Sets a layer's opacity (0..1); crossfade animators drive this. */
    fun setLayerAlpha(layerId: String, alpha: Float) {
        layerDrawables[layerId]?.alpha = (255 * alpha.coerceIn(0f, 1f)).toInt()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
            .takeIf { it > 0 } ?: suggestedMinimumWidth
        val height = (width / aspectRatio).toInt().coerceAtLeast(1)
        setMeasuredDimension(width, height)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        base?.let { d ->
            d.setBounds(0, 0, width, height)
            d.draw(canvas)
        }
        for (d in layerDrawables.values) {
            if (d.alpha > 0) {
                d.setBounds(0, 0, width, height)
                d.draw(canvas)
            }
        }
    }
}
