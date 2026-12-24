package com.sexeducation.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.textfield.TextInputEditText
import kotlinx.coroutines.launch

/**
 * Full-history search. The first time it opens it downloads the channel's
 * entire post history into the offline cache (with a progress hint), then
 * searches instantly as you type — offline included.
 */
class SearchActivity : AppCompatActivity() {

    private lateinit var recycler: RecyclerView
    private lateinit var emptyView: TextView
    private lateinit var progress: View
    private lateinit var input: TextInputEditText

    private val repo = ChannelRepository()
    private val resultsAdapter = SimplePostAdapter(showDelete = false, onOpen = { openPost(it) })

    /** (post, lowercase plain text) for fast matching. */
    private var searchable: List<Pair<Post, String>> = emptyList()

    private val debounce = Handler(Looper.getMainLooper())
    private var pendingSearch: Runnable? = null

    @Deprecated("Deprecated in Java")
    override fun finish() {
        super.finish()
        // Tab destination: pop with the subtle crossfade so back matches
        // how the tab was entered from the bottom bar.
        ZDepthTransitions.popAfterFinishAsTab(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_search)

        recycler = findViewById(R.id.searchRecycler)
        emptyView = findViewById(R.id.searchEmpty)
        progress = findViewById(R.id.searchProgress)
        input = findViewById(R.id.searchInput)

        findViewById<com.google.android.material.appbar.MaterialToolbar>(R.id.searchToolbar)
            .setNavigationOnClickListener { finish() }

        recycler.layoutManager = LinearLayoutManager(this)
        recycler.adapter = resultsAdapter

        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                runSearch(input.text?.toString().orEmpty())
                true
            } else false
        }
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit

            override fun afterTextChanged(s: Editable?) {
                pendingSearch?.let { debounce.removeCallbacks(it) }
                val runnable = Runnable { runSearch(s?.toString().orEmpty()) }
                pendingSearch = runnable
                debounce.postDelayed(runnable, 250)
            }
        })

        loadHistory()
    }

    /** Loads the cached history; fetches the rest of the channel if online. */
    private fun loadHistory() {
        progress.visibility = View.VISIBLE
        lifecycleScope.launch {
            val cached = FeedCache.load(this@SearchActivity)
            refreshSearchable(cached)

            // Try to complete the full history while online.
            var updated = cached
            try {
                val feed = repo.fetchFeed()
                if (feed.posts.isNotEmpty()) {
                    FeedCache.save(this@SearchActivity, feed.posts)
                    updated = FeedCache.load(this@SearchActivity)
                    refreshSearchable(updated)
                }
                var oldest = updated.minOfOrNull { it.id } ?: 0L
                var pages = 0
                while (oldest > 1 && pages < 80) {
                    val older = repo.fetchBefore(oldest - 1)
                    if (older.isEmpty()) break
                    FeedCache.save(this@SearchActivity, older)
                    updated = FeedCache.load(this@SearchActivity)
                    refreshSearchable(updated)
                    oldest = updated.minOfOrNull { it.id } ?: break
                    pages++
                }
            } catch (e: Exception) {
                // Offline: search whatever is cached.
                runOnUiThread {
                    findViewById<TextView>(R.id.searchProgressText).text =
                        getString(R.string.search_offline_note)
                }
            }
            runOnUiThread { progress.visibility = View.GONE }
        }
    }

    private fun refreshSearchable(posts: List<Post>) {
        searchable = posts.map { it to plainLower(it) }
    }

    private fun plainLower(post: Post): String =
        post.textHtml?.let { TelegramParser.toPlainText(it) }?.lowercase().orEmpty()

    private fun runSearch(rawQuery: String) {
        val query = rawQuery.trim().lowercase()
        if (query.isEmpty()) {
            resultsAdapter.submit(emptyList())
            emptyView.visibility = View.GONE
            return
        }
        val results = searchable.asSequence()
            .filter { it.second.contains(query) || it.first.id.toString().contains(query) }
            .map { it.first }
            .take(100)
            .toList()

        resultsAdapter.submit(results)
        if (results.isEmpty()) {
            emptyView.text = getString(R.string.search_empty, rawQuery.trim())
            emptyView.visibility = View.VISIBLE
        } else {
            emptyView.visibility = View.GONE
        }
    }

    private fun openPost(post: Post) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("${ChannelConfig.CHANNEL_URL}/${post.id}")))
        } catch (e: Exception) {
            finish()
        }
    }
}
