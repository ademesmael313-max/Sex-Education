package com.sexeducation.app

import android.animation.Animator
import android.transition.TransitionValues
import android.util.Log
import android.view.ViewGroup
import com.google.android.material.transition.platform.MaterialContainerTransform

/**
 * A [MaterialContainerTransform] that can never take the app down.
 *
 * Material's `createAnimator` resolves the surface it draws the morph into by
 * walking up from the shared-element view to `android.R.id.content`
 * (`TransitionUtils.findAncestorById`). The window shared-element machinery
 * can break that assumption in racy ways, and every one of them is fatal:
 *
 *  - The end view lost its parent (a finishing/recreating activity race).
 *    Material then falls back to the *start* view — which, for a window
 *    shared-element enter transition, is the framework's snapshot ghost
 *    living in the decor's overlay, **not** under `android.R.id.content`.
 *  - The ghost itself is name-matched as the end view before the real view.
 *
 * Either way `findAncestorById` throws
 * `IllegalArgumentException: android:id/content is not a valid ancestor`
 * from a pre-draw listener, crashing the app mid-navigation. Observed on
 * Android 13 (v1.31), right after the photo-bitmap fix let the earlier
 * capture step succeed — this race was always there, just unreachable
 * behind the previous crash.
 *
 * The morph is decoration, so when its assumptions don't hold it is skipped
 * calmly: `createAnimator` returns null — the platform's standard "no
 * animation for this transition" contract — and the already-laid-out screen
 * simply appears. Everything else about the transform is unchanged, and the
 * enter/return pair both keep their normal behavior whenever the race does
 * not occur (the overwhelmingly common case).
 */
class SafeContainerTransform : MaterialContainerTransform() {

    override fun createAnimator(
        sceneRoot: ViewGroup,
        startValues: TransitionValues?,
        endValues: TransitionValues?
    ): Animator? = try {
        super.createAnimator(sceneRoot, startValues, endValues)
    } catch (e: IllegalArgumentException) {
        // E.g. "android:id/content is not a valid ancestor" when the
        // machinery handed us a detached or decor-overlay ghost view.
        // Skip the morph; never crash navigation over a decoration.
        Log.w(TAG, "Skipping container morph: ${e.message}")
        null
    }

    private companion object {
        const val TAG = "SafeContainerTransform"
    }
}
