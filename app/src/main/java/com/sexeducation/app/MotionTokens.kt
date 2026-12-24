package com.sexeducation.app

import android.view.animation.PathInterpolator

/**
 * Centralized motion tokens — the calm profile every screen-to-surface
 * transition in the app draws from.
 *
 * The feel targets a near-critically damped spring (Compose equivalent:
 * dampingRatio 0.86, stiffness 320): it arrives quickly, settles with almost
 * no overshoot, and never reads as bouncy. In the View/Transition world that
 * spec is expressed as an eased path over a fixed duration.
 */
object MotionTokens {

    /**
     * Container Transform duration (card -> detail surface morph).
     * Long enough to read as one continuous surface, short enough to feel
     * responsive. No bounce at the end.
     */
    const val CONTAINER_TRANSFORM_MS = 420L

    /**
     * Near-critical damping curve: fast start, long gentle settle,
     * zero overshoot. 0.2, 0, 0, 1 is the Material "emphasized" ease.
     */
    val CONTAINER_INTERPOLATOR = PathInterpolator(0.2f, 0f, 0f, 1f)

    /**
     * Text/chrome swap fade (180–240ms window): content that is not part of
     * the morphing container crossfades so labels never overlap awkwardly
     * mid-flight.
     */
    const val CONTENT_FADE_MS = 200L

    /**
     * Rapid double-tap guard: a second card tap within this window of a
     * launch is ignored so a container transform can never be started twice
     * and double-fire transitions.
     */
    const val NAVIGATION_GUARD_MS = 500L
}
