package com.sexeducation.app

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.view.WindowManager

/**
 * Recent-apps snapshot protection.
 *
 * The thumbnail Android captures for the Recents switcher is snapped when
 * the app pauses — BEFORE the app lock re-arms (which happens on stop) —
 * so a lock alone still flashes the last lesson in the switcher. This
 * guard sets [WindowManager.LayoutParams.FLAG_SECURE] on the pausing
 * activity's window (when the user has recents protection on, default),
 * which blanks the thumbnail and blocks screenshots of app content, and
 * clears it again on resume so sharing/reading inside the app is normal.
 *
 * Tradeoff (documented in Settings): FLAG_SECURE also prevents the user
 * from taking screenshots of the app. Users who want screenshots simply
 * turn "Hide in Recent apps" off.
 *
 * Implemented as Application activity lifecycle callbacks — one place,
 * every activity (feed, detail, viewer, quiz, settings) covered without
 * touching each screen. Screens that are already neutral (the lock
 * screen, the discreet notes screen) simply keep the flag; their content
 * is not sensitive either way.
 */
object PrivacyGuard {

    fun register(app: Application) {
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityPaused(activity: Activity) {
                if (PrivacyPreferences.isRecentsHidden(activity)) {
                    try {
                        activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    } catch (e: Exception) {
                        // Best-effort protection.
                    }
                }
            }

            override fun onActivityResumed(activity: Activity) {
                try {
                    activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } catch (e: Exception) {
                    // Best-effort.
                }
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityStarted(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }
}
