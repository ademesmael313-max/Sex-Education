package com.sexeducation.app

import android.animation.ObjectAnimator
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton

/**
 * Full-screen privacy lock: 4-digit PIN keypad with animated dots, plus
 * fingerprint / face unlock when the device supports it. The screen content
 * is protected from screenshots and the recents preview (FLAG_SECURE).
 */
class LockActivity : AppCompatActivity() {

    private val pin = StringBuilder()
    private var checking = false

    private lateinit var dots: List<View>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
        setContentView(R.layout.activity_lock)

        try {
            dots = listOf(
                findViewById(R.id.dot1),
                findViewById(R.id.dot2),
                findViewById(R.id.dot3),
                findViewById(R.id.dot4)
            )

            bindKeys()
            showBiometric()
        } catch (t: Throwable) {
            // The lock screen must never crash-loop the user out of the app:
            // record it so it can be reported, then record the failure.
            CrashReporter.log(this, "lock-screen", t)
            finish()
        }
    }

    private fun bindKeys() {
        val ids = listOf(
            R.id.key1 to '1', R.id.key2 to '2', R.id.key3 to '3',
            R.id.key4 to '4', R.id.key5 to '5', R.id.key6 to '6',
            R.id.key7 to '7', R.id.key8 to '8', R.id.key9 to '9',
            R.id.key0 to '0'
        )
        for ((id, digit) in ids) {
            findViewById<MaterialButton>(id).also { Springy.on(it) }
                .setOnClickListener { onDigit(digit) }
        }
        findViewById<MaterialButton>(R.id.keyBackspace).also { Springy.on(it) }
            .setOnClickListener { onBackspace() }
        findViewById<MaterialButton>(R.id.biometricButton).also { Springy.on(it) }
            .setOnClickListener { showBiometric() }
    }

    private fun onDigit(digit: Char) {
        if (checking || pin.length >= PIN_LENGTH) return
        pin.append(digit)
        updateDots(animateIndex = pin.length - 1)
        if (pin.length == PIN_LENGTH) {
            checking = true
            window.decorView.postDelayed({ verify() }, 120)
        }
    }

    private fun onBackspace() {
        if (checking || pin.isEmpty()) return
        pin.setLength(pin.length - 1)
        updateDots(animateIndex = -1)
    }

    private fun verify() {
        if (AppLock.verify(this, pin.toString())) {
            unlock()
        } else {
            wrongPin()
        }
    }

    private fun wrongPin() {
        val row = findViewById<View>(R.id.dotsRow)
        // Error shake: translateX 0 -> -10 -> 10 -> -5 -> 5 -> 0 (~420ms).
        val shake = ObjectAnimator.ofFloat(
            row, View.TRANSLATION_X,
            0f, -10f, 10f, -5f, 5f, 0f
        )
        shake.duration = 420
        shake.start()
        // Red flash on the dots while shaking.
        for (dot in dots) dot.setBackgroundResource(R.drawable.bg_dot_error)
        window.decorView.postDelayed({
            pin.clear()
            updateDots(animateIndex = -1)
            checking = false
        }, 430)
    }

    private fun unlock() {
        AppLock.unlocked = true
        finish()
    }

    private fun updateDots(animateIndex: Int) {
        for ((index, dot) in dots.withIndex()) {
            val filled = index < pin.length
            dot.setBackgroundResource(
                if (filled) R.drawable.bg_dot_filled else R.drawable.bg_dot_empty
            )
            if (index == animateIndex && filled) {
                dot.scaleX = 1.35f
                dot.scaleY = 1.35f
                dot.animate().scaleX(1f).scaleY(1f).setDuration(180).start()
            }
        }
    }

    private fun showBiometric() {
        // The biometric stack misbehaves on some OEM ROMs (MIUI China in
        // particular); it must never take the PIN keypad down with it.
        val can = try {
            BiometricManager.from(this)
                .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK)
        } catch (t: Throwable) {
            CrashReporter.log(this, "biometric-check", t)
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE
        }
        if (can != BiometricManager.BIOMETRIC_SUCCESS) return

        findViewById<View>(R.id.biometricButton).visibility = View.VISIBLE

        try {
            val prompt = BiometricPrompt(
                this,
                ContextCompat.getMainExecutor(this),
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        unlock()
                    }
                }
            )
            val info = BiometricPrompt.PromptInfo.Builder()
                .setTitle(getString(R.string.lock_title))
                .setSubtitle(getString(R.string.lock_subtitle))
                .setNegativeButtonText(getString(R.string.lock_use_pin))
                .build()
            prompt.authenticate(info)
        } catch (t: Throwable) {
            CrashReporter.log(this, "biometric-prompt", t)
            // The PIN keypad still works - just drop the fingerprint option.
            findViewById<View>(R.id.biometricButton).visibility = View.GONE
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // The back button must not bypass the lock - go home instead.
        moveTaskToBack(true)
    }

    companion object {
        private const val PIN_LENGTH = 4
    }
}
