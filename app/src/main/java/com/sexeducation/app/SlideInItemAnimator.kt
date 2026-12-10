package com.sexeducation.app

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.view.View
import android.view.animation.DecelerateInterpolator
import androidx.recyclerview.widget.DefaultItemAnimator
import androidx.recyclerview.widget.RecyclerView

/**
 * RecyclerView item animator that slides newly added posts in from below
 * with a soft decelerating curve (used for endless scrolling pages).
 * Removals, moves and changes keep the default Material motion.
 */
class SlideInItemAnimator : DefaultItemAnimator() {

    private val animating = mutableSetOf<RecyclerView.ViewHolder>()

    override fun animateAdd(holder: RecyclerView.ViewHolder): Boolean {
        val view = holder.itemView
        animating.add(holder)
        view.translationY = SLIDE_IN_DISTANCE
        view.alpha = 0f
        view.animate()
            .translationY(0f)
            .alpha(1f)
            .setDuration(DURATION_MS)
            .setInterpolator(DecelerateInterpolator(1.45f))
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

    companion object {
        private const val DURATION_MS = 430L
        private const val SLIDE_IN_DISTANCE = 140f
    }
}
