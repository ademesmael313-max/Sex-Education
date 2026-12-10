package com.sexeducation.app

import android.content.Context
import java.io.File

/**
 * Offline feed cache: every successfully fetched page is merged into a JSON
 * file on disk (newest first, capped), so the app can re-read posts — and
 * continue scrolling through already-loaded history — without any network.
 * Doubles as the search index: the search screen fetches the full channel
 * history into this cache on first use. Post photos are handled by Coil's
 * disk cache.
 */
object FeedCache {
    private const val FILE_NAME = "feed_cache.json"
    private const val MAX_POSTS = 1000

    fun save(context: Context, posts: List<Post>) {
        if (posts.isEmpty()) return
        try {
            val merged = LinkedHashMap<Long, Post>()
            load(context).forEach { merged[it.id] = it }
            posts.forEach { merged[it.id] = it }
            val all = merged.values.sortedByDescending { it.id }.take(MAX_POSTS)
            write(context, PostJson.toJson(all))
        } catch (e: Exception) {
            // The cache is best-effort.
        }
    }

    fun load(context: Context): List<Post> = try {
        val file = File(context.filesDir, FILE_NAME)
        if (file.exists()) PostJson.fromJson(file.readText()) else emptyList()
    } catch (e: Exception) {
        emptyList()
    }

    private fun write(context: Context, json: org.json.JSONArray) {
        val file = File(context.filesDir, FILE_NAME)
        val tmp = File(context.filesDir, "$FILE_NAME.tmp")
        tmp.writeText(json.toString())
        if (!tmp.renameTo(file)) {
            file.writeText(json.toString())
            tmp.delete()
        }
    }
}
