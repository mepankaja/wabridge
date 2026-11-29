package com.nxthub.wabridge.autosend

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import com.nxthub.wabridge.whatsapp.WhatsAppLauncher
import kotlinx.coroutines.delay

/**
 * "Send as forwarded" only. Forwards the message received from the helper account to one person through
 * WhatsApp's own Forward screens, so the recipient sees the "Forwarded" label.
 * Normal sending does not use this file.
 */
object ForwardFlow {

    private suspend fun poll(timeoutMs: Long, step: (AccessibilityNodeInfo) -> Boolean): Boolean {
        val svc = AutoSendController.service ?: return false
        val end = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < end) {
            val root = svc.rootInActiveWindow
            val pkg = root?.packageName?.toString()
            if (root != null && (pkg == "com.whatsapp" || pkg == "com.whatsapp.w4b") && step(root)) return true
            delay(300)
        }
        return false
    }

    private fun click(node: AccessibilityNodeInfo): Boolean =
        (node.clickableSelfOrParent() ?: node).performAction(AccessibilityNodeInfo.ACTION_CLICK)

    private fun clickByIdOrDesc(root: AccessibilityNodeInfo, id: String, desc: String): Boolean {
        root.findAccessibilityNodeInfosByViewId(id).firstOrNull()?.clickableSelfOrParent()?.let {
            if (it.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
        }
        val byDesc = root.collect { n ->
            n.contentDescription?.toString().equals(desc, ignoreCase = true) ||
                (n.isClickable && n.text?.toString().equals(desc, ignoreCase = true))
        }.firstOrNull()
        return byDesc?.let { click(it) } ?: false
    }

    private fun isPicker(root: AccessibilityNodeInfo, pkg: String): Boolean =
        root.findAccessibilityNodeInfosByViewId("$pkg:id/contactpicker_row_name").isNotEmpty() ||
            root.findAccessibilityNodeInfosByText("Forward to").isNotEmpty() ||
            root.findAccessibilityNodeInfosByText("Frequently contacted").isNotEmpty()

    private fun longPressLastMessage(root: AccessibilityNodeInfo, pkg: String, snippet: String): Boolean {
        // Only accept the message we just sent (matched by its text) so an older broadcast is never forwarded.
        val candidates = if (snippet.isNotBlank()) {
            root.findAccessibilityNodeInfosByText(snippet).filter {
                it.className?.toString() != "android.widget.EditText" &&
                    it.text?.toString()?.contains(MetaAiFlow.PROMPT_MARK) != true
            }
        } else {
            root.collect { it.viewIdResourceName == "$pkg:id/message_text" }
        }
        val last = candidates.maxByOrNull { it.bottomOnScreen() } ?: return false
        val target = last.longClickableSelfOrParent() ?: last
        return target.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)
    }

    /** Meta AI shows small buttons under its reply (copy, forward, like, dislike). Taps the latest Forward one. */
    private fun clickForwardIconUnderReply(root: AccessibilityNodeInfo, snippet: String): Boolean {
        // 1. By its description: the lowest "Forward" button on screen belongs to the latest reply.
        val byDesc = root.collect { it.contentDescription?.toString().equals("Forward", ignoreCase = true) }
            .maxByOrNull { it.bottomOnScreen() }
        if (byDesc != null && click(byDesc)) return true
        // 2. By position: the second button in the row of buttons right under the reply.
        if (snippet.isBlank()) return false
        val reply = root.findAccessibilityNodeInfosByText(snippet)
            .filter {
                it.className?.toString() != "android.widget.EditText" &&
                    it.text?.toString()?.contains("Repeat the text below") != true
            }
            .maxByOrNull { it.bottomOnScreen() } ?: return false
        val below = reply.bottomOnScreen()
        val near = root.collect { it.isClickable && it.topOnScreen() >= below - 10 && it.topOnScreen() - below < 450 }
        if (near.size < 2) return false
        val rowTop = near.minOf { it.topOnScreen() }
        val row = near.filter { kotlin.math.abs(it.topOnScreen() - rowTop) < 40 }.sortedBy { it.leftOnScreen() }
        if (row.size < 2) return false
        return click(row[1])
    }

    /**
     * Meta AI shows small buttons under its reply: copy, forward, like, dislike. Taps the forward one,
     * by its description when it has one, otherwise as the second icon of that row.
     */
    private fun tapForwardUnderReply(root: AccessibilityNodeInfo, snippet: String): Boolean {
        val reply = MetaAiFlow.replyNode(root, snippet) ?: return false
        val replyBottom = reply.bottomOnScreen()
        val byDesc = root.collect {
            it.contentDescription?.toString()?.contains("forward", ignoreCase = true) == true &&
                it.topOnScreen() >= replyBottom - 10
        }.minByOrNull { it.topOnScreen() }
        if (byDesc != null) return click(byDesc)

        val icons = root.collect {
            val (w, h) = it.sizeOnScreen()
            it.isClickable && w in 1..260 && h in 1..260 &&
                it.className?.toString() != "android.widget.EditText" &&
                it.topOnScreen() >= replyBottom - 10 && it.topOnScreen() <= replyBottom + 320
        }.sortedBy { it.leftOnScreen() }
        if (icons.size >= 3) return icons[1].performAction(AccessibilityNodeInfo.ACTION_CLICK)
        return false
    }

    private fun typeInSearch(root: AccessibilityNodeInfo, pkg: String, text: String): Boolean {
        if (!isPicker(root, pkg)) return false
        val edit = root.collect {
            it.className?.toString() == "android.widget.EditText" && it.viewIdResourceName != "$pkg:id/entry"
        }.firstOrNull()
        if (edit == null) {
            clickByIdOrDesc(root, "$pkg:id/menuitem_search", "Search") // open the search box, then retry
            return false
        }
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return edit.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    /**
     * Taps the search result: the row that shows this phone number (or this exact name). Falls back to
     * the first real row of the list, never a section heading such as "Frequently contacted".
     */
    private fun selectResult(root: AccessibilityNodeInfo, pkg: String, digits: String, name: String): Boolean {
        val match = root.collect { n ->
            val isInput = n.isEditable || n.className?.toString() == "android.widget.EditText"
            val t = n.text?.toString().orEmpty()
            !isInput && t.isNotBlank() && (
                (digits.length >= 7 && t.filter { it.isDigit() }.endsWith(digits)) ||
                    (name.isNotBlank() && t.trim().equals(name.trim(), ignoreCase = true))
                )
        }.minByOrNull { it.topOnScreen() }
        if (match != null) return click(match)

        val byId = root.collect { it.viewIdResourceName == "$pkg:id/contactpicker_row_name" }
            .minByOrNull { it.topOnScreen() }
        if (byId != null) return click(byId)

        val list = root.collect {
            val c = it.className?.toString().orEmpty()
            c.endsWith("RecyclerView") || c.endsWith("ListView")
        }.firstOrNull() ?: return false
        for (i in 0 until list.childCount) {
            val child = list.getChild(i) ?: continue
            if (child.isClickable) return child.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }
        return false
    }

    private suspend fun searchAndPick(pkg: String, query: String, digits: String, name: String): Boolean {
        if (!poll(6000) { typeInSearch(it, pkg, query) }) return false
        delay(1300) // let the list filter before choosing
        return poll(3500) { selectResult(it, pkg, digits, name) }
    }

    /** The green Send arrow in the forward picker (it appears once someone is ticked). */
    private fun findSendButton(root: AccessibilityNodeInfo, pkg: String): AccessibilityNodeInfo? {
        root.findAccessibilityNodeInfosByViewId("$pkg:id/send").firstOrNull()?.clickableSelfOrParent()?.let { return it }
        val candidates = root.collect { n ->
            val d = n.contentDescription?.toString()?.trim().orEmpty()
            val id = n.viewIdResourceName.orEmpty()
            val cls = n.className?.toString().orEmpty()
            d.equals("Send", ignoreCase = true) ||
                (d.startsWith("Send", ignoreCase = true) && n.isClickable) ||
                id.endsWith("/send") || id.endsWith("send_btn") || id.endsWith("send_button") ||
                cls.endsWith("FloatingActionButton")
        }
        return candidates.firstNotNullOfOrNull { it.clickableSelfOrParent() }
    }

    /** Taps the selection circle of the first result, in case tapping the row did not tick it. */
    private fun tickCircle(root: AccessibilityNodeInfo, pkg: String): Boolean {
        val circle = root.collect {
            val c = it.className?.toString().orEmpty()
            val id = it.viewIdResourceName.orEmpty()
            c.endsWith("CheckBox") || c.endsWith("RadioButton") ||
                id.contains("check", ignoreCase = true) || id.contains("select", ignoreCase = true)
        }.minByOrNull { it.topOnScreen() } ?: return false
        return click(circle)
    }

    private fun describeScreen(root: AccessibilityNodeInfo?): String {
        if (root == null) return "no screen"
        return root.collect { it.isClickable }
            .map { n ->
                val id = n.viewIdResourceName?.substringAfter(":id/").orEmpty()
                val d = n.contentDescription?.toString().orEmpty()
                (id + (if (d.isNotEmpty()) "($d)" else "")).ifEmpty { n.className?.toString()?.substringAfterLast('.').orEmpty() }
            }
            .filter { it.isNotEmpty() }.distinct().take(8).joinToString(", ").take(140)
    }

    private suspend fun cleanUp(svc: AccessibilityService) {
        repeat(3) {
            svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            delay(350)
        }
    }

    /** Returns true when the Meta AI reply was forwarded to this person. */
    suspend fun forwardTo(pkg: String, name: String, phone: String, message: String): Boolean {
        val svc = AutoSendController.service ?: return false
        val snippet = MetaAiFlow.snippetOf(message)
        fun fail(reason: String): Boolean {
            AutoSendController.lastFailure = reason
            return false
        }
        try {
            // 1. Open the Meta AI chat, which holds the reply.
            svc.startActivity(
                WhatsAppLauncher.buildChatIntent(pkg, MetaAiFlow.NUMBER, "").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            delay(1800)
            // 2. Tap the Forward button under the reply (fallback: long-press the reply, then Forward).
            var opened = false
            for (attempt in 1..3) {
                if (poll(5000) { tapForwardUnderReply(it, snippet) } && poll(3500) { isPicker(it, pkg) }) {
                    opened = true
                    break
                }
                if (poll(4000) { longPressLastMessage(it, pkg, snippet) }) {
                    delay(600)
                    if (poll(3000) { clickByIdOrDesc(it, "$pkg:id/menuitem_forward", "Forward") } &&
                        poll(3500) { isPicker(it, pkg) }
                    ) {
                        opened = true
                        break
                    }
                }
            }
            if (!opened) { cleanUp(svc); return fail("could not reach the Forward screen from the Meta AI reply") }
            delay(900)
            // 3. Search by phone number, tick that contact; fall back to the name.
            val digits = phone.filter { it.isDigit() }.takeLast(10)
            var picked = digits.length >= 7 && searchAndPick(pkg, digits, digits, name)
            if (!picked) picked = searchAndPick(pkg, name, digits, name)
            if (!picked) { cleanUp(svc); return fail("no contact found for +$phone in the forward list") }
            delay(900)
            // 4. Make sure the contact is ticked (the Send arrow shows up), then press Send.
            if (!poll(2000) { findSendButton(it, pkg) != null }) {
                poll(2000) { tickCircle(it, pkg) }
                delay(700)
            }
            if (!poll(5000) { findSendButton(it, pkg)?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true }) {
                val seen = describeScreen(svc.rootInActiveWindow)
                cleanUp(svc)
                return fail("Send not found after ticking the contact. Screen: $seen")
            }
            delay(1800)
            return true
        } catch (e: Exception) {
            cleanUp(svc)
            return fail("unexpected error: ${e.message}")
        }
    }
}
