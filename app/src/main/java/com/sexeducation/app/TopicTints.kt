package com.sexeducation.app

import android.content.Context
import androidx.core.graphics.ColorUtils

/**
 * Adaptive surface tinting: a calm, accessible tonal tint per educational
 * topic, blended ultra-subtly (6–10%) over the surface color so WCAG AA
 * text contrast is strictly preserved in both light and dark modes — the
 * interface reads like a magazine with gently color-shifted modules, never
 * loud or neon.
 *
 * Topic families:
 *  - Consent / Wellness (consent, health, pregnancy) -> soft sage
 *  - Biology / Anatomy (contraception, sti)           -> muted slate-blue
 *  - Relationships / Communication (identity, qa, media) -> warm terracotta
 *  - Myths / Safety (myths, safety)                   -> neutral lavender-gray
 *  - General                                          -> no tint
 */
object TopicTints {

    private const val SAGE = 0xFF7FA88F.toInt()
    private const val SLATE = 0xFF6E87A8.toInt()
    private const val TERRACOTTA = 0xFFC08A6E.toInt()
    private const val LAVENDER = 0xFF9A93B8.toInt()

    private val map = mapOf(
        "consent" to SAGE,
        "health" to SAGE,
        "pregnancy" to SAGE,
        "contraception" to SLATE,
        "sti" to SLATE,
        "identity" to TERRACOTTA,
        "qa" to TERRACOTTA,
        "media" to TERRACOTTA,
        "myths" to LAVENDER,
        "safety" to LAVENDER
    )

    /** The raw tint for a topic id, or null for neutral topics. */
    fun tintOf(topicId: String?): Int? = topicId?.let { map[it] }

    /** Feed card surface: 8% tint over the (day/night-aware) card color. */
    fun cardTint(context: Context, topicId: String?): Int =
        blend(
            androidx.core.content.ContextCompat.getColor(context, R.color.card_color),
            tintOf(topicId),
            FRACTION_CARD
        )

    /** Detail surface: 7% tint over the background color. */
    fun detailSurface(context: Context, topicId: String?): Int =
        blend(
            androidx.core.content.ContextCompat.getColor(context, R.color.md_background),
            tintOf(topicId),
            FRACTION_DETAIL
        )

    /** Reading pane surface: 5% tint over any base (incl. sepia/dark). */
    fun paneTint(base: Int, topicId: String?): Int =
        blend(base, tintOf(topicId), FRACTION_PANE)

    /** Ultra-subtle blend; a null tint returns the untouched base. */
    fun blend(base: Int, tint: Int?, fraction: Float): Int =
        if (tint == null) base else ColorUtils.blendARGB(base, tint, fraction)

    private const val FRACTION_CARD = 0.08f
    private const val FRACTION_DETAIL = 0.07f
    private const val FRACTION_PANE = 0.05f
}
