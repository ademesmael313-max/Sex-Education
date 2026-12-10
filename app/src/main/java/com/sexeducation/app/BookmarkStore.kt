package com.sexeducation.app

import android.content.Context
import java.io.File

/**
 * Saved (bookmarked) posts: full post content is stored, so the bookmarks
 * screen works completely offline.
 */
object BookmarkStore {
    private const val FILE_NAME = "bookmarks.json"

    fun all(context: Context): List<Post> = try {
        val file = file(context)
        if (file.exists()) PostJson.fromJson(file.readText()) else emptyList()
    } catch (e: Exception) {
        emptyList()
    }

    fun isBookmarked(context: Context, postId: Long): Boolean =
        all(context).any { it.id == postId }

    /** Adds or removes a bookmark; returns true when now bookmarked. */
    fun toggle(context: Context, post: Post): Boolean {
        val current = all(context).toMutableList()
        val existing = current.indexOfFirst { it.id == post.id }
        return if (existing >= 0) {
            current.removeAt(existing)
            write(context, current)
            false
        } else {
            current.add(0, post)
            write(context, current.sortedByDescending { it.id })
            true
        }
    }

    private fun file(context: Context) = File(context.filesDir, FILE_NAME)

    private fun write(context: Context, posts: List<Post>) {
        try {
            val f = file(context)
            val tmp = File(context.filesDir, "$FILE_NAME.tmp")
            tmp.writeText(PostJson.toJson(posts).toString())
            if (!tmp.renameTo(f)) {
                f.writeText(PostJson.toJson(posts).toString())
                tmp.delete()
            }
        } catch (e: Exception) {
            // Best-effort store.
        }
    }
}
