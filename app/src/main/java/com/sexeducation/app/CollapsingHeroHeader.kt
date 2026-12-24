package com.sexeducation.app

import android.graphics.drawable.ColorDrawable
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.ViewCompat
import kotlin.math.abs

/**
 * Scroll-linked collapsing hero header: parallax retreat + gentle scale +
 * alpha fade for the hero, and a translucent pinned top bar that inherits
 * the page's identity (title, hairline, surface translucency) as the hero
 * exits.
 *
 * Frame-budget safe — the View equivalent of driving everything from
 * `graphicsLayer` lambdas: every per-frame update is a render-thread view
 * property (translationY / scaleX-Y / view alpha / drawable alpha), set
 * from the ScrollView's scroll-change listener. No recomposition, no
 * relayout, no per-frame allocation, so scrolling stays locked to the
 * display's frame rate.
 *
 * Normalized progress: `0f` = hero fully expanded (top of the article),
 * `1f` = hero fully collapsed (bar owns the identity). For short articles
 * without media the progress is pinned to `1f` so the bar starts opaque
 * and fully titled.
 *
 * Reduced motion: parallax and scale are clamped off; the pinned bar
 * still fades in with scroll so the accessible header is always clear.
 */
class CollapsingHeroHeader(
    private val scroll: ScrollView,
    private val hero: View?,
    private val toolbar: LinearLayout,
    private val title: TextView,
    private val hairline: View,
    barColor: Int
) {

    /** Normalized collapse progress, 0f..1f (inspectable for tests). */
    var progress: Float = 0f
        private set

    private val barBackground = ColorDrawable(barColor).mutate()
    private val density = scroll.resources.displayMetrics.density

    init {
        toolbar.background = barBackground
        barBackground.alpha = 0
    }

    /**
     * Attaches the scroll telemetry. Safe to call once the view hierarchy
     * is laid out (e.g. from `bind`); re-applies the current scroll state
     * so orientation changes and restoration land in the right visual state.
     */
    fun bind() {
        // View-level scroll telemetry (API 23+): fires on the UI thread but
        // only touches render-thread properties, so no relayout occurs.
        @Suppress("UNCHECKED_CHANGE")
        scroll.setOnScrollChangeListener { _, _, scrollY, _, _ ->
            onScrolled(scrollY)
        }
        scroll.post { onScrolled(scroll.scrollY) }
    }

    private fun onScrolled(scrollY: Int) {
        val heroHeight = hero?.takeIf { it.visibility == View.VISIBLE }?.height ?: 0
        progress = if (heroHeight == 0) 1f
        else (scrollY.toFloat() / heroHeight).coerceIn(0f, 1f)
        apply(progress)
    }

    private fun apply(p: Float) {
        val reduced = Motion.isReduced(scroll.context)

        // --- hero layer -----------------------------------------------------
        hero?.takeIf { it.visibility == View.VISIBLE }?.let { h ->
            // Parallax: the hero retreats at 0.35x of the scroll, so it
            // lags behind the content and reads as depth. The factor < 1
            // keeps it attached to its scrolled bounds — it never detaches.
            if (!reduced) {
                h.translationY = p * h.height * MotionTokens.HERO_PARALLAX_FACTOR
                // Gentle retreat: 1.0 -> 0.94 over the collapse.
                val scale = 1f - (1f - MotionTokens.HERO_COLLAPSED_SCALE) * p
                h.scaleX = scale
                h.scaleY = scale
                // Fade into the surface only across the last stretch, by
                // which point the pinned bar owns the identity.
                h.alpha = 1f - ((p - 0.6f) / 0.4f).coerceIn(0f, 1f)
            }
        }

        // --- pinned top bar ---------------------------------------------------
        // Crossfade 0 -> 0.92 translucency of the surface color.
        barBackground.alpha = (p * MotionTokens.BAR_MAX_ALPHA * 255f).toInt().coerceIn(0, 255)
        hairline.alpha = p
        // Compact title rises gently into place as the hero exits.
        val titleAlpha = ((p - 0.2f) / 0.35f).coerceIn(0f, 1f)
        title.alpha = titleAlpha
        title.translationY = (1f - titleAlpha) * 6f * density
        // Keep the heading semantics in sync with what is actually visible.
        ViewCompat.setAccessibilityHeading(title, true)
        title.importantForAccessibility =
            if (titleAlpha > 0.5f) View.IMPORTANT_FOR_ACCESSIBILITY_YES
            else View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    companion object {
        // Kept in MotionTokens (single source of truth); re-exported for
        // readability at the call site.
        @JvmStatic
        fun percent(progress: Float): Int = (abs(progress) * 100f).toInt()
    }
}
