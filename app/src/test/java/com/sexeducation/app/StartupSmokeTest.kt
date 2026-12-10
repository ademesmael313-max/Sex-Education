package com.sexeducation.app

import android.content.Context
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import androidx.test.core.app.ApplicationProvider
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Startup smoke tests: every layout is inflated with the app theme and the
 * main activities are launched on the JVM (Robolectric). Catches layout /
 * theme / startup crashes automatically in CI before a release ships.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StartupSmokeTest {

    private lateinit var app: Context

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun everyLayoutInflates() {
        val themed = ContextThemeWrapper(app, R.style.Theme_SexEducation)
        val inflater = LayoutInflater.from(themed)
        val layouts = listOf(
            R.layout.activity_main,
            R.layout.activity_lock,
            R.layout.activity_settings,
            R.layout.activity_search,
            R.layout.activity_bookmarks,
            R.layout.activity_photo,
            R.layout.activity_video,
            R.layout.dialog_ai_settings,
            R.layout.dialog_pin,
            R.layout.item_post,
            R.layout.item_post_skeleton,
            R.layout.item_section_header,
            R.layout.item_simple_post,
            R.layout.item_media,
            R.layout.item_loading,
            R.layout.item_photo_page
        )
        for (layout in layouts) {
            inflater.inflate(layout, null)
        }
    }

    @Test
    fun mainActivityStarts() {
        val controller = Robolectric.buildActivity(MainActivity::class.java)
        controller.setup()
        controller.destroy()
    }

    @Test
    fun settingsActivityStarts() {
        Robolectric.buildActivity(SettingsActivity::class.java).setup().destroy()
    }

    @Test
    fun bookmarksActivityStarts() {
        Robolectric.buildActivity(BookmarksActivity::class.java).setup().destroy()
    }

    @Test
    fun searchActivityStarts() {
        Robolectric.buildActivity(SearchActivity::class.java).setup().destroy()
    }

    @Test
    fun lockActivityStarts() {
        Robolectric.buildActivity(LockActivity::class.java).setup().destroy()
    }
}
