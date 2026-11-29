package com.nxthub.wabridge.autosend

import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.delay

/**
 * Experimental source for "Send as forwarded" that needs no second WhatsApp account.
 * Meta AI is asked to repeat the message; its reply is an incoming message, so forwarding it shows
 * WhatsApp's "Forwarded" label. The reply is only used when it is word-for-word identical.
 */
object MetaAiFlow {
    /** Phone number of the Meta AI chat inside WhatsApp. */
    const val NUMBER = "13135550002"

    private const val PROMPT_MARK = "Repeat the text below"

    private fun normalize(text: String): String =
        text.filter { !it.isWhitespace() && it !in "*_~\"'“”‘’`" }

    fun snippetOf(message: String): String =
        message.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
            .replace(Regex("[*_~`]"), "").trim().take(20)

    /** Returns null when Meta AI produced an exact copy, otherwise a short reason for the failure. */
    suspend fun prepareReply(pkg: String, message: String): String? {
        val svc = AutoSendController.service ?: return "auto-send is off"
        val prompt = "$PROMPT_MARK exactly, word for word, with no extra words, no quotes and no comment:\n\n$message"
        if (!AutoSendController.sendTo(pkg, NUMBER, prompt)) {
            return "could not open the Meta AI chat or send the request (is Meta AI available in your WhatsApp?)"
        }
        val snippet = snippetOf(message)
        if (snippet.isBlank()) return "the message is empty"

        val deadline = SystemClock.elapsedRealtime() + 70_000
        var lastText = ""
        var stableCount = 0
        while (SystemClock.elapsedRealtime() < deadline) {
            delay(800)
            val root = svc.rootInActiveWindow ?: continue
            val wa = root.packageName?.toString()
            if (wa != "com.whatsapp" && wa != "com.whatsapp.w4b") continue
            val reply = replyNode(root, snippet) ?: continue
            val text = reply.text?.toString().orEmpty()
            if (text.isNotEmpty() && text == lastText) stableCount++ else { stableCount = 0; lastText = text }
            if (stableCount >= 3) { // unchanged for ~2.4 s: Meta AI has finished writing
                return if (normalize(text) == normalize(message)) null
                else "Meta AI changed the text, so nothing was forwarded. It replied: ${text.take(80)}"
            }
        }
        return "Meta AI did not reply in time"
    }

    /** The lowest bubble that holds the message text but is not our own request. */
    private fun replyNode(root: AccessibilityNodeInfo, snippet: String): AccessibilityNodeInfo? =
        root.findAccessibilityNodeInfosByText(snippet)
            .filter {
                it.className?.toString() != "android.widget.EditText" &&
                    it.text?.toString()?.contains(PROMPT_MARK) != true
            }
            .maxByOrNull { it.bottomOnScreen() }
}
