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
import android.widget.ImageView
import android.widget.TextView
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
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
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
    private lateinit var filterChips: ChipGroup
    private lateinit var resumeCard: ResumeReadingCard
    private var resumeDismissedForSession = false
    private lateinit var searchInput: android.widget.EditText
    private lateinit var searchClear: android.widget.ImageButton
    private lateinit var suggestionsBox: android.view.View
    private lateinit var recentChips: ChipGroup
    private lateinit var suggestedChips: ChipGroup
    private lateinit var searchResultsCount: TextView
    private lateinit var clearFiltersButton: com.google.android.material.button.MaterialButton

    /** Collapses the expanded search bar before back pops anything. */
    private val collapseSearchOnBack =
        object : androidx.activity.OnBackPressedCallback(false) {
            override fun handleOnBackPressed() { collapseSearch() }
        }

    /** Debounce for search typing (responsive without thrashing state). */
    private val searchDebounce =
        android.os.Handler(android.os.Looper.getMainLooper())
    private lateinit var bottomNav: com.google.android.material.bottomnavigation.BottomNavigationView
    private lateinit var adapter: PostsAdapter

    private var postsLoaded = false

    private val repo = ChannelRepository()
    private val aiService = AiDescriptionService(this)
    private val translationService = TranslationService(this)
    private val audioPlayer by lazy {
        PostAudioPlayer(
            context = this,
            onSpeakingChanged = { postId -> adapter.onSpeakingChanged(postId) },
            onVoiceFallback = {
                AnimatedToast.show(this, R.string.tts_voice_fallback)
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
        try {
            installSplashScreen()
        } catch (t: Throwable) {
            // A splash/theme problem must never hide the report dialog.
            CrashReporter.log(this, "splash", t)
        }
        // Draw the teal header under the status bar; white status icons suit it
        // in both light and dark mode.
        try {
            enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
            )
        } catch (t: Throwable) {
            CrashReporter.log(this, "edge-to-edge", t)
        }
        super.onCreate(savedInstanceState)

        // Guarded inflation: a layout/theme problem on a specific device
        // used to close the app silently BEFORE the report offer could run.
        // Now it is recorded and the report dialog is still shown.
        var contentReady = false
        try {
            setContentView(R.layout.activity_main)
            contentReady = true
        } catch (t: Throwable) {
            CrashReporter.log(this, "inflation", t)
            showFallbackProblemScreen()
        }

        // Offer any previous crash report FIRST - before anything else can
        // fail - so a startup crash can never hide the report dialog.
        if (contentReady) {
            maybeOfferCrashReport()
        }

        try {
            if (contentReady) bootstrap()
        } catch (t: Throwable) {
            // Never crash-loop at startup: record it and let the user send it.
            CrashReporter.log(this, "startup", t)
            showStartupProblemDialog()
        }
    }

    /**
     * Last-resort screen when the main layout itself could not inflate on
     * this device: built from plain framework widgets (no app resources,
     * so it cannot fail the same way) with a one-tap report sender.
     */
    private fun showFallbackProblemScreen() {
        try {
            val pad = (20 * resources.displayMetrics.density).toInt()
            val root = android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                setGravity(android.view.Gravity.CENTER)
                setPadding(pad, pad, pad, pad)
            }
            root.addView(
                android.widget.TextView(this).apply {
                    text = "The app hit a startup problem on this phone.\nTap Send report once - it reaches the developer directly."
                    setPadding(0, 0, 0, pad)
                }
            )
            root.addView(
                android.widget.Button(this).apply {
                    text = "Send report"
                    setOnClickListener {
                        try {
                            sendReportToGitHub(CrashReporter.readReport(this@MainActivity))
                        } catch (e: Exception) {
                            // Already the last resort.
                        }
                    }
                }
            )
            setContentView(root)
            maybeOfferCrashReport()
        } catch (e: Exception) {
            // Nothing further can be done; the report is on disk for the
            // next launch or a manual export.
        }
    }

    /**
     * Everything the main screen sets up. Split out of onCreate so that a
     * startup problem is recorded and reported instead of crash-looping.
     */
    private fun bootstrap() {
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
        filterChips = findViewById(R.id.filterChips)
        resumeCard = findViewById(R.id.resumeCard)
        resumeCard.onDismissed = { resumeDismissedForSession = true }

        // --- morphing search bar ---------------------------------------------
        searchInput = findViewById(R.id.searchInput)
        searchClear = findViewById(R.id.searchClear)
        suggestionsBox = findViewById(R.id.suggestionsBox)
        recentChips = findViewById(R.id.recentChips)
        suggestedChips = findViewById(R.id.suggestedChips)
        searchResultsCount = findViewById(R.id.searchResultsCount)
        clearFiltersButton = findViewById(R.id.clearFiltersButton)
        wireSearchBar()
        wireEmptyStateSuggestions()

        // Expanded search collapses on back BEFORE the destination pops.
        onBackPressedDispatcher.addCallback(this, collapseSearchOnBack)

        findViewById<android.widget.ImageButton>(R.id.markAllReadButton).also { Springy.on(it) }
            .setOnClickListener { markAllRead() }

        // Instagram-style bottom navigation: Home / Search / Saved.
        bottomNav = findViewById(R.id.bottomNav)
        bottomNav.selectedItemId = R.id.tab_home
        bottomNav.setOnItemSelectedListener { item ->
            AppHaptics.selectionTick(bottomNav)
            when (item.itemId) {
                R.id.tab_home -> {
                    if (bottomNav.selectedItemId == R.id.tab_home) {
                        // Already home: scroll back to the top.
                        recycler.smoothScrollToPosition(0)
                        appBar.setExpanded(true, true)
                    }
                    true
                }
                R.id.tab_search -> {
                    switchTab(Intent(this, SearchActivity::class.java))
                    true
                }
                R.id.tab_saved -> {
                    switchTab(Intent(this, BookmarksActivity::class.java))
                    true
                }
                else -> false
            }
        }

        adapter = PostsAdapter(
            context = this,
            scope = lifecycleScope,
            aiService = aiService,
            translationService = translationService,
            onPostClick = { post, cardView -> openPost(post, cardView) },
            onMediaClick = { post, media, sharedView ->
                if (media.isVideo) openVideo(post.id) else openPhotoAlbum(post, media, sharedView)
            },
            onListen = { post, text, langTag ->
                if (text.isNotBlank()) audioPlayer.toggle(post.id, text, langTag)
            },
            onShare = { post -> sharePostAsCard(post) },
            onBookmark = { post -> toggleBookmark(post) },
            onLike = { post -> toggleLike(post) },
            onTagClick = { topic -> applyFilter(PostsAdapter.Filter.Topic(topic)) }
        )
        recycler.layoutManager = LinearLayoutManager(this)
        recycler.adapter = adapter

        // Older pages slide in from below; the first load uses the staggered
        // cascade from the layout animation.
        recycler.itemAnimator = SlideInItemAnimator()

        // Pulling past the last post stretches the gaps between the items
        // (rubber-band overscroll) instead of moving the list as a block.
        RubberBandEffect(recycler).attach()

        // First load: posts settle in as a capped staggered wave
        // (StaggeredEntrance handles reduced motion itself).

        // Source side of the container transform: captures the tapped card's
        // bounds so the detail screen can morph out of exactly that card.
        // The soft-snapshot variant can't crash on hardware-bitmap photos
        // (the capture draws on a software canvas).
        setExitSharedElementCallback(SoftSnapshotSharedElementCallback())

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

        Springy.on(scrollToTopFab)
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

    /** Shown when startup itself hit a problem (never instead of a crash). */
    private fun showStartupProblemDialog() {
        try {
            offerCrashReport(CrashReporter.readReport(this), R.string.startup_problem_message)
        } catch (e: Exception) {
            // Even the dialog failed - nothing more we can do here.
        }
    }

    /**
     * After a crash, the next launch offers to send the report. One tap opens
     * the browser on a prefilled GitHub issue (it lands in the project's
     * Issues, where the developer reads it); "Share / copy" is the fallback.
     * The report is cleared once the dialog is dismissed.
     */
    private fun maybeOfferCrashReport() {
        if (!CrashReporter.hasReport(this)) return
        offerCrashReport(CrashReporter.readReport(this), R.string.crash_report_message)
    }

    private fun offerCrashReport(report: String, messageRes: Int) {
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(R.string.crash_report_title)
            .setMessage(messageRes)
            .setPositiveButton(R.string.crash_report_send) { _, _ -> sendReportToGitHub(report) }
            .setNeutralButton(R.string.crash_report_share) { _, _ -> shareText(report) }
            .setNegativeButton(R.string.dismiss, null)
            .setOnDismissListener { CrashReporter.clear(this) }
            .show()
    }

    /**
     * Opens the browser on the project's "new issue" page with the report
     * prefilled - one tap on Submit and it reaches the developer. Falls back
     * to the share sheet when no browser is available.
     */
    private fun sendReportToGitHub(report: String) {
        try {
            val version = packageManager.getPackageInfo(packageName, 0).versionName ?: "?"
            val title = java.net.URLEncoder.encode("Crash report v$version", "UTF-8")
            val body = java.net.URLEncoder.encode(report.take(4000), "UTF-8")
            val url =
                "https://github.com/ademesmael313-max/Sex-Education/issues/new?title=$title&body=$body"
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
            shareText(report)
        }
    }

    private fun shareText(text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Sex Education crash report")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        try {
            startActivity(Intent.createChooser(intent, getString(R.string.crash_report_send)))
        } catch (e: Exception) {
            // No share target available.
        }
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
                    StaggeredEntrance.apply(recycler, System.identityHashCode(feed.posts))
                }
                adapter.submit(feed.posts)
                crossfadeIn()
                postsLoaded = true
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
                classifyTopics(feed.posts)
                rebuildFilterChips()
                updateFilterEmptyState()
            } catch (e: Exception) {
                if (adapter.itemCount == 0) {
                    // No connection (or the feed failed): fall back to the
                    // offline cache so the user can still read everything
                    // that was loaded before.
                    val cached = FeedCache.load(this@MainActivity)
                    if (cached.isNotEmpty()) {
                        if (firstSuccessfulLoad) {
                            firstSuccessfulLoad = false
                            StaggeredEntrance.apply(recycler, System.identityHashCode(cached))
                        }
                        adapter.submit(cached)
                        crossfadeIn()
                        postsLoaded = true
                        offlineBanner.visibility = View.VISIBLE
                        classifyTopics(cached)
                        rebuildFilterChips()
                    } else {
                        emptyText.text = getString(R.string.error_load)
                        emptyView.visibility = View.VISIBLE
                    }
                } else {
                    AnimatedToast.show(this@MainActivity, R.string.error_load)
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
                    AnimatedToast.show(this@MainActivity, R.string.reached_beginning)
                } else {
                    (recycler.itemAnimator as? SlideInItemAnimator)?.beginBatch(older.size)
                    adapter.append(older)
                    // Older pages are part of the offline history too.
                    FeedCache.save(this@MainActivity, older)
                    classifyTopics(older)
                    rebuildFilterChips()
                }
            } catch (e: Exception) {
                // Network hiccup while scrolling: just try again on the next scroll.
            } finally {
                loadingOlder = false
                adapter.showLoadingFooter(false)
            }
        }
    }

    /**
     * Opens a hierarchical sub-screen (Settings and future module
     * sub-screens) with the Shared Axis Z-depth transition: the new screen
     * rises gently toward the viewer while this layer recedes in depth —
     * stepping deeper into a focused plane, never a horizontal sweep.
     * Reduced motion falls back to a clean crossfade.
     */
    private fun openScreen(intent: Intent) {
        ZDepthTransitions.launch(this, intent)
    }

    /** Switches a bottom-nav tab with a quick crossfade (no slide, tab feel). */
    private fun switchTab(intent: Intent) {
        startActivity(intent)
        @Suppress("DEPRECATION")
        overridePendingTransition(R.anim.fade_quick_in, R.anim.fade_quick_out)
    }

    /** Likes (or un-likes) a post; personal likes stored on the device. */
    private fun toggleLike(post: Post) {
        LikeStore.toggle(this, post.id)
        adapter.refreshLikes()
        adapter.notifyRowChanged(post.id)
    }

    /** Content crossfades in (300ms) when it replaces the shimmer skeleton. */
    private fun crossfadeIn() {
        if (Motion.isReduced(this)) return
        recycler.alpha = 0f
        recycler.animate()
            .alpha(1f)
            .setDuration(MotionTokens.DURATION_MEDIUM)
            .setInterpolator(android.view.animation.DecelerateInterpolator(1.2f))
            .start()
    }

    /** Guards against double-taps launching the morph twice. */
    private var lastCardLaunchAt = 0L

    /**
     * Opens a post's detail screen with a container transform: the tapped
     * card surface expands seamlessly into the fullscreen detail surface
     * (bounds, corner radius and color morph together — no cut, no fade of
     * the container). Falls back to the Telegram post if anything fails.
     */
    private fun openPost(post: Post, cardView: View?, resumeProgress: Float = -1f) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastCardLaunchAt < MotionTokens.NAVIGATION_GUARD_MS) return
        lastCardLaunchAt = now

        markPostRead(post)
        val intent = Intent(this, PostDetailActivity::class.java)
            .putExtra(PostDetailActivity.EXTRA_POST_ID, post.id)
            .also { if (resumeProgress >= 0f) it.putExtra(PostDetailActivity.EXTRA_RESUME_PROGRESS, resumeProgress) }
        val options = if (cardView != null) {
            // The card's transitionName is the container key set in the
            // adapter bind — the detail root uses the very same key.
            cardView.transitionName = PostTransitionKeys.container(post.id)
            ActivityOptionsCompat.makeSceneTransitionAnimation(
                this, cardView, PostTransitionKeys.container(post.id)
            )
        } else {
            null
        }
        try {
            startActivity(intent, options?.toBundle())
        } catch (e: Exception) {
            try {
                startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse("${ChannelConfig.CHANNEL_URL}/${post.id}"))
                )
            } catch (e2: Exception) {
                AnimatedToast.show(this, R.string.error_load)
            }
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
                loader.enqueue(
                ImageRequest.Builder(this)
                    .data(media.url)
                    // Keep the memory cache free of hardware bitmaps: they
                    // can't be drawn by the shared-element snapshot capture.
                    .allowHardware(false)
                    .build()
            )
            }
    }

    /** Opens the in-app video player for a post's video. */
    private fun openVideo(postId: Long) {
        adapter.allPosts().firstOrNull { it.id == postId }?.let { markPostRead(it) }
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
        markPostRead(post)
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

    // --- feed filters & unread tracking ----------------------------------

    private fun applyFilter(filter: PostsAdapter.Filter) {
        adapter.setFilter(filter)
        rebuildFilterChips()
        updateFilterEmptyState()
    }

    // --- morphing search bar --------------------------------------------------

    /** Safe, evergreen queries shown as suggestion chips. */
    private val safeSuggestions = listOf("Consent", "Contraception", "STIs", "PrEP", "Puberty")

    private fun wireSearchBar() {
        // The whole row opens the surface; focusing the field does the same
        // (the pill is the field in its collapsed state).
        findViewById<android.view.View>(R.id.searchRow).setOnClickListener { expandSearch() }
        searchInput.setOnFocusChangeListener { _, hasFocus -> if (hasFocus) expandSearch() }

        searchInput.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(p0: CharSequence?, p1: Int, p2: Int, p3: Int) {}
            override fun onTextChanged(p0: CharSequence?, p1: Int, p2: Int, p3: Int) {}

            override fun afterTextChanged(text: android.text.Editable?) {
                val q = text?.toString().orEmpty()
                searchClear.visibility = if (q.isBlank()) View.GONE else View.VISIBLE
                // Debounced live filtering: the feed reflows in place.
                searchDebounce.removeCallbacksAndMessages(null)
                searchDebounce.postDelayed({ applyQuery(q) }, 200)
            }
        })

        searchInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) {
                val q = searchInput.text?.toString()?.trim().orEmpty()
                if (q.isNotBlank()) RecentQueries.add(this, q)
                AppHaptics.confirmSoft(searchInput)
                searchInput.clearFocus()
                hideKeyboard()
                rebuildSuggestionChips()
                true
            } else {
                false
            }
        }

        searchClear.setOnClickListener {
            AppHaptics.selectionTick(it)
            searchInput.setText("")
            applyQuery("")
        }

        rebuildSuggestionChips()
    }

    /** Expands the pill into the search surface with a calm bounds morph. */
    private fun expandSearch() {
        if (suggestionsBox.visibility == View.VISIBLE) return
        beginSearchMorph(MotionTokens.DURATION_MEDIUM)
        suggestionsBox.visibility = View.VISIBLE
        rebuildSuggestionChips()
        searchInput.requestFocus()
        collapseSearchOnBack.isEnabled = true
    }

    /** Collapses back to the pill; focus and IME leave calmly. */
    private fun collapseSearch() {
        if (suggestionsBox.visibility != View.VISIBLE) {
            collapseSearchOnBack.isEnabled = false
            return
        }
        beginSearchMorph(MotionTokens.DURATION_SHORT)
        suggestionsBox.visibility = View.GONE
        searchInput.clearFocus()
        hideKeyboard()
        collapseSearchOnBack.isEnabled = false
    }

    /** Bounds + fade morph of the search card (the calm surface change). */
    private fun beginSearchMorph(duration: Long) {
        if (Motion.isReduced(this)) return
        // suggestionsBox -> its ChipGroup parents -> card content -> card.
        var parent: android.view.ViewGroup? = suggestionsBox.parent as? android.view.ViewGroup
        repeat(3) { parent = parent?.parent as? android.view.ViewGroup }
        parent?.let {
            android.transition.TransitionManager.beginDelayedTransition(
                it,
                android.transition.AutoTransition().apply {
                    this.duration = duration
                    interpolator = android.view.animation.DecelerateInterpolator(1.2f)
                }
            )
        }
    }

    private fun hideKeyboard() {
        try {
            val imm = getSystemService(android.view.inputmethod.InputMethodManager::class.java)
            imm?.hideSoftInputFromWindow(searchInput.windowToken, 0)
        } catch (e: Exception) {
            // Best-effort.
        }
    }

    private fun rebuildSuggestionChips() {
        recentChips.removeAllViews()
        val recents = RecentQueries.all(this)
        findViewById<TextView>(R.id.recentLabel)?.visibility =
            if (recents.isEmpty()) View.GONE else View.VISIBLE
        for (q in recents) {
            recentChips.addView(queryChip(q) {
                searchInput.setText(q)
                searchInput.setSelection(q.length)
                applyQuery(q)
            })
        }
        suggestedChips.removeAllViews()
        for (q in safeSuggestions) {
            suggestedChips.addView(queryChip(q) {
                searchInput.setText(q)
                searchInput.setSelection(q.length)
                applyQuery(q)
                RecentQueries.add(this, q)
            })
        }
    }

    private fun queryChip(label: String, onClick: () -> Unit): Chip = Chip(this).apply {
        text = label
        isCheckable = false
        chipStrokeWidth = 0f
        textSize = 12f
        Springy.on(this, pressScale = 0.93f)
        setOnClickListener {
            AppHaptics.selectionTick(this)
            onClick()
        }
    }

    /** Applies the query instantly and reports the count politely. */
    private fun applyQuery(q: String) {
        adapter.setQuery(q)
        searchResultsCount.text =
            getString(R.string.search_results_count, adapter.itemCount)
        updateFilterEmptyState()
    }

    /** Suggested topic chips + clear action on the "no results" state. */
    private fun wireEmptyStateSuggestions() {
        clearFiltersButton.setOnClickListener {
            AppHaptics.confirmSoft(it)
            searchInput.setText("")
            applyQuery("")
            collapseSearch()
            applyFilter(PostsAdapter.Filter.All)
        }
        val group = findViewById<ChipGroup>(R.id.emptySuggestions)
        for (topic in listOf("consent", "contraception", "sti")) {
            val chip = Chip(this).apply {
                text = TopicStore.displayName(this@MainActivity, topic)
                isCheckable = false
                chipStrokeWidth = 0f
                textSize = 12f
                Springy.on(this, pressScale = 0.93f)
                setOnClickListener {
                    AppHaptics.selectionTick(this)
                    applyFilter(PostsAdapter.Filter.Topic(topic))
                }
            }
            group.addView(chip)
        }
    }

    /** Rebuilds the chip bar (All / Unread·N / topics) from adapter data. */
    /** Quiet resume card: last opened lesson, mid-read or bookmarked. */
    private fun refreshResumeCard() {
        val last = LessonProgressRepository.lastOpened(this)
        val show = last != null && !resumeDismissedForSession &&
            (last.safeProgress in 0.02f..0.98f || last.isBookmarked)
        val post = last?.let { l ->
            adapter.allPosts().firstOrNull { it.id == l.lessonId.toLong() }
        }
        val visible = if (show && post != null) {
            val neutral = PrivacyPreferences.isRecentsHidden(this)
            val category = TopicStore.tags(this, post.id).orEmpty().firstOrNull()
            resumeCard.bind(
                compactTitleFor(post),
                TopicStore.displayName(this, category ?: ""),
                last.safeProgress,
                neutral
            )
            resumeCard.onOpen = { openPost(post, null, last.safeProgress) }
            true
        } else {
            false
        }
        android.transition.TransitionManager.beginDelayedTransition(
            resumeCard.parent as android.view.ViewGroup,
            android.transition.AutoTransition().apply {
                duration = if (Motion.isReduced(this@MainActivity)) 120L
                else MotionTokens.DURATION_MEDIUM
            }
        )
        resumeCard.visibility = if (visible) android.view.View.VISIBLE else android.view.View.GONE
    }

    /** Card title: topic display name, else the formatted date. */
    private fun compactTitleFor(post: Post): String {
        val topic = TopicStore.tags(this, post.id).orEmpty().firstOrNull()
        return if (topic != null) {
            TopicStore.displayName(this, topic)
        } else {
            PostsAdapter.formatDate(post.dateIso) ?: "#${post.id}"
        }
    }

    private fun rebuildFilterChips() {
        filterChips.removeAllViews()
        val current = adapter.currentFilter()

        // All
        filterChips.addView(chip(getString(R.string.filter_all), current is PostsAdapter.Filter.All) {
            applyFilter(PostsAdapter.Filter.All)
        })

        // Revisit later (gentle check-in)
        val revisitCount = LessonProgressRepository.revisitIds(this).size
        filterChips.addView(
            chip(
                getString(R.string.filter_revisit) + if (revisitCount > 0) " · $revisitCount" else "",
                current is PostsAdapter.Filter.Revisit
            ) {
                applyFilter(PostsAdapter.Filter.Revisit)
            }
        )

        // Unread (with count)
        val unread = adapter.unreadCount()
        filterChips.addView(
            chip(
                getString(R.string.filter_unread) + if (unread > 0) " · $unread" else "",
                current is PostsAdapter.Filter.Unread
            ) {
                applyFilter(PostsAdapter.Filter.Unread)
            }
        )

        // Topic chips (top 8 topics present in the loaded feed)
        for ((topic, count) in adapter.topicCounts().take(8)) {
            val label = TopicStore.displayName(this, topic) + " · $count"
            filterChips.addView(
                chip(label, current is PostsAdapter.Filter.Topic && current.topic == topic) {
                    applyFilter(PostsAdapter.Filter.Topic(topic))
                }
            )
        }
    }

    private fun chip(label: String, checked: Boolean, onClick: () -> Unit): Chip {
        return Chip(this).apply {
            text = label
            isCheckable = true
            isChecked = checked
            Springy.on(this, pressScale = 0.93f)
            setOnClickListener {
                AppHaptics.selectionTick(this)
                onClick()
            }
        }
    }

    /** Friendly empty state when a filter shows nothing. */
    private fun updateFilterEmptyState() {
        val filter = adapter.currentFilter()
        val queryActive = adapter.hasActiveQuery()
        val noMatches = postsLoaded && adapter.itemCount == 0 && adapter.allPosts().isNotEmpty()
        if (noMatches && (queryActive || filter !is PostsAdapter.Filter.All)) {
            emptyText.text = when {
                queryActive -> getString(R.string.search_no_results)
                filter is PostsAdapter.Filter.Unread -> getString(R.string.caught_up)
                filter is PostsAdapter.Filter.Topic -> getString(R.string.filter_no_topic)
                else -> return
            }
            emptyView.visibility = View.VISIBLE
            clearFiltersButton.visibility = View.VISIBLE
            findViewById<ChipGroup>(R.id.emptySuggestions).visibility = View.VISIBLE
        } else if (postsLoaded && adapter.allPosts().isNotEmpty()) {
            emptyView.visibility = View.GONE
        }
    }

    /** Marks a post read and refreshes badges / chips / the Unread filter. */
    private fun markPostRead(post: Post) {
        if (!ReadStore.isUnread(this, post)) return
        ReadStore.markRead(this, post)
        rebuildFilterChips()
        if (adapter.currentFilter() is PostsAdapter.Filter.Unread) {
            adapter.refresh()
            updateFilterEmptyState()
        } else {
            adapter.notifyRowChanged(post.id)
        }
    }

    private fun markAllRead() {
        AppHaptics.milestone(bottomNav)
        ReadStore.markAllRead(this, adapter.allPosts())
        if (adapter.currentFilter() is PostsAdapter.Filter.Unread) {
            adapter.refresh()
        } else {
            adapter.notifyDataSetChanged()
        }
        rebuildFilterChips()
        updateFilterEmptyState()
    }

    /** Classifies untagged posts (Gemini or offline) in the background. */
    private fun classifyTopics(posts: List<Post>) {
        if (TopicStore.tags(this, posts.firstOrNull()?.id ?: -1L) != null &&
            posts.all { TopicStore.tags(this, it.id) != null }
        ) return
        lifecycleScope.launch {
            try {
                TopicClassifier.classify(this@MainActivity, posts)
                runOnUiThread {
                    adapter.notifyDataSetChanged()
                    rebuildFilterChips()
                }
            } catch (e: Exception) {
                // Classification is best-effort.
            }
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
                AnimatedToast.show(this@MainActivity, R.string.share_failed)
            }
        }
    }

    /** Bookmarks (or un-bookmarks) a post. */
    private fun toggleBookmark(post: Post) {
        val added = BookmarkStore.toggle(this, post)
        adapter.refreshBookmarks()
        adapter.notifyDataSetChanged()
        AnimatedToast.show(
            this,
            if (added) getString(R.string.bookmark_added) else getString(R.string.bookmark_removed),
            if (added) AnimatedToast.Type.SUCCESS else AnimatedToast.Type.NEUTRAL
        )
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_main, menu)
        // Quick exit stays hidden if the user turned it off in Settings.
        menu.findItem(R.id.action_quick_exit)?.isVisible =
            PrivacyPreferences.isQuickExitEnabled(this)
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
        R.id.action_quick_exit -> {
            // Calm 140ms fade to the neutral notes screen; everything
            // below keeps its state and restores exactly.
            AppHaptics.confirmSoft(findViewById(R.id.toolbar))
            val intent = Intent(this, DiscreetActivity::class.java)
            startActivity(intent)
            @Suppress("DEPRECATION")
            overridePendingTransition(R.anim.quick_exit_in, R.anim.quick_exit_out)
            true
        }
        R.id.action_reflect -> {
            // "Ask yourself": private reflection deck with flippable cards.
            ZDepthTransitions.launch(this, Intent(this, ReflectionActivity::class.java))
            true
        }
        R.id.action_methods -> {
            // Contraception explorer: filterable method comparison with
            // animated typical/perfect-use bars and a two-method sheet.
            ZDepthTransitions.launch(this, Intent(this, ContraceptionExplorerActivity::class.java))
            true
        }
        R.id.action_scenarios -> {
            // "What happens next?": branching decision practice with calm
            // step transitions and rewindable paths.
            ZDepthTransitions.launch(this, Intent(this, ScenarioActivity::class.java))
            true
        }
        R.id.action_quiz -> {
            // Self-check quiz: comprehension checks + the myth/fact deck.
            ZDepthTransitions.launch(this, Intent(this, QuizActivity::class.java))
            true
        }
        R.id.action_settings -> {
            openScreen(Intent(this, SettingsActivity::class.java))
            true
        }
        R.id.action_search -> {
            switchTab(Intent(this, SearchActivity::class.java))
            true
        }
        R.id.action_bookmarks -> {
            switchTab(Intent(this, BookmarksActivity::class.java))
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

    override fun onResume() {
        super.onResume()
        // Gentle progress: the resume card + revisit filter follow whatever
        // happened in the last reading session.
        adapter.setRevisitIds(LessonProgressRepository.revisitIds(this))
        refreshResumeCard()
    }

    override fun onStart() {
        super.onStart()
        // Reflect bookmark/like changes made on other screens.
        adapter.refreshBookmarks()
        adapter.refreshLikes()
        adapter.notifyDataSetChanged()
        bottomNav.selectedItemId = R.id.tab_home
        if (AppLock.isEnabled(this) && !AppLock.unlocked && !isFinishing) {
            startActivity(Intent(this, LockActivity::class.java))
        }
    }

    /** Generates descriptions for every post currently loaded in the feed. */
    private fun describeAllPosts() {
        lifecycleScope.launch {
            AnimatedToast.show(this@MainActivity, R.string.ai_describe_all_started)
            adapter.ensureDescriptions()
            AnimatedToast.show(this@MainActivity, R.string.ai_describe_all_done, AnimatedToast.Type.SUCCESS)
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

