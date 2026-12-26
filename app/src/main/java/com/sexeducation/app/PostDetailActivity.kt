package com.sexeducation.app

import android.content.Intent
import android.graphics.Color
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.text.Html
import android.text.method.LinkMovementMethod
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityOptionsCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import coil.load
import com.google.android.material.chip.Chip
import com.google.android.material.transition.platform.MaterialContainerTransform
import kotlinx.coroutines.launch

/**
 * Post detail screen — the calm reading surface a feed card expands into.
 *
 * Entering: a MaterialContainerTransform (the View-system sibling of
 * Compose's sharedBounds container transform) morphs the tapped card's
 * bounds, corner radius (24dp -> 0dp) and container color into this
 * fullscreen surface, while the card's content and this screen's content
 * crossfade inside the moving container — one continuous surface, no cut,
 * no fade of the container itself. Back reverses the same transform toward
 * the originating card.
 *
 * All specs come from [MotionTokens] (near-critical damping, no bounce) so
 * the motion reads as calm and trustworthy — fitting for the subject matter.
 */
class PostDetailActivity : AppCompatActivity() {

    private var post: Post? = null

    /** Organic glossary / myth-vs-fact sheet (created lazily). */
    private val glossarySheet by lazy { GlossaryBottomSheet(this) }

    /** Scroll-linked collapsing hero + translucent pinned bar. */
    private var collapsingHeader: CollapsingHeroHeader? = null
    private var contentTopInsetNeeded = false
    private var statusBarHeight = 0

    /** Adaptive topic tint of this post (drives surface + morph colors). */
    private var topicTint: Int? = null

    /** Offline read-aloud controller (system TTS, paragraph queue). */
    private var ttsController: LessonTtsController? = null
    private lateinit var audioPlayerView: AudioMiniPlayerView
    private lateinit var tocScrubber: FloatingTocScrubber
    private lateinit var scrollHost: ScrollView

    // Gentle reading-progress telemetry (throttled repository writes).
    private var progressWired = false
    private var lastRatio = 0f
    private var lastSection = 0
    private var resumeTargetProgress = -1f
    private val hideSavedNote = Runnable {
        val note = findViewById<TextView?>(R.id.checkInSaved) ?: return@Runnable
        note.animate().alpha(0f).setDuration(200L).start()
    }
    private val tocBackCallback = object : androidx.activity.OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            tocScrubber.collapse()
        }
    }
    private var pendingAudioIndex: Int = -1

    private lateinit var heroFrame: View
    private lateinit var heroImage: ImageView
    private lateinit var playOverlay: ImageView
    private lateinit var likeFill: ImageView
    private lateinit var likeButton: ImageButton
    private lateinit var likedByYou: TextView
    private lateinit var tagChips: android.widget.LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        installContainerTransform()
        setContentView(R.layout.activity_post_detail)

        val postId = intent.getLongExtra(EXTRA_POST_ID, -1L)
        val loaded = FeedCache.load(this).firstOrNull { it.id == postId }
        if (loaded == null) {
            // Not in the offline cache (e.g. cache cleared): degrade calmly
            // to the original post on Telegram.
            AnimatedToast.show(this, R.string.post_not_available)
            try {
                startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse("${ChannelConfig.CHANNEL_URL}/$postId"))
                )
            } catch (e: Exception) {
                // No handler either — nothing more we can do here.
            }
            finish()
            return
        }
        post = loaded
        pendingAudioIndex = savedInstanceState?.getInt("audio_index", -1) ?: -1
        resumeTargetProgress = intent.getFloatExtra(EXTRA_RESUME_PROGRESS, -1f)
        scrollHost = findViewById(R.id.scroll)
        bind(loaded)
        applyWindowInsets()
    }

    /**
     * Container transform in both directions: entering (card -> screen) and
     * returning (screen -> back toward the card). Set on this window only,
     * so the photo viewer's own transition is untouched.
     */
    private fun installContainerTransform() {
        // The shared-element callback lets the container transform capture
        // the start bounds correctly (the end view is not laid out yet).
        // Enter: card -> screen. Exit: this screen -> photo viewer (the
        // hero is captured there). Both sides take the software-snapshot
        // safe variant: hardware-bitmap photos can't crash the capture.
        setEnterSharedElementCallback(SoftSnapshotSharedElementCallback())
        setExitSharedElementCallback(SoftSnapshotSharedElementCallback())
        window.sharedElementEnterTransition = containerTransform()
        window.sharedElementReturnTransition = containerTransform()
        // Non-shared content (text, tags, buttons) crossfades with the
        // short chrome-swap spec instead of popping in.
        window.enterTransition = android.transition.Fade().apply {
            duration = MotionTokens.CONTENT_FADE_MS
        }
    }

    private fun containerTransform(): android.transition.Transition =
        SafeContainerTransform(
            MaterialContainerTransform().apply {
                duration = MotionTokens.CONTAINER_TRANSFORM_MS
                interpolator = MotionTokens.CONTAINER_INTERPOLATOR
                // One continuous surface: crossfade the contents inside the
                // morphing container, never fade the container itself. The
                // start/end colors follow the topic tint, matching the exact
                // shade the feed card was washed with.
                fadeMode = MaterialContainerTransform.FADE_MODE_CROSS
                scrimColor = Color.TRANSPARENT
                startContainerColor = TopicTints.cardTint(this@PostDetailActivity, currentTopicId())
                endContainerColor = TopicTints.detailSurface(this@PostDetailActivity, currentTopicId())
            }
        ).apply {
            // The framework times the *played* transition (this wrapper);
            // keep the pair identical to the delegate's.
            duration = MotionTokens.CONTAINER_TRANSFORM_MS
            interpolator = MotionTokens.CONTAINER_INTERPOLATOR
        }

    private fun currentTopicId(): String? =
        post?.let { TopicStore.tags(this, it.id)?.firstOrNull() }

    private fun bind(post: Post) {
        val root = findViewById<View>(R.id.root)
        ViewCompat.setTransitionName(root, PostTransitionKeys.container(post.id))

        heroFrame = findViewById(R.id.heroFrame)
        heroImage = findViewById(R.id.heroImage)
        playOverlay = findViewById(R.id.playOverlay)
        likeButton = findViewById(R.id.likeButton)
        likeFill = findViewById(R.id.likeFill)
        likedByYou = findViewById(R.id.likedByYou)
        tagChips = findViewById(R.id.tagChips)

        // Adaptive surface tinting: the reading surface carries the post's
        // topic wash (7% over the background) and the container-transform
        // morph colors follow it.
        topicTint = TopicTints.tintOf(currentTopicId())
        findViewById<View>(R.id.root).also { rootCard ->
            (rootCard as? com.google.android.material.card.MaterialCardView)
                ?.setCardBackgroundColor(
                    TopicTints.detailSurface(this, currentTopicId())
                )
        }
        // Re-install the morph with tint-aware start/end container colors
        // (installed before the post was known at first).
        window.sharedElementEnterTransition = containerTransform()
        window.sharedElementReturnTransition = containerTransform()

        // --- pinned translucent toolbar ---------------------------------------
        // Back reverses the container transform toward the feed card.
        findViewById<ImageButton>(R.id.backButton).also { Springy.on(it, pressScale = 0.85f) }
            .setOnClickListener { finish() }

        // Aa: reading comfort (text size, line spacing, theme) without
        // leaving the article — applied live and persisted.
        findViewById<ImageButton>(R.id.toolbarReading).also { Springy.on(it, pressScale = 0.85f) }
            .setOnClickListener { showReadingComfort() }

        // Listen: read the article aloud with the floating mini-player.
        audioPlayerView = findViewById(R.id.audioPlayer)
        tocScrubber = findViewById(R.id.tocScrubber)
        tocScrubber.onExpandedChanged = { expanded -> tocBackCallback.isEnabled = expanded }
        onBackPressedDispatcher.addCallback(this, tocBackCallback)
        audioPlayerView.attach(object : AudioMiniPlayerView.Listener {
            override fun onToggle() { ttsController?.toggle() }
            override fun onPrevious() { ttsController?.previous() }
            override fun onNext() { ttsController?.next() }
            override fun onSpeed(speed: Float) { ttsController?.setSpeed(speed) }
            override fun onDismiss() { ttsController?.dismiss() }
        })
        findViewById<ImageButton>(R.id.toolbarListen).also { Springy.on(it, pressScale = 0.85f) }
            .setOnClickListener {
                AppHaptics.confirmSoft(it)
                ensureController().start()
            }
        // Restored after rotation: the player reappears paused where it was.
        if (pendingAudioIndex >= 0) {
            ensureController().showPaused(pendingAudioIndex)
            pendingAudioIndex = -1
        }
        findViewById<ImageButton>(R.id.toolbarShare).also { Springy.on(it, pressScale = 0.85f) }
            .setOnClickListener { shareAsCard(post) }
        findViewById<ImageButton>(R.id.toolbarBookmark).also { Springy.on(it, pressScale = 0.85f) }
            .setOnClickListener { toggleBookmark(post) }
        // Compact identity shown once the hero collapses: the post's topic
        // (editorial title), falling back to its date.
        findViewById<TextView>(R.id.toolbarTitle).text = compactTitle(post)

        // --- hero media -----------------------------------------------------
        val media = post.media.firstOrNull()
        if (media == null) {
            heroFrame.visibility = View.GONE
        } else {
            heroFrame.visibility = View.VISIBLE
            heroImage.transitionName = PostTransitionKeys.heroMedia(media.url)
            // Software bitmap: the hero is captured on the software-canvas
            // shared-element snapshot when leaving to the photo viewer.
            heroImage.load(media.url) { crossfade(150); allowHardware(false) }
            val isVideo = media.isVideo
            playOverlay.visibility = if (isVideo) View.VISIBLE else View.GONE
            Springy.on(heroFrame, pressScale = 0.98f)
            heroFrame.setOnClickListener {
                if (isVideo) openVideo(post.id) else openPhotoAlbum(post, media.url)
            }
        }

        // Scroll-linked collapse: hero retreats with parallax, the pinned
        // bar crossfades in and takes over the identity. All render-thread
        // properties — no relayout per frame. Short articles (no media)
        // start fully collapsed: opaque bar, titled, content below it.
        if (media == null) {
            contentTopInsetNeeded = true
            applyContentTopInset()
        }
        val header = CollapsingHeroHeader(
            scroll = findViewById(R.id.scroll),
            hero = heroFrame,
            toolbar = findViewById(R.id.toolbar),
            title = findViewById(R.id.toolbarTitle),
            hairline = findViewById(R.id.toolbarHairline),
            barColor = ContextCompat.getColor(this, R.color.md_surface)
        )
        collapsingHeader = header
        header.bind()

        // --- meta -----------------------------------------------------------
        findViewById<TextView>(R.id.detailDate).text =
            PostsAdapter.formatDate(post.dateIso) ?: ""
        findViewById<TextView>(R.id.detailViews).text = post.views ?: ""
        ViewCompat.setAccessibilityHeading(findViewById(R.id.metaRow), true)

        // --- body -----------------------------------------------------------
        val body = findViewById<TextView>(R.id.detailText)
        if (post.textHtml == null) {
            body.visibility = View.GONE
        } else {
            body.visibility = View.VISIBLE
            @Suppress("DEPRECATION")
            body.text = Html.fromHtml(post.textHtml, Html.FROM_HTML_MODE_LEGACY)
            body.movementMethod = LinkMovementMethod.getInstance()
        }
        applyReadingPrefs()

        // --- floating TOC scrubber (long articles) ---------------------------
        // Corner pill -> chapter jump-list; tracks the visible section and
        // glides to tapped headings. Short articles keep it hidden.
        tocScrubber.attach(
            scrollHost, body,
            ArticleSections.extract(plainBody())
        ) { statusBarHeight + (56 * resources.displayMetrics.density).toInt() }

        // --- gentle reading-progress telemetry (throttled writes) ---------
        if (!progressWired) {
            progressWired = true
            findViewById<View>(R.id.root).viewTreeObserver.addOnScrollChangedListener {
                trackReadingProgress()
            }
        }
        trackReadingProgress()
        body.post { restoreResumeScroll() }

        // --- gentle check-in (zero-pressure confidence note) ---------------
        buildCheckIn(post)

        // --- layered diagram (topic-keyed visual aid) ------------------------
        // Learners explore one concept layer at a time (cycle phases,
        // barrier steps, trimesters) over a calm base illustration — only
        // for topics with a curated diagram; otherwise the block stays gone.
        findViewById<LayeredDiagramView>(R.id.lessonDiagram).also { diagramView ->
            LayeredDiagramDeck.forTopic(currentTopicId())?.let { diagramView.bind(it) }
        }

        // --- tags -----------------------------------------------------------
        tagChips.removeAllViews()
        for (tag in TopicStore.tags(this, post.id).orEmpty().take(2)) {
            val chip = Chip(this).apply {
                text = TopicStore.displayName(context, tag)
                isCheckable = false
                isClickable = false
                chipStrokeWidth = 0f
                textSize = 11f
            }
            tagChips.addView(chip)
        }

        // --- contextual clarifications ---------------------------------------
        // Glossary terms spotted in this post + one related myth-vs-fact;
        // tapping peeks at the definition in the organic sheet without
        // leaving the reading position.
        bindInsightChips(post)

        // --- action row -----------------------------------------------------
        bindLike(post)
        findViewById<ImageButton>(R.id.shareButton).also { Springy.on(it, pressScale = 0.85f) }
            .setOnClickListener { shareAsCard(post) }
        bindBookmark(post)

        findViewById<com.google.android.material.button.MaterialButton>(
            R.id.openTelegramButton
        ).also { Springy.on(it) }
            .setOnClickListener {
                try {
                    startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse("${ChannelConfig.CHANNEL_URL}/${post.id}"))
                    )
                } catch (e: Exception) {
                    AnimatedToast.show(this, R.string.error_load)
                }
            }
    }

    /**
     * Builds the contextual clarification chips: every glossary term whose
     * alias appears in the post text (plus a related myth-vs-fact). Chips
     * open [GlossaryBottomSheet], which morphs between terms in place.
     */
    private fun bindInsightChips(post: Post) {
        val chipsRow = findViewById<android.widget.LinearLayout>(R.id.insightChips)
        chipsRow.removeAllViews()

        val plainText = if (post.textHtml == null) "" else try {
            @Suppress("DEPRECATION")
            Html.fromHtml(post.textHtml, Html.FROM_HTML_MODE_LEGACY).toString()
        } catch (e: Exception) {
            post.textHtml ?: ""
        }

        for (term in Glossary.matchTerms(plainText)) {
            val chip = Chip(this).apply {
                text = term.title
                isCheckable = false
                chipStrokeWidth = 0f
                textSize = 11f
                isChipIconVisible = true
                chipIcon = ContextCompat.getDrawable(this@PostDetailActivity, R.drawable.ic_info)
                chipIconTint = ContextCompat.getColorStateList(
                    this@PostDetailActivity, R.color.md_on_surface_variant
                )
                setOnClickListener {
                    AppHaptics.selectionTick(this)
                    glossarySheet.show(SheetContent.GlossaryTerm(term.id), this)
                }
            }
            chipsRow.addView(chip)
        }

        if (Glossary.myths.isNotEmpty()) {
            val mythIndex = Glossary.matchMyth(plainText) ?: 0
            val chip = Chip(this).apply {
                setText(R.string.myth_chip)
                isCheckable = false
                chipStrokeWidth = 0f
                textSize = 11f
                isChipIconVisible = true
                chipIcon = ContextCompat.getDrawable(this@PostDetailActivity, R.drawable.ic_sparkle)
                chipIconTint = ContextCompat.getColorStateList(
                    this@PostDetailActivity, R.color.md_on_surface_variant
                )
                setOnClickListener {
                    AppHaptics.selectionTick(this)
                    glossarySheet.show(
                        SheetContent.MythFact(Glossary.myths[mythIndex].id), this
                    )
                }
            }
            chipsRow.addView(chip)
        }

        findViewById<View>(R.id.insightsRow).visibility =
            if (chipsRow.childCount == 0) View.GONE else View.VISIBLE
    }

    // --- like / bookmark -----------------------------------------------------

    private fun bindLike(post: Post) {
        setHeartFillStatic(LikeStore.isLiked(this, post.id))
        likedByYou.visibility =
            if (LikeStore.isLiked(this, post.id)) View.VISIBLE else View.GONE
        Springy.on(likeButton, pressScale = 0.85f)
        likeButton.setOnClickListener {
            AppHaptics.confirmSoft(likeButton)
            LikeStore.toggle(this, post.id)
            val liked = LikeStore.isLiked(this, post.id)
            likedByYou.visibility = if (liked) View.VISIBLE else View.GONE
            animateHeartFill(liked)
        }
    }

    /** Liquid heart fill, matching the feed card's interaction. */
    private fun setHeartFillStatic(liked: Boolean) {
        (likeFill.tag as? android.animation.ValueAnimator)?.cancel()
        likeFill.tag = null
        likeFill.visibility = if (liked) View.VISIBLE else View.INVISIBLE
        ViewCompat.setClipBounds(likeFill, null)
        likeFill.scaleX = 1f
        likeFill.scaleY = 1f
        likeFill.rotation = 0f
    }

    private fun animateHeartFill(toLiked: Boolean) {
        (likeFill.tag as? android.animation.ValueAnimator)?.cancel()
        if (Motion.isReduced(this) || likeFill.height == 0) {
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
            ViewCompat.setClipBounds(
                likeFill,
                Rect(0, (h * (1f - level)).toInt(), likeFill.width, h)
            )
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

    private fun bindBookmark(post: Post) {
        paintBookmarks(post)
        val bottom = findViewById<ImageButton>(R.id.bookmarkButton)
        Springy.on(bottom, pressScale = 0.85f)
        bottom.setOnClickListener {
            AppHaptics.confirmSoft(bottom)
            toggleBookmark(post)
        }
    }

    private fun toggleBookmark(post: Post) {
        val bookmarked = BookmarkStore.toggle(this, post)
        if (bookmarked) {
            // Gentle confirmation: haptic + a short icon pulse.
            val icon = findViewById<ImageButton>(R.id.toolbarBookmark)
            icon.animate().scaleX(1.18f).scaleY(1.18f).setDuration(120L)
                .withEndAction {
                    icon.animate().scaleX(1f).scaleY(1f).setDuration(120L).start()
                }.start()
        }
        paintBookmarks(post)
    }

    /** Both the pinned bar and the bottom action row reflect the state. */
    private fun paintBookmarks(post: Post) {
        val bookmarked = BookmarkStore.isBookmarked(this, post.id)
        // Bottom row: tinted icon on the surface, as in the feed.
        findViewById<ImageButton>(R.id.bookmarkButton).imageTintList =
            android.content.res.ColorStateList.valueOf(
                ContextCompat.getColor(
                    this,
                    if (bookmarked) R.color.md_tertiary else R.color.md_on_surface_variant
                )
            )
        // Toolbar icon stays white over its scrim pill (legible over bright
        // artwork); state reads through emphasis.
        val toolbarIcon = findViewById<ImageButton>(R.id.toolbarBookmark)
        toolbarIcon.alpha = if (bookmarked) 1f else 0.55f
    }

    /** Compact toolbar title: topic tag, else the post's date. */
    private fun compactTitle(post: Post): String {
        val topic = TopicStore.tags(this, post.id)?.firstOrNull()
        if (topic != null) return TopicStore.displayName(this, topic)
        return PostsAdapter.formatDate(post.dateIso) ?: getString(R.string.app_name)
    }

    // --- outbound navigation -------------------------------------------------

    private fun openPhotoAlbum(post: Post, tappedUrl: String) {
        val photoUrls = ArrayList(post.media.filter { !it.isVideo }.map { it.url })
        if (photoUrls.isEmpty()) photoUrls.add(tappedUrl)
        val index = photoUrls.indexOf(tappedUrl).coerceAtLeast(0)
        val intent = Intent(this, PhotoActivity::class.java)
            .putStringArrayListExtra(PhotoActivity.EXTRA_URLS, photoUrls)
            .putExtra(PhotoActivity.EXTRA_START_INDEX, index)
            .putExtra(PhotoActivity.EXTRA_TRANSITION_NAME, tappedUrl)
        val options = ActivityOptionsCompat
            .makeSceneTransitionAnimation(this, heroImage, tappedUrl)
        try {
            startActivity(intent, options.toBundle())
        } catch (e: Exception) {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(tappedUrl)))
        }
    }

    private fun openVideo(postId: Long) {
        try {
            startActivity(
                Intent(this, VideoPlayerActivity::class.java)
                    .putExtra(VideoPlayerActivity.EXTRA_POST_ID, postId)
            )
        } catch (e: Exception) {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("${ChannelConfig.CHANNEL_URL}/$postId")))
        }
    }

    private fun shareAsCard(post: Post) {
        lifecycleScope.launch {
            try {
                val card = ShareCard.render(this@PostDetailActivity, post)
                val uri = androidx.core.content.FileProvider.getUriForFile(
                    this@PostDetailActivity,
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
                AnimatedToast.show(this@PostDetailActivity, R.string.share_failed)
            }
        }
    }

    /** Creates (once) the read-aloud controller for this article. */
    private fun ensureController(): LessonTtsController {
        val current = post
        if (current == null) {
            return LessonTtsController(this, "", emptyList()) { state ->
                audioPlayerView.render(state)
                syncTocWithPlayer(state.isVisible)
            }.also { ttsController = it }
        }
        return ttsController ?: LessonTtsController(
            this,
            compactTitle(current),
            LessonTtsController.paragraphsOf(plainBody())
        ) { state ->
            audioPlayerView.render(state)
            audioPlayerView.paintSpeed(state.playbackSpeed)
            syncTocWithPlayer(state.isVisible)
        }.also { ttsController = it }
    }

    /** In-memory scroll ratio; disk writes are throttled by the store. */
    private fun trackReadingProgress() {
        val current = post ?: return
        val content = scrollHost.getChildAt(0) ?: return
        val scrollable = content.height - scrollHost.height
        lastRatio = if (scrollable > 0) {
            (scrollHost.scrollY.toFloat() / scrollable).coerceIn(0f, 1f)
        } else {
            0f
        }
        lastSection = tocScrubber.activeSectionIndex()
        LessonProgressRepository.updateReadingProgress(
            this, current.id.toString(), lastRatio, lastSection
        )
    }

    /** Force-persists the reading position when the screen is covered. */
    private fun persistReadingProgress() {
        val current = post ?: return
        LessonProgressRepository.updateReadingProgress(
            this, current.id.toString(), lastRatio, lastSection, force = true
        )
    }

    /** Re-enters mid-article where the resume card left off. */
    private fun restoreResumeScroll() {
        val target = resumeTargetProgress
        resumeTargetProgress = -1f
        if (target !in 0.02f..0.98f) return
        val content = scrollHost.getChildAt(0) ?: return
        val scrollable = content.height - scrollHost.height
        if (scrollable > 0) scrollHost.scrollTo(0, (scrollable * target).toInt())
    }

    /** The 3 gentle confidence chips: single-select, tap-again to clear. */
    private fun buildCheckIn(post: Post) {
        val group = findViewById<com.google.android.material.chip.ChipGroup>(R.id.checkInChips)
        val note = findViewById<TextView>(R.id.checkInSaved)
        group.removeAllViews()
        group.isSingleSelection = true
        group.isSelectionRequired = false
        val saved = LessonProgressRepository.progressOf(this, post.id.toString())
        for (tag in ConfidenceTag.values()) {
            val chip = com.google.android.material.chip.Chip(this).apply {
                text = getString(tag.labelRes)
                isCheckable = true
                textSize = 12f
                minHeight = (48 * resources.displayMetrics.density).toInt()
                chipStrokeWidth = 1.2f * resources.displayMetrics.density
                contentDescription = getString(tag.labelRes)
                val checkedNow = saved?.confidenceTag == tag
                isChecked = checkedNow
                paintCheckInChip(tag, checkedNow)
                setOnCheckedChangeListener { _, checked ->
                    AppHaptics.confirmSoft(this)
                    val next = if (checked) tag else null
                    LessonProgressRepository.setConfidenceTag(
                        this@PostDetailActivity, post.id.toString(), next
                    )
                    paintCheckInChip(tag, checked)
                    if (checked) uncheckSiblings(group, this)
                    showSavedNote(note, if (checked) tag else null)
                }
            }
            androidx.core.view.ViewCompat.setStateDescription(
                chip,
                if (saved?.confidenceTag == tag) {
                    getString(R.string.tag_selected)
                } else {
                    getString(R.string.tag_not_selected)
                }
            )
            group.addView(chip)
        }
    }

    private fun uncheckSiblings(
        group: com.google.android.material.chip.ChipGroup,
        keep: com.google.android.material.chip.Chip
    ) {
        for (i in 0 until group.childCount) {
            val child = group.getChildAt(i) as? com.google.android.material.chip.Chip ?: continue
            if (child !== keep && child.isChecked) child.isChecked = false
        }
    }

    private fun com.google.android.material.chip.Chip.paintCheckInChip(
        tag: ConfidenceTag,
        checked: Boolean
    ) {
        val fill = (tag.tint and 0x00FFFFFF) or (if (checked) 0x2E000000.toInt() else 0)
        chipBackgroundColor = android.content.res.ColorStateList.valueOf(
            if (checked) fill else 0
        )
        chipStrokeColor = android.content.res.ColorStateList.valueOf(
            if (checked) tag.tint else outlineVariantCompat()
        )
    }

    private fun outlineVariantCompat(): Int =
        com.google.android.material.color.MaterialColors.getColor(
            this, com.google.android.material.R.attr.colorOutlineVariant, 0x6679747E.toInt()
        )

    /** Brief, reassuring inline confirmation ("Saved to your Revisit list"). */
    private fun showSavedNote(note: TextView, tag: ConfidenceTag?) {
        note.removeCallbacks(hideSavedNote)
        note.text = when (tag) {
            ConfidenceTag.CLEAR -> getString(R.string.tag_saved_clear)
            ConfidenceTag.REVISIT_LATER -> getString(R.string.tag_saved_revisit)
            ConfidenceTag.GLOSSARY_CHECK -> getString(R.string.tag_saved_glossary)
            null -> getString(R.string.tag_cleared)
        }
        note.animate().cancel()
        note.alpha = 0f
        note.animate().alpha(1f).setDuration(
            if (Motion.isReduced(this)) 80L else MotionTokens.DURATION_SHORT
        ).start()
        note.postDelayed(hideSavedNote, 2200L)
    }

    /** Keeps the TOC pill clear of the audio mini-player. */
    private fun syncTocWithPlayer(showing: Boolean) {
        if (!this::tocScrubber.isInitialized) return
        if (showing) {
            val fallback = (64 * resources.displayMetrics.density).toInt()
            val height = audioPlayerView.height.takeIf { it > 0 } ?: fallback
            tocScrubber.setPlayerClearancePx(height + (8 * resources.displayMetrics.density).toInt())
        } else {
            tocScrubber.setPlayerClearancePx(0)
        }
    }

    /** The post's text as clean, readable plain paragraphs source. */
    private fun plainBody(): String {
        val p = post ?: return ""
        return if (p.textHtml == null) "" else try {
            @Suppress("DEPRECATION")
            Html.fromHtml(p.textHtml, Html.FROM_HTML_MODE_LEGACY).toString()
        } catch (e: Exception) {
            p.textHtml ?: ""
        }
    }

    /** Opens the Aa sheet; every change applies live via [applyReadingPrefs]. */
    private fun showReadingComfort() {
        ReadingComfortSheet(this, ReadingPreferences.get(this), topicTint) {
            applyReadingPrefs()
        }.show()
    }

    /**
     * Applies the saved reading comfort to the article pane only — the top
     * bar, hero header and navigation chrome stay untouched. Live-safe:
     * called on bind and on every sheet change.
     */
    private fun applyReadingPrefs() {
        val prefs = ReadingPreferences.get(this)
        val body = findViewById<TextView>(R.id.detailText)
        val pane = findViewById<View>(R.id.readingPane)

        // Text size: 16sp base (PostBody) scaled; line spacing multiplier.
        body.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 16f * prefs.fontScale)
        body.setLineSpacing(0f, prefs.lineSpacing.multiplier)

        val (base, text) = when (prefs.theme) {
            ReadingPreferences.ReadingTheme.AUTO ->
                ContextCompat.getColor(this, R.color.md_surface) to
                    ContextCompat.getColor(this, R.color.md_on_surface)
            ReadingPreferences.ReadingTheme.PAPER_SEPIA -> READING_SEPIA_BG to READING_SEPIA_TEXT
            ReadingPreferences.ReadingTheme.CALM_DARK -> READING_DARK_BG to READING_DARK_TEXT
        }
        body.setTextColor(text)
        val bg = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = 16 * resources.displayMetrics.density
            setColor(TopicTints.blend(base, topicTint, 0.05f))
        }
        pane.background = bg
    }

    @Deprecated("Deprecated in Java")
    override fun onPause() {
        super.onPause()
        // Covered by Quick Exit / the lock / anything else: stop speaking
        // immediately. The player stays and can be resumed deliberately.
        ttsController?.pause()
        // Save the reading place for the home screen's resume card.
        persistReadingProgress()
    }

    override fun onDestroy() {
        ttsController?.shutdown()
        ttsController = null
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        ttsController?.let {
            if (it.isShowing()) outState.putInt("audio_index", it.currentIndex())
        }
    }

    // --- insets ---------------------------------------------------------------

    private fun applyWindowInsets() {
        val toolbar = findViewById<View>(R.id.toolbar)
        val content = findViewById<View>(R.id.content)
        val baseBottomPadding = content.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.root)) { _, insets ->
            val top = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            val bottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            // The pinned bar overlays the status-bar region (edge-to-edge).
            statusBarHeight = top
            toolbar.setPadding(toolbar.paddingLeft, top, toolbar.paddingRight, toolbar.paddingBottom)
            if (contentTopInsetNeeded) applyContentTopInset()
            // The floating player stays clear of the gesture bar.
            val player = findViewById<View?>(R.id.audioPlayer)
            if (player != null) {
                val lp = player.layoutParams as android.widget.FrameLayout.LayoutParams
                lp.bottomMargin = (16 * resources.displayMetrics.density).toInt() + bottom
                player.layoutParams = lp
            }
            // The TOC pill rides above the same gesture bar.
            (findViewById<View?>(R.id.tocScrubber) as? FloatingTocScrubber)
                ?.setInsetBottom(bottom)
            content.setPadding(
                content.paddingLeft,
                content.paddingTop,
                content.paddingRight,
                baseBottomPadding + bottom
            )
            WindowInsetsCompat.CONSUMED
        }
    }

    /** Short articles (no hero): push content below the pinned bar. */
    private fun applyContentTopInset() {
        val content = findViewById<View?>(R.id.content) ?: return
        val toolbarHeight = (56 * resources.displayMetrics.density).toInt()
        content.setPadding(
            content.paddingLeft,
            statusBarHeight + toolbarHeight,
            content.paddingRight,
            content.paddingBottom
        )
    }

    companion object {
        const val EXTRA_POST_ID = "extra_post_id"
        const val EXTRA_RESUME_PROGRESS = "extra_resume_progress"

        private val READING_SEPIA_BG = Color.rgb(0xF7, 0xEB, 0xDB)
        private val READING_SEPIA_TEXT = Color.rgb(0x4A, 0x3F, 0x32)
        private val READING_DARK_BG = Color.rgb(0x16, 0x1B, 0x19)
        private val READING_DARK_TEXT = Color.rgb(0xE3, 0xE8, 0xE5)
    }
}
