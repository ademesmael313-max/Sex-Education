package com.sexeducation.app

import android.content.Context
import org.json.JSONArray

/**
 * Personal likes for posts (the t.me web feed has no public like API, so
 * likes are a private "I liked this" marker, stored on the device).
 */
object LikeStore {
    private const val PREFS = "like_store"
    private const val KEY_LIKED = "liked_ids"

    fun isLiked(context: Context, postId: Long): Boolean =
        likedIds(context).contains(postId)

    /** Toggles the like; returns true when now liked. */
    fun toggle(context: Context, postId: Long): Boolean {
        val ids = likedIds(context).toMutableSet()
        val nowLiked = if (ids.contains(postId)) {
            ids.remove(postId); false
        } else {
            ids.add(postId); true
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LIKED, JSONArray(ids.toList()).toString())
            .apply()
        return nowLiked
    }

    private fun likedIds(context: Context): Set<Long> = try {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_LIKED, "[]").orEmpty()
        val arr = JSONArray(raw)
        (0 until arr.length()).mapNotNull { arr.optLong(it, -1L).takeIf { l -> l > 0 } }.toSet()
    } catch (e: Exception) {
        emptySet()
    }
}
