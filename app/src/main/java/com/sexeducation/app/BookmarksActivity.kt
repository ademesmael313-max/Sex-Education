package com.sexeducation.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

/** Saved posts: works fully offline, tap to open, trash icon to remove. */
class BookmarksActivity : AppCompatActivity() {

    private lateinit var recycler: RecyclerView
    private lateinit var emptyView: TextView
    private lateinit var adapter: SimplePostAdapter

    @Deprecated("Deprecated in Java")
    override fun finish() {
        super.finish()
        // Tab destination: pop with the subtle crossfade so back matches
        // how the tab was entered from the bottom bar.
        ZDepthTransitions.popAfterFinishAsTab(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_bookmarks)

        recycler = findViewById(R.id.bookmarksRecycler)
        emptyView = findViewById(R.id.bookmarksEmpty)

        adapter = SimplePostAdapter(
            showDelete = true,
            onOpen = { post ->
                try {
                    startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse("${ChannelConfig.CHANNEL_URL}/${post.id}"))
                    )
                } catch (e: Exception) {
                    finish()
                }
            },
            onDelete = { post ->
                AppHaptics.confirmSoft(findViewById(android.R.id.content))
                BookmarkStore.toggle(this, post)
                adapter.remove(post)
                if (adapter.itemCount == 0) emptyView.visibility = View.VISIBLE
                Toast.makeText(this, R.string.bookmark_removed, Toast.LENGTH_SHORT).show()
            }
        )

        findViewById<com.google.android.material.appbar.MaterialToolbar>(R.id.bookmarksToolbar)
            .setNavigationOnClickListener { finish() }

        recycler.layoutManager = LinearLayoutManager(this)
        recycler.adapter = adapter

        reload()
    }

    private fun reload() {
        val bookmarks = BookmarkStore.all(this)
        adapter.submit(bookmarks)
        emptyView.visibility = if (bookmarks.isEmpty()) View.VISIBLE else View.GONE
    }
}
