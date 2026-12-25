package com.sexeducation.app

import android.app.Application

/**
 * Application entry point: installs the crash reporter before any activity
 * runs, so crashes anywhere in the app (any activity, any thread) are saved
 * to a file and offered for sharing on the next launch.
 *
 * Also registers the reduced-motion observer (the View-app equivalent of
 * providing `LocalReducedMotion` at the theme root): every animation site
 * in the app reads [Motion.isReduced], which now refreshes live when the
 * user toggles system animations.
 */
class App : Application() {

    override fun onCreate() {
        super.onCreate()
        CrashReporter.install(this)
        try {
            CrashReporter.ensureLauncherEntry(this)
            Motion.startObserving(this)
            PrivacyGuard.register(this)
        } catch (t: Throwable) {
            // Never let startup helpers kill the app before a screen can
            // show the crash report dialog.
            CrashReporter.log(this, "app-start", t)
        }
    }
}
