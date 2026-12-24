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
import com.google.android.material.transition.platform.MaterialContainerTransformSharedElementCallback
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
        setEnterSharedElementCallback(MaterialContainerTransformSharedElementCallback())
        window.sharedElementEnterTransition = containerTransform()
        window.sharedElementReturnTransition = containerTransform()
        // Non-shared content (text, tags, buttons) crossfades with the
        // short chrome-swap spec instead of popping in.
        window.enterTransition = android.transition.Fade().apply {
            duration = MotionTokens.CONTENT_FADE_MS
        }
    }

    private fun containerTransform(): MaterialContainerTransform =
        MaterialContainerTransform().apply {
            duration = MotionTokens.CONTAINER_TRANSFORM_MS
            interpolator = MotionTokens.CONTAINER_INTERPOLATOR
            // One continuous surface: crossfade the contents inside the
            // morphing container, never fade the container itself.
            fadeMode = MaterialContainerTransform.FADE_MODE_CROSS
            scrimColor = Color.TRANSPARENT
            startContainerColor = ContextCompat.getColor(this@PostDetailActivity, R.color.card_color)
            endContainerColor = ContextCompat.getColor(this@PostDetailActivity, R.color.md_background)
        }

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

        findViewById<ImageButton>(R.id.closeButton).also { Springy.on(it) }
            .setOnClickListener { finish() }

        // --- hero media -----------------------------------------------------
        val media = post.media.firstOrNull()
        if (media == null) {
            heroFrame.visibility = View.GONE
        } else {
            heroFrame.visibility = View.VISIBLE
            heroImage.transitionName = PostTransitionKeys.heroMedia(media.url)
            heroImage.load(media.url) { crossfade(150) }
            val isVideo = media.isVideo
            playOverlay.visibility = if (isVideo) View.VISIBLE else View.GONE
            Springy.on(heroFrame, pressScale = 0.98f)
            heroFrame.setOnClickListener {
                if (isVideo) openVideo(post.id) else openPhotoAlbum(post, media.url)
            }
        }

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
        anim.duration = if (toLiked) 520L else 240L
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
        val button = findViewById<ImageButton>(R.id.bookmarkButton)
        fun paint() {
            button.imageTintList = android.content.res.ColorStateList.valueOf(
                ContextCompat.getColor(
                    this,
                    if (BookmarkStore.isBookmarked(this, post.id)) R.color.md_tertiary
                    else R.color.md_on_surface_variant
                )
            )
        }
        paint()
        Springy.on(button, pressScale = 0.85f)
        button.setOnClickListener {
            BookmarkStore.toggle(this, post)
            paint()
        }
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

    // --- insets ---------------------------------------------------------------

    private fun applyWindowInsets() {
        val closeButton = findViewById<ImageButton>(R.id.closeButton)
        val content = findViewById<View>(R.id.content)
        val baseTopMargin = (12 * resources.displayMetrics.density).toInt()
        val baseBottomPadding = content.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.root)) { _, insets ->
            val top = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            val bottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            val lp = closeButton.layoutParams as android.widget.FrameLayout.LayoutParams
            lp.topMargin = baseTopMargin + top
            closeButton.layoutParams = lp
            content.setPadding(
                content.paddingLeft,
                content.paddingTop,
                content.paddingRight,
                baseBottomPadding + bottom
            )
            WindowInsetsCompat.CONSUMED
        }
    }

    companion object {
        const val EXTRA_POST_ID = "extra_post_id"
    }
}
