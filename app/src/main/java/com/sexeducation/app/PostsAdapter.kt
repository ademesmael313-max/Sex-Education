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
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.google.android.material.chip.Chip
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
 * The visible rows respect the active [Filter]: All posts, unread posts only,
 * or a single topic (AI topic tags). Every post card ends with Describe /
 * Translate / Listen buttons and carries topic tag chips.
 */
class PostsAdapter(
    private val context: Context,
    private val scope: CoroutineScope,
    private val aiService: AiDescriptionService,
    private val translationService: TranslationService,
    private val onPostClick: (Post, View) -> Unit,
    private val onMediaClick: (Post, Media, ImageView) -> Unit,
    private val onListen: (post: Post, text: String, langTag: String?) -> Unit,
    private val onShare: (Post) -> Unit,
    private val onBookmark: (Post) -> Unit,
    private val onLike: (Post) -> Unit,
    private val onTagClick: (topic: String) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    sealed class Filter {
        object All : Filter()
        object Unread : Filter()
        object Revisit : Filter()
        data class Topic(val topic: String) : Filter()
    }

    sealed class Row {
        class Section(val label: String) : Row()
        class PostRow(val post: Post) : Row()
        object Loading : Row()
    }

    private val posts = mutableListOf<Post>()
    private val today: LocalDate = LocalDate.now()

    private var currentFilter: Filter = Filter.All

    /** Lesson ids tagged "Revisit later" (gentle check-in store). */
    private var revisitIds: Set<String> = emptySet()

    /** Feeds the Revisit filter its id set; refilters when it changes. */
    fun setRevisitIds(ids: Set<String>) {
        if (revisitIds == ids) return
        revisitIds = ids
        rebuildRows()
    }

    /** Active search query ("" = none); combined with [currentFilter]. */
    private var query = ""

    /** Plain-text cache per post id, for fast query matching. */
    private val plainTexts = mutableMapOf<Long, String>()

    private val rows = mutableListOf<Row>()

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

    /** Post ids the user has liked (personal likes). */
    private val likedIds = HashSet<Long>()

    init {
        refreshBookmarks()
    }

    // --- data + filtering ------------------------------------------------------

    fun submit(list: List<Post>) {
        posts.clear()
        posts.addAll(list)
        rebuildRows()
    }

    fun append(list: List<Post>) {
        if (list.isEmpty()) return
        posts.addAll(list)
        rebuildRows()
    }

    fun setFilter(filter: Filter) {
        currentFilter = filter
        rebuildRows()
    }

    fun currentFilter(): Filter = currentFilter

    /**
     * Sets the search query; combined with the active filter (query +
     * category chip). The feed reflows via DiffUtil so matching cards
     * settle into place instead of snapping.
     */
    fun setQuery(q: String) {
        val trimmed = q.trim()
        if (trimmed == query) return
        query = trimmed
        rebuildRows()
    }

    fun hasActiveQuery(): Boolean = query.isNotBlank()

    /** Re-applies the current filter after data changed externally. */
    fun refresh() = rebuildRows()

    fun allPosts(): List<Post> = posts.toList()

    fun unreadCount(): Int = posts.count { ReadStore.isUnread(context, it) }

    fun hasUnread(): Boolean = posts.any { ReadStore.isUnread(context, it) }

    /** Topic id to post count, most-used first. */
    fun topicCounts(): List<Pair<String, Int>> {
        val counts = linkedMapOf<String, Int>()
        for (post in posts) {
            val tags = TopicStore.tags(context, post.id) ?: continue
            for (tag in tags) counts[tag] = (counts[tag] ?: 0) + 1
        }
        return counts.entries
            .filter { it.value >= 1 }
            .sortedByDescending { it.value }
            .map { it.key to it.value }
    }

    /** Re-reads bookmarks from the store (called when returning from Bookmarks). */
    fun refreshBookmarks() {
        bookmarkedIds.clear()
        bookmarkedIds.addAll(BookmarkStore.all(context).map { it.id })
    }

    /** Re-reads likes from the store (after a like toggles). */
    fun refreshLikes() {
        likedIds.clear()
        likedIds.addAll(posts.filter { LikeStore.isLiked(context, it.id) }.map { it.id })
    }

    fun notifyRowChanged(postId: Long) {
        val index = rows.indexOfFirst { it is Row.PostRow && it.post.id == postId }
        if (index >= 0) notifyItemChanged(index)
    }

    private fun rebuildRows() {
        val base = when (val f = currentFilter) {
            is Filter.All -> posts
            is Filter.Unread -> posts.filter { ReadStore.isUnread(context, it) }
            is Filter.Revisit -> posts.filter { it.id.toString() in revisitIds }
            is Filter.Topic -> posts.filter { topicOf(it) == f.topic || secondaryTopicOf(it) == f.topic }
        }
        val filtered = base.filter { matchesQuery(it) }
        val newRows = buildRows(filtered)
        if (rows.isEmpty()) {
            // First layout: the list's entrance animation handles it.
            rows.addAll(newRows)
            notifyDataSetChanged()
            return
        }
        // Filter reflow: DiffUtil emits add/remove/move/change events so each
        // card glides to its new coordinates instead of teleporting.
        val oldRows = rows.toList()
        val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize() = oldRows.size
            override fun getNewListSize() = newRows.size

            override fun areItemsTheSame(oldPos: Int, newPos: Int): Boolean {
                val o = oldRows[oldPos]
                val n = newRows[newPos]
                return when {
                    o is Row.PostRow && n is Row.PostRow -> o.post.id == n.post.id
                    o is Row.Section && n is Row.Section -> o.label == n.label
                    else -> o == Row.Loading && n == Row.Loading
                }
            }

            override fun areContentsTheSame(oldPos: Int, newPos: Int): Boolean {
                val o = oldRows[oldPos]
                val n = newRows[newPos]
                return when {
                    o is Row.PostRow && n is Row.PostRow -> o.post == n.post
                    o is Row.Section && n is Row.Section -> o.label == n.label
                    else -> true
                }
            }
        }, true)
        rows.clear()
        rows.addAll(newRows)
        diff.dispatchUpdatesTo(this)
    }

    /** Whole-text, case-insensitive match against the post's plain text. */
    private fun matchesQuery(post: Post): Boolean {
        if (query.isBlank()) return true
        val text = plainTexts.getOrPut(post.id) {
            post.textHtml?.let { TelegramParser.toPlainText(it) } ?: ""
        }
        return text.contains(query, ignoreCase = true)
    }

    private fun topicOf(post: Post): String? = TopicStore.tags(context, post.id)?.firstOrNull()
    private fun secondaryTopicOf(post: Post): String? = TopicStore.tags(context, post.id)?.getOrNull(1)

    // --- recycler boilerplate ---------------------------------------------------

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

    fun oldestId(): Long? = posts.minOfOrNull { it.id }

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
                // Adaptive surface tinting: an ultra-subtle tonal wash keyed
                // to the post's topic (8% over the card color; AA contrast
                // intact) — the same wash the detail screen morphs into.
                (postHolder.itemView as? com.google.android.material.card.MaterialCardView)
                    ?.setCardBackgroundColor(TopicTints.cardTint(context, topicOf(row.post)))
                postHolder.bind(
                    post = row.post,
                    isNew = ReadStore.isUnread(context, row.post),
                    tags = TopicStore.tags(context, row.post.id).orEmpty(),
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
                    isLiked = likedIds.contains(row.post.id) || LikeStore.isLiked(context, row.post.id),
                    onShare = { onShare(row.post) },
                    onBookmark = { onBookmark(row.post) },
                    onLike = { onLike(row.post) },
                    onTagClick = onTagClick,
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
                AnimatedToast.show(context, R.string.ai_error)
            }
            notifyPostChanged(post.id)
        }
    }

    /** Sequentially generates descriptions for all loaded posts (menu action). */
    suspend fun ensureDescriptions() {
        val list = posts.filter { descFor(it.id) == null }
        for (post in list) {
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

    private fun notifyPostChanged(postId: Long) = notifyRowChanged(postId)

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
                AnimatedToast.show(context, R.string.translate_error)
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

    /** Called by the activity when TTS playback starts/stops on a post. */
    fun onSpeakingChanged(postId: Long?) {
        val previous = speakingPostId
        speakingPostId = postId
        previous?.let { notifyPostChanged(it) }
        postId?.let { notifyPostChanged(it) }
    }

    private fun expandTransition(): AutoTransition = AutoTransition().apply {
        duration = MotionTokens.DURATION_MEDIUM
    }

    // --- section grouping ---------------------------------------------------

    private fun buildRows(list: List<Post>): List<Row> {
        val out = mutableListOf<Row>()
        var currentDate: String? = null
        for (post in list) {
            val key = post.dateKey()
            if (key != currentDate) {
                sectionLabel(key)?.let { out.add(Row.Section(it)) }
                currentDate = key
            }
            out.add(Row.PostRow(post))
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

        init {
            // Spring physics on every interactive element (no-ops with
            // reduced motion; never consumes clicks).
            Springy.on(itemView, pressScale = 0.98f) // card tap
            Springy.on(view.findViewById(R.id.aiDescribeButton))
            Springy.on(view.findViewById(R.id.translateButton))
            Springy.on(view.findViewById(R.id.listenButton), pressScale = 0.9f)
            Springy.on(view.findViewById(R.id.shareButton), pressScale = 0.88f)
            Springy.on(view.findViewById(R.id.bookmarkButton), pressScale = 0.88f)
        }

        private val text: TextView = view.findViewById(R.id.postText)
        private val mediaContainer: LinearLayout = view.findViewById(R.id.postMedia)
        private val viewsPill: LinearLayout = view.findViewById(R.id.viewsPill)
        private val views: RollingCounterView = view.findViewById(R.id.postViews)
        private val likeFill: ImageView = view.findViewById(R.id.likeButtonFill)

        /** (post id, value) last bound here — drives the odometer roll. */
        private var lastViewsValue: Pair<Long, String>? = null
        private val datePill: LinearLayout = view.findViewById(R.id.datePill)
        private val date: TextView = view.findViewById(R.id.postDate)
        private val badgeNew: TextView = view.findViewById(R.id.badgeNew)
        val tagChips: LinearLayout = view.findViewById(R.id.tagChips)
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
        val likeButton: android.widget.ImageButton = view.findViewById(R.id.likeButton)
        val likedByYou: TextView = view.findViewById(R.id.likedByYou)
        val shareButton: android.widget.ImageButton = view.findViewById(R.id.shareButton)
        val bookmarkButton: android.widget.ImageButton = view.findViewById(R.id.bookmarkButton)

        fun bind(
            post: Post,
            isNew: Boolean,
            tags: List<String>,
            desc: AiDescriptionService.Description?,
            expanded: Boolean,
            generating: Boolean,
            translatedText: String?,
            translatedExpanded: Boolean,
            translating: Boolean,
            targetLangName: String,
            onPostClick: (Post, View) -> Unit,
            onMediaClick: (Post, Media, ImageView) -> Unit,
            onDescribe: () -> Unit,
            onTranslate: () -> Unit,
            onPickLanguage: () -> Unit,
            isSpeaking: Boolean,
            isBookmarked: Boolean,
            isLiked: Boolean,
            onShare: () -> Unit,
            onBookmark: () -> Unit,
            onLike: () -> Unit,
            onTagClick: (String) -> Unit,
            onListen: () -> Unit
        ) {
            val context = itemView.context

            // The card surface itself is the shared element the detail
            // screen expands from (MaterialContainerTransform).
            itemView.transitionName = PostTransitionKeys.container(post.id)
            itemView.setOnClickListener { onPostClick(post, itemView) }
            badgeNew.visibility = if (isNew) View.VISIBLE else View.GONE

            // Topic tag chips (max 2, tappable to filter).
            tagChips.removeAllViews()
            for (tag in tags.take(2)) {
                val chip = Chip(context).apply {
                    text = TopicStore.displayName(context, tag)
                    isCheckable = false
                    isClickable = true
                    chipStrokeWidth = 0f
                    textSize = 11f
                    setOnClickListener {
                        AppHaptics.selectionTick(this)
                        onTagClick(tag)
                    }
                }
                tagChips.addView(chip)
            }
            tagChips.visibility = if (tags.isEmpty()) View.GONE else View.VISIBLE

            // Loading state: pulsing "Generating…" instead of a spinner.
            setPulse(
                button = aiDescribeButton,
                active = generating,
                activeText = context.getString(R.string.ai_generating),
                idleText = context.getString(R.string.ai_describe_button)
            )
            aiDescribeButton.setOnClickListener { onDescribe() }

            // Translate button only makes sense for posts with text.
            val hasText = !post.textHtml.isNullOrBlank()
            translateButton.visibility = if (hasText) View.VISIBLE else View.GONE
            setPulse(
                button = translateButton,
                active = translating,
                activeText = context.getString(R.string.translating),
                idleText = context.getString(R.string.translate_button)
            )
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

            // Instagram-style action row. The outline heart stays neutral;
            // the red state is the liquid fill overlay on top of it.
            Springy.on(likeButton, pressScale = 0.85f)
            likeButton.setImageResource(R.drawable.ic_heart_outline)
            likeButton.imageTintList = android.content.res.ColorStateList.valueOf(
                androidx.core.content.ContextCompat.getColor(
                    context, R.color.md_on_surface_variant
                )
            )
            likeButton.alpha = 1f
            likedByYou.visibility = if (isLiked) View.VISIBLE else View.GONE
            if ((likeFill.tag as? android.animation.ValueAnimator)?.isRunning == true) {
                // A liquid fill is animating; it settles into the correct
                // state on its own, so the rebind leaves it alone.
            } else {
                setHeartFillStatic(isLiked)
            }
            likeButton.setOnClickListener {
                AppHaptics.confirmSoft(likeButton)
                onLike()
                animateHeartFill(toLiked = LikeStore.isLiked(context, post.id))
            }

            Springy.on(shareButton, pressScale = 0.85f)
            shareButton.setOnClickListener { onShare() }

            Springy.on(bookmarkButton, pressScale = 0.85f)
            bookmarkButton.setOnClickListener {
                AppHaptics.confirmSoft(bookmarkButton)
                onBookmark()
            }
            bookmarkButton.setImageResource(R.drawable.ic_bookmark)
            bookmarkButton.imageTintList = android.content.res.ColorStateList.valueOf(
                androidx.core.content.ContextCompat.getColor(
                    context, if (isBookmarked) R.color.md_tertiary else R.color.md_on_surface_variant
                )
            )
            bookmarkButton.alpha = if (isBookmarked) 1f else 0.65f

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
                val burst = frame.findViewById<ImageView>(R.id.heartBurst)
                image.transitionName = m.url

                // Single tap opens the viewer (after the double-tap window
                // closes); double tap likes the post with a heart burst.
                val detector = android.view.GestureDetector(
                    context,
                    object : android.view.GestureDetector.SimpleOnGestureListener() {
                        override fun onSingleTapConfirmed(e: android.view.MotionEvent): Boolean {
                            onMediaClick(post, m, image)
                            return true
                        }

                        override fun onDoubleTap(e: android.view.MotionEvent): Boolean {
                            if (!isLiked) {
                                onLike()
                                animateHeartFill(toLiked = true)
                            }
                            showBurst(burst)
                            return true
                        }
                    }
                )
                image.setOnTouchListener { v, event ->
                    detector.onTouchEvent(event)
                }

                // allowHardware(false): this view is captured into the
                // container-transform / photo-viewer shared-element snapshot,
                // which is drawn on a software canvas and would throw on a
                // hardware bitmap. Must also stay false in the memory-cache
                // producers (prefetch, thumbs, hero, viewer) — Coil's cache
                // key ignores allowHardware, so one hardware decode anywhere
                // would leak a hardware bitmap back into these views.
                image.load(m.url) { crossfade(true); allowHardware(false) }
                play.visibility = if (m.isVideo) View.VISIBLE else View.GONE
                mediaContainer.addView(frame)
            }
            mediaContainer.visibility = if (post.media.isEmpty()) View.GONE else View.VISIBLE

            if (post.views.isNullOrBlank()) {
                viewsPill.visibility = View.GONE
            } else {
                viewsPill.visibility = View.VISIBLE
                // Roll only when this same post's count changed (refresh);
                // scroll rebinding sets the value statically.
                val previous = lastViewsValue
                views.setRollingText(
                    post.views,
                    animate = previous != null &&
                        previous.first == post.id &&
                        previous.second != post.views
                )
                lastViewsValue = post.id to post.views
            }

            if (post.dateIso == null) {
                datePill.visibility = View.GONE
            } else {
                datePill.visibility = View.VISIBLE
                date.text = formatDate(post.dateIso)
            }
        }

        /**
         * Loading state for Describe / Translate: the button keeps its label
         * but pulses gently (alpha breathing) while work is in flight —
         * softer than a spinner and fits the card. Skipped when animations
         * are disabled system-wide.
         */
        private fun setPulse(
            button: com.google.android.material.button.MaterialButton,
            active: Boolean,
            activeText: String,
            idleText: String
        ) {
            (button.tag as? android.animation.ObjectAnimator)?.cancel()
            if (active) {
                button.isEnabled = false
                button.text = activeText
                if (!Motion.isReduced(button.context)) {
                    val pulse = android.animation.ObjectAnimator.ofFloat(
                        button, View.ALPHA, 0.55f, 0.9f
                    ).apply {
                        duration = 650  // gentle breathing loop (2 phases)
                        repeatMode = android.animation.ObjectAnimator.REVERSE
                        repeatCount = android.animation.ObjectAnimator.INFINITE
                        start()
                    }
                    button.tag = pulse
                } else {
                    button.alpha = 0.7f
                }
            } else {
                button.tag = null
                button.isEnabled = true
                button.alpha = 1f
                button.text = idleText
            }
        }

        /** Applies the fill state instantly (no animation). */
        private fun setHeartFillStatic(liked: Boolean) {
            (likeFill.tag as? android.animation.ValueAnimator)?.cancel()
            likeFill.tag = null
            likeFill.visibility = if (liked) View.VISIBLE else View.INVISIBLE
            androidx.core.view.ViewCompat.setClipBounds(likeFill, null)
            likeFill.scaleX = 1f
            likeFill.scaleY = 1f
            likeFill.rotation = 0f
        }

        /**
         * Liquid heart: the red fill rises bottom-to-top like liquid being
         * poured in, sloshing (rotation wobble) as it settles, with a soft
         * swell. Un-liking drains it back down quickly.
         */
        private fun animateHeartFill(toLiked: Boolean) {
            (likeFill.tag as? android.animation.ValueAnimator)?.cancel()
            if (Motion.isReduced(likeFill.context)) {
                setHeartFillStatic(toLiked)
                return
            }
            if (likeFill.height == 0) {
                setHeartFillStatic(toLiked)
                return
            }
            val anim = android.animation.ValueAnimator.ofFloat(
                if (toLiked) 0f else 1f,
                if (toLiked) 1f else 0f
            )
            anim.duration = if (toLiked) MotionTokens.HEART_FILL_MS else MotionTokens.HEART_DRAIN_MS
            anim.interpolator = android.view.animation.DecelerateInterpolator(1.4f)
            anim.addUpdateListener { a ->
                val level = a.animatedValue as Float
                val h = likeFill.height
                val top = (h * (1f - level)).toInt()
                androidx.core.view.ViewCompat.setClipBounds(
                    likeFill,
                    android.graphics.Rect(0, top, likeFill.width, h)
                )
                // Swell while filling, plus a damped slosh wobble.
                val swell = 1f + 0.22f * Math.sin(level * Math.PI).toFloat()
                likeFill.scaleX = swell
                likeFill.scaleY = swell
                likeFill.rotation = if (toLiked) {
                    Math.sin(level * Math.PI * 2.2).toFloat() * 7f * (1f - level * 0.4f)
                } else {
                    Math.sin(level * Math.PI).toFloat() * -4f * level
                }
            }
            anim.addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    likeFill.tag = null
                    setHeartFillStatic(toLiked)
                }
            })
            likeFill.tag = anim
            if (toLiked) likeFill.visibility = View.VISIBLE
            anim.start()
        }

        /** Instagram-style big heart burst over the photo (double tap). */
        private fun showBurst(burst: ImageView) {
            if (Motion.isReduced(burst.context)) return
            burst.animate().cancel()
            burst.visibility = View.VISIBLE
            burst.alpha = 0.95f
            burst.scaleX = 0.45f
            burst.scaleY = 0.45f
            burst.animate()
                .scaleX(1.25f).scaleY(1.25f)
                .setDuration(MotionTokens.HEART_BURST_MS)
                .setInterpolator(android.view.animation.OvershootInterpolator(1.6f))
                .withEndAction {
                    burst.animate()
                        .alpha(0f)
                        .setDuration(MotionTokens.HEART_BURST_FADE_MS)
                        .withEndAction { burst.visibility = View.INVISIBLE }
                        .start()
                }
                .start()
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
