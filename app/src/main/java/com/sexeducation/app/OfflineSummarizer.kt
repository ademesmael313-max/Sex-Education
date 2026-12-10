package com.sexeducation.app

/**
 * On-device extractive summarizer used when no Gemini API key is configured
 * (or the API is unreachable). Scores sentences by word frequency and keeps
 * the most representative ones in their original order. Works for any
 * language that separates sentences with . ! ? newlines, । or ۔.
 */
object OfflineSummarizer {

    private val STOPWORDS = setOf(
        "the", "a", "an", "and", "or", "but", "if", "then", "so", "of", "to", "in",
        "on", "at", "for", "with", "by", "from", "as", "is", "are", "was", "were",
        "be", "been", "am", "it", "its", "this", "that", "these", "those", "i",
        "you", "he", "she", "we", "they", "them", "his", "her", "our", "their",
        "will", "would", "can", "could", "should", "do", "does", "did", "have",
        "has", "had", "not", "no", "also", "very", "just", "about", "there",
        "what", "which", "who", "when", "where", "how", "all", "any", "more"
    )

    fun summarize(post: Post): String {
        val plain = post.textHtml?.let { TelegramParser.toPlainText(it) }.orEmpty().trim()

        // Media-only post: there is nothing to summarize.
        if (plain.isEmpty()) {
            val photos = post.media.count { !it.isVideo }
            val videos = post.media.count { it.isVideo }
            val parts = mutableListOf<String>()
            if (photos > 0) parts.add("$photos photo" + if (photos > 1) "s" else "")
            if (videos > 0) parts.add("$videos video" + if (videos > 1) "s" else "")
            val what = if (parts.isEmpty()) "media" else parts.joinToString(" and ")
            return "This post shares $what without any caption. Open it in Telegram to view the content."
        }

        // Short posts are already their own best description.
        if (plain.length <= 140) return plain

        val sentences = plain
            .split(Regex("(?<=[.!?؟।\\n])\\s+"))
            .map { it.trim() }
            .filter { it.length >= 20 }

        if (sentences.size <= 2) return plain

        // Word frequencies over meaningful words.
        val freq = mutableMapOf<String, Int>()
        for (sentence in sentences) {
            for (word in sentence.lowercase().split(Regex("[^\\p{L}\\p{N}']+"))) {
                if (word.length < 3 || word in STOPWORDS) continue
                freq[word] = (freq[word] ?: 0) + 1
            }
        }

        // Score sentences: sum of word frequencies, normalized by length.
        val scored = sentences.mapIndexed { index, sentence ->
            val words = sentence.lowercase().split(Regex("[^\\p{L}\\p{N}']+"))
            val score = words.sumOf { freq[it] ?: 0 }.toDouble() / (words.size + 4.0)
            index to score
        }

        val keep = minOf(3, (sentences.size + 1) / 3 + 1)
        val chosen = scored.sortedByDescending { it.second }
            .take(keep)
            .map { it.first }
            .sorted()

        return chosen.joinToString(" ") { sentences[it] }.trim()
    }
}
