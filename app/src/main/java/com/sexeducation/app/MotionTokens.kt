package com.sexeducation.app

import android.content.Context
import android.view.animation.PathInterpolator

/**
 * Centralized motion tokens — the single source of truth every animation
 * in the app draws from, so the whole product feels cohesive, calm and
 * editorial (never bouncy, rubbery or frantic), and degrades cleanly for
 * reduced-motion users.
 *
 * Usage rules for future contributors:
 *  - Durations: pick the nearest named duration; never invent a bespoke
 *    one without adding a token here.
 *  - Springs: [Springs.SubtleSnap] for micro-interactions (presses, chips),
 *    [Springs.ContentExpand] for anything that changes layout size
 *    (disclosures, reveals), [Springs.ContainerBounds] for shared-element /
 *    container-transform bounds.
 *  - Always gate anything heavier than a short fade with
 *    [Motion.isReduced], or take the duration through [durationOr] which
 *    snaps to 0 for reduced-motion users.
 */
object MotionTokens {

    // --- durations --------------------------------------------------------------

    /** Short (180ms): fades, chrome swaps, badge tints, quick crossfades. */
    const val DURATION_SHORT = 180L

    /** Medium (260ms): content morphs, color tweens, disclosures, icon pops. */
    const val DURATION_MEDIUM = 260L

    /** Long (420ms): container transforms, screen-depth moves, odometer rolls. */
    const val DURATION_LONG = 420L

    /** Stagger between items of one entering batch / rolling columns (ms). */
    const val LIST_STAGGER_MS = 30L

    // --- springs ----------------------------------------------------------------
    //
    // Expressed as (dampingRatio, stiffness) for androidx dynamicanimation
    // (the View sibling of Compose's spring()). All three are near-critical
    // or critically damped: they settle fast with at most a whisper of
    // overshoot — never bouncy.

    /** A named spring: [dampingRatio] 1.0 = no bounce, [stiffness] 320 ≈ medium-low. */
    data class SpringSpec(val dampingRatio: Float, val stiffness: Float)

    object Springs {
        /**
         * Shared-element / container-transform bounds. Near-critical
         * damping: the morph arrives quickly and settles with almost no
         * overshoot. Use for anything that moves another view's bounds.
         */
        val ContainerBounds = SpringSpec(dampingRatio = 0.86f, stiffness = 320f)

        /**
         * Accordions, glossary reveals, quiz explanations — anything whose
         * height changes. Critically damped (no bounce) at medium-low
         * stiffness so layout changes breathe without jumping.
         */
        val ContentExpand = SpringSpec(dampingRatio = 1.0f, stiffness = 400f)

        /**
         * Chips, toggles, presses and other micro-interactions. A whisper
         * of life (0.82 damping) at snappier stiffness.
         */
        val SubtleSnap = SpringSpec(dampingRatio = 0.82f, stiffness = 420f)

        /**
         * The press-in half of a micro-interaction: slightly stiffer and
         * calmer than [SubtleSnap] so the element feels gripped, not hit.
         */
        val PressIn = SpringSpec(dampingRatio = 0.9f, stiffness = 700f)
    }

    // --- reduced-motion helper ----------------------------------------------------

    /**
     * The `fadeOr(reducedMotion, normalSpec)` equivalent: returns
     * [durationMs], or 0 (snap) when the user has animations disabled.
     */
    fun durationOr(context: Context, durationMs: Long): Long =
        if (Motion.isReduced(context)) 0L else durationMs

    // --- signature specs ----------------------------------------------------------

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

    // --- liquid heart (like micro-interaction) -------------------------------------

    /** Liquid pour-in when liking. */
    const val HEART_FILL_MS = 520L
    /** Drain when un-liking. */
    const val HEART_DRAIN_MS = 260L
    /** Double-tap burst grow. */
    const val HEART_BURST_MS = 260L
    /** Double-tap burst fade-out. */
    const val HEART_BURST_FADE_MS = 420L
    /** Describe/Translate "breathing" while work is in flight. */
    const val BUTTON_PULSE_MS = 800L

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
