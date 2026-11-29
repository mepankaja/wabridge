package com.nxthub.wabridge.autosend

import android.content.Context

/** Small preferences for the "send as forwarded" feature (kept out of the database on purpose). */
object ForwardPrefs {
    private const val PREFS = "wabridge_forward"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Digits exactly as the user typed them. */
    fun ownerRaw(context: Context): String = prefs(context).getString("owner_raw", "").orEmpty()

    fun saveOwner(context: Context, raw: String, defaultCountryCode: String) {
        prefs(context).edit().putString("owner_raw", raw).putString("owner_cc", defaultCountryCode).apply()
    }

    /** Owner number with country code, or null when none was set. */
    fun ownerPhone(context: Context): String? {
        val raw = ownerRaw(context)
        if (raw.isBlank()) return null
        val cc = prefs(context).getString("owner_cc", "91").orEmpty()
        return if (raw.length <= 10) cc + raw else raw
    }

    fun setForward(context: Context, campaignId: Long, value: Boolean) {
        prefs(context).edit().putBoolean("fwd_$campaignId", value).apply()
    }

    fun isForward(context: Context, campaignId: Long): Boolean =
        prefs(context).getBoolean("fwd_$campaignId", false)
}
