package com.sexeducation.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.io.IOException

/** Downloads and parses the channel feed. All requests run on the IO dispatcher. */
class ChannelRepository {

    data class Feed(
        /** Newest post first. */
        val posts: List<Post>,
        val channelTitle: String?,
        val channelDescription: String?
    )

    suspend fun fetchFeed(): Feed = withContext(Dispatchers.IO) {
        val doc = fetchDoc(ChannelConfig.WEB_FEED_URL)
        val result = TelegramParser.parse(doc)
        Feed(result.posts, result.channelTitle, result.channelDescription)
    }

    /** Loads posts older than [beforeId] (used for endless scrolling). */
    suspend fun fetchBefore(beforeId: Long): List<Post> = withContext(Dispatchers.IO) {
        val doc = fetchDoc("${ChannelConfig.WEB_FEED_URL}?before=$beforeId")
        TelegramParser.parse(doc).posts
    }

    private fun fetchDoc(url: String): Document =
        Jsoup.connect(url)
            .userAgent(
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
            )
            .referrer("https://t.me/")
            .timeout(20000)
            .followRedirects(true)
            .maxBodySize(0)
            .get()
}
