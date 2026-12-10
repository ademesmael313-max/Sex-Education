package com.sexeducation.app

import android.content.Context

/** Simple app-level settings (data saver mode). */
object AppSettings {
    private const val PREFS = "settings"
    private const val KEY_DATA_SAVER = "data_saver"

    fun isDataSaver(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_DATA_SAVER, false)

    fun setDataSaver(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_DATA_SAVER, enabled)
            .apply()
    }
}
