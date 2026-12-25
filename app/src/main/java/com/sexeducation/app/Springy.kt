package com.sexeducation.app

import android.view.MotionEvent
import android.view.View
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce

/**
 * Spring physics for every tappable view: press scales down (0.95), release
 * springs back with the [MotionTokens.Springs.SubtleSnap] profile — a
 * whisper of life, never bouncy. The Android equivalent of a Framer Motion
 * spring tap interaction.
 *
 * The touch listener returns false, so normal click handling, ripples,
 * keyboard navigation and accessibility are completely unaffected.
 */
object Springy {

    /**
     * Attaches the press/release spring to [view]. [pressScale] can be
     * deepened for hero-sized targets (e.g. 0.85 on 44dp action icons).
     */
    fun on(view: View, pressScale: Float = 0.95f) {
        if (Motion.isReduced(view.context)) return

        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                    v.animate().cancel()
                    springTo(v, pressScale, MotionTokens.Springs.PressIn)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    springTo(v, 1f, MotionTokens.Springs.SubtleSnap)
                }
            }
            // Never consume the event - clicks and ripples must keep working.
            false
        }
    }

    private fun springTo(
        view: View,
        scale: Float,
        spec: MotionTokens.SpringSpec
    ) {
        val force = SpringForce(scale)
            .setStiffness(spec.stiffness)
            .setDampingRatio(spec.dampingRatio)
        SpringAnimation(view, DynamicAnimation.SCALE_X).setSpring(force).start()
        SpringAnimation(view, DynamicAnimation.SCALE_Y).setSpring(force).start()
    }
}
