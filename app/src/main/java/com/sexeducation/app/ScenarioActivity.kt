package com.sexeducation.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors

/**
 * "What happens next?" — the scenario branching player, plus the picker
 * that hosts the flows (the practice hub entry, sibling of the reflection
 * deck and the contraception explorer).
 *
 * Per-step navigation uses a calm directional depth pair (the Compose
 * AnimatedContent spec, View-system style):
 *  - Forward: incoming view fades in scaling 0.95 -> 1.0; outgoing fades
 *    out scaling 1.0 -> 0.98 (rising toward the learner).
 *  - Backward (rewind): the pair reverses — 0.98 -> 1.0 in, 1.0 -> 0.95
 *    out — so stepping back feels physically intuitive.
 *  - Reduced motion: simple fade (140ms in / 100ms out).
 *
 * The Android back press rewinds one scenario step while the learner is
 * deeper than the start node, returns to the picker from a start node,
 * and only then leaves the screen. Rapid double-taps are guarded while a
 * step transition runs, and the full history + remembered choices survive
 * rotation (saved instance state).
 */
class ScenarioActivity : AppCompatActivity() {

    private lateinit var body: FrameLayout
    private var holder: ScenarioStateHolder? = null

    private val calm = PathInterpolator(0.2f, 0f, 0f, 1f)
    private val density get() = resources.displayMetrics.density

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_scenarios)
        body = findViewById(R.id.scenarioBody)

        findViewById<ImageButton>(R.id.scenarioBack).setOnClickListener { dispatchBack() }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                dispatchBack()
            }
        })

        restore(savedInstanceState) ?: renderPicker()
    }

    // --- navigation semantics ------------------------------------------------

    /** Back = rewind one step, then leave the player, then the screen. */
    private fun dispatchBack() {
        val state = holder
        if (state == null) {
            finish()
            return
        }
        if (state.history.size > 1 && state.stepBack()) {
            renderStep(animate = true)
        } else {
            holder = null
            renderPicker()
        }
    }

    // --- picker ----------------------------------------------------------------

    private fun renderPicker() {
        body.removeAllViews()
        val scroll = ScrollView(this)
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, dp(20))
        }
        val hint = TextView(this).apply {
            text = getString(R.string.scenarios_hint)
            textSize = 12f
            setTextColor(onSurfaceVariant())
            setPadding(dp(20), dp(6), dp(20), dp(6))
            setLineSpacing(2f, 1f)
        }
        list.addView(hint)
        for (flow in ScenarioDeck.flows) {
            val card = LayoutInflater.from(this)
                .inflate(R.layout.item_scenario_flow, list, false)
            card.findViewById<TextView>(R.id.flowTitle).text = flow.title
            card.findViewById<TextView>(R.id.flowMeta).text =
                getString(R.string.scenario_flow_meta, flow.category, flow.estimatedMinutes)
            card.findViewById<TextView>(R.id.flowPreview).text =
                flow.nodes[flow.startNodeId]?.prompt ?: flow.title
            card.contentDescription = getString(
                R.string.scenario_flow_a11y, flow.title, flow.category, flow.estimatedMinutes
            )
            card.findViewById<MaterialCardView>(R.id.flowCard).setOnClickListener {
                AppHaptics.confirmSoft(it)
                holder = ScenarioStateHolder(flow)
                renderStep(animate = false)
            }
            list.addView(card)
        }
        scroll.addView(
            list,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        body.addView(scroll)
    }

    // --- player ----------------------------------------------------------------

    private fun renderStep(animate: Boolean) {
        val state = holder ?: return
        val view = if (state.currentNode.outcome != null) buildOutcomeView(state)
        else buildNodeView(state)

        val old = if (body.childCount > 0) body.getChildAt(0) else null
        body.addView(view)

        val reduced = Motion.isReduced(this)
        if (!animate || old == null || reduced) {
            if (old != null) {
                if (animate) { // reduced motion: simple 140/100 fade
                    view.alpha = 0f
                    view.animate().alpha(1f).setDuration(140L).start()
                    old.animate().alpha(0f).setDuration(100L)
                        .withEndAction { body.removeView(old) }.start()
                    lockBriefly()
                } else {
                    body.removeView(old)
                }
            } else {
                view.alpha = 1f
            }
            return
        }

        // Directional depth pair.
        val forward = state.isForward
        val inScale = if (forward) 0.95f else 0.98f
        val outScale = if (forward) 0.98f else 0.95f
        view.alpha = 0f
        view.scaleX = inScale
        view.scaleY = inScale
        view.animate()
            .alpha(1f).scaleX(1f).scaleY(1f)
            .setDuration(300L).setInterpolator(calm).start()
        old.animate()
            .alpha(0f).scaleX(outScale).scaleY(outScale)
            .setDuration(300L).setInterpolator(calm)
            .withEndAction { if (old.parent === body) body.removeView(old) }
            .start()
        lockBriefly()
    }

    /** Guard against double-taps while a step transition runs. */
    private fun lockBriefly() {
        val state = holder ?: return
        state.transitioning = true
        body.postDelayed({ state.transitioning = false }, 340L)
    }

    private fun buildNodeView(state: ScenarioStateHolder): View {
        val node = state.currentNode
        val view = LayoutInflater.from(this).inflate(R.layout.view_scenario_node, body, false)

        // Breadcrumb: dots + "Step X of Y".
        val dots = view.findViewById<LinearLayout>(R.id.breadcrumbDots)
        val stepText = view.findViewById<TextView>(R.id.breadcrumbText)
        val step = state.history.size
        val total = state.totalSteps
        dots.removeAllViews()
        for (i in 0 until total) {
            val dot = View(this)
            dot.layoutParams = LinearLayout.LayoutParams(dp(8), dp(8)).apply {
                marginEnd = dp(6)
                gravity = Gravity.CENTER_VERTICAL
            }
            dot.background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(
                    if (i < step) primaryColor() else outlineVariantColor()
                )
            }
            dots.addView(dot)
        }
        stepText.text = getString(R.string.scenario_step_of, step, total)

        val contextNote = view.findViewById<TextView>(R.id.scenarioContextNote)
        if (node.contextNote != null) {
            contextNote.text = node.contextNote
            contextNote.visibility = View.VISIBLE
        }
        val prompt = view.findViewById<TextView>(R.id.scenarioPrompt)
        prompt.text = node.prompt
        // Announce each new prompt politely as steps change.
        prompt.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE)
        androidx.core.view.ViewCompat.setAccessibilityHeading(prompt, true)

        val choicesBox = view.findViewById<LinearLayout>(R.id.scenarioChoices)
        choicesBox.removeAllViews()
        val remembered = state.rememberedChoiceId(node)
        for (choice in node.choices) {
            val card = LayoutInflater.from(this)
                .inflate(R.layout.item_scenario_choice, choicesBox, false) as MaterialCardView
            val label = card.findViewById<TextView>(R.id.choiceLabel)
            label.text = choice.label
            card.contentDescription = getString(R.string.scenario_choice_a11y, choice.label)
            // A remembered pick from before a rewind keeps its highlight.
            if (choice.id == remembered) {
                card.strokeColor = toneColor(choice.tone)
            }
            card.setOnClickListener { tapped ->
                if (state.transitioning) return@setOnClickListener
                AppHaptics.selectionTick(tapped)
                // Subtle selection flash, then advance (the flag blocks
                // double-taps through the flash window and the swap).
                card.strokeColor = toneColor(choice.tone)
                state.transitioning = true
                val advanced = state.choose(choice)
                if (advanced) {
                    tapped.postDelayed({ renderStep(animate = true) }, 150L)
                } else {
                    state.transitioning = false
                }
            }
            choicesBox.addView(card)
        }
        return view
    }

    private fun buildOutcomeView(state: ScenarioStateHolder): View {
        val node = state.currentNode
        val outcome = node.outcome ?: ScenarioDeck.fallbackOutcome
        val view = LayoutInflater.from(this).inflate(R.layout.view_scenario_outcome, body, false)

        val title = view.findViewById<TextView>(R.id.outcomeTitle)
        title.text = outcome.title
        androidx.core.view.ViewCompat.setAccessibilityHeading(title, true)
        title.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE)

        view.findViewById<TextView>(R.id.outcomeReflection).text = outcome.reflection

        val takeaway = view.findViewById<TextView>(R.id.outcomeTakeaway)
        takeaway.text = outcome.keyTakeaway
        takeaway.setTextColor(primaryColor())

        val phrasingBox = view.findViewById<LinearLayout>(R.id.outcomePhrasingBox)
        val phrasingText = view.findViewById<TextView>(R.id.outcomePhrasing)
        val copyButton = view.findViewById<MaterialButton>(R.id.outcomeCopy)
        if (outcome.samplePhrasing != null) {
            phrasingBox.visibility = View.VISIBLE
            phrasingText.text = outcome.samplePhrasing
            copyButton.setOnClickListener { button ->
                AppHaptics.confirmSoft(button)
                copyToClipboard(outcome.samplePhrasing)
            }
        }

        view.findViewById<MaterialButton>(R.id.outcomeTryAnother).setOnClickListener {
            if (state.stepBack()) {
                renderStep(animate = true)
            } else {
                state.restart()
                renderStep(animate = true)
            }
        }
        view.findViewById<MaterialButton>(R.id.outcomeRestart).setOnClickListener {
            state.restart()
            renderStep(animate = true)
        }
        view.findViewById<MaterialButton>(R.id.outcomeAllFlows).setOnClickListener {
            holder = null
            renderPicker()
        }
        return view
    }

    private fun copyToClipboard(text: String) {
        try {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.app_name), text))
            AnimatedToast.show(this, R.string.copied_phrasing, AnimatedToast.Type.SUCCESS)
        } catch (e: Exception) {
            AnimatedToast.show(this, R.string.error_load, AnimatedToast.Type.NEUTRAL)
        }
    }

    private fun toneColor(tone: ChoiceTone): Int = when (tone) {
        ChoiceTone.GENTLE -> 0xFF6B8F71.toInt()
        ChoiceTone.FIRM -> 0xFF5B7B9A.toInt()
        ChoiceTone.NEUTRAL -> primaryColor()
    }

    private fun primaryColor(): Int = MaterialColors.getColor(
        body, com.google.android.material.R.attr.colorPrimary, 0xFF52707A.toInt()
    )

    private fun outlineVariantColor(): Int = MaterialColors.getColor(
        body, com.google.android.material.R.attr.colorOutlineVariant, 0x6679747E.toInt()
    )

    private fun onSurfaceVariant(): Int = MaterialColors.getColor(
        body, com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFF79747E.toInt()
    )

    // --- rotation ---------------------------------------------------------------

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        val state = holder ?: return
        outState.putString(KEY_FLOW, state.flow.id)
        outState.putStringArrayList(KEY_HISTORY, ArrayList(state.history))
        outState.putStringArrayList(KEY_SELECTED, ArrayList(
            state.selectedChoiceByNode.map { (node, choice) -> "$node|$choice" }
        ))
    }

    private fun restore(saved: Bundle?): ScenarioStateHolder? {
        if (saved == null) return null
        val flowId = saved.getString(KEY_FLOW) ?: return null
        val flow = ScenarioDeck.byId(flowId) ?: return null
        val history = saved.getStringArrayList(KEY_HISTORY) ?: return null
        val validIds = flow.nodes.keys
        val state = ScenarioStateHolder(flow)
        state.history.clear()
        for (nodeId in history) {
            if (nodeId in validIds) state.history.add(nodeId)
        }
        if (state.history.isEmpty()) state.history.add(flow.startNodeId)
        for (pair in saved.getStringArrayList(KEY_SELECTED).orEmpty()) {
            val parts = pair.split("|", limit = 2)
            if (parts.size == 2) state.selectedChoiceByNode[parts[0]] = parts[1]
        }
        holder = state
        renderStep(animate = false)
        return state
    }

    // Pop with the Z-depth pair, like the other hierarchical sub-screens.
    override fun finish() {
        super.finish()
        ZDepthTransitions.popAfterFinish(this)
    }

    private fun dp(value: Int): Int = (value * density).toInt()

    private companion object {
        const val KEY_FLOW = "scenario_flow"
        const val KEY_HISTORY = "scenario_history"
        const val KEY_SELECTED = "scenario_selected"
    }
}
