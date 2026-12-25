package com.sexeducation.app

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.View
import android.widget.ImageButton
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup

/**
 * In-article Reading Comfort sheet (the `Aa` control): text size, line
 * spacing and reading theme, adjusted without leaving the lesson.
 *
 * Everything updates LIVE — the preview sentence inside the sheet and the
 * article body behind it re-style on every change, and the choice persists
 * immediately (ReadingPreferences). 28dp rounded top corners and the same
 * labelled drag handle as the glossary sheet; step buttons carry a subtle
 * haptic detent; a one-tap Reset returns to the defaults.
 */
class ReadingComfortSheet(
    context: Context,
    initial: ReadingPreferences.Prefs,
    private val topicTint: Int?,
    private val onChange: (ReadingPreferences.Prefs) -> Unit
) {

    private var prefs: ReadingPreferences.Prefs = initial
    private val dialog = BottomSheetDialog(context)

    private lateinit var previewText: TextView
    private lateinit var previewPane: View
    private lateinit var fontValue: TextView
    private lateinit var fontSeek: SeekBar

    init {
        dialog.setContentView(R.layout.sheet_reading_comfort)
        dialog.behavior.skipCollapsed = false
        dialog.behavior.isHideable = true
        dialog.dismissWithAnimation = true
        dialog.window?.setDimAmount(GlossaryBottomSheet.SCRIM_ALPHA)
        build()
    }

    fun show() {
        dialog.show()
    }

    // --- controls --------------------------------------------------------------

    private fun build() {
        val ctx = dialog.context

        previewPane = dialog.findViewById(R.id.previewPane) ?: return
        previewText = dialog.findViewById(R.id.previewText) ?: return
        fontValue = dialog.findViewById(R.id.fontValue) ?: return
        fontSeek = dialog.findViewById(R.id.fontSeek) ?: return
        val minus = dialog.findViewById<ImageButton>(R.id.fontMinus) ?: return
        val plus = dialog.findViewById<ImageButton>(ImageButton::class.java, R.id.fontPlus) ?: return
        val spacing = dialog.findViewById<MaterialButtonToggleGroup>(R.id.spacingGroup) ?: return
        val themes = dialog.findViewById<ChipGroup>(R.id.themeGroup) ?: return
        val reset = dialog.findViewById<MaterialButton>(R.id.resetButton) ?: return

        // Text size: 0.9f..1.4f in five steps.
        fontSeek.progress = ((prefs.fontScale - 0.9f) / 0.1f).toInt().coerceIn(0, 5)
        fontSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) setFontScale(0.9f + progress * 0.1f)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
        minus.setOnClickListener {
            AppHaptics.selectionTick(it)
            setFontScale(prefs.fontScale - 0.1f)
        }
        plus.setOnClickListener {
            AppHaptics.selectionTick(it)
            setFontScale(prefs.fontScale + 0.1f)
        }

        // Line spacing segmented selector.
        val spacingButton = when (prefs.lineSpacing) {
            ReadingPreferences.LineSpacing.COMPACT -> R.id.spacingCompact
            ReadingPreferences.LineSpacing.COMFORTABLE -> R.id.spacingComfortable
            ReadingPreferences.LineSpacing.SPACIOUS -> R.id.spacingSpacious
        }
        spacing.check(spacingButton)
        spacing.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            val next = when (checkedId) {
                R.id.spacingCompact -> ReadingPreferences.LineSpacing.COMPACT
                R.id.spacingSpacious -> ReadingPreferences.LineSpacing.SPACIOUS
                else -> ReadingPreferences.LineSpacing.COMFORTABLE
            }
            if (next != prefs.lineSpacing) {
                AppHaptics.selectionTick(spacing)
                prefs = prefs.copy(lineSpacing = next)
                commit()
            }
        }

        // Reading theme swatch chips.
        val themeChip = when (prefs.theme) {
            ReadingPreferences.ReadingTheme.AUTO -> R.id.themeAuto
            ReadingPreferences.ReadingTheme.PAPER_SEPIA -> R.id.themeSepia
            ReadingPreferences.ReadingTheme.CALM_DARK -> R.id.themeDark
        }
        themes.check(themeChip)
        styleSwatches()
        themes.setOnCheckedStateChangeListener { group, checkedIds ->
            val id = checkedIds.firstOrNull() ?: return@setOnCheckedStateChangeListener
            val next = when (id) {
                R.id.themeSepia -> ReadingPreferences.ReadingTheme.PAPER_SEPIA
                R.id.themeDark -> ReadingPreferences.ReadingTheme.CALM_DARK
                else -> ReadingPreferences.ReadingTheme.AUTO
            }
            if (next != prefs.theme) {
                AppHaptics.selectionTick(group)
                prefs = prefs.copy(theme = next)
                commit()
            }
        }

        reset.setOnClickListener {
            AppHaptics.confirmSoft(it)
            prefs = ReadingPreferences.Prefs.DEFAULT
            fontSeek.progress = 2
            spacing.check(R.id.spacingComfortable)
            themes.check(R.id.themeAuto)
            commit()
        }

        refresh()
    }

    private fun setFontScale(value: Float) {
        val snapped = (kotlin.math.round(value * 10f) / 10f).coerceIn(0.9f, 1.4f)
        if (snapped != prefs.fontScale) {
            prefs = prefs.copy(fontScale = snapped)
            fontSeek.progress = ((snapped - 0.9f) / 0.1f).toInt().coerceIn(0, 5)
            commit()
        }
    }

    /** Colored dot on each theme chip so the options read at a glance. */
    private fun styleSwatches() {
        fun dot(chip: Chip?, color: Int) {
            chip?.chipIcon = ContextCompat.getDrawable(dialog.context, R.drawable.bg_glossary_badge)
            chip?.chipIconTint = android.content.res.ColorStateList.valueOf(color)
            chip?.isChipIconVisible = true
        }
        dot(
            dialog.findViewById(R.id.themeAuto),
            ContextCompat.getColor(dialog.context, R.color.md_primary)
        )
        dot(dialog.findViewById(R.id.themeSepia), SEP_SWATCH)
        dot(dialog.findViewById(R.id.themeDark), DARK_SWATCH)
    }

    // --- live application ---------------------------------------------------------

    /** Restyles the preview to match the current prefs. */
    private fun refresh() {
        val ctx = dialog.context
        fontValue.text = "${(prefs.fontScale * 100).toInt()}%"
        previewText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f * prefs.fontScale)
        previewText.setLineSpacing(0f, prefs.lineSpacing.multiplier)

        val (base, text) = when (prefs.theme) {
            ReadingPreferences.ReadingTheme.AUTO ->
                ContextCompat.getColor(ctx, R.color.md_surface) to
                    ContextCompat.getColor(ctx, R.color.md_on_surface)
            ReadingPreferences.ReadingTheme.PAPER_SEPIA -> SEPIA_BG to SEPIA_TEXT
            ReadingPreferences.ReadingTheme.CALM_DARK -> DARK_BG to DARK_TEXT
        }
        previewText.setTextColor(text)
        val bg = GradientDrawable().apply {
            cornerRadius = 16 * ctx.resources.displayMetrics.density
            setColor(TopicTints.blend(base, topicTint, 0.05f))
        }
        previewPane.background = bg
    }

    /** Persists, previews live and notifies the article behind the sheet. */
    private fun commit() {
        ReadingPreferences.save(dialog.context, prefs)
        refresh()
        onChange(prefs)
    }

    companion object {
        private val SEPIA_BG = Color.rgb(0xF7, 0xEB, 0xDB)
        private val SEPIA_TEXT = Color.rgb(0x4A, 0x3F, 0x32)
        private val DARK_BG = Color.rgb(0x16, 0x1B, 0x19)
        private val DARK_TEXT = Color.rgb(0xE3, 0xE8, 0xE5)
        private val SEP_SWATCH = Color.rgb(0xC9, 0xB0, 0x8A)
        private val DARK_SWATCH = Color.rgb(0x2A, 0x2F, 0x2D)
    }
}
