package com.sexeducation.app

import android.content.Context

/**
 * Gentle, zero-pressure lesson progress: a quiet way to save a reading
 * place and note what felt clear versus confusing — never grades, never
 * streaks, never red badges.
 */
enum class ConfidenceTag(val labelRes: Int, val tint: Int) {
    CLEAR(R.string.tag_clear, 0xFF6B8F71.toInt()),          // soft sage
    REVISIT_LATER(R.string.tag_revisit, 0xFFB08968.toInt()), // muted sand
    GLOSSARY_CHECK(R.string.tag_glossary, 0xFF5B7B9A.toInt()) // soft slate
}

data class LessonProgress(
    val lessonId: String,
    val isBookmarked: Boolean = false,
    val confidenceTag: ConfidenceTag? = null,
    val scrollProgress: Float = 0f,
    val lastSectionIndex: Int = 0,
    val lastOpenedEpochMs: Long = 0L
) {
    /** Clamped read on every access — NaN / out-of-range never persists. */
    val safeProgress: Float
        get() = if (scrollProgress.isNaN()) 0f else scrollProgress.coerceIn(0f, 1f)
}

/**
 * Repository for [LessonProgress] — SharedPreferences like every other
 * store in this app (bookmarks, likes, read state, reflection marks).
 * Bookmarks delegate to [BookmarkStore] so there is exactly one bookmark
 * concept in the app; `isBookmarked` is re-derived at read time.
 *
 * Write throttling: scrolling calls [updateReadingProgress] on every
 * scroll frame, but a write only reaches disk when the progress moved
 * meaningfully (≥ 5%) or the section changed — and never more than once
 * per 1.5s per lesson. `force = true` (screen pause) always writes.
 */
object LessonProgressRepository {

    private const val PREFS = "lesson_progress_store"
    private const val KEY_LESSONS = "lessons"

    // In-memory throttle state (process-level; benign across rotations).
    private val lastWriteAtMs = HashMap<String, Long>()
    private val lastWritten = HashMap<String, LessonProgress>()

    /** All stored progress entries (bookmarks re-derived). */
    fun all(context: Context): List<LessonProgress> =
        readAll(context)

    fun progressOf(context: Context, lessonId: String): LessonProgress? =
        readAll(context).firstOrNull { it.lessonId == lessonId }

    /** The most recently opened lesson, or null. */
    fun lastOpened(context: Context): LessonProgress? =
        readAll(context)
            .filter { it.lastOpenedEpochMs > 0L }
            .maxByOrNull { it.lastOpenedEpochMs }

    /** Ids currently tagged REVISIT_LATER (for the feed filter chip). */
    fun revisitIds(context: Context): Set<String> =
        readAll(context)
            .filter { it.confidenceTag == ConfidenceTag.REVISIT_LATER }
            .map { it.lessonId }
            .toSet()

    /** Single-source bookmarks: delegates to BookmarkStore. */
    fun toggleBookmark(context: Context, post: Post): Boolean =
        BookmarkStore.toggle(context, post)

    /** Sets or clears (null) the gentle confidence tag. */
    fun setConfidenceTag(context: Context, lessonId: String, tag: ConfidenceTag?) {
        val entry = entry(context, lessonId).copy(confidenceTag = tag)
        persist(context, lessonId, entry, force = true)
    }

    /**
     * Throttled write of the reading position. Called from the scroll
     * listener every frame; disk is touched only on meaningful change.
     */
    fun updateReadingProgress(
        context: Context,
        lessonId: String,
        progress: Float,
        sectionIndex: Int,
        force: Boolean = false
    ) {
        val safe = if (progress.isNaN()) 0f else progress.coerceIn(0f, 1f)
        val now = System.currentTimeMillis()
        val previous = lastWritten[lessonId]
        if (!force) {
            val throttled = previous != null &&
                now - (lastWriteAtMs[lessonId] ?: 0L) < WRITE_INTERVAL_MS
            val meaningful = previous != null &&
                kotlin.math.abs(previous.safeProgress - safe) < PROGRESS_DELTA &&
                previous.lastSectionIndex == sectionIndex
            if (throttled && meaningful) return
        }
        val entry = entry(context, lessonId).copy(
            scrollProgress = safe,
            lastSectionIndex = sectionIndex.coerceAtLeast(0),
            lastOpenedEpochMs = now
        )
        persist(context, lessonId, entry, force = true)
    }

    // --- storage -----------------------------------------------------------

    private fun entry(context: Context, lessonId: String): LessonProgress =
        readAll(context).firstOrNull { it.lessonId == lessonId }
            ?: LessonProgress(lessonId = lessonId)

    private fun persist(
        context: Context,
        lessonId: String,
        entry: LessonProgress,
        force: Boolean
    ) {
        val all = readAll(context).filter { it.lessonId != lessonId } + entry
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LESSONS, all.joinToString("\n") { serialize(it) })
            .apply()
        lastWritten[lessonId] = entry
        lastWriteAtMs[lessonId] = System.currentTimeMillis()
    }

    private fun readAll(context: Context): List<LessonProgress> {
        val raw = try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_LESSONS, null)
        } catch (e: Exception) {
            null
        } ?: return emptyList()
        return try {
            raw.split("\n")
                .mapNotNull(::deserialize)
                .map {
                    it.copy(
                        isBookmarked = BookmarkStore.isBookmarked(context, it.lessonId.toLong())
                    )
                }
                .filter { it.isBookmarked || it.confidenceTag != null || it.safeProgress > 0f }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun serialize(p: LessonProgress): String =
        listOf(
            p.lessonId,
            p.confidenceTag?.name ?: "-",
            String.format(java.util.Locale.US, "%.4f", p.safeProgress),
            p.lastSectionIndex.toString(),
            p.lastOpenedEpochMs.toString()
        ).joinToString(",")

    private fun deserialize(line: String): LessonProgress? {
        return try {
            val parts = line.split(",")
            if (parts.size < 5) return null
            val tag = parts[1].let { name ->
                ConfidenceTag.values().firstOrNull { it.name == name }
            }
            LessonProgress(
                lessonId = parts[0],
                confidenceTag = tag,
                scrollProgress = parts[2].toFloatOrNull()?.coerceIn(0f, 1f) ?: 0f,
                lastSectionIndex = parts[3].toIntOrNull() ?: 0,
                lastOpenedEpochMs = parts[4].toLongOrNull() ?: 0L
            )
        } catch (e: Exception) {
            null
        }
    }

    private const val WRITE_INTERVAL_MS = 1500L
    private const val PROGRESS_DELTA = 0.05f
}
