package com.sexeducation.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/**
 * Offline read-aloud controller for the article screen, wrapping the
 * system TextToSpeech engine (no backend, no network).
 *
 * - Queues the article paragraph-by-paragraph ([UtteranceProgressListener]),
 *   so progress updates reliably and the user can skip back/forward a
 *   paragraph at a time.
 * - Pauses immediately when headphones unplug / Bluetooth disconnects
 *   (AUDIO_BECOMING_NOISY) and when audio focus is lost (calls, other
 *   media) — private listening stays private.
 * - Speed presets 0.85x / 1.0x / 1.25x / 1.5x via [setSpeed].
 * - Exposes an immutable [AudioPlayerState]; the UI never touches the
 *   engine directly.
 * - [shutdown] releases the engine, receiver and focus cleanly.
 */
class LessonTtsController(
    context: Context,
    private val lessonTitle: String,
    paragraphs: List<String>,
    private val onState: (AudioPlayerState) -> Unit
) {

    /** Immutable playback state rendered by the mini-player. */
    data class AudioPlayerState(
        val isVisible: Boolean,
        val isPlaying: Boolean,
        val isInitializing: Boolean,
        val currentParagraphIndex: Int,
        val totalParagraphs: Int,
        val progressFraction: Float,
        val playbackSpeed: Float,
        val lessonTitle: String,
        val errorMessage: String?
    )

    private val appContext = context.applicationContext
    private val paragraphs = paragraphs.filter { it.isNotBlank() }
    private var tts: TextToSpeech? = null
    private var ready = false
    private var failed = false

    private var visible = false
    private var playing = false
    private var index = 0
    private var speed = 1.0f

    private val audioManager = appContext.getSystemService(AudioManager::class.java)
    private var focusRequest: AudioFocusRequest? = null

    /** Headphone unplug / Bluetooth disconnect -> pause immediately. */
    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(receiverContext: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) pause()
        }
    }

    init {
        try {
            appContext.registerReceiver(
                noisyReceiver, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            )
        } catch (e: Exception) {
            // Best-effort privacy guard.
        }
        tts = TextToSpeech(appContext) { status ->
            ready = status == TextToSpeech.SUCCESS
            if (!ready) {
                failed = true
                playing = false
                publish(
                    errorMessage = appContext.getString(R.string.audio_no_engine)
                )
            } else {
                engine?.apply {
                    setLanguage(defaultVoiceLanguage())
                    setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) = Unit

                        @Deprecated("Deprecated in Java")
                        override fun onDone(utteranceId: String?) {
                            val id = utteranceId?.substringAfter("para_")?.toIntOrNull()
                            if (id == null) return
                            if (id + 1 < this@LessonTtsController.paragraphs.size) {
                                speakParagraph(id + 1)
                            } else {
                                post {
                                    playing = false
                                    index = 0
                                    publish()
                                }
                            }
                        }

                        override fun onError(utteranceId: String?) {
                            post {
                                playing = false
                                publish()
                            }
                        }
                    })
                }
                // If play() was requested before init finished, start now.
                if (visible && playing) speakParagraph(index)
            }
        }
    }

    private val engine: TextToSpeech?
        get() = tts?.takeIf { ready }

    private fun defaultVoiceLanguage(): Locale = try {
        tts?.voice?.locale ?: Locale.getDefault()
    } catch (e: Exception) {
        Locale.getDefault()
    }

    // --- public API -----------------------------------------------------------

    /** Shows the player and starts reading from the beginning. */
    fun start() {
        visible = true
        index = 0
        play()
    }

    /** Shows the player paused (e.g. after restoring state). */
    fun showPaused(startIndex: Int = 0) {
        visible = true
        index = startIndex.coerceIn(0, (paragraphs.size - 1).coerceAtLeast(0))
        playing = false
        publish()
    }

    fun play() {
        if (failed) {
            publish(errorMessage = appContext.getString(R.string.audio_no_engine))
            return
        }
        if (paragraphs.isEmpty()) return
        visible = true
        playing = true
        requestFocus()
        if (engine == null) {
            // Engine still initializing; the init callback starts playback.
            publish()
            return
        }
        speakParagraph(index)
    }

    fun pause() {
        if (!playing) return
        playing = false
        try {
            engine?.stop()
        } catch (e: Exception) {
            // Engine mid-transition; index is kept for resume.
        }
        abandonFocus()
        publish()
    }

    /** Toggles between play and pause. */
    fun toggle() = if (playing) pause() else play()

    /** Skips to the previous paragraph (restarts it when mid-paragraph). */
    fun previous() {
        val target = (index - 1).coerceAtLeast(0)
        speakParagraph(target)
    }

    /** Skips to the next paragraph. */
    fun next() {
        val target = (index + 1).coerceAtMost(paragraphs.size - 1)
        if (target == index && !playing) return
        speakParagraph(target)
    }

    /** Sets one of the calm speed presets and keeps the position. */
    fun setSpeed(value: Float) {
        speed = value
        try {
            engine?.setSpeechRate(value)
        } catch (e: Exception) {
            // Applied on the next speak call if the engine was busy.
        }
        if (playing) speakParagraph(index) else publish()
    }

    fun isPlaying(): Boolean = playing

    /** True while the player surface should be visible. */
    fun isShowing(): Boolean = visible

    fun currentIndex(): Int = index

    /** Hides the player and stops reading. */
    fun dismiss() {
        playing = false
        visible = false
        try {
            engine?.stop()
        } catch (e: Exception) {
            // Best-effort.
        }
        abandonFocus()
        publish()
    }

    /** Releases the engine, receiver and audio focus. Call from onDestroy. */
    fun shutdown() {
        dismiss()
        try {
            appContext.unregisterReceiver(noisyReceiver)
        } catch (e: Exception) {
            // Not registered or already unregistered.
        }
        try {
            tts?.shutdown()
        } catch (e: Exception) {
            // Best-effort.
        }
        tts = null
        ready = false
    }

    // --- engine plumbing ------------------------------------------------------

    private fun speakParagraph(target: Int) {
        val text = paragraphs.getOrNull(target) ?: return
        index = target
        playing = true
        val e = engine
        if (e == null) {
            publish()
            return
        }
        try {
            e.setSpeechRate(speed)
            e.speak(text, TextToSpeech.QUEUE_FLUSH, null, "para_$target")
        } catch (ex: Exception) {
            playing = false
            publish()
            return
        }
        publish()
    }

    /** Audio focus: duck or pause when a call or other media takes over. */
    private fun requestFocus() {
        val am = audioManager ?: return
        try {
            if (focusRequest == null) {
                focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setOnAudioFocusChangeListener { change ->
                        if (change == AudioManager.AUDIOFOCUS_LOSS ||
                            change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
                        ) {
                            post { pause() }
                        }
                    }
                    .build()
            }
            am.requestAudioFocus(focusRequest!!)
        } catch (e: Exception) {
            // Best-effort focus.
        }
    }

    private fun abandonFocus() {
        try {
            focusRequest?.let { audioManager?.abandonAudioFocusRequest(it) }
        } catch (e: Exception) {
            // Best-effort.
        }
    }

    private fun publish(errorMessage: String? = null) {
        val state = AudioPlayerState(
            isVisible = visible,
            isPlaying = playing,
            isInitializing = !ready && !failed,
            currentParagraphIndex = index,
            totalParagraphs = paragraphs.size,
            progressFraction = if (paragraphs.isEmpty()) 0f
            else index.toFloat() / paragraphs.size,
            playbackSpeed = speed,
            lessonTitle = lessonTitle,
            errorMessage = errorMessage
        )
        post { onState(state) }
    }

    /** TTS callbacks arrive on a binder thread; hop to the main thread. */
    private var mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    private fun post(block: () -> Unit) {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) block()
        else mainHandler.post(block)
    }

    companion object {
        val SPEED_PRESETS = floatArrayOf(0.85f, 1.0f, 1.25f, 1.5f)

        /** Splits clean plain text into readable paragraphs (no artifacts). */
        fun paragraphsOf(plainText: String?): List<String> =
            (plainText ?: "")
                .replace("\r", "")
                .split("\n")
                .map { it.trim() }
                .filter { it.isNotBlank() }
    }
}
