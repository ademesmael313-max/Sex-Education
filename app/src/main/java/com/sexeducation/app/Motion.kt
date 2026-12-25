package com.sexeducation.app

import android.app.Application
import android.content.Context
import android.database.ContentObserver
import android.provider.Settings

/**
 * Reduced-motion support (the Android equivalent of prefers-reduced-motion
 * and Compose's `LocalReducedMotion`): when the user has animations turned
 * down or off system-wide (Animator duration scale = 0), heavy animations
 * across the app are skipped so motion stays accessible.
 *
 * The value is cached and kept live by a [ContentObserver] registered from
 * [App] (the View-app equivalent of providing `LocalReducedMotion` at the
 * theme root): toggling the system setting updates the app immediately,
 * without a restart. If observing could not be registered, callers fall
 * back to a direct (still cheap) settings read.
 */
object Motion {

    @Volatile
    private var cached: Boolean? = null

    private var observer: ContentObserver? = null

    /** True when the user has disabled animations system-wide. */
    fun isReduced(context: Context): Boolean {
        cached?.let { return it }
        // No observer (or not yet registered): read live, once.
        return read(context).also { cached = it }
    }

    /**
     * Starts observing the animator-duration-scale setting so the cached
     * value refreshes while the app runs. Call once from
     * `Application.onCreate` (guarded there; safe to call twice).
     */
    fun startObserving(app: Application) {
        if (observer != null) return
        try {
            val o = object : ContentObserver(null) {
                override fun onChange(selfChange: Boolean) {
                    cached = read(app)
                }
            }
            app.contentResolver.registerContentObserver(
                Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
                false,
                o
            )
            observer = o
            cached = read(app)
        } catch (e: Exception) {
            // Observing is best-effort; direct reads still work.
        }
    }

    private fun read(context: Context): Boolean = try {
        Settings.Global.getFloat(
            context.applicationContext.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        ) == 0f
    } catch (e: Exception) {
        false
    }
}
