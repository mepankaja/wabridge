package com.nxthub.wabridge.autosend

import android.content.Context

/** Remembers which campaigns use "Send as forwarded" (Meta AI source). */
object ForwardPrefs {
    private const val PREFS = "wabridge_forward"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun setForward(context: Context, campaignId: Long, value: Boolean) {
        prefs(context).edit().putBoolean("fwd_$campaignId", value).apply()
    }

    fun isForward(context: Context, campaignId: Long): Boolean =
        prefs(context).getBoolean("fwd_$campaignId", false)
}
