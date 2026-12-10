package com.sexeducation.app

/** One media item (photo, or the poster/thumbnail of a video) inside a post. */
data class Media(
    val url: String,
    val isVideo: Boolean
)

/** One post of the channel, parsed from the public t.me/s/ web feed. */
data class Post(
    val id: Long,
    /** Post text as simple HTML (<b>, <i>, <a>, <br>) */
    val textHtml: String?,
    val media: List<Media>,
    /** ISO date, e.g. 2026-12-10T08:30:00+00:00 */
    val dateIso: String?,
    /** View count as displayed on t.me, e.g. "1.2K" */
    val views: String?
)
