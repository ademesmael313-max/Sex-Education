package com.sexeducation.app

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.WindowManager
import android.view.animation.AnimationUtils
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityOptionsCompat
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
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
import coil.Coil
import coil.request.ImageRequest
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
    private lateinit var offlineBanner: TextView
    private lateinit var adapter: PostsAdapter

    private val repo = ChannelRepository()
    private val aiService = AiDescriptionService(this)
    private val translationService = TranslationService(this)
    private val audioPlayer by lazy {
        PostAudioPlayer(
            context = this,
            onSpeakingChanged = { postId -> adapter.onSpeakingChanged(postId) },
            onVoiceFallback = {
                Toast.makeText(this, R.string.tts_voice_fallback, Toast.LENGTH_LONG).show()
            }
        )
    }

    private var loadingOlder = false
    private var reachedEnd = false
    private var fabShown = false
    private var firstSuccessfulLoad = true

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* granted or not, the app still works */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        // Draw the teal header under the status bar; white status icons suit it
        // in both light and dark mode.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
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
        offlineBanner = findViewById(R.id.offlineBanner)

        adapter = PostsAdapter(
            context = this,
            scope = lifecycleScope,
            aiService = aiService,
            translationService = translationService,
            onPostClick = { post -> openPost(post) },
            onMediaClick = { post, media, sharedView ->
                if (media.isVideo) openVideo(post.id) else openPhotoAlbum(post, media, sharedView)
            },
            onListen = { post, text, langTag ->
                if (text.isNotBlank()) audioPlayer.toggle(post.id, text, langTag)
            },
            onShare = { post -> sharePostAsCard(post) },
            onBookmark = { post -> toggleBookmark(post) }
        )
        recycler.layoutManager = LinearLayoutManager(this)
        recycler.adapter = adapter

        // Older pages slide in from below; the first load uses the staggered
        // cascade from the layout animation.
        recycler.itemAnimator = SlideInItemAnimator()

        // Posts cascade in with a staggered fall-in animation on the first load.
        recycler.layoutAnimation =
            AnimationUtils.loadLayoutAnimation(this, R.anim.list_layout_controller)

        applyWindowInsets()

        // Privacy: hide the app content from screenshots/recents while the
        // app lock is on, and re-lock whenever the app goes to the background.
        if (AppLock.isEnabled(this)) {
            window.setFlags(
                WindowManager.LayoutParams.FLAG_SECURE,
                WindowManager.LayoutParams.FLAG_SECURE
            )
        }
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStop(owner: LifecycleOwner) {
                if (AppLock.isEnabled(this@MainActivity)) AppLock.unlocked = false
                audioPlayer.stop()
            }
        })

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
                // What was already seen before this refresh? Posts newer than
                // that get a "NEW" badge so returning readers spot them fast.
                val previouslySeenId = Tracker.lastSeenId(this@MainActivity)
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
                val unseenFrom = if (previouslySeenId >= 0) previouslySeenId + 1 else null
                adapter.submit(feed.posts, unseenFrom)
                reachedEnd = false
                offlineBanner.visibility = View.GONE
                // Save this page for offline reading.
                FeedCache.save(this@MainActivity, feed.posts)
                prefetchImages(feed.posts)
                if (feed.posts.isEmpty()) {
                    emptyText.text = getString(R.string.error_no_posts)
                    emptyView.visibility = View.VISIBLE
                }
                // Posts seen in the app should not trigger a notification later.
                Tracker.markSeen(this@MainActivity, feed.posts)
            } catch (e: Exception) {
                if (adapter.itemCount == 0) {
                    // No connection (or the feed failed): fall back to the
                    // offline cache so the user can still read everything
                    // that was loaded before.
                    val cached = FeedCache.load(this@MainActivity)
                    if (cached.isNotEmpty()) {
                        if (firstSuccessfulLoad) {
                            firstSuccessfulLoad = false
                            recycler.scheduleLayoutAnimation()
                        }
                        adapter.submit(cached)
                        offlineBanner.visibility = View.VISIBLE
                    } else {
                        emptyText.text = getString(R.string.error_load)
                        emptyView.visibility = View.VISIBLE
                    }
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

    /** Edge-to-edge: keep the list and the FAB clear of the navigation bar. */
    private fun applyWindowInsets() {
        val baseBottomPadding = recycler.paddingBottom
        val baseFabMargin = (16 * resources.displayMetrics.density).toInt()
        val root = findViewById<View>(R.id.root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            recycler.setPadding(
                recycler.paddingLeft,
                recycler.paddingTop,
                recycler.paddingRight,
                baseBottomPadding + nav
            )
            val lp = scrollToTopFab.layoutParams
            if (lp is androidx.coordinatorlayout.widget.CoordinatorLayout.LayoutParams) {
                lp.bottomMargin = baseFabMargin + nav
                scrollToTopFab.layoutParams = lp
            }
            WindowInsetsCompat.CONSUMED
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
                    // Older pages are part of the offline history too.
                    FeedCache.save(this@MainActivity, older)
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

    /** Preloads the first photos into the disk cache (skipped in data saver). */
    private fun prefetchImages(posts: List<Post>) {
        if (AppSettings.isDataSaver(this)) return
        val loader = Coil.imageLoader(this)
        posts.asSequence()
            .flatMap { it.media.asSequence() }
            .take(12)
            .forEach { media ->
                loader.enqueue(ImageRequest.Builder(this).data(media.url).build())
            }
    }

    /** Opens the in-app video player for a post's video. */
    private fun openVideo(postId: Long) {
        try {
            startActivity(
                Intent(this, VideoPlayerActivity::class.java)
                    .putExtra(VideoPlayerActivity.EXTRA_POST_ID, postId)
            )
            @Suppress("DEPRECATION")
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        } catch (e: Exception) {
            // Fallback: open the post in Telegram.
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("${ChannelConfig.CHANNEL_URL}/$postId")))
        }
    }

    /** Opens the fullscreen photo viewer (album swipe) from a tapped photo. */
    private fun openPhotoAlbum(post: Post, media: Media, sharedView: ImageView) {
        val photoUrls = ArrayList(post.media.filter { !it.isVideo }.map { it.url })
        if (photoUrls.isEmpty()) photoUrls.add(media.url)
        val index = photoUrls.indexOf(media.url).coerceAtLeast(0)
        val intent = Intent(this, PhotoActivity::class.java)
            .putStringArrayListExtra(PhotoActivity.EXTRA_URLS, photoUrls)
            .putExtra(PhotoActivity.EXTRA_START_INDEX, index)
            .putExtra(PhotoActivity.EXTRA_TRANSITION_NAME, media.url)
        val options = ActivityOptionsCompat
            .makeSceneTransitionAnimation(this, sharedView, media.url)
        try {
            startActivity(intent, options.toBundle())
        } catch (e: Exception) {
            // Fallback: open the image in the browser.
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(media.url)))
        }
    }

    /** Renders the post as a branded share card and opens the share sheet. */
    private fun sharePostAsCard(post: Post) {
        lifecycleScope.launch {
            try {
                val card = ShareCard.render(this@MainActivity, post)
                val uri = androidx.core.content.FileProvider.getUriForFile(
                    this@MainActivity,
                    "$packageName.fileprovider",
                    card
                )
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_TEXT, "${ChannelConfig.CHANNEL_URL}/${post.id}")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(Intent.createChooser(share, getString(R.string.share_post)))
            } catch (e: Exception) {
                Toast.makeText(this@MainActivity, R.string.share_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }

    /** Bookmarks (or un-bookmarks) a post. */
    private fun toggleBookmark(post: Post) {
        val added = BookmarkStore.toggle(this, post)
        adapter.refreshBookmarks()
        adapter.notifyDataSetChanged()
        Toast.makeText(
            this,
            if (added) R.string.bookmark_added else R.string.bookmark_removed,
            Toast.LENGTH_SHORT
        ).show()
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
        R.id.action_settings -> {
            startActivity(Intent(this, SettingsActivity::class.java))
            true
        }
        R.id.action_search -> {
            startActivity(Intent(this, SearchActivity::class.java))
            true
        }
        R.id.action_bookmarks -> {
            startActivity(Intent(this, BookmarksActivity::class.java))
            true
        }
        R.id.action_describe_all -> {
            describeAllPosts()
            true
        }
        else -> super.onOptionsItemSelected(item)
    }

    override fun onDestroy() {
        audioPlayer.shutdown()
        super.onDestroy()
    }

    override fun onStart() {
        super.onStart()
        // Reflect bookmark changes made in the bookmarks screen.
        adapter.refreshBookmarks()
        adapter.notifyDataSetChanged()
        if (AppLock.isEnabled(this) && !AppLock.unlocked && !isFinishing) {
            startActivity(Intent(this, LockActivity::class.java))
        }
    }

    /** Generates descriptions for every post currently loaded in the feed. */
    private fun describeAllPosts() {
        lifecycleScope.launch {
            Toast.makeText(this@MainActivity, R.string.ai_describe_all_started, Toast.LENGTH_SHORT).show()
            adapter.ensureDescriptions()
            Toast.makeText(this@MainActivity, R.string.ai_describe_all_done, Toast.LENGTH_SHORT).show()
        }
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
