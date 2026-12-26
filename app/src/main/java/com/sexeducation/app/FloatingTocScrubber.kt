package com.sexeducation.app

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.transition.AutoTransition
import android.transition.TransitionManager
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.ViewCompat
import com.google.android.material.color.MaterialColors

/**
 * Floating table-of-contents scrubber — the View-system sibling of the
 * Compose spec: a sleek corner pill that expands into a chapter jump-list,
 * tracks the visible section while scrolling, and glides to a tapped
 * heading.
 *
 *  - Collapsed pill: 28dp-radius tonal surface with a 1dp hairline
 *    (outlineVariant at 40%), a tiny progress ring, "2 / 6 · Consent" and
 *    a chevron. Single line, ellipsized for large font scales.
 *  - Expanded card: the pill morphs (AutoTransition ChangeBounds — the
 *    animateContentSize/ContainerBounds sibling) into a 300dp card with
 *    48dp-min rows; the active row is tinted + bold + leading bar (colors
 *    animate via ArgbEvaluator). A soft tappable scrim behind collapses
 *    on outside taps; the host intercepts Back while expanded.
 *  - Telemetry: the scroll position is read through the ScrollView's
 *    ViewTreeObserver (many listeners allowed; the hero header keeps its
 *    own), and the active index is matched against anchors with the
 *    top-quarter threshold. No per-frame allocation.
 *  - Jump: smooth scroll with the heading landing below the pinned top
 *    bar (inset provider); reduced motion snaps instantly.
 *  - Player clearance: [setPlayerClearancePx] nudges the pill smoothly
 *    above the audio mini-player whenever it is showing.
 */
class FloatingTocScrubber @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    private val pill: LinearLayout
    private val pillText: TextView
    private val ring: TocRingView
    private val card: LinearLayout
    private val rows: LinearLayout
    private val scrim: View

    private var scrollView: ScrollView? = null
    private var body: TextView? = null
    private var sections: List<ArticleSection> = emptyList()
    private var anchors: IntArray = IntArray(0)
    private var topInsetPx: () -> Int = { 0 }
    private var activeIndex = 0

    /** Current visible section (for reading-progress telemetry). */
    fun activeSectionIndex(): Int = activeIndex
    private var expanded = false
    private var playerClearancePx = 0
    private var baseBottomMarginPx = 0
    private var pillBottomPx = 0

    private val density = resources.displayMetrics.density
    private val reduced: Boolean get() = Motion.isReduced(context)

    /** Notifies the host when the expanded state changes (Back gating). */
    var onExpandedChanged: ((Boolean) -> Unit)? = null

    init {
        inflate(context, R.layout.view_toc_scrubber, this)
        scrim = findViewById(R.id.tocScrim)
        pill = findViewById(R.id.tocPill)
        pillText = findViewById(R.id.tocPillText)
        ring = findViewById(R.id.tocRing)
        card = findViewById(R.id.tocCard)
        rows = findViewById(R.id.tocRows)

        pill.background = GradientDrawable().apply {
            cornerRadius = 28 * density
            setColor(surfaceColor())
            setStroke(
                (1 * density).toInt(),
                (outlineVariant() and 0x00FFFFFF) or 0x66000000
            )
        }
        card.background = GradientDrawable().apply {
            cornerRadius = 20 * density
            setColor(surfaceColor())
            setStroke(
                (1 * density).toInt(),
                (outlineVariant() and 0x00FFFFFF) or 0x66000000
            )
        }

        pill.setOnClickListener { if (!expanded) expand() else collapse() }
        scrim.setOnClickListener { collapse() }
    }

    /**
     * Attaches to an article. [topInset] supplies the px the pinned bar
     * occupies, so jumps land below it. Recomputes anchors once the body
     * is laid out. Short articles (< 2 sections) keep this hidden.
     */
    fun attach(
        scroll: ScrollView,
        bodyView: TextView,
        articleSections: List<ArticleSection>,
        topInset: () -> Int
    ) {
        scrollView = scroll
        body = bodyView
        topInsetPx = topInset
        sections = articleSections

        if (articleSections.size < 2) {
            visibility = View.GONE
            return
        }
        visibility = View.VISIBLE
        buildRows()
        bodyView.post { resolveAnchors() }
        pillText.contentDescription = pillDescription()
    }

    /** Bottom margin from the host's inset callback (gesture bar). */
    fun setInsetBottom(px: Int) {
        baseBottomMarginPx = px
        applyPillBottom(animate = false)
    }

    /** Nudges the pill above the audio mini-player while it shows. */
    fun setPlayerClearancePx(px: Int) {
        if (px == playerClearancePx) return
        playerClearancePx = px
        applyPillBottom(animate = true)
    }

    private fun applyPillBottom(animate: Boolean) {
        pillBottomPx = baseBottomMarginPx + playerClearancePx
        for (target in listOf(pill, card)) {
            val lp = target.layoutParams as? FrameLayout.LayoutParams ?: continue
            lp.bottomMargin = pillBottomPx + (16 * density).toInt()
            target.layoutParams = lp
        }
        if (animate && !reduced) {
            // A calm nudge, not a jump.
            val dy = (12 * density)
            pill.translationY = dy
            pill.animate().translationY(0f).setDuration(180L).start()
        }
    }

    /** Anchors: paragraph char offsets -> y positions in scroll space. */
    private fun resolveAnchors() {
        val bodyView = body ?: return
        val scroll = scrollView ?: return
        val layout = bodyView.layout ?: run {
            bodyView.post { resolveAnchors() }
            return
        }
        var bodyTop = bodyView.top
        var parent: ViewGroup? = bodyView.parent as? ViewGroup
        while (parent != null && parent !== scroll) {
            bodyTop += parent.top
            parent = parent.parent as? ViewGroup
        }
        anchors = IntArray(sections.size) { i ->
            val line = layout.getLineForOffset(
                sections[i].charOffset.coerceAtMost(layout.text.length)
            )
            bodyTop + layout.getLineTop(line)
        }
        onScrollChanged()
    }

    /** Scroll telemetry: active index + reading progress (cheap). */
    private fun onScrollChanged() {
        val scroll = scrollView ?: return
        if (sections.isEmpty() || anchors.isEmpty()) return
        val threshold = scroll.height / 4
        var index = 0
        for (i in anchors.indices) {
            if (anchors[i] <= scroll.scrollY + threshold) index = i else break
        }
        if (index != activeIndex) {
            activeIndex = index
            paintPillText()
            if (expanded) paintActiveRow(animate = true)
        }
        val content = scroll.getChildAt(0)
        val scrollable = (content.height - scroll.height).coerceAtLeast(1)
        ring.setProgress(scroll.scrollY.toFloat() / scrollable)
    }

    // --- expanded card ------------------------------------------------------

    private fun buildRows() {
        rows.removeAllViews()
        for ((index, section) in sections.withIndex()) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = (48 * density).toInt()
                setPadding((16 * density).toInt(), (6 * density).toInt(),
                    (16 * density).toInt(), (6 * density).toInt())
                isClickable = true
                isFocusable = true
                contentDescription = section.title
                tag = index
                setOnClickListener { tapped ->
                    AppHaptics.selectionTick(tapped)
                    val i = (tapped.tag as Int)
                    collapse()
                    jumpTo(i)
                }
            }
            val bar = View(context).apply {
                layoutParams = LinearLayout.LayoutParams(
                    (4 * density).toInt(), (20 * density).toInt()
                ).apply { marginEnd = (10 * density).toInt() }
                background = GradientDrawable().apply {
                    cornerRadius = 2 * density
                    setColor(primary())
                }
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            val label = TextView(context).apply {
                layoutParams = LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                )
                text = section.title
                textSize = 14f
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
                setTextColor(onSurface())
                tag = "label"
            }
            row.addView(bar)
            row.addView(label)
            rows.addView(row)
        }
        paintActiveRow(animate = false)
    }

    /** Tint + typography + state for the active row (animated color). */
    private fun paintActiveRow(animate: Boolean) {
        for (i in 0 until rows.childCount) {
            val row = rows.getChildAt(i) as? LinearLayout ?: continue
            val label = row.findViewWithTag<TextView>("label") ?: continue
            val isOn = i == activeIndex
            label.setTypeface(null, if (isOn) Typeface.BOLD else Typeface.NORMAL)
            label.alpha = if (isOn) 1f else 0.85f
            ViewCompat.setStateDescription(
                label, context.getString(R.string.toc_current_section)
            )
            ViewCompat.setStateDescription(
                row,
                if (isOn) context.getString(R.string.toc_current_section) else null
            )
            val to = if (isOn) (primary() and 0x00FFFFFF) or 0x1F000000 else 0
            if (!animate || reduced) {
                row.setBackgroundColor(to)
            } else {
                val from = 0
                val anim = ValueAnimator.ofObject(ArgbEvaluator(), from, to).apply {
                    duration = MotionTokens.DURATION_SHORT
                    addUpdateListener {
                        row.setBackgroundColor(it.animatedValue as Int)
                    }
                }
                anim.start()
            }
        }
        // Ensure the active row is visible when the list scrolls.
        if (rows.childCount > activeIndex) {
            rows.getChildAt(activeIndex)?.requestRectangleOnScreen(
                android.graphics.Rect(0, 0, 0, (48 * density).toInt()), false
            )
        }
    }

    private fun paintPillText() {
        if (sections.isEmpty()) return
        val title = sections[activeIndex].title
        pillText.text = context.getString(
            R.string.toc_pill_label, activeIndex + 1, sections.size, title
        )
        pillText.contentDescription = pillDescription()
    }

    private fun pillDescription(): String = context.getString(
        R.string.toc_pill_desc, activeIndex + 1, sections.size,
        sections.getOrNull(activeIndex)?.title ?: ""
    )

    // --- expand / collapse ----------------------------------------------------

    private fun expand() {
        if (expanded) return
        expanded = true
        onExpandedChanged?.invoke(true)
        AppHaptics.selectionTick(pill)
        val transition = AutoTransition().apply {
            duration = if (reduced) 120L else MotionTokens.DURATION_MEDIUM
        }
        TransitionManager.beginDelayedTransition(this, transition)
        pill.visibility = View.GONE
        scrim.visibility = View.VISIBLE
        card.visibility = View.VISIBLE
        if (reduced) scrim.alpha = 1f
        else {
            scrim.alpha = 0f
            scrim.animate().alpha(1f).setDuration(180L).start()
        }
        paintActiveRow(animate = false)
    }

    fun collapse() {
        if (!expanded) return
        expanded = false
        onExpandedChanged?.invoke(false)
        val transition = AutoTransition().apply {
            duration = if (reduced) 120L else MotionTokens.DURATION_MEDIUM
        }
        TransitionManager.beginDelayedTransition(this, transition)
        card.visibility = View.GONE
        scrim.visibility = View.GONE
        pill.visibility = View.VISIBLE
    }

    private fun jumpTo(index: Int) {
        val scroll = scrollView ?: return
        if (index !in anchors.indices) return
        val target = (anchors[index] - topInsetPx() - (8 * density).toInt())
            .coerceAtLeast(0)
        if (reduced) {
            scroll.scrollTo(0, target)
        } else {
            scroll.smoothScrollTo(0, target)
        }
        activeIndex = index
        paintPillText()
    }

    // --- lifecycle --------------------------------------------------------------

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // All views in the window share one ViewTreeObserver once attached;
        // the ScrollView's scroll dispatches here (many listeners allowed,
        // so the hero header keeps its own).
        viewTreeObserver.addOnScrollChangedListener(scrollListener)
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnScrollChangedListener(scrollListener)
        super.onDetachedFromWindow()
    }

    private val scrollListener =
        android.view.ViewTreeObserver.OnScrollChangedListener { onScrollChanged() }

    // --- theme helpers -----------------------------------------------------------

    private fun surfaceColor(): Int = MaterialColors.getColor(
        this, com.google.android.material.R.attr.colorSurface, 0xFFFCF8F8.toInt()
    )

    private fun primary(): Int = MaterialColors.getColor(
        this, com.google.android.material.R.attr.colorPrimary, 0xFF52707A.toInt()
    )

    private fun outlineVariant(): Int = MaterialColors.getColor(
        this, com.google.android.material.R.attr.colorOutlineVariant, 0xFF79747E.toInt()
    )

    private fun onSurface(): Int = MaterialColors.getColor(
        this, com.google.android.material.R.attr.colorOnSurface, 0xFF1C1B1F.toInt()
    )
}
