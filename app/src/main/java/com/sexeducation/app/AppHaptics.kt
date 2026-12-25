package com.sexeducation.app

import android.os.Build
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.View

/**
 * Semantic haptic feedback coordinator — physical paper/detent weight:
 * crisp on selections and completions, silent on routine scrolling, and
 * always respectful of accessibility.
 *
 * Wraps [View.performHapticFeedback], which automatically respects the
 * system's touch-feedback/haptics settings (it is a no-op when the user
 * has haptics off), so nothing here needs its own setting check.
 *
 * A short shared debounce window guards against spam/double-fires (rapid
 * double-taps, gesture + click both firing, batch notifications).
 *
 * When to use what:
 *  - [selectionTick]: filter chips, bottom-nav tabs, Myth/Fact switches —
 *    the light detent of a thumbing through paper.
 *  - [confirmSoft]: locking in a quiz answer, bookmarking/liking, small
 *    commitments.
 *  - [milestone]: finishing a quiz, marking everything read — a calm
 *    completion pulse (CONFIRM on API 30+, softer fallback below).
 *  - [rejectSoft]: a gentle detent when an action is invalid or
 *    incomplete (REJECT on API 30+; never a harsh buzz).
 */
object AppHaptics {

    /** Shared debounce: two haptics closer than this collapse into one. */
    private const val DEBOUNCE_MS = 80L

    private var lastAt = 0L

    fun selectionTick(view: View) = perform(view, HapticFeedbackConstants.CLOCK_TICK)

    fun confirmSoft(view: View) = perform(view, HapticFeedbackConstants.VIRTUAL_KEY)

    fun milestone(view: View) = perform(
        view,
        if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM
        else HapticFeedbackConstants.VIRTUAL_KEY
    )

    fun rejectSoft(view: View) = perform(
        view,
        if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT
        else HapticFeedbackConstants.CLOCK_TICK
    )

    private fun perform(view: View, constant: Int) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastAt < DEBOUNCE_MS) return
        lastAt = now
        try {
            view.performHapticFeedback(constant)
        } catch (e: Exception) {
            // Haptics are always best-effort.
        }
    }
}
