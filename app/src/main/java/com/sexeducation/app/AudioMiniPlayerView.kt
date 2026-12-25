package com.sexeducation.app

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.view.ViewCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup

/**
 * Expandable floating audio mini-player: a sleek pill while collapsed that
 * morphs into a compact control card when tapped (calm ChangeBounds + Fade;
 * a quick crossfade under reduced motion).
 *
 * The view is purely presentational — [render] applies a
 * [LessonTtsController.AudioPlayerState] and every interaction routes back
 * through the [Listener]. Progress animates smoothly between paragraph
 * boundaries; the play/pause icon morphs with a soft scale/fade swap; the
 * speed presets carry a haptic tick.
 */
class AudioMiniPlayerView(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    /** Routes user intents to the [LessonTtsController]. */
    interface Listener {
        fun onToggle()
        fun onPrevious()
        fun onNext()
        fun onSpeed(speed: Float)
        fun onDismiss()
    }

    private var listener: Listener? = null

    private val pill: MaterialCardView
    private val pillPlayPause: ImageButton
    private val pillTitle: TextView
    private val pillClose: ImageButton
    private val pillProgress: ProgressBar
    private val card: MaterialCardView
    private val cardTitle: TextView
    private val cardParagraph: TextView
    private val cardError: TextView
    private val cardProgress: ProgressBar
    private val cardPrevious: ImageButton
    private val cardPlayPause: ImageButton
    private val cardNext: ImageButton
    private val cardCollapse: ImageButton
    private val cardDismiss: MaterialButton
    private val speedGroup: ChipGroup

    private var expanded = false
    private var progressAnimator: android.animation.ValueAnimator? = null
    private var lastAnimated = 0

    init {
        LayoutInflater.from(context).inflate(R.layout.view_audio_mini_player, this, true)
        pill = findViewById(R.id.playerPill)
        pillPlayPause = findViewById(R.id.pillPlayPause)
        pillTitle = findViewById(R.id.pillTitle)
        pillClose = findViewById(R.id.pillClose)
        pillProgress = findViewById(R.id.pillProgress)
        card = findViewById(R.id.playerCard)
        cardTitle = findViewById(R.id.cardTitle)
        cardParagraph = findViewById(R.id.cardParagraph)
        cardError = findViewById(R.id.cardError)
        cardProgress = findViewById(R.id.cardProgress)
        cardPrevious = findViewById(R.id.cardPrevious)
        cardPlayPause = findViewById(R.id.cardPlayPause)
        cardNext = findViewById(R.id.cardNext)
        cardCollapse = findViewById(R.id.cardCollapse)
        cardDismiss = findViewById(R.id.cardDismiss)
        speedGroup = findViewById(R.id.speedGroup)
        buildSpeedChips()

        // Pill interactions: tap anywhere (except close) toggles play/pause;
        // long-press or the chevron expands into the control card.
        pill.setOnClickListener { listener?.onToggle() }
        pillPlayPause.setOnClickListener { listener?.onToggle() }
        pillClose.also { Springy.on(it, pressScale = 0.85f) }
            .setOnClickListener { listener?.onDismiss() }
        pill.setOnLongClickListener {
            setExpanded(true)
            true
        }

        cardCollapse.also { Springy.on(it, pressScale = 0.85f) }
            .setOnClickListener { setExpanded(false) }
        cardPlayPause.setOnClickListener { listener?.onToggle() }
        cardPrevious.also { Springy.on(it, pressScale = 0.85f) }
            .setOnClickListener { listener?.onPrevious() }
        cardNext.also { Springy.on(it, pressScale = 0.85f) }
            .setOnClickListener { listener?.onNext() }
        cardDismiss.setOnClickListener { listener?.onDismiss() }

        visibility = View.GONE
    }

    fun attach(l: Listener) {
        listener = l
    }

    // --- rendering ------------------------------------------------------------

    fun render(state: LessonTtsController.AudioPlayerState) {
        if (!state.isVisible) {
            animateAway()
            return
        }
        if (visibility != View.VISIBLE) animateIn()

        // Titles: neutral, never the raw lesson heading.
        pillTitle.setText(R.string.audio_listening)
        cardTitle.text = state.lessonTitle.ifBlank {
            context.getString(R.string.audio_listening)
        }
        cardParagraph.text = context.getString(
            R.string.audio_paragraph_of,
            (state.currentParagraphIndex + 1).coerceAtLeast(1),
            state.totalParagraphs
        )
        cardError.visibility = if (state.errorMessage != null) View.VISIBLE else View.GONE

        paintPlayPause(state.isPlaying, state.isInitializing)
        animateProgress(state.progressFraction)

        // TalkBack: what and which state.
        val stateText = when {
            state.isInitializing -> context.getString(R.string.audio_preparing)
            state.isPlaying -> context.getString(R.string.audio_state_playing)
            else -> context.getString(R.string.audio_state_paused)
        }
        ViewCompat.setStateDescription(pillPlayPause, stateText)
        ViewCompat.setStateDescription(cardPlayPause, stateText)
        ViewCompat.setStateDescription(cardProgress, context.getString(R.string.audio_progress_desc))
    }

    private fun paintPlayPause(playing: Boolean, initializing: Boolean) {
        val (icon, desc) = when {
            initializing -> R.drawable.ic_volume_up to R.string.audio_preparing
            playing -> R.drawable.ic_stop to R.string.audio_pause
            else -> R.drawable.ic_volume_up to R.string.audio_resume
        }
        for (button in listOf(pillPlayPause, cardPlayPause)) {
            button.setImageResource(icon)
            button.contentDescription = context.getString(desc)
            if (!Motion.isReduced(context)) {
                button.animate().cancel()
                button.scaleX = 0.6f
                button.scaleY = 0.6f
                button.alpha = 0.4f
                button.animate().scaleX(1f).scaleY(1f).alpha(1f)
                    .setDuration(MotionTokens.DURATION_SHORT)
                    .setInterpolator(DecelerateInterpolator(1.4f))
                    .start()
            }
        }
    }

    /** Smooth animated progress on both the thin track and the card bar. */
    private fun animateProgress(fraction: Float) {
        val target = (fraction * 100f).toInt().coerceIn(0, 100)
        if (target == lastAnimated) return
        lastAnimated = target
        progressAnimator?.cancel()
        if (Motion.isReduced(context)) {
            pillProgress.progress = target
            cardProgress.progress = target
            return
        }
        progressAnimator = android.animation.ValueAnimator.ofInt(
            cardProgress.progress, target
        ).apply {
            duration = MotionTokens.DURATION_MEDIUM
            interpolator = DecelerateInterpolator(1.1f)
            addUpdateListener { a ->
                val v = a.animatedValue as Int
                pillProgress.progress = v
                cardProgress.progress = v
            }
            start()
        }
    }

    // --- pill <-> card morph ---------------------------------------------------

    private fun setExpanded(expand: Boolean) {
        if (expanded == expand) return
        expanded = expand
        AppHaptics.selectionTick(this)
        if (!Motion.isReduced(context)) {
            android.transition.TransitionManager.beginDelayedTransition(
                this,
                android.transition.AutoTransition().apply {
                    duration = MotionTokens.DURATION_MEDIUM
                    interpolator = DecelerateInterpolator(1.2f)
                }
            )
        }
        pill.visibility = if (expand) View.INVISIBLE else View.VISIBLE
        card.visibility = if (expand) View.VISIBLE else View.INVISIBLE
    }

    // --- enter / exit ----------------------------------------------------------

    /** Slide-up + fade in (calm). */
    private fun animateIn() {
        visibility = View.VISIBLE
        if (Motion.isReduced(context)) {
            alpha = 1f
            translationY = 0f
            return
        }
        animate().cancel()
        alpha = 0f
        translationY = 24f * resources.displayMetrics.density
        animate().alpha(1f).translationY(0f)
            .setDuration(MotionTokens.DURATION_MEDIUM)
            .setInterpolator(DecelerateInterpolator(1.2f))
            .start()
    }

    /** Slide-down + fade out, then GONE. */
    private fun animateAway() {
        if (visibility != View.VISIBLE) {
            visibility = View.GONE
            return
        }
        if (Motion.isReduced(context)) {
            visibility = View.GONE
            alpha = 1f
            translationY = 0f
            return
        }
        animate().cancel()
        animate().alpha(0f)
            .translationY(24f * resources.displayMetrics.density)
            .setDuration(MotionTokens.DURATION_SHORT)
            .setInterpolator(DecelerateInterpolator(1.2f))
            .withEndAction {
                visibility = View.GONE
                alpha = 1f
                translationY = 0f
                expanded = false
                pill.visibility = View.VISIBLE
                card.visibility = View.INVISIBLE
            }
            .start()
    }

    /** Speed preset chips (0.85x..1.5x) with haptic ticks. */
    private fun buildSpeedChips() {
        for (speed in LessonTtsController.SPEED_PRESETS) {
            val chip = Chip(context).apply {
                text = if (speed == 1.0f) "1×" else "${speed}×"
                isCheckable = true
                textSize = 12f
                contentDescription = context.getString(R.string.audio_speed_desc, speed)
                setOnClickListener {
                    AppHaptics.selectionTick(this)
                    listener?.onSpeed(speed)
                }
            }
            speedGroup.addView(chip)
        }
        (speedGroup.getChildAt(1) as? Chip)?.isChecked = true
    }

    /** Marks the chip matching the controller's current speed. */
    fun paintSpeed(speed: Float) {
        val index = LessonTtsController.SPEED_PRESETS.indexOfFirst {
            kotlin.math.abs(it - speed) < 0.01f
        }
        if (index >= 0) (speedGroup.getChildAt(index) as? Chip)?.isChecked = true
    }
}
