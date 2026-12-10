package com.sexeducation.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Offline feed cache: every successfully fetched page is merged into a JSON
 * file on disk (newest first, capped), so the app can re-read posts — and
 * continue scrolling through already-loaded history — without any network.
 * Post photos are handled by Coil's disk cache.
 */
object FeedCache {
    private const val FILE_NAME = "feed_cache.json"
    private const val MAX_POSTS = 300

    fun save(context: Context, posts: List<Post>) {
        if (posts.isEmpty()) return
        try {
            val merged = LinkedHashMap<Long, Post>()
            load(context).forEach { merged[it.id] = it }
            posts.forEach { merged[it.id] = it }
            val all = merged.values.sortedByDescending { it.id }.take(MAX_POSTS)
            write(context, toJson(all))
        } catch (e: Exception) {
            // The cache is best-effort.
        }
    }

    fun load(context: Context): List<Post> = try {
        val file = File(context.filesDir, FILE_NAME)
        if (file.exists()) fromJson(file.readText()) else emptyList()
    } catch (e: Exception) {
        emptyList()
    }

    private fun write(context: Context, json: JSONArray) {
        val file = File(context.filesDir, FILE_NAME)
        val tmp = File(context.filesDir, "$FILE_NAME.tmp")
        tmp.writeText(json.toString())
        if (!tmp.renameTo(file)) {
            file.writeText(json.toString())
            tmp.delete()
        }
    }

    private fun toJson(posts: List<Post>): JSONArray {
        val arr = JSONArray()
        for (p in posts) {
            val media = JSONArray()
            for (m in p.media) media.put(JSONObject().put("u", m.url).put("v", m.isVideo))
            arr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("t", p.textHtml ?: JSONObject.NULL)
                    .put("m", media)
                    .put("d", p.dateIso ?: JSONObject.NULL)
                    .put("w", p.views ?: JSONObject.NULL)
            )
        }
        return arr
    }

    private fun fromJson(text: String): List<Post> {
        val arr = JSONArray(text)
        val out = mutableListOf<Post>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val mediaArr = o.optJSONArray("m") ?: JSONArray()
            val media = mutableListOf<Media>()
            for (j in 0 until mediaArr.length()) {
                val mo = mediaArr.getJSONObject(j)
                media.add(Media(mo.getString("u"), mo.optBoolean("v", false)))
            }
            out.add(
                Post(
                    id = o.getLong("id"),
                    textHtml = if (o.isNull("t")) null else o.getString("t"),
                    media = media,
                    dateIso = if (o.isNull("d")) null else o.getString("d"),
                    views = if (o.isNull("w")) null else o.getString("w")
                )
            )
        }
        return out.sortedByDescending { it.id }
    }
}
