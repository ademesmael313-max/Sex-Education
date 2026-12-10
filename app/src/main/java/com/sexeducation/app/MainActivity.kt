package com.sexeducation.app

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.animation.AnimationUtils
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityOptionsCompat
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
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
import com.facebook.shimmer.ShimmerFrameLayout
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.appbar.CollapsingToolbarLayout
import com.google.android.material.floatingactionbutton.FloatingActionButton
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

class MainActivity : AppCompatActivity() {

    private lateinit var appBar: AppBarLayout
    private lateinit var collapsingToolbar: CollapsingToolbarLayout
    private lateinit var channelDescription: TextView
    private lateinit var swipeRefresh: SwipeRefreshLayout
    private lateinit var recycler: RecyclerView
    private lateinit var shimmerLayout: ShimmerFrameLayout
    private lateinit var emptyView: View
    private lateinit var emptyText: TextView
    private lateinit var scrollToTopFab: FloatingActionButton
    private lateinit var adapter: PostsAdapter

    private val repo = ChannelRepository()

    private var loadingOlder = false
    private var reachedEnd = false
    private var fabShown = false
    private var firstSuccessfulLoad = true

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* granted or not, the app still works */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        setSupportActionBar(findViewById(R.id.toolbar))

        appBar = findViewById(R.id.appBar)
        collapsingToolbar = findViewById(R.id.collapsingToolbar)
        channelDescription = findViewById(R.id.channelDescription)
        swipeRefresh = findViewById(R.id.swipeRefresh)
        recycler = findViewById(R.id.recycler)
        shimmerLayout = findViewById(R.id.shimmerLayout)
        emptyView = findViewById(R.id.emptyView)
        emptyText = findViewById(R.id.emptyText)
        scrollToTopFab = findViewById(R.id.scrollToTopFab)

        adapter = PostsAdapter(
            onPostClick = { post -> openPost(post) },
            onMediaClick = { media, sharedView -> openPhoto(media, sharedView) }
        )
        recycler.layoutManager = LinearLayoutManager(this)
        recycler.adapter = adapter

        // Posts cascade in with a staggered fall-in animation on the first load.
        recycler.layoutAnimation =
            AnimationUtils.loadLayoutAnimation(this, R.anim.list_layout_controller)

        swipeRefresh.setColorSchemeResources(R.color.md_primary, R.color.md_tertiary)
        swipeRefresh.setOnRefreshListener { refresh() }

        scrollToTopFab.setOnClickListener {
            recycler.smoothScrollToPosition(0)
            appBar.setExpanded(true, true)
        }

        recycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                val lm = rv.layoutManager as LinearLayoutManager
                val firstVisible = lm.findFirstCompletelyVisibleItemPosition()

                // Show / hide the jump-to-top button with the FAB's own animation.
                if (dy > 4 && fabShown) {
                    scrollToTopFab.hide()
                    fabShown = false
                } else if (dy < -4 && !fabShown && firstVisible > 2) {
                    scrollToTopFab.show()
                    fabShown = true
                }
                if (firstVisible <= 1 && fabShown) {
                    scrollToTopFab.hide()
                    fabShown = false
                }

                // Endless scrolling: load older posts when the user nears the bottom.
                if (dy <= 0 || loadingOlder || reachedEnd || adapter.itemCount == 0) return
                if (lm.findLastVisibleItemPosition() >= adapter.itemCount - 4) loadOlder()
            }
        })

        startEmptyHeartPulse()
        scheduleNewPostChecks()
        requestNotificationPermissionIfNeeded()
        refresh()
    }

    /** Loads the newest posts (pull-to-refresh / first open). */
    private fun refresh() {
        emptyView.visibility = View.GONE
        val showShimmer = adapter.itemCount == 0
        if (showShimmer) {
            shimmerLayout.visibility = View.VISIBLE
            shimmerLayout.startShimmer()
        } else {
            swipeRefresh.isRefreshing = true
        }

        lifecycleScope.launch {
            try {
                val feed = repo.fetchFeed()
                collapsingToolbar.title = feed.channelTitle ?: getString(R.string.app_name)
                if (feed.channelDescription.isNullOrBlank()) {
                    channelDescription.visibility = View.GONE
                } else {
                    channelDescription.text = feed.channelDescription
                    channelDescription.visibility = View.VISIBLE
                }
                if (firstSuccessfulLoad) {
                    firstSuccessfulLoad = false
                    recycler.scheduleLayoutAnimation()
                }
                adapter.submit(feed.posts)
                reachedEnd = false
                if (feed.posts.isEmpty()) {
                    emptyText.text = getString(R.string.error_no_posts)
                    emptyView.visibility = View.VISIBLE
                }
                // Posts seen in the app should not trigger a notification later.
                Tracker.markSeen(this@MainActivity, feed.posts)
            } catch (e: Exception) {
                if (adapter.itemCount == 0) {
                    emptyText.text = getString(R.string.error_load)
                    emptyView.visibility = View.VISIBLE
                } else {
                    Toast.makeText(this@MainActivity, R.string.error_load, Toast.LENGTH_SHORT)
                        .show()
                }
            } finally {
                if (showShimmer) {
                    shimmerLayout.stopShimmer()
                    shimmerLayout.visibility = View.GONE
                }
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
                    Toast.makeText(this@MainActivity, R.string.reached_beginning, Toast.LENGTH_SHORT)
                        .show()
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

    /** Opens the fullscreen photo viewer, flying the image in from the feed. */
    private fun openPhoto(media: Media, sharedView: ImageView) {
        val intent = Intent(this, PhotoActivity::class.java)
            .putExtra(PhotoActivity.EXTRA_URL, media.url)
        val options = ActivityOptionsCompat
            .makeSceneTransitionAnimation(this, sharedView, media.url)
        try {
            startActivity(intent, options.toBundle())
        } catch (e: Exception) {
            // Fallback: open the image in the browser.
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(media.url)))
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

    /** Gently pulses the heart icon on the empty state. */
    private fun startEmptyHeartPulse() {
        val icon = findViewById<View>(R.id.emptyIcon)
        val pulse = ObjectAnimator.ofPropertyValuesHolder(
            icon,
            PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.15f),
            PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.15f)
        )
        pulse.duration = 800
        pulse.repeatCount = ObjectAnimator.INFINITE
        pulse.repeatMode = ObjectAnimator.REVERSE
        pulse.start()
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
