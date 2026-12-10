package com.sexeducation.app

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Translates post text into the user's chosen language (default: Amharic).
 *
 * - With a Gemini API key configured (AI settings) translations are written
 *   by gemini-2.0-flash - best quality, works for every target language.
 * - Without a key, the free public Google translate endpoint is used
 *   (no token, same engine as translate.google.com instant mode).
 *
 * Translations are cached per post id + language.
 */
class TranslationService(context: Context) {

    /** Target languages offered in the picker, in display order. */
    data class Language(val code: String, val nativeName: String, val englishName: String)

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val aiPrefs = context.getSharedPreferences("ai_descriptions", Context.MODE_PRIVATE)
    private val cachePrefs = context.getSharedPreferences("translation_cache", Context.MODE_PRIVATE)

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(40, TimeUnit.SECONDS)
        .build()

    // --- target language -----------------------------------------------------

    fun targetLanguage(): String = prefs.getString(KEY_TARGET, DEFAULT_LANGUAGE) ?: DEFAULT_LANGUAGE

    fun setTargetLanguage(code: String) {
        prefs.edit().putString(KEY_TARGET, code).apply()
    }

    fun languages(): List<Language> = LANGUAGES

    fun languageName(code: String): String =
        LANGUAGES.firstOrNull { it.code == code }?.let { "${it.nativeName} · ${it.englishName}" }
            ?: code

    // --- cache ----------------------------------------------------------------

    fun cached(postId: Long, lang: String): String? =
        cachePrefs.getString("${postId}_$lang", null)?.takeIf { it.isNotBlank() }

    fun put(postId: Long, lang: String, text: String) {
        cachePrefs.edit().putString("${postId}_$lang", text).apply()
    }

    private fun apiKey(): String? =
        aiPrefs.getString("gemini_api_key", null)?.takeIf { it.isNotBlank() }

    // --- translation ------------------------------------------------------------

    suspend fun translate(text: String, targetLang: String): String = withContext(Dispatchers.IO) {
        val clean = text.trim()
        if (clean.isEmpty()) return@withContext clean

        val key = apiKey()
        if (key != null) {
            try {
                return@withContext gemini(key, clean, targetLang)
            } catch (e: Exception) {
                // Fall through to the free endpoint.
            }
        }
        googleFree(clean, targetLang)
    }

    /** Splits long posts into request-sized chunks (paragraph boundaries). */
    private fun chunks(text: String): List<String> {
        if (text.length <= MAX_CHUNK) return listOf(text)
        val parts = text.split("\n")
        val out = mutableListOf<String>()
        val current = StringBuilder()
        for (part in parts) {
            if (current.isNotEmpty() && current.length + part.length + 1 > MAX_CHUNK) {
                out.add(current.toString().trim())
                current.setLength(0)
            }
            current.append(part).append('\n')
        }
        if (current.isNotBlank()) out.add(current.toString().trim())
        return out
    }

    // --- engine 1: Gemini ------------------------------------------------------

    private fun gemini(key: String, text: String, targetLang: String): String {
        val language = languageName(targetLang)
        val prompt =
            "Translate the following post from an educational Telegram channel into $language. " +
                "Keep the meaning and tone; keep emoji as they are. " +
                "Output ONLY the translation - no quotes, no notes, no original text.\n\n$text"

        val body = JSONObject()
            .put("contents", JSONArray().put(
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))
            ))
            .toString()
            .toRequestBody("application/json; charset=utf-8".toMediaType())

        var lastError: Exception? = null
        for (model in MODELS) {
            try {
                val request = Request.Builder()
                    .url("$GEMINI_BASE/$model:generateContent?key=$key")
                    .post(body)
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw java.io.IOException("HTTP ${response.code}")
                    val json = JSONObject(response.body?.string().orEmpty())
                    return json.getJSONArray("candidates")
                        .getJSONObject(0)
                        .getJSONObject("content")
                        .getJSONArray("parts")
                        .getJSONObject(0)
                        .getString("text")
                        .trim()
                        .ifEmpty { throw java.io.IOException("Empty completion") }
                }
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw lastError ?: IOException("Gemini request failed")
    }

    // --- engine 2: free public endpoint ---------------------------------------

    private fun googleFree(text: String, targetLang: String): String {
        val translated = chunks(text).map { chunk ->
            val url =
                "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto" +
                    "&tl=$targetLang&dt=t&q=" + URLEncoder.encode(chunk, "UTF-8")
            val request = Request.Builder().url(url).get().build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) throw IOException("Empty body")
                val segments = JSONArray(body).getJSONArray(0)
                val sb = StringBuilder()
                for (i in 0 until segments.length()) {
                    val seg = segments.optJSONArray(i) ?: continue
                    val piece = seg.optString(0)
                    if (piece.isNotEmpty()) sb.append(piece)
                }
                if (sb.isBlank()) throw IOException("No translation returned")
                sb.toString()
            }
        }
        return translated.joinToString("\n").trim()
    }

    companion object {
        private const val PREFS = "translation_settings"
        private const val KEY_TARGET = "target_lang"
        private const val DEFAULT_LANGUAGE = "am"
        private const val GEMINI_BASE = "https://generativelanguage.googleapis.com/v1beta/models"
        private const val MAX_CHUNK = 1200
        private val MODELS = listOf("gemini-2.0-flash", "gemini-flash-latest", "gemini-1.5-flash")

        private val LANGUAGES = listOf(
            Language("am", "አማርኛ", "Amharic"),
            Language("om", "Afaan Oromoo", "Oromo"),
            Language("ti", "ትግርኛ", "Tigrinya"),
            Language("so", "Soomaali", "Somali"),
            Language("en", "English", "English")
        )
    }
}
