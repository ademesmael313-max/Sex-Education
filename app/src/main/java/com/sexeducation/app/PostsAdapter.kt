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
 * Every post card has an "AI Description" button at its bottom: the first tap
 * generates (and caches) a description via [AiDescriptionService], further
 * taps expand/collapse it with an animation.
 */
class PostsAdapter(
    private val context: Context,
    private val scope: CoroutineScope,
    private val aiService: AiDescriptionService,
    private val onPostClick: (Post) -> Unit,
    private val onMediaClick: (Media, ImageView) -> Unit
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
                    onPostClick = onPostClick,
                    onMediaClick = onMediaClick,
                    onDescribe = { handleDescribeClick(postHolder, row.post) }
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
                collapseViews(holder, animate = true)
            } else {
                expanded.add(post.id)
                expandViews(holder, cached, animate = true)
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

    private fun expandViews(holder: PostViewHolder, desc: AiDescriptionService.Description, animate: Boolean) {
        holder.aiDescriptionText.text = desc.text
        holder.aiDescriptionNote.visibility = if (desc.fromAi) View.GONE else View.VISIBLE
        if (animate) {
            TransitionManager.beginDelayedTransition(holder.itemView as ViewGroup, expandTransition())
        }
        holder.aiDescriptionContainer.visibility = View.VISIBLE
    }

    private fun collapseViews(holder: PostViewHolder, animate: Boolean) {
        if (animate) {
            TransitionManager.beginDelayedTransition(holder.itemView as ViewGroup, expandTransition())
        }
        holder.aiDescriptionContainer.visibility = View.GONE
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

        fun bind(
            post: Post,
            isNew: Boolean,
            desc: AiDescriptionService.Description?,
            expanded: Boolean,
            generating: Boolean,
            onPostClick: (Post) -> Unit,
            onMediaClick: (Media, ImageView) -> Unit,
            onDescribe: () -> Unit
        ) {
            val context = itemView.context

            itemView.setOnClickListener { onPostClick(post) }
            badgeNew.visibility = if (isNew) View.VISIBLE else View.GONE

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

            if (desc != null && expanded) {
                aiDescriptionText.text = desc.text
                aiDescriptionNote.visibility = if (desc.fromAi) View.GONE else View.VISIBLE
                aiDescriptionContainer.visibility = View.VISIBLE
            } else {
                aiDescriptionContainer.visibility = View.GONE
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
                image.setOnClickListener { onMediaClick(m, image) }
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
