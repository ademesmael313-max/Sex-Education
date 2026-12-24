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

    // --- Shared Axis Z-depth (hierarchical sub-screens) ----------------------
    //
    // Forward reads as "stepping deeper into a focused plane": the incoming
    // screen rises toward the viewer (0.94 -> 1) while the previous layer
    // recedes (1 -> 0.97). Pop reverses the depth axis: the dismissed screen
    // lifts away (1 -> 1.05), the prior layer returns (0.97 -> 1).
    // Never a horizontal sweep, never a bounce — calm and continuous.
    // (Numeric values live here as the single source of truth; the window
    // animation XMLs in res/anim mirror them exactly.)

    /** Forward enter: content fade duration (after a 90ms hold). */
    const val Z_FORWARD_ENTER_FADE_MS = 260L
    const val Z_FORWARD_ENTER_FADE_DELAY_MS = 90L
    /** Forward enter: surface scale duration, 0.94 -> 1. */
    const val Z_FORWARD_ENTER_SCALE_MS = 360L
    const val Z_FORWARD_ENTER_INITIAL_SCALE = 0.94f

    /** Forward exit: outgoing layer fades out quickly. */
    const val Z_FORWARD_EXIT_FADE_MS = 160L
    /** Forward exit: outgoing layer shrinks toward 0.97. */
    const val Z_FORWARD_EXIT_SCALE_MS = 300L
    const val Z_FORWARD_EXIT_TARGET_SCALE = 0.97f

    /** Pop enter: returning layer fades back in. */
    const val Z_POP_ENTER_FADE_MS = 240L
    /** Pop enter: returning layer scales 0.97 -> 1. */
    const val Z_POP_ENTER_SCALE_MS = 320L
    const val Z_POP_ENTER_INITIAL_SCALE = 0.97f

    /** Pop exit: dismissed layer fades out. */
    const val Z_POP_EXIT_FADE_MS = 180L
    /** Pop exit: dismissed layer lifts away, scaling to 1.05. */
    const val Z_POP_EXIT_SCALE_MS = 280L
    const val Z_POP_EXIT_TARGET_SCALE = 1.05f

    // --- Collapsing hero header (scroll-linked) -------------------------------

    /** Hero parallax fraction of scroll (lags behind content; < 1 keeps it attached). */
    const val HERO_PARALLAX_FACTOR = 0.35f
    /** Hero scale at full collapse (gentle retreat, never a grow). */
    const val HERO_COLLAPSED_SCALE = 0.94f
    /** Pinned top bar translucency at full collapse (0..1). */
    const val BAR_MAX_ALPHA = 0.92f
}
