package com.sexeducation.app

/**
 * Centralized shared-element transition keys.
 *
 * Every key derives from a stable post id, so the same post produces the
 * same key in the feed, the bookmarks list, the search results and the
 * detail screen — and different posts can never collide, even when the same
 * post appears in two lists at once (keys are per-element, not per-screen).
 *
 * Contract: the full-screen photo viewer keeps its own legacy key (the raw
 * media URL) for the thumbnail -> viewer morph; it is intentionally left
 * as-is so the existing viewer transition is not disturbed.
 */
object PostTransitionKeys {

    /** The card surface that expands into the detail screen. */
    fun container(postId: Long): String = "post_${postId}_container"

    /** Hero media inside the detail screen (matches the viewer contract). */
    fun heroMedia(url: String): String = url
}
