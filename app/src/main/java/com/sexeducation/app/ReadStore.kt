package com.sexeducation.app

import android.content.Context
import org.json.JSONArray

/**
 * Unread-post tracking. A post is unread when it is newer than the newest
 * read post AND has not been individually opened. Posts stay "NEW" until the
 * user actually opens them (tap / photo / video), so returning readers can
 * catch up - and the Unread filter shows exactly what they have not seen.
 */
object ReadStore {
    private const val PREFS = "read_store"
    private const val KEY_NEWEST_READ = "newest_read_id"
    private const val KEY_READ_IDS = "read_ids"
    private const val MAX_READ_IDS = 1000

    fun isUnread(context: Context, post: Post): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val newestRead = prefs.getLong(KEY_NEWEST_READ, -1L)
        if (post.id <= newestRead) return false
        return !readIds(context).contains(post.id)
    }

    /** Marks one post as read (without hiding other unread posts). */
    fun markRead(context: Context, post: Post) {
        val ids = readIds(context).toMutableSet()
        ids.add(post.id)
        // Trim: drop the smallest (oldest) ids.
        while (ids.size > MAX_READ_IDS) ids.remove(ids.min())
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_READ_IDS, JSONArray(ids.toList()).toString())
            .apply()
    }

    /** Marks every given post read in one shot (bumps the high-water mark). */
    fun markAllRead(context: Context, posts: List<Post>) {
        val newest = posts.maxOfOrNull { it.id } ?: return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val current = prefs.getLong(KEY_NEWEST_READ, -1L)
        if (newest > current) {
            prefs.edit().putLong(KEY_NEWEST_READ, newest).apply()
        }
        // Individually-read markers above the new high-water mark are moot.
        val ids = readIds(context).filter { it > newest }
        prefs.edit().putString(KEY_READ_IDS, JSONArray(ids).toString()).apply()
    }

    private fun readIds(context: Context): Set<Long> = try {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_READ_IDS, "[]").orEmpty()
        val arr = JSONArray(raw)
        (0 until arr.length()).mapNotNull { arr.optLong(it, -1L).takeIf { l -> l > 0 } }.toSet()
    } catch (e: Exception) {
        emptySet()
    }
}
