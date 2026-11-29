package com.nxthub.wabridge.autosend

import android.content.Context

/**
 * Settings for "Send as forwarded".
 *
 * WhatsApp only adds the "Forwarded" label to messages that are NOT your own outgoing messages, so the
 * message has to arrive from another account first. That is done with a second WhatsApp app on the
 * same phone (WhatsApp + WhatsApp Business), each with its own number:
 *  - main number:   the number of the WhatsApp app selected in Settings (it forwards to everyone)
 *  - helper number: the number of the other WhatsApp app (it sends the message to the main one)
 */
object ForwardPrefs {
    private const val PREFS = "wabridge_forward"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun mainRaw(context: Context): String = prefs(context).getString("main_raw", "").orEmpty()
    fun helperRaw(context: Context): String = prefs(context).getString("helper_raw", "").orEmpty()

    fun saveMain(context: Context, raw: String, defaultCountryCode: String) {
        prefs(context).edit().putString("main_raw", raw).putString("main_cc", defaultCountryCode).apply()
    }

    fun saveHelper(context: Context, raw: String, defaultCountryCode: String) {
        prefs(context).edit().putString("helper_raw", raw).putString("helper_cc", defaultCountryCode).apply()
    }

    private fun full(context: Context, rawKey: String, ccKey: String): String? {
        val raw = prefs(context).getString(rawKey, "").orEmpty()
        if (raw.isBlank()) return null
        val cc = prefs(context).getString(ccKey, "91").orEmpty()
        return if (raw.length <= 10) cc + raw else raw
    }

    fun mainPhone(context: Context): String? = full(context, "main_raw", "main_cc")
    fun helperPhone(context: Context): String? = full(context, "helper_raw", "helper_cc")
    fun useMetaAi(context: Context): Boolean = prefs(context).getBoolean("use_meta_ai", false)
    fun setUseMetaAi(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean("use_meta_ai", value).apply()
    }

    fun isReady(context: Context): Boolean =
        useMetaAi(context) || (mainPhone(context) != null && helperPhone(context) != null)

    fun setForward(context: Context, campaignId: Long, value: Boolean) {
        prefs(context).edit().putBoolean("fwd_$campaignId", value).apply()
    }

    fun isForward(context: Context, campaignId: Long): Boolean =
        prefs(context).getBoolean("fwd_$campaignId", false)
}
