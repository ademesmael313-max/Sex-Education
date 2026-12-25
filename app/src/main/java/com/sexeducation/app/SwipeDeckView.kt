package com.sexeducation.app

import android.annotation.SuppressLint
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.view.ViewCompat

/**
 * Swipeable Myth/Fact card deck with natural gesture physics.
 *
 * While dragging, the top card tracks the finger 1:1 with a proportional
 * tilt (rotationZ ~ drag fraction), while the card underneath grows from
 * 0.96 to 1.0 — soft depth. Directional badges ("MYTH" left, "FACT"
 * right) fade in with drag progress as directional cues without obscuring
 * the statement.
 *
 * On release: below the commit threshold the card springs back with a
 * low-bounce spring (Overshoot 0.6f); past the threshold (or on a fling)
 * it accelerates cleanly off-screen and the deck advances. A [busy] flag
 * prevents double-submission while a card is settling or flinging, and
 * [undo] slides the last committed card back in.
 *
 * Reduced motion: no tilt, no fling travel — the swap degrades to a short
 * alpha crossfade.
 *
 * Accessibility: the statement is announced with its instructions, and the
 * Myth/Fact buttons in the host screen drive the same commit path, so the
 * deck is fully usable without gestures.
 */
class SwipeDeckView(
    context: android.content.Context,
    attrs: android.util.AttributeSet? = null
) : FrameLayout(context, attrs) {

    /** Remaining statements (front = first). */
    private val deck = mutableListOf<QuizSwipeItem>()

    /** The view currently on top (draggable). */
    private var topCard: View? = null

    /** The view underneath (pre-sized to 0.96 for depth). */
    private var underCard: View? = null

    /** Last committed card + which side it went to (for Undo). */
    private var lastCommitted: Pair<QuizSwipeItem, Boolean>? = null

    private var busy = false

    /** Flow lock: set after a commit until the host advances or undoes. */
    private var locked = false
    private var downX = 0f
    private var downY = 0f
    private var dragging = false
    private var velocity: VelocityTracker? = null

    /** Called when the learner commits a judgement ([isMythAnswer]). */
    var onCommitted: ((item: QuizSwipeItem, isMythAnswer: Boolean) -> Unit)? = null

    /** Called when a committed card is restored ([isMythAnswer] was its answer). */
    var onUndone: ((item: QuizSwipeItem) -> Unit)? = null

    data class QuizSwipeItem(val statement: String, val isMyth: Boolean, val why: String)

    // --- setup ------------------------------------------------------------------

    fun setItems(items: List<QuizSwipeItem>) {
        deck.clear()
        deck.addAll(items)
        lastCommitted = null
        rebuild()
    }

    private fun rebuild() {
        removeAllViews()
        topCard = null
        underCard = null
        if (deck.isEmpty()) return
        if (deck.size > 1) underCard = inflateCard(deck[1]).also { addUnder(it) }
        topCard = inflateCard(deck[0]).also { addTop(it) }
    }

    private fun inflateCard(item: QuizSwipeItem): View =
        LayoutInflater.from(context).inflate(R.layout.item_swipe_card, this, false).apply {
            findViewById<TextView>(R.id.cardStatement).text = item.statement
            findViewById<TextView>(R.id.cardStatement).contentDescription =
                context.getString(R.string.swipe_card_hint_a11y, item.statement)
        }

    private fun addTop(card: View) {
        card.translationY = 0f
        card.scaleX = 1f
        card.scaleY = 1f
        card.rotation = 0f
        card.translationX = 0f
        addView(card, 0)
        card.setOnTouchListener(touchListener)
    }

    private fun addUnder(card: View) {
        card.scaleX = NEXT_SCALE
        card.scaleY = NEXT_SCALE
        card.translationY = 12f * resources.displayMetrics.density
        card.alpha = 0.9f
        addView(card, 1)
    }

    // --- gestures ------------------------------------------------------------------

    @SuppressLint("ClickableViewAccessibility")
    private val touchListener = OnTouchListener { _, event ->
        val card = topCard ?: return@OnTouchListener false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (busy || locked) return@OnTouchListener false
                dragging = true
                downX = event.rawX
                downY = event.rawY
                card.animate().cancel()
                velocity?.recycle()
                velocity = VelocityTracker.obtain()
                velocity?.addMovement(event)
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging) return@OnTouchListener false
                velocity?.addMovement(event)
                val dx = event.rawX - downX
                applyDrag(card, dx)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!dragging) return@OnTouchListener false
                dragging = false
                velocity?.computeCurrentVelocity(1000)
                val vx = velocity?.xVelocity ?: 0f
                velocity?.recycle()
                velocity = null
                release(card, event.rawX - downX, vx)
            }
        }
        true
    }

    /** Tracks the finger 1:1 with tilt; grows the card underneath. */
    private fun applyDrag(card: View, dx: Float) {
        card.translationX = dx
        if (!Motion.isReduced(context)) {
            card.rotation = (dx / width.coerceAtLeast(1)) * TILT_DEGREES
        }
        val fraction = (dx / commitDistance()).coerceIn(-1f, 1f)
        card.findViewById<TextView>(R.id.badgeMyth)?.alpha =
            (-fraction).coerceAtLeast(0f) * 0.9f
        card.findViewById<TextView>(R.id.badgeFact)?.alpha =
            fraction.coerceAtLeast(0f) * 0.9f
        // The card underneath rises gently toward full size.
        underCard?.let { under ->
            val settle = minOf(1f, kotlin.math.abs(fraction))
            under.scaleX = NEXT_SCALE + (1f - NEXT_SCALE) * settle
            under.scaleY = under.scaleX
            under.translationY = 12f * resources.displayMetrics.density * (1f - settle)
        }
    }

    private fun release(card: View, dx: Float, vx: Float) {
        val threshold = commitDistance()
        val committed = kotlin.math.abs(dx) > threshold ||
            kotlin.math.abs(vx) > FLING_VELOCITY
        if (committed) {
            // Direction: velocity wins over displacement on a fling.
            val toRight = if (kotlin.math.abs(vx) > 400f) vx > 0f else dx >= 0f
            commit(card, toRight)
        } else {
            springBack(card)
        }
    }

    /** Low-bounce spring return to origin. */
    private fun springBack(card: View) {
        busy = true
        val interp = if (Motion.isReduced(context)) DecelerateInterpolator(1f)
        else OvershootInterpolator(LOW_BOUNCE)
        card.animate()
            .translationX(0f)
            .rotation(0f)
            .setDuration(320)
            .setInterpolator(interp)
            .withEndAction { busy = false }
            .start()
        card.findViewById<TextView>(R.id.badgeMyth)?.animate()?.alpha(0f)?.setDuration(160)?.start()
        card.findViewById<TextView>(R.id.badgeFact)?.animate()?.alpha(0f)?.setDuration(160)?.start()
        underCard?.let { under ->
            under.animate()
                .scaleX(NEXT_SCALE).scaleY(NEXT_SCALE)
                .translationY(12f * resources.displayMetrics.density)
                .setDuration(320)
                .setInterpolator(interp)
                .start()
        }
    }

    /**
     * Commits the top card toward [toRight] (right = "Fact", left = "Myth").
     * Also the accessible path used by the Myth/Fact buttons.
     */
    fun commitTop(toRight: Boolean) {
        topCard?.let { if (!busy && !locked) commit(it, toRight) }
    }

    /** Unlocks the deck (host advanced to the next question). */
    fun unlock() {
        locked = false
    }

    private fun commit(card: View, toRight: Boolean) {
        if (busy || locked || deck.isEmpty()) return
        busy = true
        locked = true
        val item = deck.removeAt(0)
        val answeredMyth = !toRight
        card.setOnTouchListener(null)
        ViewCompat.setHasTransientState(card, true)

        val offX = if (toRight) width * 1.3f else -width * 1.3f
        val endAction = Runnable {
            ViewCompat.setHasTransientState(card, false)
            removeView(card)
            lastCommitted = item to answeredMyth
            advance()
            busy = false
            onCommitted?.invoke(item, answeredMyth)
        }
        if (Motion.isReduced(context)) {
            // Calm fallback: short alpha exit, no travel.
            card.animate().alpha(0f).setDuration(180)
                .withEndAction(endAction).start()
        } else {
            card.animate()
                .translationX(offX)
                .rotation((if (toRight) 1f else -1f) * TILT_DEGREES * 2f)
                .alpha(0f)
                .setDuration(260)
                .setInterpolator(AccelerateInterpolator(1.2f))
                .withEndAction(endAction)
                .start()
        }
    }

    /** Promotes the next card; rebuilds the stack quietly. */
    private fun advance() {
        if (deck.isEmpty()) {
            topCard = null
            underCard = null
            removeAllViews()
            return
        }
        rebuild()
    }

    /**
     * Restores the last committed card with a reverse slide-in and
     * re-inserts it at the front of the deck.
     */
    fun undo() {
        if (busy) return
        val (item, answeredMyth) = lastCommitted ?: return
        locked = false
        lastCommitted = null
        deck.add(0, item)
        rebuild()
        val card = topCard ?: return
        busy = true
        val fromX = (if (answeredMyth) -1f else 1f) * width * 1.3f
        if (Motion.isReduced(context)) {
            card.alpha = 0f
            card.animate().alpha(1f).setDuration(180)
                .withEndAction { busy = false }.start()
        } else {
            card.translationX = fromX
            card.alpha = 0f
            card.animate()
                .translationX(0f)
                .alpha(1f)
                .rotation(0f)
                .setDuration(300)
                .setInterpolator(DecelerateInterpolator(1.2f))
                .withEndAction { busy = false }
                .start()
        }
        onUndone?.invoke(item)
    }

    /** True while a card is settling/flinging (submission guard). */
    fun isBusy(): Boolean = busy

    private fun commitDistance(): Float = width * 0.35f

    companion object {
        private const val TILT_DEGREES = 10f
        private const val FLING_VELOCITY = 2200f
        private const val NEXT_SCALE = 0.96f
        private const val LOW_BOUNCE = 0.6f
    }
}
