package com.sexeducation.app

import android.content.Context
import android.provider.Settings

/**
 * Reduced-motion support (the Android equivalent of prefers-reduced-motion):
 * when the user has disabled animations system-wide (Animator duration scale
 * = 0), heavy animations are skipped so the app stays accessible.
 */
object Motion {

    fun isReduced(context: Context): Boolean = try {
        Settings.Global.getFloat(
            context.applicationContext.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        ) == 0f
    } catch (e: Exception) {
        false
    }
}
