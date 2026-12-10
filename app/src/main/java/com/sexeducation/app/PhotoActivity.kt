package com.sexeducation.app

import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import coil.load
import android.widget.ImageView

/**
 * Fullscreen photo viewer opened with a shared-element transition from the
 * feed. Supports pinch-to-zoom, pan and double-tap zoom; a single tap
 * (or the back button) closes it with the reverse transition.
 */
class PhotoActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_photo)

        val url = intent.getStringExtra(EXTRA_URL)
        val photo = findViewById<ImageView>(R.id.photo)

        if (url.isNullOrBlank()) {
            finish()
            return
        }

        // Wait for the image before running the enter transition, so the
        // shared element flies smoothly from the feed into this screen.
        supportPostponeEnterTransition()
        photo.transitionName = url
        (photo as? ZoomableImageView)?.onSingleTap = { close() }

        photo.load(url) {
            crossfade(false)
            listener(
                onSuccess = { _, _ -> supportStartPostponedEnterTransition() },
                onError = { _, _ -> supportStartPostponedEnterTransition() }
            )
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = close()
        })
    }

    private fun close() {
        supportFinishAfterTransition()
    }

    companion object {
        const val EXTRA_URL = "extra_media_url"
    }
}
