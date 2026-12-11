package com.sexeducation.app

import android.app.Application

/**
 * Application entry point: installs the crash reporter before any activity
 * runs, so crashes anywhere in the app (any activity, any thread) are saved
 * to a file and offered for sharing on the next launch.
 */
class App : Application() {

    override fun onCreate() {
        super.onCreate()
        CrashReporter.install(this)
        CrashReporter.ensureLauncherEntry(this)
    }
}
