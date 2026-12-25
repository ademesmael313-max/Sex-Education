package com.sexeducation.app

import android.animation.ObjectAnimator
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Bundle
import android.text.ClipboardManager
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import kotlin.math.abs
import kotlin.math.cos

/**
 * "Ask Yourself" reflection deck: private practice for real-life phrasing
 * around consent, boundaries and communication.
 *
 * Each card is a physical-feeling index card that flips on its Y axis:
 * a single 0..180 rotation with the content swap at the 90-degree
 * midpoint, the back counter-rotated so text is never mirrored, a camera
 * distance sized to the card (no harsh perspective on tablets), and a
 * subtle dim near the edge-on midpoint so the card reads like a real
 * object turning in space. Calm 480ms FastOutSlowIn — never spinny.
 * Reduced motion swaps the flip for a short crossfade.
 *
 * The deck is a swipeable pager with animated dots and Previous/Next
 * buttons (48dp); flip state per card survives rotation; "Copy phrase"
 * saves the phrasing privately to the clipboard; "Mark as practiced"
 * persists. TalkBack announces the side and the flip action.
 */
class ReflectionActivity : AppCompatActivity() {

    private lateinit var pager: ViewPager2
    private lateinit var dots: LinearLayout
    private lateinit var prevButton: MaterialButton
    private lateinit var nextButton: MaterialButton
    private lateinit var adapter: ReflectionCardAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_reflection)

        findViewById<com.google.android.material.appbar.MaterialToolbar>(R.id.reflectionToolbar)
            .setNavigationOnClickListener { finish() }

        pager = findViewById(R.id.reflectionPager)
        dots = findViewById(R.id.reflectionDots)
        prevButton = findViewById(R.id.prevButton)
        nextButton = findViewById(R.id.nextButton)

        // Flip state per position, restored across rotation.
        val flips = savedInstanceState?.getBooleanArray("flips")?.toBooleanArray()
            ?: BooleanArray(ReflectionDeck.cards.size)
        adapter = ReflectionCardAdapter(
            flippedStates = flips,
            onCopy = { card -> copyPhrase(card) },
            onPracticedChanged = { } // persisted by the store; state re-read on rebind
        )
        pager.adapter = adapter

        buildDots()
        pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                updateDots(position)
                prevButton.isEnabled = position > 0
                nextButton.isEnabled = position < ReflectionDeck.cards.size - 1
            }
        })

        prevButton.setOnClickListener {
            AppHaptics.selectionTick(it)
            if (pager.currentItem > 0) pager.setCurrentItem(pager.currentItem - 1, true)
        }
        nextButton.setOnClickListener {
            AppHaptics.selectionTick(it)
            if (pager.currentItem < ReflectionDeck.cards.size - 1) {
                pager.setCurrentItem(pager.currentItem + 1, true)
            }
        }
        for (b in listOf(prevButton, nextButton)) Springy.on(b)

        savedInstanceState?.getInt("page", 0)?.let { pager.setCurrentItem(it, false) }
        updateDots(pager.currentItem)
        prevButton.isEnabled = pager.currentItem > 0
        nextButton.isEnabled = pager.currentItem < ReflectionDeck.cards.size - 1
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("page", pager.currentItem)
        outState.putBooleanArray("flips", adapter.flippedStates)
    }

    private fun copyPhrase(card: ReflectionCard) {
        try {
            val clipboard = getSystemService(ClipboardManager::class.java)
            clipboard?.text = card.samplePhrasing
            AnimatedToast.show(this, R.string.phrase_copied)
        } catch (e: Exception) {
            AnimatedToast.show(this, R.string.share_failed)
        }
    }

    // --- deck dots -----------------------------------------------------------

    private fun buildDots() {
        dots.removeAllViews()
        val density = resources.displayMetrics.density
        for (i in ReflectionDeck.cards.indices) {
            val dot = View(this)
            val lp = LinearLayout.LayoutParams((8 * density).toInt(), (8 * density).toInt())
            lp.marginStart = (4 * density).toInt()
            lp.marginEnd = (4 * density).toInt()
            dot.layoutParams = lp
            dot.background = ContextCompat.getDrawable(this, R.drawable.bg_reflection_dot)
            dot.backgroundTintList = ColorStateList.valueOf(
                ContextCompat.getColor(this, R.color.md_outline_variant)
            )
            dot.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            dots.addView(dot)
        }
    }

    /** Active dot: widens into a soft pill + takes the topic color. */
    private fun updateDots(position: Int) {
        for (i in 0 until dots.childCount) {
            val dot = dots.getChildAt(i)
            val active = i == position
            dot.animate().cancel()
            dot.animate()
                .scaleX(if (active) 2.0f else 1f)
                .scaleY(1f)
                .setDuration(MotionTokens.DURATION_SHORT)
                .setInterpolator(
                    android.view.animation.AnimationUtils.loadInterpolator(
                        this, R.interpolator.fast_out_slow_in
                    )
                )
                .start()
            dot.backgroundTintList = ColorStateList.valueOf(
                ContextCompat.getColor(
                    this,
                    if (active) R.color.md_primary else R.color.md_outline_variant
                )
            )
        }
    }

    override fun finish() {
        super.finish()
        ZDepthTransitions.popAfterFinish(this)
    }
}

/**
 * Reflection cards in a ViewPager2: one index card per page, flippable via
 * a Y-axis rotation with the content swap at the midpoint.
 */
class ReflectionCardAdapter(
    val flippedStates: BooleanArray,
    private val onCopy: (ReflectionCard) -> Unit,
    private val onPracticedChanged: (ReflectionCard) -> Unit
) : RecyclerView.Adapter<ReflectionCardAdapter.Holder>() {

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val card: MaterialCardView = view.findViewById(R.id.reflectionCard)
        val flipContainer: View = view.findViewById(R.id.flipContainer)
        val front: View = view.findViewById(R.id.cardFront)
        val back: View = view.findViewById(R.id.cardBack)
        val badge: TextView = view.findViewById(R.id.categoryBadge)
        val scenario: TextView = view.findViewById(R.id.scenarioText)
        val phrasing: TextView = view.findViewById(R.id.phrasingText)
        val why: TextView = view.findViewById(R.id.whyText)
        val journal: TextView = view.findViewById(R.id.journalCue)
        val copyButton: ImageButton = view.findViewById(R.id.copyPhraseButton)
        val practicedButton: MaterialButton = view.findViewById(R.id.practicedButton)

        var busy = false
        var current: ReflectionCard? = null
        var flipped: Boolean = false
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(LayoutInflater.from(parent.context).inflate(R.layout.item_reflection_card, parent, false))

    override fun getItemCount(): Int = ReflectionDeck.cards.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val context = holder.itemView.context
        val card = ReflectionDeck.cards[position]
        holder.current = card
        holder.busy = false

        // Editorial topic tint for the whole card + badge.
        val tint = TopicTints.tintOf(ReflectionDeck.tintTopicFor(card.category))
        holder.card.setCardBackgroundColor(TopicTints.cardTint(context, ReflectionDeck.tintTopicFor(card.category)))
        holder.badge.backgroundTintList = ColorStateList.valueOf(
            TopicTints.blend(
                ContextCompat.getColor(context, R.color.card_color), tint, 0.16f
            )
        )
        holder.badge.setTextColor(
            TopicTints.blend(
                ContextCompat.getColor(context, R.color.md_on_surface), tint, 0.45f
            )
        )
        holder.badge.text = card.category

        holder.scenario.text = card.scenarioPrompt
        holder.phrasing.text = card.samplePhrasing
        holder.why.text = card.whyItWorks
        if (card.optionalJournalCue == null) {
            holder.journal.visibility = View.GONE
        } else {
            holder.journal.visibility = View.VISIBLE
            holder.journal.text = card.optionalJournalCue
            holder.journal.setTypeface(null, Typeface.ITALIC)
        }

        // Restore the side without animation.
        holder.flipped = flippedStates[position]
        applySideInstant(holder, holder.flipped)

        holder.flipContainer.setOnClickListener { flip(holder) }
        holder.copyButton.also { Springy.on(it, pressScale = 0.85f) }
            .setOnClickListener { onCopy(card) }
        paintPracticed(holder, ReflectionStore.isPracticed(context, card.id))
        holder.practicedButton.also { Springy.on(it) }
            .setOnClickListener {
                val nowPracticed = ReflectionStore.toggle(context, card.id)
                AppHaptics.confirmSoft(it)
                paintPracticed(holder, nowPracticed)
                onPracticedChanged(card)
            }

        // Generous perspective: camera distance sized to the card so it
        // never distorts harshly on larger screens or tablets.
        holder.flipContainer.post {
            if (holder.flipContainer.height > 0) {
                holder.flipContainer.cameraDistance = holder.flipContainer.height * 1.5f
            }
        }
    }

    private fun paintPracticed(holder: Holder, practiced: Boolean) {
        if (practiced) {
            holder.practicedButton.setText(R.string.practiced_done)
            holder.practicedButton.setIconResource(R.drawable.ic_check)
        } else {
            holder.practicedButton.setText(R.string.mark_practiced)
            holder.practicedButton.icon = null
        }
        holder.practicedButton.alpha = if (practiced) 1f else 0.75f
    }

    /** Sets the visible side immediately (no animation). */
    private fun applySideInstant(holder: Holder, flipped: Boolean) {
        holder.flipContainer.rotationY = if (flipped) 180f else 0f
        holder.flipContainer.alpha = 1f
        holder.front.visibility = if (flipped) View.INVISIBLE else View.VISIBLE
        holder.back.visibility = if (flipped) View.VISIBLE else View.INVISIBLE
        updateAccessibility(holder, flipped)
    }

    /**
     * The flip: one calm 0..180 Y rotation, content swapped at the 90-degree
     * midpoint, back counter-rotated (never mirrored), the card dimming
     * slightly as it turns edge-on. 480ms FastOutSlowIn. Reduced motion
     * swaps sides with a short crossfade instead.
     */
    private fun flip(holder: Holder) {
        if (holder.busy) return  // deterministic under rapid double-taps
        val context = holder.itemView.context
        val toFlipped = !holder.flipped
        AppHaptics.selectionTick(holder.flipContainer)

        if (Motion.isReduced(context)) {
            // Calm crossfade fallback (no rotation).
            holder.busy = true
            val outgoing = if (toFlipped) holder.front else holder.back
            val incoming = if (toFlipped) holder.back else holder.front
            outgoing.animate().alpha(0f)
                .setDuration(MotionTokens.DURATION_SHORT)
                .withEndAction {
                    outgoing.visibility = View.INVISIBLE
                    incoming.alpha = 0f
                    incoming.visibility = View.VISIBLE
                    incoming.animate().alpha(1f)
                        .setDuration(MotionTokens.DURATION_SHORT)
                        .withEndAction {
                            outgoing.alpha = 1f
                            holder.busy = false
                        }
                        .start()
                }
                .start()
            holder.flipped = toFlipped
            if (holder.bindingAdapterPosition >= 0) {
                flippedStates[holder.bindingAdapterPosition] = toFlipped
            }
            updateAccessibility(holder, toFlipped)
            return
        }

        holder.busy = true
        holder.flipped = toFlipped
        if (holder.bindingAdapterPosition >= 0) {
            flippedStates[holder.bindingAdapterPosition] = toFlipped
        }

        val start = holder.flipContainer.rotationY
        val end = if (toFlipped) 180f else 0f
        val anim = ObjectAnimator.ofFloat(holder.flipContainer, View.ROTATION_Y, start, end)
        anim.duration = MotionTokens.DURATION_LONG
        anim.interpolator = android.view.animation.AnimationUtils.loadInterpolator(
            context, R.interpolator.fast_out_slow_in
        )
        anim.addUpdateListener { a ->
            val v = a.animatedValue as Float
            // Midpoint content swap: exactly one side ever visible.
            val showFront = v < 90f
            if (showFront && holder.front.visibility != View.VISIBLE) {
                holder.front.visibility = View.VISIBLE
                holder.back.visibility = View.INVISIBLE
            } else if (!showFront && holder.back.visibility != View.VISIBLE) {
                holder.back.visibility = View.VISIBLE
                holder.front.visibility = View.INVISIBLE
            }
            // The card dims slightly as it turns edge-on: reads like a
            // physical object catching less light mid-turn.
            holder.flipContainer.alpha =
                0.45f + 0.55f * abs(cos(Math.toRadians(v.toDouble()))).toFloat()
        }
        anim.addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) {
                holder.flipContainer.alpha = 1f
                holder.busy = false
                updateAccessibility(holder, toFlipped)
            }
        })
        anim.start()
    }

    /** TalkBack: side + one clear click action label. */
    private fun updateAccessibility(holder: Holder, flipped: Boolean) {
        val card = holder.current ?: return
        holder.flipContainer.contentDescription = if (flipped) {
            "${card.samplePhrasing}. ${holder.itemView.context.getString(R.string.reflection_tap_back)}"
        } else {
            "${card.category}. ${card.scenarioPrompt} ${holder.itemView.context.getString(R.string.reflection_tap_front)}"
        }
        ViewCompat.setAccessibilityHeading(holder.flipContainer, false)
    }
}
