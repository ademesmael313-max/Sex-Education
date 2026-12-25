package com.sexeducation.app

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Parcelable
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import com.google.android.material.transition.platform.MaterialContainerTransformSharedElementCallback

/**
 * Crash-proof shared-element snapshot capture for the container transform.
 *
 * The exit side of a scene transition captures each shared element into a
 * bitmap with a *software* canvas (`TransitionUtils.createViewBitmap`). A
 * view tree that holds a hardware bitmap — e.g. a photo decoded by Coil with
 * its default `allowHardware(true)` on API 26+ — throws
 * `IllegalArgumentException: Software rendering doesn't support hardware
 * bitmaps` from that draw, which crashes navigation (seen on Android 13,
 * v1.30).
 *
 * Feed and hero images are requested with `allowHardware(false)` so this
 * should never trigger; this callback is the second line of defence:
 *
 *  1. Before capture, any hardware-bitmap drawable in the shared element
 *     tree is temporarily swapped for an ARGB_8888 copy (hardware bitmaps
 *     *can* be copied to a software config). The originals are restored
 *     afterwards — steady-state rendering keeps its memory benefits.
 *  2. If capture still throws (e.g. a hardware bitmap wrapped inside Coil's
 *     crossfade drawable), the snapshot is skipped: returning null is
 *     explicitly allowed by the `SharedElementCallback` contract — the
 *     remote activity simply gets no ghost bitmap, and the morph itself
 *     animates the real views, unaffected.
 */
class SoftSnapshotSharedElementCallback : MaterialContainerTransformSharedElementCallback() {

    override fun onCaptureSharedElementSnapshot(
        sharedElement: View,
        viewToGlobalMatrix: Matrix,
        screenBounds: RectF
    ): Parcelable? {
        val restores = ArrayList<Pair<ImageView, Drawable>>(4)
        return try {
            softenHardwareBitmaps(sharedElement, restores)
            super.onCaptureSharedElementSnapshot(sharedElement, viewToGlobalMatrix, screenBounds)
        } catch (e: RuntimeException) {
            // A snapshot is optional; never let the capture take the app down.
            null
        } finally {
            for ((view, original) in restores) view.setImageDrawable(original)
        }
    }

    /**
     * Recursively replaces hardware-bitmap drawables with software copies,
     * recording each swap so [onCaptureSharedElementSnapshot] can put the
     * originals back. Only direct `BitmapDrawable`s are swapped — anything
     * deeper (crossfade wrappers) is left to the catch-and-skip path above.
     */
    private fun softenHardwareBitmaps(view: View, restores: MutableList<Pair<ImageView, Drawable>>) {
        if (view is ImageView) {
            val drawable = view.drawable
            if (drawable is BitmapDrawable && drawable.bitmap.config == Bitmap.Config.HARDWARE) {
                val software = try {
                    drawable.bitmap.copy(Bitmap.Config.ARGB_8888, false)
                } catch (t: Throwable) {
                    // OOM or a copy the platform refuses: leave it in place;
                    // if it then can't be drawn, the catch above skips the
                    // snapshot instead of crashing.
                    null
                }
                if (software != null) {
                    restores += view to drawable
                    view.setImageDrawable(BitmapDrawable(view.resources, software))
                }
            }
        } else if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                softenHardwareBitmaps(view.getChildAt(index), restores)
            }
        }
    }
}
