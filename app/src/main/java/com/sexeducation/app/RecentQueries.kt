package com.sexeducation.app

import android.content.Context

/**
 * Recent search queries (SharedPreferences, app store convention), kept
 * as an ordered, de-duplicated, 5-entry list — shown as chips whenever
 * the morphing search bar expands.
 */
object RecentQueries {

    private const val PREFS = "recent_queries"
    private const val KEY = "queries"
    private const val MAX = 5

    fun all(context: Context): List<String> = try {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, null)
            ?.split('\n')
            ?.map { it.trim() }
            ?.filter { it.isNotBlank() }
            ?.take(MAX)
            ?: emptyList()
    } catch (e: Exception) {
        emptyList()
    }

    fun add(context: Context, query: String) {
        val q = query.trim()
        if (q.isBlank()) return
        val next = (listOf(q) + all(context)).distinct().take(MAX)
        try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY, next.joinToString("\n"))
                .apply()
        } catch (e: Exception) {
            // Best-effort.
        }
    }
}
