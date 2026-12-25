package com.sexeducation.app

import android.view.View
import android.view.animation.DecelerateInterpolator
import androidx.recyclerview.widget.RecyclerView

/**
 * Staggered entrance for list content — a calm, coordinated wave, never a
 * chaotic cascade or a sluggish delay.
 *
 * The View-app equivalent of `Modifier.staggeredEntrance(...)`: the first
 * items of a newly loaded list settle upward into place one after another
 * with a short, crisp cadence. The stagger window is CAPPED, so long lists
 * (or the first screenful after a slow refresh) never feel delayed —
 * everything beyond the window appears together with the last staggered
 * item.
 *
 * Once-per-appearance: callers invoke it exactly at the empty -> populated
 * transition (MainActivity's `firstSuccessfulLoad`), and an internal key
 * guard prevents a second run for the same dataset snapshot. Scrolling up
 * and down afterwards never re-triggers pop-ins — item recycling and
 * DiffUtil moves are untouched (entrance state resets to "settled" via
 * [RecyclerView.OnChildAttachStateChangeListener]).
 *
 * Reduced motion: no vertical translation — items simply fade in with the
 * short duration, or appear immediately when animations are off entirely.
 *
 * Shared-element safety: the entrance finishes with translationY = 0 and
 * alpha = 1 on every child, so card-to-detail container transforms see no
 * residual translation once the wave has settled.
 */
object StaggeredEntrance {

    /** Dataset token already staggered (prevents double-runs). */
    private var lastKey: Int = Int.MIN_VALUE

    /**
     * Settles [recycler]'s initial children into view as a wave.
     *
     * @param key identity of the dataset appearing (e.g. its size + a
     *   timestamp); the same key never animates twice.
     * @param maxStaggerItems cap on how many items stagger (the window).
     * @param stepDelayMs cadence between staggered items.
     * @param slideDp subtle upward settle distance.
     */
    fun apply(
        recycler: RecyclerView,
        key: Int,
        maxStaggerItems: Int = DEFAULT_MAX_STAGGER_ITEMS,
        stepDelayMs: Long = MotionTokens.LIST_STAGGER_MS,
        slideDp: Float = DEFAULT_SLIDE_DP
    ) {
        if (key == lastKey) return
        lastKey = key

        // Recycled views must never inherit half-settled entrance state.
        recycler.addOnChildAttachStateChangeListener(object :
            RecyclerView.OnChildAttachStateChangeListener {
            override fun onChildViewAttachedToWindow(view: View) {
                // Only reset views the entrance is not currently animating.
                if (view.tag !== ENTRANCE_RUNNING) {
                    view.translationY = 0f
                    view.alpha = 1f
                }
            }

            override fun onChildViewDetachedFromWindow(view: View) {}
        })

        // Children exist only after the adapter data laid out.
        recycler.post {
            val reduced = Motion.isReduced(recycler.context)
            val density = recycler.resources.displayMetrics.density
            val slidePx = slideDp * density
            val n = recycler.childCount.coerceAtMost(maxStaggerItems)
            for (i in 0 until recycler.childCount) {
                val child = recycler.getChildAt(i) ?: continue
                child.animate().cancel()
                val inWindow = i < n
                val delay = if (inWindow) i * stepDelayMs else (n - 1) * stepDelayMs
                child.tag = ENTRANCE_RUNNING
                if (reduced) {
                    // Fast, subtle fade only — no vertical translation.
                    child.translationY = 0f
                    child.alpha = 0f
                } else {
                    child.translationY = slidePx
                    child.alpha = 0f
                }
                child.animate()
                    .translationY(0f)
                    .alpha(1f)
                    .setStartDelay(delay)
                    .setDuration(
                        MotionTokens.durationOr(
                            recycler.context,
                            if (reduced) MotionTokens.DURATION_SHORT else MotionTokens.DURATION_LONG
                        )
                    )
                    .setInterpolator(DecelerateInterpolator(1.3f))
                    .withEndAction { child.tag = null }
                    .start()
            }
        }
    }

    private val ENTRANCE_RUNNING = Any()

    /** Cap on the stagger window (everything beyond appears together). */
    private const val DEFAULT_MAX_STAGGER_ITEMS = 6

    /** Subtle upward settle distance. */
    private const val DEFAULT_SLIDE_DP = 12f
}
