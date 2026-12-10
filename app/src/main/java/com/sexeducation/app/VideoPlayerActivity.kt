package com.sexeducation.app

import android.os.Bundle
import android.view.View
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ImageButton
import android.widget.ProgressBar
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity

/**
 * In-app video player for the channel's video posts: loads Telegram's
 * official post embed (which contains the playable video) inside a WebView,
 * so the user never leaves the app. Falls back to an error view with retry
 * when the network fails.
 */
class VideoPlayerActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var loadingBar: ProgressBar
    private lateinit var errorView: View

    private var postId: Long = -1L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_video)

        postId = intent.getLongExtra(EXTRA_POST_ID, -1L)
        if (postId <= 0) {
            finish()
            return
        }

        webView = findViewById(R.id.webView)
        loadingBar = findViewById(R.id.loadingBar)
        errorView = findViewById(R.id.errorView)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            loadWithOverviewMode = true
            useWideViewPort = true
        }
        webView.setBackgroundColor(0)
        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String) {
                loadingBar.visibility = View.GONE
            }

            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest,
                error: WebResourceError
            ) {
                if (request.isForMainFrame) {
                    loadingBar.visibility = View.GONE
                    errorView.visibility = View.VISIBLE
                }
            }
        }

        findViewById<ImageButton>(R.id.closeButton).setOnClickListener { finish() }
        findViewById<View>(R.id.retryButton).setOnClickListener { loadEmbed() }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = finish()
        })

        loadEmbed()
    }

    private fun loadEmbed() {
        errorView.visibility = View.GONE
        loadingBar.visibility = View.VISIBLE
        webView.loadUrl("${ChannelConfig.CHANNEL_URL}/$postId?embed=1&mode=em&single=1")
    }

    override fun onDestroy() {
        webView.destroy()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_POST_ID = "extra_post_id"
    }
}
