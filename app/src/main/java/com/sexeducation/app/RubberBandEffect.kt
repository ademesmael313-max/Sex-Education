package com.sexeducation.app

import android.view.MotionEvent
import android.view.View
import android.view.animation.OvershootInterpolator
import androidx.recyclerview.widget.RecyclerView

/**
 * Rubber-band overscroll for the bottom end of the feed.
 *
 * Pulling past the last post stretches the spacing *between* the visible
 * items — each card moves a progressively larger share of the pull, so gaps
 * grow evenly — instead of dragging the whole container as a rigid block.
 * On release every item springs back with a slight stagger, giving the list
 * a jelly settle. The damped stretch never exceeds [MAX_STRETCH_DP] no
 * matter how hard the user pulls (iOS-style rubber banding).
 *
 * Only the bottom edge is handled; the top edge belongs to the pull-to-
 * refresh gesture. Skipped entirely when system animations are off
 * (reduced motion).
 */
class RubberBandEffect(private val recycler: RecyclerView) :
    RecyclerView.OnItemTouchListener {

    private var downAtBottom = false
    private var engaged = false
    private var lastY = 0f
    private var rawPull = 0f

    /**
     * Installs the effect. Call once after the RecyclerView is set up.
     * Reduced motion is read live per gesture (cheap, cached by [Motion]),
     * so toggling system animations applies without a restart.
     */
    fun attach() {
        if (Motion.isReduced(recycler.context)) return
        recycler.addOnItemTouchListener(this)
        // A view that is recycled mid-spring must not keep its stretch.
        recycler.addOnChildAttachStateChangeListener(object :
            RecyclerView.OnChildAttachStateChangeListener {
            override fun onChildViewAttachedToWindow(view: View) {}
            override fun onChildViewDetachedFromWindow(view: View) {
                view.animate().cancel()
                view.translationY = 0f
            }
        })
    }

    override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
        if (Motion.isReduced(rv.context)) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downAtBottom = !rv.canScrollVertically(1)
                engaged = false
                rawPull = 0f
                lastY = e.y
            }
            MotionEvent.ACTION_MOVE -> {
                val dy = e.y - lastY
                lastY = e.y
                // Engage when dragging further down while already at the
                // bottom (either the touch started there or a fling/scroll
                // just ran the list to its end).
                val atBottom = !rv.canScrollVertically(1)
                if (!engaged && dy > 0f && atBottom && (downAtBottom || dy > ENGAGE_SLOP_PX)) {
                    engaged = true
                    rawPull = 0f
                    lastY = e.y
                    rv.stopScroll()
                }
            }
        }
        return engaged
    }

    override fun onTouchEvent(rv: RecyclerView, e: MotionEvent) {
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                val dy = e.y - lastY
                lastY = e.y
                rawPull = (rawPull + dy).coerceAtLeast(0f)
                applyStretch(damped(rawPull))
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                springBack()
                engaged = false
                rawPull = 0f
            }
        }
    }

    override fun onRequestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {}

    /** Fraction of the pull that is actually applied, capped and damped. */
    private fun damped(raw: Float): Float {
        val max = maxStretchPx()
        return max * raw / (raw + LAMBDA_PX)
    }

    /** Stretches the gaps: child i moves (i+1)/(n+1) of the stretch. */
    private fun applyStretch(stretch: Float) {
        val n = recycler.childCount
        if (n == 0) return
        for (i in 0 until n) {
            val child = recycler.getChildAt(i) ?: continue
            child.animate().cancel()
            child.translationY = stretch * (i + 1) / (n + 1)
        }
    }

    /** Springs every stretched item back, slightly staggered (jelly). */
    private fun springBack() {
        val n = recycler.childCount
        for (i in 0 until n) {
            val child = recycler.getChildAt(i) ?: continue
            if (child.translationY == 0f) continue
            child.animate()
                .translationY(0f)
                .setDuration(SPRING_MS)
                .setStartDelay((i * STAGGER_MS).coerceAtMost(120L))
                .setInterpolator(OvershootInterpolator(0.9f))
                .start()
        }
    }

    private fun maxStretchPx(): Float = recycler.resources.displayMetrics.density * MAX_STRETCH_DP

    companion object {
        /** How far the gaps can stretch in total, however hard the user pulls. */
        private const val MAX_STRETCH_DP = 150f
        /** Pull distance at which the stretch reaches half its maximum. */
        private const val LAMBDA_PX = 170f
        /** Fling/scroll arriving at the bottom must pull this far to engage. */
        private const val ENGAGE_SLOP_PX = 6f
        private const val SPRING_MS = 380L
        private const val STAGGER_MS = 14L
    }
}
