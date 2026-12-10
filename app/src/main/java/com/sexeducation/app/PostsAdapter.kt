package com.sexeducation.app

import android.text.Html
import android.text.method.LinkMovementMethod
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import coil.load
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Shows the list of posts, newest first, with a small loading footer while
 * fetching more. Post text supports links; images open the fullscreen photo
 * viewer with a shared-element transition.
 */
class PostsAdapter(
    private val onPostClick: (Post) -> Unit,
    private val onMediaClick: (Media, ImageView) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private val posts = mutableListOf<Post>()
    private var footerShown = false

    fun submit(list: List<Post>) {
        posts.clear()
        posts.addAll(list)
        notifyDataSetChanged()
    }

    fun append(list: List<Post>) {
        if (list.isEmpty()) return
        val start = posts.size
        posts.addAll(list)
        notifyItemRangeInserted(start, list.size)
    }

    fun showLoadingFooter(shown: Boolean) {
        if (shown == footerShown) return
        footerShown = shown
        if (shown) notifyItemInserted(posts.size) else notifyItemRemoved(posts.size)
    }

    fun oldestId(): Long? = posts.minOfOrNull { it.id }

    override fun getItemCount(): Int = posts.size + if (footerShown) 1 else 0

    override fun getItemViewType(position: Int): Int =
        if (position >= posts.size) TYPE_LOADING else TYPE_POST

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_LOADING) {
            LoadingViewHolder(inflater.inflate(R.layout.item_loading, parent, false))
        } else {
            PostViewHolder(inflater.inflate(R.layout.item_post, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        if (position >= posts.size) return
        val post = posts[position]
        if (holder is PostViewHolder) {
            holder.bind(post, onPostClick, onMediaClick)
        }
    }

    class LoadingViewHolder(view: View) : RecyclerView.ViewHolder(view)

    class PostViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val text: TextView = view.findViewById(R.id.postText)
        private val mediaContainer: LinearLayout = view.findViewById(R.id.postMedia)
        private val views: TextView = view.findViewById(R.id.postViews)
        private val date: TextView = view.findViewById(R.id.postDate)

        fun bind(
            post: Post,
            onPostClick: (Post) -> Unit,
            onMediaClick: (Media, ImageView) -> Unit
        ) {
            val context = itemView.context

            itemView.setOnClickListener { onPostClick(post) }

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
                views.visibility = View.GONE
            } else {
                views.visibility = View.VISIBLE
                views.text = post.views
            }

            date.text = formatDate(post.dateIso)
        }
    }

    companion object {
        private const val TYPE_POST = 0
        private const val TYPE_LOADING = 1

        fun formatDate(iso: String?): String? {
            if (iso.isNullOrBlank()) return null
            return try {
                OffsetDateTime.parse(iso)
                    .atZoneSameInstant(ZoneId.systemDefault())
                    .format(DateTimeFormatter.ofPattern("d MMM yyyy · HH:mm"))
            } catch (e: Exception) {
                iso
            }
        }
    }
}
