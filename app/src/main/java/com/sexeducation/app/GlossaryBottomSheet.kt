package com.sexeducation.app

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.transition.platform.MaterialContainerTransform

/**
 * Organic morphing modal sheet for contextual learning — glossary terms,
 * medical notes and "Myth vs. Fact" reveals — shown over the reading
 * surface so the learner peeks at a clarification without ever losing
 * their reading position.
 *
 * Anatomy (the View-system equivalent of the spec'd Compose sheet):
 *  - Rises like a calm card: 28dp rounded top corners, 36x4dp drag handle
 *    (TalkBack-labelled), 0.36-alpha scrim, soft hairline for dark mode.
 *  - Organic morphing: every content change (term switch, note expand,
 *    myth -> fact reveal) goes through [morph] — a 240ms ChangeBounds +
 *    Fade on the sheet content — so height changes breathe naturally
 *    (the animateContentSize(0.85f, 340f) equivalent, minus bounce).
 *  - Semantic accent colors animate: amber for Myth, calm teal for Fact
 *    and Glossary, tweened over 260ms via ArgbEvaluator
 *    (animateColorAsState(tween(260)) equivalent).
 *  - Gesture physics come from the platform sheet: drag-down dismisses,
 *    finger tracking, half/full detents; text scrolls first (NestedScrollView
 *    participates in nested scrolling, so only dragging at the top moves
 *    the sheet).
 *  - Reduced motion: morphs and color tweens collapse to instant swaps.
 *  - Accessibility: 48dp close target, contentDescription everywhere,
 *    focus restored to the triggering chip after dismissal.
 *
 * Deliberately NOT a [MaterialContainerTransform] surface: this sheet is
 * a sibling of the card -> detail morph (tier 1) and shares no
 * transition keys with it, so the tiers can never clash.
 */
class GlossaryBottomSheet(context: Context) {

    private val appContext: Context = context
    private var dialog: BottomSheetDialog? = null

    private var content: SheetContent = SheetContent.Hidden
    private var anchor: View? = null
    private var factRevealed = false
    private var noteExpanded = false
    private var badgeAnimator: ValueAnimator? = null

    // --- public API -----------------------------------------------------------

    /**
     * Shows [next]. If the sheet is already showing, the content switches
     * in place with an organic morph instead of reopening. [anchor] is the
     * view that triggered the sheet; focus returns to it after dismissal.
     */
    fun show(next: SheetContent, anchor: View?) {
        if (next is SheetContent.Hidden) {
            hide()
            return
        }
        if (next == content && dialog?.isShowing == true) return
        this.anchor = anchor ?: this.anchor
        content = next
        factRevealed = false
        noteExpanded = false

        val sheet = dialog ?: createDialog().also { dialog = it }
        if (sheet.isShowing) {
            render(morph = true)
        } else {
            render(morph = false)
            sheet.show()
            // Softly tinted backdrop, in theme both modes: the scrim fades
            // with the platform sheet expand, so no black flash.
            sheet.window?.setDimAmount(SCRIM_ALPHA)
        }
    }

    fun hide() {
        dialog?.dismiss()
    }

    fun isShowing(): Boolean = dialog?.isShowing == true

    // --- sheet setup -----------------------------------------------------------

    private fun createDialog(): BottomSheetDialog =
        BottomSheetDialog(appContext).apply {
            setContentView(R.layout.sheet_glossary)
            dismissWithAnimation = true
            // Half-height detent supported (skipPartiallyExpanded = false);
            // dragging down past it dismisses; drag tracks the finger 1:1.
            behavior.skipCollapsed = false
            behavior.isHideable = true
            setOnDismissListener { onDismissed() }
            applyWindowInsets()

            findViewById<ImageButton>(R.id.sheetClose)?.also { Springy.on(it, pressScale = 0.85f) }
                ?.setOnClickListener { hide() }

            findViewById<MaterialButton>(R.id.sheetReadMore)?.setOnClickListener {
                noteExpanded = !noteExpanded
                render(morph = true)
            }
            findViewById<MaterialButton>(R.id.sheetToggle)?.setOnClickListener {
                factRevealed = !factRevealed
                render(morph = true)
            }
            findViewById<MaterialButton>(R.id.sheetAnother)?.setOnClickListener {
                val index = Glossary.myths.indexOfFirst { it.id == (content as? SheetContent.MythFact)?.mythId }
                if (index >= 0) {
                    val next = Glossary.myths[(index + 1) % Glossary.myths.size]
                    content = SheetContent.MythFact(next.id)
                    factRevealed = false
                    render(morph = true)
                }
            }
        }

    /** Edge-to-edge: keep sheet content clear of the gesture bar. */
    private fun BottomSheetDialog.applyWindowInsets() {
        val root = findViewById<View>(R.id.sheetRoot) ?: return
        val base = root.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, base + nav)
            WindowInsetsCompat.CONSUMED
        }
    }

    private fun onDismissed() {
        content = SheetContent.Hidden
        badgeAnimator?.cancel()
        // Restore focus to the originating term chip for TalkBack / keyboard.
        anchor?.let { a -> a.post { a.requestFocus() } }
    }

    // --- rendering --------------------------------------------------------------

    private fun render(morph: Boolean) {
        val sheet = dialog ?: return
        if (morph) beginMorph(sheet)
        when (val c = content) {
            is SheetContent.GlossaryTerm -> renderTerm(sheet, Glossary.termById(c.termId))
            is SheetContent.MythFact -> renderMyth(sheet, Glossary.mythById(c.mythId))
            SheetContent.Hidden -> Unit
        }
    }

    private fun renderTerm(sheet: BottomSheetDialog, term: Glossary.Term?) {
        if (term == null) return
        sheet.findViewById<TextView>(R.id.sheetTitle)?.text = term.title
        sheet.findViewById<TextView>(R.id.sheetTitle)?.let { ViewCompat.setAccessibilityHeading(it, true) }
        animateBadge(toFact = true)

        sheet.findViewById<TextView>(R.id.sheetBody)?.text = term.short

        val hasNote = term.note != null
        val noteLabel = sheet.findViewById<TextView>(R.id.sheetNoteLabel)
        val noteText = sheet.findViewById<TextView>(R.id.sheetNoteText)
        val readMore = sheet.findViewById<MaterialButton>(R.id.sheetReadMore)
        if (hasNote) {
            noteLabel?.visibility = if (noteExpanded) View.VISIBLE else View.GONE
            noteText?.visibility = if (noteExpanded) View.VISIBLE else View.GONE
            noteText?.text = term.note
            readMore?.visibility = View.VISIBLE
            readMore?.setText(if (noteExpanded) R.string.show_less else R.string.read_more)
        } else {
            noteLabel?.visibility = View.GONE
            noteText?.visibility = View.GONE
            readMore?.visibility = View.GONE
        }

        sheet.findViewById<MaterialButton>(R.id.sheetToggle)?.visibility = View.GONE
        sheet.findViewById<MaterialButton>(R.id.sheetAnother)?.visibility = View.GONE

        val relatedLabel = sheet.findViewById<TextView>(R.id.sheetRelatedLabel)
        val relatedChips = sheet.findViewById<LinearLayout>(R.id.sheetRelatedChips)
        val related = term.related.mapNotNull { Glossary.termById(it) }
        relatedChips?.removeAllViews()
        if (related.isEmpty()) {
            relatedLabel?.visibility = View.GONE
            relatedChips?.visibility = View.GONE
        } else {
            relatedLabel?.visibility = View.VISIBLE
            relatedChips?.visibility = View.VISIBLE
            for (other in related) {
                val chip = Chip(appContext).apply {
                    text = other.title
                    isCheckable = false
                    chipStrokeWidth = 0f
                    textSize = 12f
                    setOnClickListener { show(SheetContent.GlossaryTerm(other.id), this) }
                }
                relatedChips?.addView(chip)
            }
        }
    }

    private fun renderMyth(sheet: BottomSheetDialog, entry: Glossary.MythFactEntry?) {
        if (entry == null) return
        sheet.findViewById<TextView>(R.id.sheetTitle)?.setText(R.string.myth_chip)
        sheet.findViewById<TextView>(R.id.sheetTitle)?.let { ViewCompat.setAccessibilityHeading(it, true) }
        animateBadge(toFact = factRevealed)

        sheet.findViewById<TextView>(R.id.sheetBody)?.text = if (factRevealed) entry.fact else entry.myth

        sheet.findViewById<TextView>(R.id.sheetNoteLabel)?.visibility = View.GONE
        sheet.findViewById<TextView>(R.id.sheetNoteText)?.visibility = View.GONE
        sheet.findViewById<MaterialButton>(R.id.sheetReadMore)?.visibility = View.GONE
        sheet.findViewById<TextView>(R.id.sheetRelatedLabel)?.visibility = View.GONE
        sheet.findViewById<LinearLayout>(R.id.sheetRelatedChips)?.visibility = View.GONE

        val toggle = sheet.findViewById<MaterialButton>(R.id.sheetToggle)
        toggle?.visibility = View.VISIBLE
        toggle?.setText(if (factRevealed) R.string.show_myth else R.string.reveal_fact)
        sheet.findViewById<MaterialButton>(R.id.sheetAnother)?.visibility =
            if (Glossary.myths.size > 1) View.VISIBLE else View.GONE

        // The myth reads as a quoted claim, slightly recessed; the fact
        // reads as the confident explanation.
        sheet.findViewById<TextView>(R.id.sheetBody)?.alpha = if (factRevealed) 1f else 0.92f
    }

    // --- motion -----------------------------------------------------------------

    /**
     * Organic morph: schedule a 240ms ChangeBounds + Fade pass over the
     * sheet content, then the caller mutates the layout — height changes
     * breathe, text crossfades instead of jumping or clipping. Skipped
     * entirely under reduced motion.
     */
    private fun beginMorph(sheet: BottomSheetDialog) {
        if (Motion.isReduced(appContext)) return
        val root = sheet.findViewById<LinearLayout>(R.id.sheetContent) ?: return
        val transition = android.transition.AutoTransition().apply {
            duration = MotionTokens.durationOr(appContext, MotionTokens.DURATION_MEDIUM)
            interpolator = DecelerateInterpolator(1.2f)
        }
        android.transition.TransitionManager.beginDelayedTransition(root, transition)
    }

    /**
     * Animates the badge accent between Myth (muted amber) and Fact/Glossary
     * (calm teal) — 260ms tween of text + container color, the
     * animateColorAsState equivalent. Instant under reduced motion.
     */
    private fun animateBadge(toFact: Boolean) {
        val badge = dialog?.findViewById<TextView>(R.id.sheetBadge) ?: return
        val onColor = appContext.getColor(if (toFact) R.color.glossary_fact_on else R.color.glossary_myth_on)
        val bgColor = appContext.getColor(
            if (toFact) R.color.glossary_fact_container else R.color.glossary_myth_container
        )
        badge.text = when (content) {
            is SheetContent.GlossaryTerm -> appContext.getString(R.string.glossary_badge)
            is SheetContent.MythFact -> appContext.getString(
                if (toFact) R.string.fact_badge else R.string.myth_badge
            )
            SheetContent.Hidden -> ""
        }

        badgeAnimator?.cancel()
        if (Motion.isReduced(appContext)) {
            badge.setTextColor(onColor)
            badge.backgroundTintList = ColorStateList.valueOf(bgColor)
            return
        }
        val startOn = badge.currentTextColor
        val startBg = badge.backgroundTintList?.defaultColor ?: bgColor
        val argb = android.animation.ArgbEvaluator()
        val anim = ValueAnimator.ofFloat(0f, 1f)
        anim.duration = MotionTokens.durationOr(appContext, MotionTokens.DURATION_MEDIUM)
        anim.interpolator = DecelerateInterpolator(1f)
        anim.addUpdateListener { a ->
            val f = a.animatedValue as Float
            badge.setTextColor(argb.evaluate(f, startOn, onColor) as Int)
            badge.backgroundTintList =
                ColorStateList.valueOf(argb.evaluate(f, startBg, bgColor) as Int)
        }
        badgeAnimator = anim
        anim.start()
    }

    companion object {
        /** Softly tinted backdrop scrim alpha. */
        const val SCRIM_ALPHA = 0.36f
    }
}
