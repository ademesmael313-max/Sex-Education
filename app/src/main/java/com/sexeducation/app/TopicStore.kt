package com.sexeducation.app

import android.content.Context
import org.json.JSONObject

/**
 * Topic tags per post (cached forever). Canonical topic ids are stable so
 * filters and translations keep working across releases.
 */
object TopicStore {

    /** All canonical topic ids, in display priority order. */
    val TOPICS = listOf(
        "puberty", "relationships", "consent", "safety", "health",
        "contraception", "sti", "pregnancy", "identity", "myths",
        "qa", "media", "general"
    )

    private const val PREFS = "topic_tags"

    fun tags(context: Context, postId: Long): List<String>? = try {
        val all = JSONObject(prefs(context).getString("tags", "{}"))
        if (all.has(postId.toString())) {
            val arr = all.getJSONArray(postId.toString())
            (0 until arr.length()).map { arr.getString(it) }.filter { it in TOPICS }
        } else null
    } catch (e: Exception) {
        null
    }

    fun save(context: Context, postId: Long, tags: List<String>) {
        if (tags.isEmpty()) return
        saveAll(context, mapOf(postId to tags))
    }

    fun saveAll(context: Context, map: Map<Long, List<String>>) {
        if (map.isEmpty()) return
        try {
            val prefs = prefs(context)
            val all = JSONObject(prefs.getString("tags", "{}"))
            for ((id, tags) in map) {
                all.put(id.toString(), org.json.JSONArray(tags))
            }
            prefs.edit().putString("tags", all.toString()).apply()
        } catch (e: Exception) {
            // Best-effort cache.
        }
    }

    /** Localized display name for a topic id. */
    fun displayName(context: Context, topic: String): String {
        val resId = context.resources.getIdentifier("topic_$topic", "string", context.packageName)
        return if (resId != 0) context.getString(resId) else topic
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
