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

    fun snippetOf(message: String): String =
        message.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
            .replace(Regex("[*_~`]"), "").trim().take(20)

    /** Text of a node, taken from its text or, when it has none, from its description. */
    fun labelOf(n: AccessibilityNodeInfo): String =
        n.text?.toString()?.takeIf { it.isNotBlank() } ?: n.contentDescription?.toString().orEmpty()

    /** Small clickable pictures such as the copy / forward / like / dislike icons under a reply. */
    private fun isIcon(n: AccessibilityNodeInfo): Boolean {
        val (w, h) = n.sizeOnScreen()
        return n.className?.toString().orEmpty().contains("Image") || (n.isClickable && w < 260 && h < 260)
    }

    /** The newest message bubble of the chat: the lowest message text above the input box. */
    fun lastMessageNode(root: AccessibilityNodeInfo, pkg: String): AccessibilityNodeInfo? {
        val byId = root.collect { it.viewIdResourceName == "$pkg:id/message_text" && labelOf(it).isNotBlank() }
        if (byId.isNotEmpty()) return byId.maxByOrNull { it.bottomOnScreen() }
        // The id may differ in the Meta AI chat: use any bubble-like text or description in the chat area.
        val inputTop = root.collect { it.className?.toString() == "android.widget.EditText" }
            .minOfOrNull { it.topOnScreen() } ?: Int.MAX_VALUE
        return root.collect { n ->
            val t = labelOf(n).trim()
            t.isNotEmpty() && !TIME.matches(t) && !t.all { it == '.' || it == '…' } &&
                n.className?.toString() != "android.widget.EditText" && !isIcon(n) &&
                n.topOnScreen() > 250 && n.bottomOnScreen() <= inputTop + 5
        }.maxByOrNull { it.bottomOnScreen() }
    }

    /** Lowest node that contains the first words of the message, never our own request. */
    private fun findByText(root: AccessibilityNodeInfo, snippet: String): AccessibilityNodeInfo? {
        if (snippet.isBlank()) return null
        return root.findAccessibilityNodeInfosByText(snippet)
            .filter {
                it.className?.toString() != "android.widget.EditText" &&
                    !labelOf(it).contains(PROMPT_MARK) && !isIcon(it)
            }
            .maxByOrNull { it.bottomOnScreen() }
    }

    fun matches(label: String, message: String): Boolean {
        val a = normalize(label)
        val b = normalize(message)
        return a == b || (b.isNotEmpty() && a.contains(b) && a.length <= b.length + 40)
    }

    /** The Meta AI reply (newest message that is exactly our text), or null when it is not on screen. */
    fun replyNode(root: AccessibilityNodeInfo, pkg: String, message: String): AccessibilityNodeInfo? {
        lastMessageNode(root, pkg)?.let {
            val label = labelOf(it)
            if (!label.contains(PROMPT_MARK) && matches(label, message)) return it
        }
        findByText(root, snippetOf(message))?.let { if (matches(labelOf(it), message)) return it }
        return null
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
            AutoSendController.captureScreen()
            return "could not open the Meta AI chat or send the request (is Meta AI available in your WhatsApp?)"
        }

        val start = SystemClock.elapsedRealtime()
        val deadline = start + 80_000
        var sawPrompt = false
        var readAnything = false
        var lastText = ""
        var stable = 0
        while (SystemClock.elapsedRealtime() < deadline) {
            delay(800)
            val root = svc.rootInActiveWindow ?: continue
            val wa = root.packageName?.toString()
            if (wa != "com.whatsapp" && wa != "com.whatsapp.w4b") continue
            val last = lastMessageNode(root, wa)
            if (last == null) {
                if (!readAnything && SystemClock.elapsedRealtime() - start > 20_000) {
                    AutoSendController.captureScreen()
                    return "the app cannot read any message in the Meta AI chat"
                }
                continue
            }
            readAnything = true
            val text = labelOf(last)
            if (text.contains(PROMPT_MARK)) { sawPrompt = true; stable = 0; lastText = ""; continue }
            // Our request is the newest bubble until Meta AI answers; anything else before that is an old reply.
            if (!sawPrompt && SystemClock.elapsedRealtime() - start < 10_000) continue
            if (isGenerating(root)) { stable = 0; lastText = ""; continue }
            if (text == lastText) stable++ else { stable = 0; lastText = text }
            if (stable >= 3) { // unchanged for ~2.4 s and no stop button: the reply is complete
                if (matches(text, message) || replyNode(root, wa, message) != null) return null
                AutoSendController.captureScreen()
                return "Meta AI changed the text, so nothing was forwarded. It replied: ${text.take(80)}"
            }
        }
        AutoSendController.captureScreen()
        return "Meta AI did not reply in time"
    }
}
