package com.sexeducation.app

import android.app.Activity
import android.content.Intent

/**
 * Route-tier navigation transitions (the View-system equivalent of keyed
 * enterTransition / exitTransition / popEnter / popExit on navigation
 * destinations).
 *
 * Tier taxonomy — each tier owns its motion so flows never clash:
 *
 *  1. Container Transform: feed card -> post detail (shared element
 *     `PostTransitionKeys.container`). Shared-element scene transition —
 *     untouched by this tier.
 *  2. Shared Axis Z-depth: hierarchical sub-screens (Settings, and future
 *     module/lesson sub-screens). Depth in, depth out — no horizontal
 *     sweep, no shared element keys, so it can never collide with tier 1.
 *  3. Top-level tabs (Search / Saved): subtle, short crossfade in both
 *     directions (fade_quick pair).
 *
 * Reduced motion (system animations disabled) falls back to a plain
 * crossfade for every tier, and window animations are additionally gated
 * by the platform's window animation scale.
 */
object ZDepthTransitions {

    /**
     * Launches a hierarchical sub-screen with the forward Z-depth pair:
     * the new screen rises gently toward the viewer while the previous one
     * recedes in depth.
     */
    fun launch(activity: Activity, intent: Intent) {
        activity.startActivity(intent)
        if (Motion.isReduced(activity)) {
            // Clean cross-fade fallback (no scale, no depth).
            @Suppress("DEPRECATION")
            activity.overridePendingTransition(R.anim.fade_quick_in, R.anim.fade_quick_out)
        } else {
            @Suppress("DEPRECATION")
            activity.overridePendingTransition(R.anim.zdepth_forward_in, R.anim.zdepth_forward_out)
        }
    }

    /**
     * Finishes the current sub-screen with the pop Z-depth pair: this
     * screen lifts away from the viewer while the prior layer returns to
     * the front. Call right after `super.finish()` in the activity's
     * `finish()` override.
     */
    fun popAfterFinish(activity: Activity) {
        if (Motion.isReduced(activity)) {
            @Suppress("DEPRECATION")
            activity.overridePendingTransition(R.anim.fade_quick_in, R.anim.fade_quick_out)
        } else {
            @Suppress("DEPRECATION")
            activity.overridePendingTransition(R.anim.zdepth_pop_in, R.anim.zdepth_pop_out)
        }
    }

    /**
     * Finishes a top-level tab screen (Search / Saved) with the subtle
     * short crossfade, matching how tab entry looks from the bottom bar.
     */
    fun popAfterFinishAsTab(activity: Activity) {
        @Suppress("DEPRECATION")
        activity.overridePendingTransition(R.anim.fade_quick_in, R.anim.fade_quick_out)
    }
}
