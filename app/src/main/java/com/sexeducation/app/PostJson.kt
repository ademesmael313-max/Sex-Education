package com.sexeducation.app

import org.json.JSONArray
import org.json.JSONObject

/** Shared JSON (de)serialization for posts, used by the feed cache and bookmarks. */
object PostJson {

    fun toJson(posts: List<Post>): JSONArray {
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

    fun fromJson(text: String): List<Post> {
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
