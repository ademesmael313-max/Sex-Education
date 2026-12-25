package com.sexeducation.app

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import coil.imageLoader
import coil.load
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Fullscreen photo viewer with album support: swipe (ViewPager2) through all
 * photos of a post, pinch-to-zoom / double-tap zoom on every page, a page
 * indicator, and a save-to-gallery button. Opens with a shared-element
 * transition from the tapped thumbnail.
 */
class PhotoActivity : AppCompatActivity() {

    private lateinit var viewPager: ViewPager2
    private lateinit var pageIndicator: TextView

    private var urls: List<String> = emptyList()
    private var pendingSaveUrl: String? = null

    private val savePermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val url = pendingSaveUrl
            if (granted && url != null) saveImage(url) else {
                pendingSaveUrl = null
                Toast.makeText(this, R.string.save_failed, Toast.LENGTH_SHORT).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_photo)

        @Suppress("UNCHECKED_CAST")
        urls = (intent.getStringArrayListExtra(EXTRA_URLS) as? ArrayList<String>) ?: emptyList()
        val startIndex = intent.getIntExtra(EXTRA_START_INDEX, 0)
        val transitionName = intent.getStringExtra(EXTRA_TRANSITION_NAME)

        if (urls.isEmpty()) {
            finish()
            return
        }

        viewPager = findViewById(R.id.photoPager)
        pageIndicator = findViewById(R.id.pageIndicator)
        val saveButton = findViewById<ImageButton>(R.id.saveButton)

        supportPostponeEnterTransition()

        viewPager.adapter = PhotoPagerAdapter(urls, transitionName) {
            supportStartPostponedEnterTransition()
        }
        viewPager.setCurrentItem(startIndex.coerceIn(0, urls.size - 1), false)
        updateIndicator(startIndex.coerceIn(0, urls.size - 1))

        viewPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                updateIndicator(position)
            }
        })

        saveButton.setOnClickListener {
            val url = urls.getOrNull(viewPager.currentItem) ?: return@setOnClickListener
            if (Build.VERSION.SDK_INT < 29 &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                pendingSaveUrl = url
                savePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            } else {
                saveImage(url)
            }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = supportFinishAfterTransition()
        })
    }

    private fun updateIndicator(position: Int) {
        pageIndicator.text =
            if (urls.size > 1) getString(R.string.page_of, position + 1, urls.size) else ""
    }

    private fun saveImage(url: String) {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val result = imageLoader.execute(
                    ImageRequest.Builder(this@PhotoActivity).data(url).allowHardware(false).build()
                )
                val bitmap = (result.drawable as? BitmapDrawable)?.bitmap
                    ?: throw IllegalStateException("Not a bitmap")
                val uri = insertIntoGallery(bitmap, url)
                withContext(Dispatchers.Main) {
                    if (uri != null) {
                        Toast.makeText(this@PhotoActivity, R.string.saved_to_gallery, Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(this@PhotoActivity, R.string.save_failed, Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@PhotoActivity, R.string.save_failed, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun insertIntoGallery(bitmap: Bitmap, url: String): Uri? {
        return try {
            val name = "SexEducation_${url.substringAfterLast('/').take(30).ifEmpty { System.currentTimeMillis().toString() }}"
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "$name.png")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                if (Build.VERSION.SDK_INT >= 29) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Sex Education")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }
            val resolver = contentResolver
            val collection = if (Build.VERSION.SDK_INT >= 29) {
                MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            }
            val uri = resolver.insert(collection, values) ?: return null
            resolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            if (Build.VERSION.SDK_INT >= 29) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            uri
        } catch (e: Exception) {
            null
        }
    }

    /** One zoomable page per photo. */
    private inner class PhotoPagerAdapter(
        private val pages: List<String>,
        private val initialTransitionName: String?,
        private val onFirstImageLoaded: () -> Unit
    ) : RecyclerView.Adapter<PhotoPageViewHolder>() {

        private var firstLoadedSignaled = false

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PhotoPageViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_photo_page, parent, false)
            return PhotoPageViewHolder(view)
        }

        override fun getItemCount(): Int = pages.size

        override fun onBindViewHolder(holder: PhotoPageViewHolder, position: Int) {
            val signalOnce = {
                if (!firstLoadedSignaled) {
                    firstLoadedSignaled = true
                    onFirstImageLoaded()
                }
                Unit
            }
            holder.bind(pages[position], initialTransitionName, position, signalOnce)
        }
    }

    inner class PhotoPageViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val image: ZoomableImageView = view.findViewById(R.id.pageImage)

        fun bind(
            url: String,
            initialTransitionName: String?,
            position: Int,
            onLoaded: () -> Unit
        ) {
            image.transitionName = url
            image.onSingleTap = { supportFinishAfterTransition() }

            val isInitial = position == viewPager.currentItem && url == initialTransitionName
            image.load(url) {
                crossfade(false)
                // ZoomableImageView and the shared-element snapshot both
                // need a software bitmap (same as the execute() requests).
                allowHardware(false)
                listener(
                    onSuccess = { _, _ -> if (isInitial) onLoaded() },
                    onError = { _, _ -> if (isInitial) onLoaded() }
                )
            }
        }
    }

    companion object {
        const val EXTRA_URLS = "extra_media_urls"
        const val EXTRA_START_INDEX = "extra_start_index"
        const val EXTRA_TRANSITION_NAME = "extra_transition_name"
    }
}
