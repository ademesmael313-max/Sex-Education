package com.sexeducation.app

import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * Quick Exit / Discreet mode: a neutral, generic notes screen.
 *
 * One calm tap on the toolbar's eye-off icon fades here (~140ms) — the
 * underlying activities are untouched, so returning restores the exact
 * reading position, scroll state and quiz progress. Returning requires a
 * deliberate action: long-press anywhere on the screen or tap the small
 * restore icon. Nothing sensitive is ever shown here (the title, timer
 * and placeholder lines are generic), and TalkBack never exposes hidden
 * lesson labels while this screen is in front.
 *
 * The screen also serves as the neutral Recents face when it is on top.
 */
class DiscreetActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_discreet)

        // A calm, generic study-timer clock.
        findViewById<TextView>(R.id.discreetClock).text =
            LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))

        findViewById<androidx.appcompat.widget.AppCompatImageButton>(R.id.discreetBack)
            .also { Springy.on(it, pressScale = 0.85f) }
            .setOnClickListener { returnToApp() }

        // Deliberate long-press anywhere also returns.
        findViewById<android.view.View>(R.id.discreetRoot).setOnLongClickListener {
            returnToApp()
            true
        }
    }

    private fun returnToApp() {
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(R.anim.quick_exit_out, R.anim.quick_exit_in)
    }
}
