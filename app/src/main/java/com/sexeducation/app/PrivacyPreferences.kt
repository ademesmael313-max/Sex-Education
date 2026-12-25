package com.sexeducation.app

import android.content.Context

/**
 * Privacy preferences (recents protection + quick exit), stored in
 * SharedPreferences following the app's existing store conventions
 * (AppLock / AppSettings / LikeStore) rather than introducing DataStore
 * for two booleans — deliberately consistent with the codebase.
 *
 * Defaults are privacy-first: recents protection and the quick exit
 * button are ON until the user turns them off. The biometric/PIN app
 * lock lives in [AppLock] (its own store, enabled = false by default so
 * onboarding is never blocked).
 */
object PrivacyPreferences {

    private const val PREFS = "privacy_prefs"
    private const val KEY_HIDE_RECENTS = "hide_recents"
    private const val KEY_QUICK_EXIT = "quick_exit"

    /** Hide app content in the Recents switcher (default true). */
    fun isRecentsHidden(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_HIDE_RECENTS, true)

    /** Show the quick-exit toolbar action (default true). */
    fun isQuickExitEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_QUICK_EXIT, true)

    fun setRecentsHidden(context: Context, hidden: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_HIDE_RECENTS, hidden).apply()
    }

    fun setQuickExitEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_QUICK_EXIT, enabled).apply()
    }
}
