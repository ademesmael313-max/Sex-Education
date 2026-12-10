package com.sexeducation.app

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/**
 * Reads posts aloud with the system text-to-speech engine.
 *
 * - One post at a time: starting a new post stops the previous one.
 * - If a translation is being shown, the adapter passes its language tag and
 *   the engine is switched to that voice (e.g. Amharic) when available;
 *   otherwise it falls back to the device default voice and reports it.
 */
class PostAudioPlayer(
    context: Context,
    private val onSpeakingChanged: (Long?) -> Unit,
    private val onVoiceFallback: () -> Unit
) {

    private var tts: TextToSpeech? = null
    private var ready = false

    /** Post currently being spoken (or queued). */
    private var currentPostId: Long? = null

    /** Text + language waiting for the engine to finish initializing. */
    private var pending: Pair<String, String>? = null

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            ready = status == TextToSpeech.SUCCESS
            if (ready) {
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = Unit

                    @Deprecated("Deprecated in Java")
                    override fun onDone(utteranceId: String?) {
                        currentPostId = null
                        onSpeakingChanged(null)
                    }

                    override fun onError(utteranceId: String?) {
                        currentPostId = null
                        onSpeakingChanged(null)
                    }
                })
                pending?.let { (text, lang) -> speakNow(text, lang) }
                pending = null
            }
        }
    }

    fun speakingPostId(): Long? = currentPostId

    /** Toggles playback for a post. */
    fun toggle(postId: Long, text: String, langTag: String?) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return

        if (currentPostId == postId) {
            stop()
            return
        }
        currentPostId = postId
        onSpeakingChanged(postId)

        if (ready) {
            speakNow(trimmed, langTag)
        } else {
            pending = trimmed to (langTag ?: "")
        }
    }

    private fun speakNow(text: String, langTag: String?) {
        val engine = tts ?: run {
            currentPostId = null
            return
        }
        val wanted = langTag?.let { tag ->
            runCatching { Locale.forLanguageTag(tag) }.getOrNull()
        }
        var useDefault = true
        if (wanted != null && !wanted.language.isNullOrEmpty()) {
            val result = engine.setLanguage(wanted)
            useDefault = result == TextToSpeech.LANG_MISSING_DATA ||
                result == TextToSpeech.LANG_NOT_SUPPORTED
        }
        if (useDefault) {
            engine.setLanguage(Locale.getDefault())
            if (wanted != null) onVoiceFallback()
        }
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "post")
    }

    fun stop() {
        tts?.stop()
        currentPostId = null
        onSpeakingChanged(null)
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        ready = false
    }
}
