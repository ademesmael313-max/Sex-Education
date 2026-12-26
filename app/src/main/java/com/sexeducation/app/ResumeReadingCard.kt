package com.sexeducation.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.TextView
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors

/**
 * The quiet "Continue reading" card pinned at the top of the home feed —
 * the View-system sibling of the spec'd ResumeReadingCard.
 *
 * Eyebrow label, lesson title (single line, ellipsized for large font
 * scales), a category tint pill, a 3dp animated progress bar with an
 * explicit percent, and a 48dp dismiss target. The bar animates from 0
 * to its fraction on bind (calm 260ms; instant under reduced motion).
 * In neutral privacy mode the title is replaced by a generic label so
 * nothing sensitive is shown.
 */
class ResumeReadingCard @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : MaterialCardView(context, attrs) {

    private var fill: View? = null
    private var barAnimator: ValueAnimator? = null
    private var targetFraction = 0f

    /** Opens the lesson (set by the host). */
    var onOpen: (() -> Unit)? = null

    init {
        inflate(context, R.layout.view_resume_reading, this)
        clipToOutline = true

        findViewById<ImageButton>(R.id.resumeDismiss).also {
            Springy.on(it, pressScale = 0.85f)
            it.setOnClickListener { tapped ->
                AppHaptics.selectionTick(tapped)
                dismiss()
            }
        }
        setOnClickListener {
            AppHaptics.confirmSoft(it)
            onOpen?.invoke()
        }
    }

    /** Notifies the host that the user dismissed the card for this session. */
    var onDismissed: (() -> Unit)? = null

    /**
     * Binds the card. [neutral] hides the lesson title (privacy guard:
     * the card stays, but nothing sensitive is displayed).
     */
    fun bind(
        title: String,
        categoryLabel: String,
        progress: Float,
        neutral: Boolean
    ) {
        val fraction = if (progress.isNaN()) 0f else progress.coerceIn(0f, 1f)
        targetFraction = fraction

        val titleView = findViewById<TextView>(R.id.resumeTitle)
        titleView.text = if (neutral) {
            context.getString(R.string.resume_neutral_title)
        } else {
            title
        }
        val pill = findViewById<TextView>(R.id.resumePill)
        pill.text = categoryLabel
        (pill.background?.mutate() as? GradientDrawable)?.setColor(pillColor())

        val percent = findViewById<TextView>(R.id.resumePercent)
        percent.text = "${(fraction * 100).toInt()}%"
        contentDescription = context.getString(
            R.string.resume_card_a11y,
            if (neutral) context.getString(R.string.resume_neutral_title) else title,
            (fraction * 100).toInt()
        )

        animateBar(fraction)
    }

    private fun animateBar(fraction: Float) {
        val track = findViewById<FrameLayout>(R.id.resumeTrack)
        val barFill = fill ?: View(context).also { created ->
            created.layoutParams = FrameLayout.LayoutParams(
                0, FrameLayout.LayoutParams.MATCH_PARENT
            )
            created.background = fillDrawable()
            track.addView(created)
            fill = created
        }
        barAnimator?.cancel()
        if (Motion.isReduced(context)) {
            setFillWidth(track, barFill, fraction)
            return
        }
        barAnimator = ValueAnimator.ofFloat(0f, fraction).apply {
            duration = MotionTokens.DURATION_MEDIUM
            addUpdateListener { a ->
                setFillWidth(track, barFill, a.animatedValue as Float)
            }
        }.also { it.start() }
    }

    private fun fillDrawable(): GradientDrawable =
        GradientDrawable().apply {
            cornerRadius = 2 * resources.displayMetrics.density
            setColor(primary())
        }

    private fun setFillWidth(track: FrameLayout, barFill: View, fraction: Float) {
        track.post {
            val lp = barFill.layoutParams as? FrameLayout.LayoutParams ?: return@post
            lp.width = (track.width * fraction.coerceIn(0f, 1f)).toInt()
            barFill.layoutParams = lp
        }
    }

    private fun dismiss() {
        barAnimator?.cancel()
        visibility = View.GONE
        onDismissed?.invoke()
    }

    private fun pillColor(): Int {
        val surface = MaterialColors.getColor(
            this, com.google.android.material.R.attr.colorSurface, 0xFFFFFFFF.toInt()
        )
        return MaterialColors.layer(surface, primary(), 0.18f)
    }

    private fun primary(): Int = MaterialColors.getColor(
        this, com.google.android.material.R.attr.colorPrimary, 0xFF52707A.toInt()
    )

}
