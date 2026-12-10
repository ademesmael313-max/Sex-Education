package com.sexeducation.app

import android.content.Context

/**
 * Remembers the newest post id the user has already seen, so the background
 * checker only notifies about genuinely new posts.
 */
object Tracker {
    private const val PREFS = "tracker"
    private const val KEY_LAST_ID = "last_id"

    fun lastSeenId(context: Context): Long =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_ID, -1L)

    fun updateLastSeenId(context: Context, id: Long) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_ID, id)
            .apply()
    }

    /** Called after the user sees the feed in the app, so those posts count as seen. */
    fun markSeen(context: Context, posts: List<Post>) {
        val newest = posts.maxOfOrNull { it.id } ?: return
        if (newest > lastSeenId(context)) updateLastSeenId(context, newest)
    }
}
