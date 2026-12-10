package com.sexeducation.app

import android.content.Context
import android.text.Html
import android.text.method.LinkMovementMethod
import android.transition.AutoTransition
import android.transition.TransitionManager
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Renders the feed as a list of rows: date section pills ("TODAY", "YESTERDAY",
 * "12 MAR 2026"), post cards, and an optional loading footer at the bottom.
 *
 * Every post card ends with two buttons:
 * - "AI Description" - generates/caches a description, expands it animated
 * - "Translate" - translates the post into the chosen language (Gemini or
 *   the free public engine), cached per post + language
 */
class PostsAdapter(
    private val context: Context,
    private val scope: CoroutineScope,
    private val aiService: AiDescriptionService,
    private val translationService: TranslationService,
    private val onPostClick: (Post) -> Unit,
    private val onMediaClick: (Post, Media, ImageView) -> Unit,
    private val onListen: (post: Post, text: String, langTag: String?) -> Unit,
    private val onShare: (Post) -> Unit,
    private val onBookmark: (Post) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    sealed class Row {
        class Section(val label: String) : Row()
        class PostRow(val post: Post, val isNew: Boolean) : Row()
        object Loading : Row()
    }

    private val rows = mutableListOf<Row>()
    private val today: LocalDate = LocalDate.now()

    /** Post ids >= this value wear the "NEW" badge. */
    private var badgeFromId: Long = Long.MAX_VALUE

    /** Generated descriptions for this session (persisted via the service). */
    private val descriptions = mutableMapOf<Long, AiDescriptionService.Description>()

    /** Posts whose description is currently being generated. */
    private val generating = mutableSetOf<Long>()

    /** Posts whose description box is expanded. */
    private val expanded = mutableSetOf<Long>()

    /** Translations for this session, per post id, for the current target language. */
    private val translations = mutableMapOf<Long, String>()

    /** Posts currently being translated. */
    private val translating = mutableSetOf<Long>()

    /** Posts whose translation box is expanded. */
    private val translatedExpanded = mutableSetOf<Long>()

    /** Post currently being read aloud (driven by PostAudioPlayer). */
    private var speakingPostId: Long? = null

    /** Post ids currently bookmarked. */
    private val bookmarkedIds = HashSet<Long>()

    init {
        refreshBookmarks()
    }

    /** Re-reads bookmarks from the store (called when returning from Bookmarks). */
    fun refreshBookmarks() {
        bookmarkedIds.clear()
        bookmarkedIds.addAll(BookmarkStore.all(context).map { it.id })
    }

    fun submit(posts: List<Post>, unseenFromId: Long? = null) {
        badgeFromId = unseenFromId ?: Long.MAX_VALUE
        rows.clear()
        rows.addAll(buildRows(posts, continueAfterDate = null))
        notifyDataSetChanged()
    }

    fun append(posts: List<Post>) {
        if (posts.isEmpty()) return
        val lastDate = rows.filterIsInstance<Row.PostRow>().lastOrNull()?.post?.dateKey()
        val insertAt = rows.size - if (rows.lastOrNull() is Row.Loading) 1 else 0
        val newRows = buildRows(posts, continueAfterDate = lastDate)
        rows.addAll(insertAt, newRows)
        notifyItemRangeInserted(insertAt, newRows.size)
    }

    fun showLoadingFooter(shown: Boolean) {
        val hasFooter = rows.lastOrNull() is Row.Loading
        if (shown == hasFooter) return
        if (shown) {
            rows.add(Row.Loading)
            notifyItemInserted(rows.size - 1)
        } else {
            rows.removeAt(rows.size - 1)
            notifyItemRemoved(rows.size)
        }
    }

    fun oldestId(): Long? = rows.filterIsInstance<Row.PostRow>().minOfOrNull { it.post.id }

    override fun getItemCount(): Int = rows.size

    override fun getItemViewType(position: Int): Int = when (rows[position]) {
        is Row.Section -> TYPE_SECTION
        is Row.PostRow -> TYPE_POST
        Row.Loading -> TYPE_LOADING
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_SECTION -> SectionViewHolder(
                inflater.inflate(R.layout.item_section_header, parent, false)
            )
            TYPE_LOADING -> LoadingViewHolder(
                inflater.inflate(R.layout.item_loading, parent, false)
            )
            else -> PostViewHolder(inflater.inflate(R.layout.item_post, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = rows[position]) {
            is Row.Section -> (holder as SectionViewHolder).bind(row.label)
            is Row.PostRow -> {
                val postHolder = holder as PostViewHolder
                postHolder.bind(
                    post = row.post,
                    isNew = row.isNew,
                    desc = descFor(row.post.id),
                    expanded = expanded.contains(row.post.id),
                    generating = generating.contains(row.post.id),
                    translatedText = translationFor(row.post),
                    translatedExpanded = translatedExpanded.contains(row.post.id),
                    translating = translating.contains(row.post.id),
                    targetLangName = translationService.languageName(translationService.targetLanguage()),
                    onPostClick = onPostClick,
                    onMediaClick = onMediaClick,
                    onDescribe = { handleDescribeClick(postHolder, row.post) },
                    onTranslate = { handleTranslateClick(postHolder, row.post) },
                    onPickLanguage = { showLanguagePicker() },
                    isSpeaking = speakingPostId == row.post.id,
                    isBookmarked = bookmarkedIds.contains(row.post.id),
                    onShare = { onShare(row.post) },
                    onBookmark = { onBookmark(row.post) },
                    onListen = {
                        val translation = translationFor(row.post)
                            ?.takeIf { translatedExpanded.contains(row.post.id) }
                        if (translation != null) {
                            onListen(row.post, translation, translationService.targetLanguage())
                        } else {
                            val plain = row.post.textHtml
                                ?.let { TelegramParser.toPlainText(it) }.orEmpty()
                            onListen(row.post, plain, null)
                        }
                    }
                )
            }
            Row.Loading -> Unit
        }
    }

    // --- AI descriptions ---------------------------------------------------

    private fun descFor(postId: Long): AiDescriptionService.Description? =
        descriptions[postId] ?: aiService.cached(postId)?.also { descriptions[postId] = it }

    private fun handleDescribeClick(holder: PostViewHolder, post: Post) {
        val cached = descFor(post.id)
        if (cached != null) {
            if (expanded.remove(post.id)) {
                collapseAiBox(holder, animate = true)
            } else {
                expanded.add(post.id)
                expandAiBox(holder, cached, animate = true)
            }
            return
        }
        startGeneration(post)
    }

    private fun startGeneration(post: Post) {
        if (generating.contains(post.id)) return
        generating.add(post.id)
        notifyPostChanged(post.id)
        scope.launch {
            val desc = runCatching { aiService.generate(post) }.getOrNull()
            generating.remove(post.id)
            if (desc != null) {
                descriptions[post.id] = desc
                aiService.put(post.id, desc)
                expanded.add(post.id)
            } else {
                Toast.makeText(context, R.string.ai_error, Toast.LENGTH_SHORT).show()
            }
            notifyPostChanged(post.id)
        }
    }

    /** Sequentially generates descriptions for all loaded posts (menu action). */
    suspend fun ensureDescriptions() {
        val posts = rows.filterIsInstance<Row.PostRow>()
            .map { it.post }
            .filter { descFor(it.id) == null }
        for (post in posts) {
            if (generating.contains(post.id)) continue
            generating.add(post.id)
            notifyPostChanged(post.id)
            val desc = runCatching { aiService.generate(post) }.getOrNull()
            generating.remove(post.id)
            if (desc != null) {
                descriptions[post.id] = desc
                aiService.put(post.id, desc)
                expanded.add(post.id)
            }
            notifyPostChanged(post.id)
        }
    }

    private fun notifyPostChanged(postId: Long) {
        val index = rows.indexOfFirst { it is Row.PostRow && it.post.id == postId }
        if (index >= 0) notifyItemChanged(index)
    }

    /** Called by the activity when TTS playback starts/stops on a post. */
    fun onSpeakingChanged(postId: Long?) {
        val previous = speakingPostId
        speakingPostId = postId
        previous?.let { notifyPostChanged(it) }
        postId?.let { notifyPostChanged(it) }
    }

    private fun expandAiBox(holder: PostViewHolder, desc: AiDescriptionService.Description, animate: Boolean) {
        holder.aiDescriptionText.text = desc.text
        holder.aiDescriptionNote.visibility = if (desc.fromAi) View.GONE else View.VISIBLE
        if (animate) {
            TransitionManager.beginDelayedTransition(holder.itemView as ViewGroup, expandTransition())
        }
        holder.aiDescriptionContainer.visibility = View.VISIBLE
    }

    private fun collapseAiBox(holder: PostViewHolder, animate: Boolean) {
        if (animate) {
            TransitionManager.beginDelayedTransition(holder.itemView as ViewGroup, expandTransition())
        }
        holder.aiDescriptionContainer.visibility = View.GONE
    }

    // --- translation ---------------------------------------------------------

    private fun translationFor(post: Post): String? {
        val lang = translationService.targetLanguage()
        return translations[post.id]
            ?: translationService.cached(post.id, lang)?.also { translations[post.id] = it }
    }

    private fun handleTranslateClick(holder: PostViewHolder, post: Post) {
        val lang = translationService.targetLanguage()
        val cached = translationFor(post)
        if (cached != null) {
            if (translatedExpanded.remove(post.id)) {
                if (isPostVisible(post.id)) {
                    TransitionManager.beginDelayedTransition(holder.itemView as ViewGroup, expandTransition())
                    holder.translateResultContainer.visibility = View.GONE
                }
            } else {
                translatedExpanded.add(post.id)
                showTranslation(holder, post, cached, lang)
            }
            return
        }
        startTranslation(post, lang)
    }

    private fun startTranslation(post: Post, lang: String) {
        if (translating.contains(post.id)) return
        val sourceText = post.textHtml?.let { TelegramParser.toPlainText(it) }?.trim()
        if (sourceText.isNullOrEmpty()) return
        translating.add(post.id)
        notifyPostChanged(post.id)
        scope.launch {
            val translated = runCatching { translationService.translate(sourceText, lang) }
                .getOrNull()?.takeIf { it.isNotBlank() }
            translating.remove(post.id)
            if (translated != null) {
                translations[post.id] = translated
                translationService.put(post.id, lang, translated)
                translatedExpanded.add(post.id)
            } else {
                Toast.makeText(context, R.string.translate_error, Toast.LENGTH_SHORT).show()
            }
            notifyPostChanged(post.id)
        }
    }

    private fun showTranslation(holder: PostViewHolder, post: Post, text: String, lang: String) {
        holder.translateLangChip.text = translationService.languageName(lang)
        holder.translateText.text = text
        if (isPostVisible(post.id)) {
            TransitionManager.beginDelayedTransition(holder.itemView as ViewGroup, expandTransition())
        }
        holder.translateResultContainer.visibility = View.VISIBLE
    }

    private fun isPostVisible(postId: Long): Boolean =
        rows.any { it is Row.PostRow && it.post.id == postId }

    private fun showLanguagePicker() {
        val languages = translationService.languages()
        val names = languages.map { "${it.nativeName} · ${it.englishName}" }.toTypedArray()
        val current = translationService.targetLanguage()
        val currentIndex = languages.indexOfFirst { it.code == current }

        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.pick_language)
            .setSingleChoiceItems(names, currentIndex) { dialog, which ->
                translationService.setTargetLanguage(languages[which].code)
                translatedExpanded.clear()
                translations.clear()
                notifyDataSetChanged()
                dialog.dismiss()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun expandTransition(): AutoTransition = AutoTransition().apply {
        duration = 240
    }

    // --- section grouping ---------------------------------------------------

    private fun buildRows(posts: List<Post>, continueAfterDate: String?): List<Row> {
        val out = mutableListOf<Row>()
        var currentDate: String? = continueAfterDate
        for (post in posts) {
            val key = post.dateKey()
            if (key != currentDate) {
                sectionLabel(key)?.let { out.add(Row.Section(it)) }
                currentDate = key
            }
            out.add(Row.PostRow(post, post.id >= badgeFromId))
        }
        return out
    }

    private fun Post.dateKey(): String? = dateIso?.let {
        runCatching {
            OffsetDateTime.parse(it).atZoneSameInstant(ZoneId.systemDefault()).toLocalDate()
                .toEpochDay().toString()
        }.getOrNull()
    }

    private fun sectionLabel(dateKey: String?): String? {
        if (dateKey == null) return null
        return try {
            val date = LocalDate.ofEpochDay(dateKey.toLong())
            when (date) {
                today -> context.getString(R.string.section_today)
                today.minusDays(1) -> context.getString(R.string.section_yesterday)
                else -> date.format(DateTimeFormatter.ofPattern("d MMM yyyy"))
            }
        } catch (e: Exception) {
            null
        }
    }

    // --- view holders -------------------------------------------------------

    class SectionViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val title: TextView = view.findViewById(R.id.sectionTitle)
        fun bind(label: String) {
            title.text = label
        }
    }

    class LoadingViewHolder(view: View) : RecyclerView.ViewHolder(view)

    class PostViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val text: TextView = view.findViewById(R.id.postText)
        private val mediaContainer: LinearLayout = view.findViewById(R.id.postMedia)
        private val viewsPill: LinearLayout = view.findViewById(R.id.viewsPill)
        private val views: TextView = view.findViewById(R.id.postViews)
        private val datePill: LinearLayout = view.findViewById(R.id.datePill)
        private val date: TextView = view.findViewById(R.id.postDate)
        private val badgeNew: TextView = view.findViewById(R.id.badgeNew)
        val aiDescribeButton: com.google.android.material.button.MaterialButton =
            view.findViewById(R.id.aiDescribeButton)
        val aiDescriptionContainer: LinearLayout = view.findViewById(R.id.aiDescriptionContainer)
        val aiDescriptionText: TextView = view.findViewById(R.id.aiDescriptionText)
        val aiDescriptionNote: TextView = view.findViewById(R.id.aiDescriptionNote)
        val translateButton: com.google.android.material.button.MaterialButton =
            view.findViewById(R.id.translateButton)
        val translateResultContainer: LinearLayout = view.findViewById(R.id.translateResultContainer)
        val translateLangChip: TextView = view.findViewById(R.id.translateLangChip)
        val translateText: TextView = view.findViewById(R.id.translateText)
        val listenButton: com.google.android.material.button.MaterialButton =
            view.findViewById(R.id.listenButton)
        val shareButton: android.widget.ImageButton = view.findViewById(R.id.shareButton)
        val bookmarkButton: android.widget.ImageButton = view.findViewById(R.id.bookmarkButton)

        fun bind(
            post: Post,
            isNew: Boolean,
            desc: AiDescriptionService.Description?,
            expanded: Boolean,
            generating: Boolean,
            translatedText: String?,
            translatedExpanded: Boolean,
            translating: Boolean,
            targetLangName: String,
            onPostClick: (Post) -> Unit,
            onMediaClick: (Post, Media, ImageView) -> Unit,
            onDescribe: () -> Unit,
            onTranslate: () -> Unit,
            onPickLanguage: () -> Unit,
            isSpeaking: Boolean,
            isBookmarked: Boolean,
            onShare: () -> Unit,
            onBookmark: () -> Unit,
            onListen: () -> Unit
        ) {
            val context = itemView.context

            itemView.setOnClickListener { onPostClick(post) }
            badgeNew.visibility = if (isNew) View.VISIBLE else View.GONE

            shareButton.setOnClickListener { onShare() }
            bookmarkButton.setOnClickListener { onBookmark() }
            bookmarkButton.setImageResource(R.drawable.ic_bookmark)
            bookmarkButton.imageTintList = android.content.res.ColorStateList.valueOf(
                if (isBookmarked) {
                    androidx.core.content.ContextCompat.getColor(
                        context, R.color.md_tertiary
                    )
                } else {
                    androidx.core.content.ContextCompat.getColor(
                        context, R.color.md_on_surface_variant
                    )
                }
            )
            bookmarkButton.alpha = if (isBookmarked) 1f else 0.65f

            if (generating) {
                aiDescribeButton.isEnabled = false
                aiDescribeButton.alpha = 0.65f
                aiDescribeButton.text = context.getString(R.string.ai_generating)
            } else {
                aiDescribeButton.isEnabled = true
                aiDescribeButton.alpha = 1f
                aiDescribeButton.text = context.getString(R.string.ai_describe_button)
            }
            aiDescribeButton.setOnClickListener { onDescribe() }

            // Translate button only makes sense for posts with text.
            val hasText = !post.textHtml.isNullOrBlank()
            translateButton.visibility = if (hasText) View.VISIBLE else View.GONE
            if (translating) {
                translateButton.isEnabled = false
                translateButton.alpha = 0.65f
                translateButton.text = context.getString(R.string.translating)
            } else {
                translateButton.isEnabled = true
                translateButton.alpha = 1f
                translateButton.text = context.getString(R.string.translate_button)
            }
            translateButton.setOnClickListener { onTranslate() }
            translateLangChip.text = targetLangName
            translateLangChip.setOnClickListener { onPickLanguage() }

            // Listen: reads the post (or its open translation) aloud.
            listenButton.visibility = if (hasText) View.VISIBLE else View.GONE
            listenButton.setIconResource(if (isSpeaking) R.drawable.ic_stop else R.drawable.ic_volume_up)
            listenButton.contentDescription =
                context.getString(if (isSpeaking) R.string.stop else R.string.listen_button)
            listenButton.setIconTintResource(
                if (isSpeaking) R.color.md_primary else R.color.md_on_surface_variant
            )
            listenButton.setOnClickListener { onListen() }

            if (desc != null && expanded) {
                aiDescriptionText.text = desc.text
                aiDescriptionNote.visibility = if (desc.fromAi) View.GONE else View.VISIBLE
                aiDescriptionContainer.visibility = View.VISIBLE
            } else {
                aiDescriptionContainer.visibility = View.GONE
            }

            if (translatedText != null && translatedExpanded) {
                translateLangChip.text = targetLangName
                translateText.text = translatedText
                translateResultContainer.visibility = View.VISIBLE
            } else {
                translateResultContainer.visibility = View.GONE
            }

            if (post.textHtml == null) {
                text.visibility = View.GONE
            } else {
                text.visibility = View.VISIBLE
                @Suppress("DEPRECATION")
                text.text = Html.fromHtml(post.textHtml, Html.FROM_HTML_MODE_LEGACY)
                text.movementMethod = LinkMovementMethod.getInstance()
            }

            mediaContainer.removeAllViews()
            for (m in post.media) {
                val frame = LayoutInflater.from(context)
                    .inflate(R.layout.item_media, mediaContainer, false) as FrameLayout
                val image = frame.findViewById<ImageView>(R.id.mediaImage)
                val play = frame.findViewById<ImageView>(R.id.playOverlay)
                image.transitionName = m.url
                image.setOnClickListener { onMediaClick(post, m, image) }
                image.load(m.url) { crossfade(true) }
                play.visibility = if (m.isVideo) View.VISIBLE else View.GONE
                mediaContainer.addView(frame)
            }
            mediaContainer.visibility = if (post.media.isEmpty()) View.GONE else View.VISIBLE

            if (post.views.isNullOrBlank()) {
                viewsPill.visibility = View.GONE
            } else {
                viewsPill.visibility = View.VISIBLE
                views.text = post.views
            }

            if (post.dateIso == null) {
                datePill.visibility = View.GONE
            } else {
                datePill.visibility = View.VISIBLE
                date.text = formatDate(post.dateIso)
            }
        }
    }

    companion object {
        private const val TYPE_POST = 0
        private const val TYPE_SECTION = 1
        private const val TYPE_LOADING = 2

        fun formatDate(iso: String?): String? {
            if (iso.isNullOrBlank()) return null
            return try {
                OffsetDateTime.parse(iso)
                    .atZoneSameInstant(ZoneId.systemDefault())
                    .format(DateTimeFormatter.ofPattern("d MMM · HH:mm"))
            } catch (e: Exception) {
                iso
            }
        }
    }
}
