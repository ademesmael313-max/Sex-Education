package com.sexeducation.app

import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

/**
 * Parses the public Telegram web feed (https://t.me/s/<channel>) into a list of posts.
 *
 * Works without any Telegram API token / bot, because public channels expose
 * a web preview page. Media groups (albums) share the same data-post id and
 * are merged into a single post.
 */
object TelegramParser {

    data class ParseResult(
        val posts: List<Post>,
        val channelTitle: String?,
        val channelDescription: String?
    )

    /** Matches background-image: url('https://...') inside a style attribute. */
    private val BG_IMAGE = Regex("""url\(\s*["']?([^"')]+?)["']?\s*\)""")

    /** Matches emoji <img> tags and keeps their alt text. */
    private val EMOJI_IMG = Regex("""<img\b[^>]*\balt\s*=\s*"([^"]*)"[^>]*>""", RegexOption.IGNORE_CASE)

    /** Any other leftover <img> tag (custom emoji etc.) is dropped. */
    private val ANY_IMG = Regex("""<img\b[^>]*>""", RegexOption.IGNORE_CASE)

    private val TG_EMOJI = Regex("""</?tg-emoji[^>]*>""")

    fun parse(doc: Document): ParseResult {
        val grouped = LinkedHashMap<Long, MutableList<Part>>()

        for (el in doc.select("div.tgme_widget_message[data-post]")) {
            val id = el.attr("data-post").substringAfterLast('/').toLongOrNull() ?: continue

            val part = Part(
                text = el.selectFirst(".tgme_widget_message_text")?.let { cleanHtml(it.html()) },
                media = extractMedia(el),
                views = el.attr("data-view")
                    .ifBlank { el.selectFirst(".tgme_widget_message_views")?.text().orEmpty() }
                    .takeIf { it.isNotBlank() },
                date = el.selectFirst("time[datetime]")?.attr("datetime")
            )

            // Skip service messages / empty widgets (no text and no media).
            if (part.text == null && part.media.isEmpty()) continue

            grouped.getOrPut(id) { mutableListOf() }.add(part)
        }

        val posts = grouped.map { (id, parts) ->
            val textHtml = parts.mapNotNull { it.text }
                .joinToString("<br><br>")
                .takeIf { it.isNotBlank() }
            val media = parts.flatMap { it.media }.distinctBy { it.url }
            val last = parts.last()
            Post(
                id = id,
                textHtml = textHtml,
                media = media,
                dateIso = last.date,
                views = last.views
            )
        }.sortedByDescending { it.id }

        val channelTitle = doc.selectFirst("meta[property=og:title]")
            ?.attr("content")
            ?.takeIf { it.isNotBlank() }

        val channelDescription = doc.selectFirst("meta[property=og:description]")
            ?.attr("content")
            ?.takeIf { it.isNotBlank() }

        return ParseResult(posts, channelTitle, channelDescription)
    }

    /** Renders the text of a post as plain text (used for notifications). */
    fun toPlainText(html: String): String =
        EMOJI_IMG.replace(html) { it.groupValues[1] }
            .let { ANY_IMG.replace(it, "") }
            .let { TG_EMOJI.replace(it, "") }
            .replace("<br>", " ")
            .replace(Regex("<[^>]+>"), " ")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun cleanHtml(raw: String): String? {
        var s = EMOJI_IMG.replace(raw) { it.groupValues[1] }
        s = ANY_IMG.replace(s, "")
        s = TG_EMOJI.replace(s, "")
        return s.takeIf { it.isNotBlank() }
    }

    /**
     * Collects photos / video posters shown in a message.
     * t.me puts the image inside a style attribute as a background-image,
     * on the wrapper link itself or on a child element.
     */
    private fun extractMedia(el: Element): List<Media> {
        val media = mutableListOf<Media>()
        val wraps = el.select(
            "a.tgme_widget_message_photo_wrap, a.tgme_widget_message_video_wrap"
        )
        if (wraps.isEmpty()) {
            // No direct photo/video; try a link preview thumbnail (shared web page).
            val preview = el.selectFirst("a.tgme_widget_message_link_preview")
            if (preview != null) {
                collectBgImage(preview)?.let { media.add(Media(it, false)) }
            }
        }
        for (wrap in wraps) {
            val isVideo = wrap.classNames().any { it.contains("video") }
            collectBgImage(wrap)?.let { media.add(Media(it, isVideo)) }
        }
        return media
    }

    /** Finds the first background-image url in the element or its descendants. */
    private fun collectBgImage(el: Element): String? {
        val candidates = ArrayList<Element>(1 + el.childrenSize())
        candidates.add(el)
        candidates.addAll(el.select("[style]"))
        for (node in candidates) {
            val style = node.attr("style")
            if (style.isBlank()) continue
            val m = BG_IMAGE.find(style)
            if (m != null) return m.groupValues[1]
        }
        return null
    }

    private data class Part(
        val text: String?,
        val media: List<Media>,
        val views: String?,
        val date: String?
    )
}
