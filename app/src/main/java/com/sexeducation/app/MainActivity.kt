package com.sexeducation.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

class MainActivity : AppCompatActivity() {

    private lateinit var swipeRefresh: SwipeRefreshLayout
    private lateinit var recycler: RecyclerView
    private lateinit var emptyView: TextView
    private lateinit var adapter: PostsAdapter

    private val repo = ChannelRepository()

    private var loadingOlder = false
    private var reachedEnd = false

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* granted or not, the app still works */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        setSupportActionBar(findViewById(R.id.toolbar))

        swipeRefresh = findViewById(R.id.swipeRefresh)
        recycler = findViewById(R.id.recycler)
        emptyView = findViewById(R.id.emptyView)

        adapter = PostsAdapter { post -> openPost(post) }
        recycler.layoutManager = LinearLayoutManager(this)
        recycler.adapter = adapter

        swipeRefresh.setOnRefreshListener { refresh() }

        // Endless scrolling: load older posts when the user nears the bottom.
        recycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                if (dy <= 0 || loadingOlder || reachedEnd || adapter.itemCount == 0) return
                val lm = rv.layoutManager as LinearLayoutManager
                if (lm.findLastVisibleItemPosition() >= adapter.itemCount - 4) loadOlder()
            }
        })

        scheduleNewPostChecks()
        requestNotificationPermissionIfNeeded()
        refresh()
    }

    /** Loads the newest posts (pull-to-refresh / first open). */
    private fun refresh() {
        emptyView.visibility = View.GONE
        swipeRefresh.isRefreshing = true
        lifecycleScope.launch {
            try {
                val feed = repo.fetchFeed()
                supportActionBar?.title = feed.channelTitle ?: getString(R.string.app_name)
                adapter.submit(feed.posts)
                reachedEnd = false
                if (feed.posts.isEmpty()) {
                    emptyView.text = getString(R.string.error_no_posts)
                    emptyView.visibility = View.VISIBLE
                }
                // Posts seen in the app should not trigger a notification later.
                Tracker.markSeen(this@MainActivity, feed.posts)
            } catch (e: Exception) {
                if (adapter.itemCount == 0) {
                    emptyView.text = getString(R.string.error_load)
                    emptyView.visibility = View.VISIBLE
                } else {
                    Toast.makeText(this@MainActivity, R.string.error_load, Toast.LENGTH_SHORT).show()
                }
            } finally {
                swipeRefresh.isRefreshing = false
            }
        }
    }

    /** Loads the next (older) page of the channel history. */
    private fun loadOlder() {
        if (loadingOlder || reachedEnd) return
        val oldest = adapter.oldestId() ?: return
        loadingOlder = true
        adapter.showLoadingFooter(true)
        lifecycleScope.launch {
            try {
                val older = repo.fetchBefore(oldest - 1).filter { it.id < oldest }
                if (older.isEmpty()) {
                    reachedEnd = true
                    Toast.makeText(this@MainActivity, R.string.reached_beginning, Toast.LENGTH_SHORT).show()
                } else {
                    adapter.append(older)
                }
            } catch (e: Exception) {
                // Network hiccup while scrolling: just try again on the next scroll.
            } finally {
                loadingOlder = false
                adapter.showLoadingFooter(false)
            }
        }
    }

    private fun openPost(post: Post) {
        val url = "${ChannelConfig.CHANNEL_URL}/${post.id}"
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
            Toast.makeText(this, R.string.error_load, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_main, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean = when (item.itemId) {
        R.id.action_refresh -> {
            refresh()
            true
        }
        R.id.action_open -> {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ChannelConfig.CHANNEL_URL)))
            true
        }
        else -> super.onOptionsItemSelected(item)
    }

    /** Checks for new posts roughly every 15 minutes and shows a notification. */
    private fun scheduleNewPostChecks() {
        val request = PeriodicWorkRequestBuilder<NewPostWorker>(15, TimeUnit.MINUTES)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 5, TimeUnit.MINUTES)
            .build()

        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            NewPostWorker.UNIQUE_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
