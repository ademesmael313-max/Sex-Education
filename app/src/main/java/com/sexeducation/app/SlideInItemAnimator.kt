package com.sexeducation.app

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.util.TypedValue
import android.view.View
import android.view.animation.DecelerateInterpolator
import androidx.recyclerview.widget.DefaultItemAnimator
import androidx.recyclerview.widget.RecyclerView

/**
 * RecyclerView item animator that slides newly added posts in from below
 * (translateY 20dp -> 0 + fade, DURATION_LONG, decelerating) with a 30ms stagger
 * between the items of one batch (endless-scroll pages).
 * Removals, moves and changes keep the default Material motion.
 * Skips the animation entirely when the user has animations disabled
 * (reduced motion).
 */
class SlideInItemAnimator : DefaultItemAnimator() {

    private val animating = mutableSetOf<RecyclerView.ViewHolder>()

    /** Per-item start delays for the current batch, consumed FIFO. */
    private val pendingDelays = ArrayDeque<Long>()

    /** Call before appending a batch of items to stagger their entrance. */
    fun beginBatch(itemCount: Int) {
        pendingDelays.clear()
        for (i in 0 until itemCount) {
            pendingDelays.addLast((i * MotionTokens.LIST_STAGGER_MS).coerceAtMost(240L))
        }
    }

    override fun animateAdd(holder: RecyclerView.ViewHolder): Boolean {
        val view = holder.itemView
        if (Motion.isReduced(view.context)) {
            view.alpha = 1f
            view.translationY = 0f
            return false
        }
        animating.add(holder)
        view.translationY = slideDistance(view)
        view.alpha = 0f
        view.animate()
            .translationY(0f)
            .alpha(1f)
            .setStartDelay(pendingDelays.removeFirstOrNull() ?: 0L)
            .setDuration(MotionTokens.durationOr(view.context, MotionTokens.DURATION_LONG))
            .setInterpolator(DecelerateInterpolator(1.3f))
            .setListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    animating.remove(holder)
                    view.translationY = 0f
                    view.alpha = 1f
                }

                override fun onAnimationCancel(animation: Animator) {
                    animating.remove(holder)
                    view.translationY = 0f
                    view.alpha = 1f
                }
            })
            .start()
        // Handled manually - no pending animation pass needed.
        return false
    }

    override fun endAnimation(holder: RecyclerView.ViewHolder) {
        holder.itemView.animate().cancel()
        holder.itemView.translationY = 0f
        holder.itemView.alpha = 1f
        animating.remove(holder)
        super.endAnimation(holder)
    }

    override fun endAnimations() {
        val toEnd = animating.toList()
        for (holder in toEnd) endAnimation(holder)
        super.endAnimations()
    }

    override fun isRunning(): Boolean = animating.isNotEmpty() || super.isRunning()

    private fun slideDistance(view: View): Float = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, 20f, view.resources.displayMetrics
    )

}
