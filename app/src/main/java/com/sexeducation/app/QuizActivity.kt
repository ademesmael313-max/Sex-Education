package com.sexeducation.app

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import com.google.android.material.button.MaterialButton

/**
 * Self-check quiz: multiple-choice comprehension checks and a swipeable
 * Myth/Fact deck, with calm, physics-based micro-transitions.
 *
 * Feedback language and colors are deliberately supportive: muted sage/
 * teal for accurate answers, soft amber for a gentle correction — never
 * neon red/green flashes. Explanations expand inline with a breathing
 * morph (ChangeBounds + Fade — the no-bounce spring equivalent), the
 * progress bar animates continuously between questions, and every motion
 * degrades to short fades when system animations are off.
 *
 * Deck and flow stay in lockstep: one committed card = one answered
 * question; the deck locks until Next (or Undo) — no double submission,
 * no racing flings. State (index + answers) survives rotation, and the
 * outcome line is a polite live region for TalkBack.
 */
class QuizActivity : AppCompatActivity() {

    private var index = 0
    private var answeredThisQuestion = false

    /** Correctness per question (null = unanswered); saved on rotation. */
    private val answers = mutableListOf<Boolean?>()

    private lateinit var questionContainer: LinearLayout
    private lateinit var feedbackContainer: LinearLayout
    private lateinit var feedbackIcon: ImageView
    private lateinit var feedbackTitle: TextView
    private lateinit var feedbackWhy: TextView
    private lateinit var quizPrompt: TextView
    private lateinit var quizTopic: TextView
    private lateinit var quizProgressText: TextView
    private lateinit var quizProgress: android.widget.ProgressBar
    private lateinit var nextButton: MaterialButton
    private lateinit var undoButton: MaterialButton
    private lateinit var mythButton: MaterialButton
    private lateinit var factButton: MaterialButton

    private var deckView: SwipeDeckView? = null
    private var colorAnimator: ValueAnimator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_quiz)

        findViewById<com.google.android.material.appbar.MaterialToolbar>(R.id.quizToolbar)
            .setNavigationOnClickListener { finish() }

        questionContainer = findViewById(R.id.questionContainer)
        feedbackContainer = findViewById(R.id.feedbackContainer)
        feedbackIcon = findViewById(R.id.feedbackIcon)
        feedbackTitle = findViewById(R.id.feedbackTitle)
        feedbackWhy = findViewById(R.id.feedbackWhy)
        quizPrompt = findViewById(R.id.quizPrompt)
        quizTopic = findViewById(R.id.quizTopic)
        quizProgressText = findViewById(R.id.quizProgressText)
        quizProgress = findViewById(R.id.quizProgress)
        nextButton = findViewById(R.id.nextButton)
        undoButton = findViewById(R.id.undoButton)
        mythButton = findViewById(R.id.mythButton)
        factButton = findViewById(R.id.factButton)

        // The outcome line is announced politely to TalkBack.
        ViewCompat.setAccessibilityLiveRegion(
            feedbackTitle, ViewCompat.ACCESSIBILITY_LIVE_REGION_POLITE
        )

        for (i in QuizBank.questions.indices) {
            answers.add(if (savedInstanceState?.containsKey("ans_$i") == true) savedInstanceState.getBoolean("ans_$i") else null)
        }
        savedInstanceState?.let { index = it.getInt("index", 0) }
        if (index >= QuizBank.questions.size) index = 0

        nextButton.setOnClickListener { advance() }
        undoButton.setOnClickListener { deckView?.undo() }
        mythButton.setOnClickListener {
            AppHaptics.selectionTick(mythButton)
            deckView?.commitTop(toRight = false)
        }
        factButton.setOnClickListener {
            AppHaptics.selectionTick(factButton)
            deckView?.commitTop(toRight = true)
        }
        for (b in listOf(nextButton, undoButton, mythButton, factButton)) Springy.on(b)

        renderQuestion(animate = false)
        updateProgress(animate = false)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        answers.forEachIndexed { i, a ->
            if (a != null) outState.putBoolean("ans_$i", a)
        }
        outState.putInt("index", index)
    }

    // --- flow -------------------------------------------------------------------

    private fun advance() {
        val deck = deckView
        if (!answeredThisQuestion) return
        if (deck != null && deck.isBusy()) return

        val current = QuizBank.questions[index]
        val next = QuizBank.questions.getOrNull(index + 1)
        index++
        answeredThisQuestion = false

        if (next == null) {
            showSummary()
            return
        }
        when {
            // Swipe -> Swipe: the deck already advanced itself; keep it and
            // just refresh the chrome so the swap feels continuous.
            current is Question.Swipe && next is Question.Swipe && deck != null -> {
                deck.unlock()
                hideFeedback()
                quizPrompt.setText(R.string.quiz_swipe_prompt)
                quizTopic.text = next.topic
                nextButton.isEnabled = false
                updateProgress(animate = true)
            }
            else -> {
                renderQuestion(animate = true)
                updateProgress(animate = true)
            }
        }
    }

    private fun renderQuestion(animate: Boolean) {
        val question = QuizBank.questions.getOrNull(index) ?: return showSummary()

        // Continuous advance: the swap itself breathes (fade + bounds).
        if (animate && !Motion.isReduced(this)) {
            android.transition.TransitionManager.beginDelayedTransition(
                questionContainer,
                android.transition.AutoTransition().apply {
                    duration = MotionTokens.DURATION_MEDIUM
                    interpolator = DecelerateInterpolator(1.2f)
                }
            )
        }
        questionContainer.removeAllViews()
        hideFeedback()

        when (question) {
            is Question.Choice -> renderChoice(question)
            is Question.Swipe -> renderSwipe(question)
        }

        quizPrompt.text = when (question) {
            is Question.Choice -> question.prompt
            is Question.Swipe -> getString(R.string.quiz_swipe_prompt)
        }
        ViewCompat.setAccessibilityHeading(quizPrompt, true)
        quizTopic.text = question.topic
        nextButton.isEnabled = false
    }

    // --- multiple choice ----------------------------------------------------------

    private fun renderChoice(question: Question.Choice) {
        deckView = null
        mythButton.visibility = View.GONE
        factButton.visibility = View.GONE
        undoButton.visibility = View.GONE

        val inflater = LayoutInflater.from(this)
        question.options.forEachIndexed { i, label ->
            val row = inflater.inflate(R.layout.item_quiz_option, questionContainer, false)
            row.findViewById<TextView>(R.id.optionText).text = label
            row.setOnClickListener {
                if (row.isEnabled) answerChoice(question, i, row)
            }
            questionContainer.addView(row)
        }
    }

    private fun answerChoice(question: Question.Choice, chosen: Int, row: View) {
        // Submission guard: lock every row, then reveal gently.
        for (i in 0 until questionContainer.childCount) {
            questionContainer.getChildAt(i).isEnabled = false
        }
        val correct = chosen == question.correctIndex
        answeredThisQuestion = true
        answers[index] = correct
        // Crisp when locking in a good answer; a gentle detent (never a
        // harsh buzz) when gently corrected.
        if (correct) AppHaptics.confirmSoft(row) else AppHaptics.rejectSoft(row)

        val fillRes = if (correct) R.color.glossary_fact_container else R.color.glossary_myth_container
        val onRes = if (correct) R.color.glossary_fact_on else R.color.glossary_myth_on

        val chosenIcon = row.findViewById<ImageView>(R.id.optionStateIcon)
        val chosenText = row.findViewById<TextView>(R.id.optionText)
        val correctRow = questionContainer.getChildAt(question.correctIndex)
        val correctIcon = correctRow.findViewById<ImageView>(R.id.optionStateIcon)

        morphRow(row, fillRes, onRes)
        chosenIcon.setImageResource(if (correct) R.drawable.ic_check else R.drawable.ic_close)
        crossfadeIcon(chosenIcon, onRes)
        chosenText.setTextColor(ContextCompat.getColor(this, onRes))

        if (!correct) {
            // The accurate option is pointed out calmly, slightly delayed
            // so the two morphs do not compete.
            correctIcon.postDelayed({
                morphRow(correctRow, R.color.glossary_fact_container, R.color.glossary_fact_on)
                correctIcon.setImageResource(R.drawable.ic_check)
                crossfadeIcon(correctIcon, R.color.glossary_fact_on)
            }, 160)
        }

        showFeedback(correct = correct, why = question.why)
        nextButton.isEnabled = true
        nextButton.requestFocus()
    }

    /** Animates the option fill + stroke over ~240ms (color morph). */
    private fun morphRow(row: View, fillRes: Int, onRes: Int) {
        val bg = row.background.mutate() as android.graphics.drawable.GradientDrawable
        val startFill = ContextCompat.getColor(this, R.color.card_color)
        val startStroke = ContextCompat.getColor(this, R.color.card_stroke)
        val endFill = ContextCompat.getColor(this, fillRes)
        val endStroke = ContextCompat.getColor(this, onRes)
        colorAnimator?.cancel()
        if (Motion.isReduced(this)) {
            bg.setColor(endFill)
            bg.setStroke(resources.displayMetrics.density.toInt(), endStroke)
            return
        }
        val argb = ArgbEvaluator()
        colorAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = MotionTokens.DURATION_MEDIUM
            interpolator = DecelerateInterpolator(1f)
            addUpdateListener { a ->
                val f = a.animatedValue as Float
                bg.setColor(argb.evaluate(f, startFill, endFill) as Int)
                bg.setStroke(
                    resources.displayMetrics.density.toInt(),
                    argb.evaluate(f, startStroke, endStroke) as Int
                )
            }
            start()
        }
    }

    /** Status icon appears with a soft pop (Crossfade equivalent). */
    private fun crossfadeIcon(icon: ImageView, tintRes: Int) {
        icon.imageTintList = ColorStateListCompat.of(ContextCompat.getColor(this, tintRes))
        if (Motion.isReduced(this)) {
            icon.alpha = 1f
            return
        }
        icon.animate().cancel()
        icon.alpha = 0f
        icon.scaleX = 0.6f
        icon.scaleY = 0.6f
        icon.animate()
            .alpha(1f).scaleX(1f).scaleY(1f)
            .setDuration(MotionTokens.DURATION_MEDIUM)
            .setInterpolator(android.view.animation.OvershootInterpolator(1.2f))
            .start()
    }

    // --- swipe deck -----------------------------------------------------------------

    private fun renderSwipe(question: Question.Swipe) {
        mythButton.visibility = View.VISIBLE
        factButton.visibility = View.VISIBLE
        undoButton.visibility = View.VISIBLE

        // The deck holds the remaining consecutive swipe questions; one
        // committed card = one answered question (lockstep with [index]).
        val remaining = QuizBank.questions.subList(index, QuizBank.questions.size)
            .filterIsInstance<Question.Swipe>()
            .map { SwipeDeckView.QuizSwipeItem(it.statement, it.isMyth, it.why) }
        val deck = SwipeDeckView(this)
        deckView = deck
        deck.onCommitted = { _, answeredMyth ->
            // Commit settle: soft confirmation for the judgement.
            AppHaptics.confirmSoft(deck)
            val item = QuizBank.questions[index] as Question.Swipe
            val correct = answeredMyth == item.isMyth
            answeredThisQuestion = true
            answers[index] = correct
            showFeedback(correct = correct, why = item.why)
            nextButton.isEnabled = true
            nextButton.requestFocus()
        }
        deck.onUndone = {
            answeredThisQuestion = false
            answers[index] = null
            hideFeedback()
            nextButton.isEnabled = false
        }
        questionContainer.addView(
            deck,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (250 * resources.displayMetrics.density).toInt()
            )
        )
        deck.setItems(remaining)
    }

    // --- feedback --------------------------------------------------------------------

    private fun showFeedback(correct: Boolean, why: String) {
        if (!Motion.isReduced(this)) {
            android.transition.TransitionManager.beginDelayedTransition(
                feedbackContainer.parent as ViewGroup,
                android.transition.AutoTransition().apply {
                    duration = MotionTokens.DURATION_MEDIUM
                    interpolator = DecelerateInterpolator(1.2f)
                }
            )
        }
        feedbackContainer.visibility = View.VISIBLE

        val iconRes = if (correct) R.drawable.ic_check else R.drawable.ic_close
        val titleRes = if (correct) R.string.quiz_correct_title else R.string.quiz_incorrect_title
        val onRes = if (correct) R.color.glossary_fact_on else R.color.glossary_myth_on
        val bgRes = if (correct) R.color.glossary_fact_container else R.color.glossary_myth_container

        feedbackIcon.setImageResource(iconRes)
        feedbackIcon.imageTintList = ColorStateListCompat.of(ContextCompat.getColor(this, onRes))
        feedbackTitle.setText(titleRes)
        feedbackTitle.setTextColor(ContextCompat.getColor(this, onRes))
        feedbackWhy.text = why
        feedbackContainer.backgroundTintList =
            ColorStateListCompat.of(ContextCompat.getColor(this, bgRes))
    }

    private fun hideFeedback() {
        feedbackContainer.visibility = View.GONE
    }

    // --- progress & summary ----------------------------------------------------------

    private fun updateProgress(animate: Boolean) {
        val total = QuizBank.questions.size
        quizProgressText.text = getString(R.string.quiz_progress, index + 1, total)
        val target = ((index + 1) * 100 / total)
        if (animate && !Motion.isReduced(this)) {
            val anim = ValueAnimator.ofInt(quizProgress.progress, target)
            anim.duration = 320  // progress continuity: gentle glide
            anim.interpolator = DecelerateInterpolator(1.1f)
            anim.addUpdateListener { a -> quizProgress.progress = a.animatedValue as Int }
            anim.start()
        } else {
            quizProgress.progress = target
        }
    }

    private fun showSummary() {
        questionContainer.removeAllViews()
        deckView = null
        mythButton.visibility = View.GONE
        factButton.visibility = View.GONE
        undoButton.visibility = View.GONE
        hideFeedback()
        quizPrompt.setText(R.string.quiz_finished_title)
        quizTopic.text = ""
        quizProgressText.text = ""
        quizProgress.progress = 100

        val correctCount = answers.count { it == true }
        val total = answers.size
        val view = layoutInflater.inflate(R.layout.item_quiz_summary, questionContainer, false)
        view.findViewById<TextView>(R.id.summaryScore).text =
            getString(R.string.quiz_score, correctCount, total)
        view.findViewById<TextView>(R.id.summaryMessage).text = encouragement(correctCount, total)
        questionContainer.addView(view)

        // Calm completion pulse.
        AppHaptics.milestone(nextButton)
        nextButton.setText(R.string.quiz_restart)
        nextButton.isEnabled = true
        nextButton.setOnClickListener { restart() }
    }

    private fun restart() {
        index = 0
        answeredThisQuestion = false
        for (i in answers.indices) answers[i] = null
        nextButton.setText(R.string.quiz_next)
        nextButton.setOnClickListener { advance() }
        renderQuestion(animate = false)
        updateProgress(animate = false)
    }

    private fun encouragement(correct: Int, total: Int): String = when {
        correct == total -> getString(R.string.quiz_encourage_perfect)
        correct >= total / 2 -> getString(R.string.quiz_encourage_good)
        else -> getString(R.string.quiz_encourage_retry)
    }

    override fun finish() {
        super.finish()
        ZDepthTransitions.popAfterFinish(this)
    }

    private object ColorStateListCompat {
        fun of(color: Int): android.content.res.ColorStateList =
            android.content.res.ColorStateList.valueOf(color)
    }

}
