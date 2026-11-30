package com.nxthub.wabridge.autosend

import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.delay

/**
 * Source for "Send as forwarded": Meta AI is asked to repeat the message, and its reply (an incoming
 * message) is what gets forwarded, so WhatsApp shows the "Forwarded" label.
 * The reply is only used when it is word-for-word identical to the message.
 */
object MetaAiFlow {
    /** Phone number of the Meta AI chat inside WhatsApp. */
    const val NUMBER = "13135550002"

    const val PROMPT_MARK = "Repeat the text below"

    private val TIME = Regex("""^\d{1,2}:\d{2}(\s?[AaPp]\.?[Mm]\.?)?$""")

    fun normalize(text: String): String =
        text.filter { !it.isWhitespace() && it !in "*_~\"'“”‘’`" }

    /** The newest message bubble of the chat: the lowest message text on screen. */
    fun lastMessageNode(root: AccessibilityNodeInfo, pkg: String): AccessibilityNodeInfo? {
        val byId = root.collect { it.viewIdResourceName == "$pkg:id/message_text" && !it.text.isNullOrBlank() }
        val nodes = if (byId.isNotEmpty()) byId else root.collect { n ->
            val t = n.text?.toString()?.trim().orEmpty()
            t.isNotEmpty() && !TIME.matches(t) && !t.all { it == '.' || it == '…' } &&
                n.className?.toString() != "android.widget.EditText" && n.topOnScreen() > 250
        }
        return nodes.maxByOrNull { it.bottomOnScreen() }
    }

    /** True while Meta AI is still writing (the send button turns into a stop button). */
    private fun isGenerating(root: AccessibilityNodeInfo): Boolean =
        root.collect {
            it.isClickable && it.contentDescription?.toString()?.contains("stop", ignoreCase = true) == true
        }.isNotEmpty()

    /** Returns null when Meta AI produced an exact copy, otherwise a short reason for the failure. */
    suspend fun prepareReply(pkg: String, message: String): String? {
        val svc = AutoSendController.service ?: return "auto-send is off"
        if (message.isBlank()) return "the message is empty"
        val prompt = "$PROMPT_MARK exactly, word for word, with no extra words, no quotes and no comment:\n\n$message"
        if (!AutoSendController.sendTo(pkg, NUMBER, prompt)) {
            return "could not open the Meta AI chat or send the request (is Meta AI available in your WhatsApp?)"
        }

        val start = SystemClock.elapsedRealtime()
        val deadline = start + 80_000
        var sawPrompt = false
        var lastText = ""
        var stable = 0
        while (SystemClock.elapsedRealtime() < deadline) {
            delay(800)
            val root = svc.rootInActiveWindow ?: continue
            val wa = root.packageName?.toString()
            if (wa != "com.whatsapp" && wa != "com.whatsapp.w4b") continue
            val last = lastMessageNode(root, wa) ?: continue
            val text = last.text?.toString().orEmpty()
            if (text.contains(PROMPT_MARK)) { sawPrompt = true; stable = 0; lastText = ""; continue }
            // Our request is the newest bubble until Meta AI answers; anything else before that is an old reply.
            if (!sawPrompt && SystemClock.elapsedRealtime() - start < 10_000) continue
            if (isGenerating(root)) { stable = 0; lastText = ""; continue }
            if (text == lastText) stable++ else { stable = 0; lastText = text }
            if (stable >= 3) { // unchanged for ~2.4 s and no stop button: the reply is complete
                return if (normalize(text) == normalize(message)) null
                else "Meta AI changed the text, so nothing was forwarded. It replied: ${text.take(80)}"
            }
        }
        return "Meta AI did not reply in time"
    }
}
