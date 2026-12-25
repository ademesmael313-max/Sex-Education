package com.sexeducation.app

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import coil.load

/**
 * Lightweight post rows used by the search results and bookmarks screens:
 * thumbnail, date and a three-line snippet. Tap opens the post (Telegram);
 * an optional delete button removes a bookmark.
 */
class SimplePostAdapter(
    private val showDelete: Boolean,
    private val onOpen: (Post) -> Unit,
    private val onDelete: ((Post) -> Unit)? = null
) : RecyclerView.Adapter<SimplePostAdapter.Holder>() {

    private val posts = mutableListOf<Post>()

    fun submit(list: List<Post>) {
        posts.clear()
        posts.addAll(list)
        notifyDataSetChanged()
    }

    fun remove(post: Post) {
        val index = posts.indexOfFirst { it.id == post.id }
        if (index >= 0) {
            posts.removeAt(index)
            notifyItemRemoved(index)
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_simple_post, parent, false)
        return Holder(view)
    }

    override fun getItemCount(): Int = posts.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val post = posts[position]
        holder.bind(post, showDelete, onOpen, onDelete)
    }

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        private val thumb: ImageView = view.findViewById(R.id.resultThumb)
        private val date: TextView = view.findViewById(R.id.resultDate)
        private val text: TextView = view.findViewById(R.id.resultText)
        private val delete: ImageButton = view.findViewById(R.id.resultDelete)

        fun bind(
            post: Post,
            showDelete: Boolean,
            onOpen: (Post) -> Unit,
            onDelete: ((Post) -> Unit)?
        ) {
            val firstPhoto = post.media.firstOrNull()
            if (firstPhoto == null) {
                thumb.visibility = View.GONE
            } else {
                thumb.visibility = View.VISIBLE
                thumb.load(firstPhoto.url) { crossfade(true); allowHardware(false) }
            }

            date.text = PostsAdapter.formatDate(post.dateIso) ?: "#${post.id}"
            text.text = post.textHtml?.let { TelegramParser.toPlainText(it) }
                ?: if (post.media.isNotEmpty()) "📎 ${post.media.size} media" else ""

            delete.visibility = if (showDelete) View.VISIBLE else View.GONE
            delete.setOnClickListener { onDelete?.invoke(post) }

            itemView.setOnClickListener { onOpen(post) }
        }
    }
}
