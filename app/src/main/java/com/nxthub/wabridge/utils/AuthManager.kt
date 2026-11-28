package com.nxthub.wabridge.utils

import android.content.Context
import java.security.MessageDigest

/**
 * Simple local sign-in gate. The password is never stored in plain text, only a salted SHA-256 hash.
 * This protects the app from casual access on an unlocked phone; it is not a replacement for the
 * device lock screen, because a local check can always be bypassed by someone who can modify the app.
 */
object AuthManager {
    const val USER_ID = "Rohit"
    private const val SALT = "WABridge::v1::"
    private const val PASSWORD_HASH = "f9be88ea723ae0f4cb97aee1f0b2147a249ddf4db595cd9269d1c7a634b6d387"
    private const val PREFS = "wabridge_auth"
    private const val KEY_SIGNED_IN = "signed_in"

    private fun hash(password: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest((SALT + password).toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    fun verify(userId: String, password: String): Boolean {
        val idOk = userId.trim().equals(USER_ID, ignoreCase = true)
        val passOk = MessageDigest.isEqual(
            hash(password).toByteArray(Charsets.UTF_8),
            PASSWORD_HASH.toByteArray(Charsets.UTF_8)
        )
        return idOk && passOk
    }

    fun isSignedIn(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_SIGNED_IN, false)

    fun setSignedIn(context: Context, value: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_SIGNED_IN, value).apply()
    }
}
