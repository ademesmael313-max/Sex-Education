package com.sexeducation.app

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.os.Parcel
import android.os.Parcelable
import android.transition.AutoTransition
import android.transition.TransitionManager
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.color.MaterialColors

/**
 * Layered diagram viewer — the View-system sibling of the Compose
 * `LayeredDiagramViewer`: a calm base illustration whose concept layers
 * (cycle phases, barrier steps, trimesters…) toggle on and off with calm
 * cross-fades, annotation pins positioned at normalized fractions, and an
 * explanation card that expands below the diagram.
 *
 * Motion rules (shared with the rest of the app):
 *  - Layer fades and chip colors: 260ms calm fade; reduced motion: instant
 *    (the spec's ultra-short fallback collapses to a snap — never flashy).
 *  - Pin selection dot: soft 1.0 -> 1.15 scale; reduced motion: 80ms.
 *  - Card expand/collapse: AutoTransition (ChangeBounds + Fade) — the
 *    animateContentSize equivalent; reduced motion: 100ms.
 *
 * Selection survives rotation (View saved state, applied per diagram —
 * the rememberSaveable(data.id) equivalent).
 */
class LayeredDiagramView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    private val stage: DiagramStageView
    private val stageWrap: FrameLayout
    private val annotationCard: View
    private val annotationTitle: TextView
    private val annotationNote: TextView
    private val layerChips: ChipGroup

    private var data: LayeredDiagramData? = null
    private val activeLayers = LinkedHashSet<String>()
    private val layerAlphas = HashMap<String, Float>()
    private val fadeAnimators = HashMap<String, ValueAnimator>()
    private val chipAnimators = ArrayList<Animator>()
    private val pinViews = LinkedHashMap<String, FrameLayout>()
    private var selectedAnnotationId: String? = null
    private var suppressChipListener = false
    private var pendingRestore: SavedState? = null

    private val density = resources.displayMetrics.density
    private val pinTargetPx = (48 * density).toInt()   // full touch target
    private val pinHalfPx = (24 * density).toInt()
    private val chipStrokePx = 1.2f * density

    private val reduced: Boolean get() = Motion.isReduced(context)

    init {
        orientation = LinearLayout.VERTICAL
        inflate(context, R.layout.view_layered_diagram, this)
        stage = findViewById(R.id.diagramStage)
        stageWrap = findViewById(R.id.diagramStageWrap)
        annotationCard = findViewById(R.id.annotationCard)
        annotationTitle = findViewById(R.id.annotationTitle)
        annotationNote = findViewById(R.id.annotationNote)
        layerChips = findViewById(R.id.layerChips)

        // Pins are positioned by fraction whenever the stage settles into
        // a new size (rotation, tablet, first layout).
        stageWrap.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> positionPins() }
    }

    /**
     * Installs a diagram. The block is hidden by the caller when the
     * topic has no curated deck; binding here makes it visible.
     */
    fun bind(diagram: LayeredDiagramData) {
        data = diagram
        activeLayers.clear()
        layerAlphas.clear()
        fadeAnimators.values.forEach(Animator::cancel)
        fadeAnimators.clear()
        chipAnimators.forEach(Animator::cancel)
        chipAnimators.clear()
        selectedAnnotationId = null
        pinViews.clear()
        stageWrap.removeAllViews()
        stageWrap.addView(
            stage,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        findViewById<TextView>(R.id.diagramTitle).text = diagram.title
        stage.contentDescription =
            context.getString(R.string.diagram_base_desc, diagram.title)

        stage.setDiagram(
            diagram.baseDrawableRes,
            diagram.layers.mapNotNull { layer -> layer.drawableRes?.let { layer.id to it } },
            diagram.aspectRatio
        )

        buildChips(diagram)
        rebuildPins()

        annotationCard.visibility = View.GONE
        visibility = View.VISIBLE

        pendingRestore?.let { applySavedState(it) }
        pendingRestore = null
    }

    // --- layer chips --------------------------------------------------------

    private fun buildChips(diagram: LayeredDiagramData) {
        layerChips.removeAllViews()
        layerChips.isSingleSelection = !diagram.allowsMultiLayer
        layerChips.isSelectionRequired = false
        for (layer in diagram.layers) {
            val chip = Chip(context).apply {
                id = View.generateViewId()
                text = layer.label
                isCheckable = true
                textSize = 12f
                tag = layer.id
                checkedIcon = null
                contentDescription = "${layer.label} — ${layer.shortDescription}"
                chipStrokeWidth = chipStrokePx
            }
            chip.paintSelection(checked = false, animate = false)
            layerChips.addView(chip)
        }
        layerChips.setOnCheckedStateChangeListener { _, checkedIds ->
            if (suppressChipListener) return@setOnCheckedStateChangeListener
            val chipById = HashMap<Int, Chip>()
            for (i in 0 until layerChips.childCount) {
                val child = layerChips.getChildAt(i) as? Chip ?: continue
                if (child.id != View.NO_ID) chipById[child.id] = child
            }
            val newActive = LinkedHashSet<String>()
            for (id in checkedIds) {
                (chipById[id]?.tag as? String)?.let { newActive.add(it) }
            }
            AppHaptics.selectionTick(layerChips)
            setActiveLayers(newActive, animate = true)
        }
    }

    /**
     * Morphs a chip's fill/stroke between its checked (layer accent) and
     * unchecked (outlined) looks — the animateColorAsState equivalent.
     */
    private fun Chip.paintSelection(checked: Boolean, animate: Boolean) {
        val layerId = tag as? String
        val layer = data?.layers?.firstOrNull { it.id == layerId } ?: return
        val accent = layer.accentColor
        val toStroke = if (checked) accent else outlineColor()
        val toBg = if (checked) (accent and 0x00FFFFFF) or 0x2E000000 else 0
        if (!animate || reduced) {
            chipStrokeColor = ColorStateList.valueOf(toStroke)
            chipBackgroundColor = ColorStateList.valueOf(toBg)
            return
        }
        val fromStroke = chipStrokeColor?.defaultColor ?: outlineColor()
        val fromBg = chipBackgroundColor?.defaultColor ?: 0
        val strokeAnim = ValueAnimator.ofObject(ArgbEvaluator(), fromStroke, toStroke).apply {
            duration = MotionTokens.DURATION_SHORT
            addUpdateListener {
                chipStrokeColor = ColorStateList.valueOf(it.animatedValue as Int)
            }
        }
        val bgAnim = ValueAnimator.ofObject(ArgbEvaluator(), fromBg, toBg).apply {
            duration = MotionTokens.DURATION_SHORT
            addUpdateListener {
                chipBackgroundColor = ColorStateList.valueOf(it.animatedValue as Int)
            }
        }
        chipAnimators.removeAll { !it.isRunning }
        chipAnimators.addAll(listOf(strokeAnim, bgAnim))
        strokeAnim.start()
        bgAnim.start()
    }

    private fun outlineColor(): Int = MaterialColors.getColor(
        this,
        com.google.android.material.R.attr.colorOutlineVariant,
        0x6679747E.toInt()
    )

    // --- layer state & fades -----------------------------------------------

    private fun setActiveLayers(newActive: Set<String>, animate: Boolean) {
        val diagram = data ?: return
        val removed = activeLayers - newActive
        val added = newActive - activeLayers
        activeLayers.clear()
        activeLayers.addAll(newActive)

        // Cross-fade each layer drawable (the AnimatedVisibility pair).
        for (layerId in removed) fadeLayer(layerId, target = 0f, animate = animate)
        for (layerId in added) fadeLayer(layerId, target = 1f, animate = animate)

        // Chip fill/border morph.
        for (i in 0 until layerChips.childCount) {
            val chip = layerChips.getChildAt(i) as? Chip ?: continue
            val id = chip.tag as? String
            chip.paintSelection(checked = id != null && id in activeLayers, animate = animate)
        }

        rebuildPins()

        // A note whose layer was switched off collapses.
        if (selectedAnnotationId != null) {
            val stillVisible = diagram.layers
                .filter { it.id in activeLayers }
                .any { layer -> layer.annotations.any { it.id == selectedAnnotationId } }
            if (!stillVisible) collapseSelection()
        }
    }

    private fun fadeLayer(layerId: String, target: Float, animate: Boolean) {
        fadeAnimators.remove(layerId)?.cancel()
        val start = layerAlphas[layerId] ?: 0f
        if (!animate || reduced) {
            layerAlphas[layerId] = target
            stage.setLayerAlpha(layerId, target)
            return
        }
        val anim = ValueAnimator.ofFloat(start, target).apply {
            duration = MotionTokens.DURATION_MEDIUM
            interpolator = MotionTokens.CONTAINER_INTERPOLATOR
            addUpdateListener { a ->
                val alpha = a.animatedValue as Float
                layerAlphas[layerId] = alpha
                stage.setLayerAlpha(layerId, alpha)
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    fadeAnimators.remove(layerId)
                }
            })
        }
        fadeAnimators[layerId] = anim
        anim.start()
    }

    // --- annotation pins ----------------------------------------------------

    private fun rebuildPins() {
        val diagram = data ?: return
        val wanted = diagram.layers
            .filter { it.id in activeLayers }
            .flatMap { layer -> layer.annotations.map { layer to it } }
        val wantedIds = wanted.map { it.second.id }.toSet()

        // Fade out pins whose layer left.
        val toRemove = pinViews.filterKeys { it !in wantedIds }
        for ((id, pin) in toRemove) {
            pinViews.remove(id)
            if (reduced) {
                stageWrap.removeView(pin)
            } else {
                pin.animate().alpha(0f).setDuration(100L).withEndAction {
                    if (pin.parent === stageWrap) stageWrap.removeView(pin)
                }
            }
        }

        // Fade in pins for newly active layers.
        for ((layer, ann) in wanted) {
            if (ann.id in pinViews) continue
            val pin = buildPin(layer, ann)
            pinViews[ann.id] = pin
            stageWrap.addView(pin, FrameLayout.LayoutParams(pinTargetPx, pinTargetPx))
            if (reduced) pin.alpha = 1f
            else pin.animate().alpha(1f).setDuration(MotionTokens.DURATION_SHORT).start()
        }
        positionPins()
    }

    /**
     * A 48dp transparent touch target carrying a 16dp visible dot plus a
     * selection ring — TalkBack reads "Annotation N: title, tap for
     * details" and its expanded/collapsed state.
     */
    private fun buildPin(layer: DiagramLayer, ann: DiagramAnnotation): FrameLayout {
        val allAnnotations = data?.layers?.flatMap { it.annotations } ?: emptyList()
        val index = allAnnotations.indexOfFirst { it.id == ann.id }.coerceAtLeast(0)

        val dot = ImageView(context).apply {
            layoutParams = FrameLayout.LayoutParams(
                (16 * density).toInt(), (16 * density).toInt(), Gravity.CENTER
            )
            background = ContextCompat
                .getDrawable(context, R.drawable.bg_diagram_pin)?.mutate()
            background?.setTint(layer.accentColor)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        val ring = ImageView(context).apply {
            layoutParams = FrameLayout.LayoutParams(
                (24 * density).toInt(), (24 * density).toInt(), Gravity.CENTER
            )
            background = ContextCompat
                .getDrawable(context, R.drawable.bg_diagram_pin_ring)?.mutate()
            background?.setTint(layer.accentColor)
            alpha = 0f
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }

        val pin = FrameLayout(context).apply {
            addView(dot)
            addView(ring)
            tag = PinVisual(dot, ring)
            isClickable = true
            isFocusable = true
            contentDescription = context.getString(
                R.string.diagram_pin_desc, index + 1, ann.title
            )
            setOnClickListener { view ->
                AppHaptics.selectionTick(view)
                toggleAnnotation(ann.id)
            }
        }

        // Gentle ripple over the whole 48dp target (foreground; API 23+).
        val typedArray = context.theme
            .obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
        val ripple = typedArray.getDrawable(0)
        typedArray.recycle()
        pin.foreground = ripple
        return pin
    }

    private fun positionPins() {
        val diagram = data ?: return
        val w = stageWrap.width
        val h = stageWrap.height
        if (w == 0 || h == 0) return
        val annotations = diagram.layers
            .flatMap { it.annotations }
            .associateBy { it.id }
        for ((id, pin) in pinViews) {
            val ann = annotations[id] ?: continue
            val lp = pin.layoutParams as? FrameLayout.LayoutParams ?: continue
            lp.leftMargin = (ann.xFraction * w - pinHalfPx).toInt()
            lp.topMargin = (ann.yFraction * h - pinHalfPx).toInt()
            pin.layoutParams = lp
        }
    }

    // --- selection & note card ----------------------------------------------

    private fun toggleAnnotation(id: String) {
        if (selectedAnnotationId == id) collapseSelection() else selectAnnotation(id)
    }

    private fun selectAnnotation(id: String) {
        val diagram = data ?: return
        val pair = diagram.layers.asSequence()
            .filter { it.id in activeLayers }
            .flatMap { layer -> layer.annotations.map { layer to it } }
            .firstOrNull { it.second.id == id } ?: return
        val (_, ann) = pair

        val previous = selectedAnnotationId
        selectedAnnotationId = id

        annotationTitle.text = ann.title
        annotationNote.text = ann.note
        runCardTransition { annotationCard.visibility = View.VISIBLE }

        paintPin(previous, selected = false)
        paintPin(id, selected = true)
    }

    private fun collapseSelection() {
        val previous = selectedAnnotationId
        selectedAnnotationId = null
        paintPin(previous, selected = false)
        runCardTransition { annotationCard.visibility = View.GONE }
    }

    /** animateContentSize-equivalent container transition. */
    private inline fun runCardTransition(crossinline change: () -> Unit) {
        val transition = AutoTransition().apply {
            duration = if (reduced) 100L else MotionTokens.DURATION_MEDIUM
        }
        TransitionManager.beginDelayedTransition(this, transition)
        change()
    }

    /** Soft 1.0 -> 1.15 dot scale + selection ring fade + a11y state. */
    private fun paintPin(annotationId: String?, selected: Boolean) {
        val pin = annotationId?.let { pinViews[it] } ?: return
        val visual = pin.tag as? PinVisual ?: return
        val duration = if (reduced) 80L else MotionTokens.DURATION_SHORT
        visual.dot.animate()
            .scaleX(if (selected) 1.15f else 1f)
            .scaleY(if (selected) 1.15f else 1f)
            .setDuration(duration)
            .start()
        visual.ring.animate()
            .alpha(if (selected) 1f else 0f)
            .setDuration(duration)
            .start()
        androidx.core.view.ViewCompat.setStateDescription(
            pin,
            context.getString(
                if (selected) R.string.diagram_pin_state_expanded
                else R.string.diagram_pin_state_collapsed
            )
        )
    }

    // --- saved state (rememberSaveable(data.id) equivalent) -----------------

    override fun onSaveInstanceState(): Parcelable {
        val superState = super.onSaveInstanceState()
            // View's default is EMPTY_STATE; the elvis only satisfies the
            // nullable platform signature of the base method.
            ?: android.view.AbsSavedState.EMPTY_STATE
        return SavedState(superState, activeLayers.joinToString(","), selectedAnnotationId ?: "")
    }

    override fun onRestoreInstanceState(state: Parcelable?) {
        if (state is SavedState) {
            super.onRestoreInstanceState(state.superState)
            if (data != null) applySavedState(state) else pendingRestore = state
        } else {
            super.onRestoreInstanceState(state)
        }
    }

    private fun applySavedState(saved: SavedState) {
        val diagram = data ?: return
        val validIds = diagram.layers.map { it.id }.toSet()
        val restored = saved.activeCsv.split(",").filter { it in validIds }
        suppressChipListener = true
        for (i in 0 until layerChips.childCount) {
            val chip = layerChips.getChildAt(i) as? Chip ?: continue
            val layerId = chip.tag as? String
            chip.isChecked = layerId != null && layerId in restored
        }
        suppressChipListener = false
        setActiveLayers(restored.toCollection(LinkedHashSet()), animate = false)
        if (saved.selectedId.isNotEmpty()) {
            val stillActive = diagram.layers
                .filter { it.id in activeLayers }
                .any { layer -> layer.annotations.any { it.id == saved.selectedId } }
            if (stillActive) selectAnnotation(saved.selectedId)
        }
    }

    private class PinVisual(val dot: ImageView, val ring: ImageView)

    private class SavedState : View.BaseSavedState {
        var activeCsv: String = ""
        var selectedId: String = ""

        constructor(superState: Parcelable, activeCsv: String, selectedId: String) :
            super(superState) {
            this.activeCsv = activeCsv
            this.selectedId = selectedId
        }

        private constructor(source: Parcel) : super(source) {
            activeCsv = source.readString() ?: ""
            selectedId = source.readString() ?: ""
        }

        override fun writeToParcel(out: Parcel, flags: Int) {
            super.writeToParcel(out, flags)
            out.writeString(activeCsv)
            out.writeString(selectedId)
        }

        companion object CREATOR : Parcelable.Creator<SavedState> {
            override fun createFromParcel(source: Parcel): SavedState = SavedState(source)
            override fun newArray(size: Int): Array<SavedState?> = arrayOfNulls(size)
        }
    }
}
