package com.sexeducation.app

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Classifies posts into canonical topics.
 *
 * - With a Gemini API key: posts are classified in batches (one request per
 *   ~40 posts) by gemini-2.0-flash — best quality, any post language.
 * - Without a key: a fast offline keyword classifier runs instead (English
 *   keywords; everything else falls back to "general").
 *
 * Results are cached by [TopicStore], so each post is classified only once.
 */
object TopicClassifier {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    suspend fun classify(
        context: Context,
        posts: List<Post>
    ): Map<Long, List<String>> = withContext(Dispatchers.IO) {
        val toTag = posts.filter { TopicStore.tags(context, it.id) == null }
        if (toTag.isEmpty()) return@withContext emptyMap()

        val key = AiDescriptionService(context).apiKey()
        val result = mutableMapOf<Long, List<String>>()
        if (key != null) {
            for (batch in toTag.chunked(40)) {
                try {
                    result.putAll(geminiBatch(key, batch))
                } catch (e: Exception) {
                    // Fall back to offline for this batch.
                }
            }
        }
        for (post in toTag) {
            if (post.id !in result) result[post.id] = offline(post)
        }
        TopicStore.saveAll(context, result)
        result
    }

    // --- offline keyword classifier ------------------------------------------

    private fun offline(post: Post): List<String> {
        val text = post.textHtml
            ?.let { TelegramParser.toPlainText(it) }
            ?.lowercase()
            .orEmpty()

        if (text.isBlank()) {
            return if (post.media.isNotEmpty()) listOf("media") else listOf("general")
        }

        val matched = mutableListOf<String>()
        for ((topic, keywords) in KEYWORDS) {
            if (matched.size >= 2) break
            if (keywords.any { text.contains(it) }) matched.add(topic)
        }
        if (matched.isEmpty()) {
            val qaWords = listOf("?", "ጥያቄ", "?")
            matched.add(if (text.count { it == '?' } >= 1 && text.length < 300) "qa" else "general")
        }
        return matched
    }

    private val KEYWORDS = mapOf(
        "contraception" to listOf(
            "condom", " contraception", "contraceptive", " iud", "implant",
            "family planning", "birth control", " the pill", "prevention method"
        ),
        "sti" to listOf(
            " sti", "hiv", "aids", " std", "sexually transmitted", "syphilis",
            "gonorrhea", "herpes", "infection", "ኤችአይቪ"
        ),
        "pregnancy" to listOf(
            "pregnan", "abortion", "trimester", "miscarriage", "giving birth",
            "እርግዝና", "test result"
        ),
        "consent" to listOf(
            "consent", "permission", "agreement", "no means no", "ፈቃደኝነት"
        ),
        "safety" to listOf(
            "safe", "abuse", "harass", "violence", "rape", "assault",
            "exploit", "trafficking", "grooming", "protect", "ደህንነት", "ጥቃት"
        ),
        "relationships" to listOf(
            "relationship", "love", "dating", "partner", "marriage",
            "heartbreak", "breakup", "romantic", "ግንኙነት", "ፍቅር"
        ),
        "puberty" to listOf(
            "puberty", "adolesc", "teenag", "body change", "hormon",
            "growing up", "voice change", "ወጣትነት"
        ),
        "health" to listOf(
            "health", "hygiene", "clinic", "doctor", "checkup", "menstru",
            "period", "ጤና", "ወር አበባ", "clean"
        ),
        "identity" to listOf(
            "gender", "identity", "orientation", "lgbt", "straight", "gay",
            "bisexual", "trans", "ማንነት"
        ),
        "myths" to listOf(
            "myth", "misconception", "fact vs", "fact check", "false", "ውሸት", "እውነት"
        )
    )

    // --- Gemini batch classifier ----------------------------------------------

    private fun geminiBatch(key: String, posts: List<Post>): Map<Long, List<String>> {
        val topicsList = TopicStore.TOPICS.joinToString(", ")
        val sb = StringBuilder()
        sb.append("Classify each post from an educational Telegram channel about sex education ")
        sb.append("into 1 or 2 topics. Allowed topics: $topicsList. ")
        sb.append('"' + "media" + '"' + " is only for posts that contain no text. Use ")
        sb.append('"' + "general" + '"' + " when nothing else fits. The posts may be in any language.\n\n")
        for (post in posts) {
            val text = post.textHtml?.let { TelegramParser.toPlainText(it) }.orEmpty()
            val mediaNote = if (text.isBlank() && post.media.isNotEmpty()) "(no text, media only)" else text.take(500)
            sb.append("ID ${post.id}: $mediaNote\n")
        }
        sb.append("\nRespond ONLY with a JSON object mapping each post ID to an array of topic ids, e.g. {\"123\": [\"consent\",\"safety\"]}.")

        val body = JSONObject()
            .put("contents", org.json.JSONArray().put(
                org.json.JSONObject().put(
                    "parts", org.json.JSONArray().put(org.json.JSONObject().put("text", sb.toString()))
                )
            ))
            .toString()
            .toRequestBody("application/json; charset=utf-8".toMediaType())

        val request = Request.Builder()
            .url("$GEMINI_BASE/gemini-2.0-flash:generateContent?key=$key")
            .post(body)
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val json = JSONObject(response.body?.string().orEmpty())
            val text = json.getJSONArray("candidates")
                .getJSONObject(0)
                .getJSONObject("content")
                .getJSONArray("parts")
                .getJSONObject(0)
                .getString("text")
                .trim()
            // Strip code fences if present.
            val cleaned = text.removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
            val parsed = JSONObject(cleaned)
            val out = mutableMapOf<Long, List<String>>()
            for (id in parsed.keys()) {
                val idLong = id.toLongOrNull() ?: continue
                val arr = parsed.optJSONArray(id) ?: continue
                val tags = (0 until arr.length()).mapNotNull { i ->
                    val t = arr.optString(i)
                    if (t in TopicStore.TOPICS) t else null
                }.distinct().take(2)
                if (tags.isNotEmpty() || posts.any { it.id == idLong }) {
                    out[idLong] = tags.ifEmpty { listOf("general") }
                }
            }
            if (out.isEmpty()) throw IOException("No usable classification")
            return out
        }
    }

    private const val GEMINI_BASE = "https://generativelanguage.googleapis.com/v1beta/models"
}
