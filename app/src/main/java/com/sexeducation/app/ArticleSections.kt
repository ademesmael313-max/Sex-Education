package com.sexeducation.app

/**
 * Lightweight sections for the floating table-of-contents scrubber: an
 * immutable id/title plus the character offset of the section start in
 * the article's plain text. Anchors are resolved to pixel positions from
 * the body TextView's layout after it is laid out, so jumps stay exact at
 * any font scale and orientation.
 */
data class ArticleSection(
    val id: String,
    val title: String,
    val charOffset: Int
)

/**
 * Turns a post's plain text into a calm section list.
 *
 * Heuristic, deliberately conservative: a paragraph becomes a heading when
 * it reads like one (short line, no terminal punctuation — the way channel
 * posts mark their headings). Long posts without any heading-like lines
 * fall back to equal paragraph chunks so the scrubber still works. Fewer
 * than two resulting sections returns an empty list and the scrubber
 * simply stays hidden (short-article rule).
 */
object ArticleSections {

    /** Sections for [plain], or an empty list when the article is short. */
    fun extract(plain: String?): List<ArticleSection> {
        val paragraphs = offsetParagraphs(plain)
        if (paragraphs.isEmpty()) return emptyList()

        val headings = paragraphs.filter { looksLikeHeading(it.second) }
        if (headings.size >= 2) {
            return headings.mapIndexed { index, (offset, text) ->
                ArticleSection("s$index", cleanTitle(text), offset)
            }
        }

        // Fallback: chunk long articles into scannable parts.
        if (paragraphs.size >= MIN_PARAGRAPHS_FOR_CHUNKS) {
            val perChunk = CHUNK_PARAGRAPHS
            val sections = ArrayList<ArticleSection>()
            var index = 0
            var start = 0
            while (start < paragraphs.size) {
                val end = minOf(start + perChunk, paragraphs.size)
                val title = cleanTitle(paragraphs[start].second)
                sections.add(ArticleSection("s$index", title, paragraphs[start].first))
                index++
                start = end
            }
            return sections
        }
        return emptyList()
    }

    /** (charOffset, paragraphText) for each blank-trimmed paragraph. */
    private fun offsetParagraphs(plain: String?): List<Pair<Int, String>> {
        val text = plain ?: return emptyList()
        val result = ArrayList<Pair<Int, String>>()
        var index = 0
        while (index < text.length) {
            val nextBreak = text.indexOf('\n', index)
            val lineEnd = if (nextBreak == -1) text.length else nextBreak
            val line = text.substring(index, lineEnd).trim()
            if (line.isNotEmpty()) result.add(index to line)
            if (nextBreak == -1) break
            index = nextBreak + 1
        }
        return result
    }

    private fun looksLikeHeading(text: String): Boolean {
        val t = text.trim()
        if (t.length < 3 || t.length > 90) return false
        if (t.endsWith(".") || t.endsWith("!") || t.endsWith("?") ||
            t.endsWith("…") || t.endsWith(":") || t.endsWith(",")
        ) return false
        // A line made almost entirely of emoji/symbols is decoration.
        val letters = t.count { it.isLetter() || it.isDigit() }
        return letters >= 3
    }

    private fun cleanTitle(text: String): String {
        val t = text.trim()
        return if (t.length <= MAX_TITLE) t else t.take(MAX_TITLE - 1).trimEnd() + "…"
    }

    private const val MAX_TITLE = 46
    private const val MIN_PARAGRAPHS_FOR_CHUNKS = 6
    private const val CHUNK_PARAGRAPHS = 4
}
