package com.sexeducation.app

import android.content.Context
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Privacy lock state: a 4-digit PIN (stored salted + hashed) plus optional
 * fingerprint unlock via BiometricPrompt.
 *
 * [unlocked] is process-scoped: it starts false, flips true once the user
 * unlocks, and flips false again when the app goes to the background
 * (observed via ProcessLifecycleOwner in MainActivity).
 */
object AppLock {

    @Volatile
    var unlocked = false

    private const val PREFS = "app_lock"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_SALT = "salt"
    private const val KEY_HASH = "hash"

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_ENABLED, false)

    /** Stores a new PIN (salted SHA-256) and enables the lock. */
    fun setPin(context: Context, pin: String) {
        val salt = newSalt()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SALT, salt)
            .putString(KEY_HASH, hash(salt, pin))
            .putBoolean(KEY_ENABLED, true)
            .apply()
    }

    fun verify(context: Context, pin: String): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val salt = prefs.getString(KEY_SALT, null) ?: return false
        return hash(salt, pin) == prefs.getString(KEY_HASH, null)
    }

    fun disable(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_SALT)
            .remove(KEY_HASH)
            .putBoolean(KEY_ENABLED, false)
            .apply()
    }

    private fun newSalt(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun hash(salt: String, pin: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest("$salt:$pin".toByteArray())
            .joinToString("") { "%02x".format(it) }
}
