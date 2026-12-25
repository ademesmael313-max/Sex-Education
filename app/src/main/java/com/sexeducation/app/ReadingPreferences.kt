package com.sexeducation.app

import android.content.Context

/**
 * Reading comfort preferences (SharedPreferences, following the app's
 * store conventions): text size, line spacing and reading theme for the
 * article body. Changes persist across restarts and update the article
 * live while the sheet is open.
 */
object ReadingPreferences {

    /** Line spacing presets (multiplier of the font's line height). */
    enum class LineSpacing(val multiplier: Float, val label: String) {
        COMPACT(1.35f, "Compact"),
        COMFORTABLE(1.5f, "Comfortable"),
        SPACIOUS(1.7f, "Spacious")
    }

    /** Reading theme for the article pane. */
    enum class ReadingTheme { AUTO, PAPER_SEPIA, CALM_DARK }

    data class Prefs(
        /** 0.9f..1.4f, default 1.0f — clamped on read. */
        val fontScale: Float,
        val lineSpacing: LineSpacing,
        val theme: ReadingTheme
    ) {
        companion object {
            val DEFAULT = Prefs(1.0f, LineSpacing.COMFORTABLE, ReadingTheme.AUTO)
        }
    }

    private const val PREFS = "reading_prefs"
    private const val KEY_FONT = "font_scale"
    private const val KEY_SPACING = "line_spacing"
    private const val KEY_THEME = "reading_theme"

    fun get(context: Context): Prefs = try {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val font = (p.getFloat(KEY_FONT, 1.0f)).coerceIn(0.9f, 1.4f)
        val spacing = p.getString(KEY_SPACING, null)?.let { id ->
            LineSpacing.entries.firstOrNull { it.name == id }
        } ?: LineSpacing.COMFORTABLE
        val theme = p.getString(KEY_THEME, null)?.let { id ->
            ReadingTheme.entries.firstOrNull { it.name == id }
        } ?: ReadingTheme.AUTO
        Prefs(font, spacing, theme)
    } catch (e: Exception) {
        Prefs.DEFAULT
    }

    fun save(context: Context, prefs: Prefs) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putFloat(KEY_FONT, prefs.fontScale.coerceIn(0.9f, 1.4f))
            .putString(KEY_SPACING, prefs.lineSpacing.name)
            .putString(KEY_THEME, prefs.theme.name)
            .apply()
    }
}
