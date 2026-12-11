package com.sexeducation.app

import android.view.MotionEvent
import android.view.View
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce

/**
 * Spring physics for every tappable view: press scales down (0.95), release
 * springs back with a small overshoot (stiffness 300, damping 0.55) — the
 * Android equivalent of a Framer Motion spring tap interaction.
 *
 * The touch listener returns false, so normal click handling, ripples,
 * keyboard navigation and accessibility are completely unaffected.
 */
object Springy {

    private const val PRESS_STIFFNESS = 700f
    private const val PRESS_DAMPING = 0.85f
    private const val RELEASE_STIFFNESS = 300f
    private const val RELEASE_DAMPING = 0.55f

    fun on(view: View, pressScale: Float = 0.95f) {
        if (Motion.isReduced(view.context)) return

        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                    v.animate().cancel()
                    springTo(v, pressScale, PRESS_STIFFNESS, PRESS_DAMPING)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    springTo(v, 1f, RELEASE_STIFFNESS, RELEASE_DAMPING)
                }
            }
            // Never consume the event - clicks and ripples must keep working.
            false
        }
    }

    private fun springTo(view: View, scale: Float, stiffness: Float, damping: Float) {
        val force = SpringForce(scale)
            .setStiffness(stiffness)
            .setDampingRatio(damping)
        SpringAnimation(view, DynamicAnimation.SCALE_X).setSpring(force).start()
        SpringAnimation(view, DynamicAnimation.SCALE_Y).setSpring(force).start()
    }
}
