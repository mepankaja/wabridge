package com.nxthub.wabridge.autosend

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import com.nxthub.wabridge.whatsapp.WhatsAppLauncher
import kotlinx.coroutines.delay

/**
 * "Send as forwarded" only. Forwards the newest message of the Meta AI chat (its reply) to one person
 * through WhatsApp's own Forward screens, so the recipient sees the "Forwarded" label.
 * Normal sending does not use this file.
 */
object ForwardFlow {

    /** Bounds of the result row that was tapped last, used for a real touch on its circle if needed. */
    private var lastRow: Rect? = null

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

    // ---------- Step 1: the newest Meta AI message ----------

    /**
     * Long-presses the newest message, but only when it is the text we expect (never our own request).
     * Uses the accessibility action first, or a real long touch when [gesture] is true.
     */
    private suspend fun pressLatest(svc: AutoSendService, pkg: String, message: String, gesture: Boolean): Boolean {
        val end = SystemClock.elapsedRealtime() + 3000
        while (SystemClock.elapsedRealtime() < end) {
            val root = svc.rootInActiveWindow
            val node = if (root != null) MetaAiFlow.replyNode(root, pkg, message) else null
            if (node != null) {
                if (!gesture) {
                    val target = node.longClickableSelfOrParent()
                    if (target != null && target.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)) return true
                }
                val r = Rect().also { node.getBoundsInScreen(it) }
                return svc.longPress(r.exactCenterX(), r.exactCenterY())
            }
            delay(300)
        }
        return false
    }

    /** Opens the chat search and types the first words, which brings the newest match into view. */
    private suspend fun searchInChat(pkg: String, snippet: String): Boolean {
        if (snippet.isBlank()) return false
        if (!poll(3000) { clickByIdOrDesc(it, "$pkg:id/menuitem_overflow", "More options") }) return false
        delay(500)
        val searchTapped = poll(2500) { root ->
            val item = root.collect { n -> n.text?.toString().equals("Search", ignoreCase = true) }.firstOrNull()
            item != null && click(item)
        }
        if (!searchTapped) return false
        delay(600)
        val typed = poll(3000) { root ->
            val edit = root.collect {
                it.className?.toString() == "android.widget.EditText" && it.viewIdResourceName != "$pkg:id/entry"
            }.firstOrNull()
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, snippet)
            }
            edit != null && edit.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        }
        delay(1500)
        return typed
    }

    /** The Forward arrow in the top bar that appears once the message is selected. */
    private fun tapToolbarForward(root: AccessibilityNodeInfo, pkg: String): Boolean {
        if (clickByIdOrDesc(root, "$pkg:id/menuitem_forward", "Forward")) return true
        // Fallback: bar icons are back, reply, forward, copy, delete, more.
        val bar = root.collect { it.isClickable && it.bottomOnScreen() < 330 }.sortedBy { it.leftOnScreen() }
        return if (bar.size == 6) bar[2].performAction(AccessibilityNodeInfo.ACTION_CLICK) else false
    }

    /** The small Forward button shown right under the newest reply (only when it is described as Forward). */
    private fun tapForwardUnderReply(root: AccessibilityNodeInfo, pkg: String, message: String): Boolean {
        val anchor = MetaAiFlow.replyNode(root, pkg, message) ?: MetaAiFlow.lastMessageNode(root, pkg) ?: return false
        val bottom = anchor.bottomOnScreen()
        val button = root.collect {
            it.contentDescription?.toString()?.contains("forward", ignoreCase = true) == true &&
                it.topOnScreen() >= bottom - 10
        }.minByOrNull { it.topOnScreen() } ?: return false
        return click(button)
    }

    // ---------- Step 2: the forward list ----------

    private fun isPicker(root: AccessibilityNodeInfo, pkg: String): Boolean =
        root.findAccessibilityNodeInfosByViewId("$pkg:id/contactpicker_row_name").isNotEmpty() ||
            root.findAccessibilityNodeInfosByText("Forward to").isNotEmpty() ||
            root.findAccessibilityNodeInfosByText("Frequently contacted").isNotEmpty() ||
            root.findAccessibilityNodeInfosByText("Recent chats").isNotEmpty() ||
            root.collect {
                it.className?.toString() == "android.widget.EditText" && it.viewIdResourceName != "$pkg:id/entry"
            }.isNotEmpty()

    /** True while the forward list (or its "Add a message" bar) is still on screen. */
    private fun stillInPicker(root: AccessibilityNodeInfo, pkg: String): Boolean =
        root.findAccessibilityNodeInfosByViewId("$pkg:id/contactpicker_row_name").isNotEmpty() ||
            root.findAccessibilityNodeInfosByText("Frequently contacted").isNotEmpty() ||
            root.findAccessibilityNodeInfosByText("Recent chats").isNotEmpty() ||
            addMessageBox(root) != null

    private fun addMessageBox(root: AccessibilityNodeInfo): AccessibilityNodeInfo? =
        root.collect {
            it.className?.toString() == "android.widget.EditText" &&
                (it.hintText?.toString()?.contains("Add a message", ignoreCase = true) == true ||
                    it.text?.toString()?.contains("Add a message", ignoreCase = true) == true)
        }.firstOrNull()

    private fun typeInSearch(root: AccessibilityNodeInfo, pkg: String, text: String): Boolean {
        if (!isPicker(root, pkg)) return false
        val edit = root.collect {
            it.className?.toString() == "android.widget.EditText" &&
                it.viewIdResourceName != "$pkg:id/entry" && addMessageBox(root)?.equals(it) != true
        }.firstOrNull()
        if (edit == null) {
            clickByIdOrDesc(root, "$pkg:id/menuitem_search", "Search") // the magnifier opens the search box
            return false
        }
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return edit.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    private fun rowBounds(node: AccessibilityNodeInfo): Rect {
        val row = node.clickableSelfOrParent() ?: node
        return Rect().also { row.getBoundsInScreen(it) }
    }

    /**
     * Taps the search result: the row that shows this phone number (or this exact name). When the list
     * holds exactly one row, that row. Never guesses from an unfiltered list.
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
        if (match != null) {
            lastRow = rowBounds(match)
            return click(match)
        }
        val rows = root.collect { it.viewIdResourceName == "$pkg:id/contactpicker_row_name" }
        if (rows.size == 1) {
            lastRow = rowBounds(rows[0])
            return click(rows[0])
        }
        return false
    }

    private suspend fun searchAndPick(pkg: String, query: String, digits: String, name: String): Boolean {
        if (!poll(6000) { typeInSearch(it, pkg, query) }) return false
        delay(1300) // let the list filter before choosing
        return poll(3500) { selectResult(it, pkg, digits, name) }
    }

    // ---------- Step 3: tick and send ----------

    /** The green Send arrow in the forward list (it appears once someone is ticked). */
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

    /** Someone is ticked once the Send arrow or the "Add a message" bar is showing. */
    private fun isTicked(root: AccessibilityNodeInfo, pkg: String): Boolean =
        findSendButton(root, pkg) != null || addMessageBox(root) != null

    /** Real touch on the selection circle at the right end of the tapped row. */
    private suspend fun tapCircle(svc: AutoSendService): Boolean {
        val r = lastRow ?: return false
        return svc.tap(r.right - 70f, r.exactCenterY())
    }

    /** Real touch on the Send arrow, which sits on the row below the "Add a message" box. */
    private suspend fun tapSendFallback(svc: AutoSendService, root: AccessibilityNodeInfo): Boolean {
        val box = addMessageBox(root) ?: return false
        val boxBottom = box.bottomOnScreen()
        val label = root.collect {
            it.className?.toString() != "android.widget.EditText" && !it.text.isNullOrBlank() &&
                it.topOnScreen() >= boxBottom - 5
        }.minByOrNull { it.topOnScreen() } ?: return false
        val bounds = Rect().also { root.getBoundsInScreen(it) }
        val labelRect = Rect().also { label.getBoundsInScreen(it) }
        return svc.tap(bounds.right * 0.915f, labelRect.exactCenterY())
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
        fun fail(reason: String): Boolean {
            AutoSendController.lastFailure = reason
            AutoSendController.captureScreen()
            return false
        }
        try {
            // 1. Open the Meta AI chat, long-press its newest message, tap Forward.
            var opened = false
            var reason = "could not reach the Forward screen from the Meta AI reply"
            val snippet = MetaAiFlow.snippetOf(message)
            for (attempt in 1..3) {
                svc.startActivity(
                    WhatsAppLauncher.buildChatIntent(pkg, MetaAiFlow.NUMBER, "").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                delay(2000)
                var found = poll(8000) { MetaAiFlow.replyNode(it, pkg, message) != null }
                if (!found && attempt >= 2) {
                    // Use the chat search to bring the newest message with these words into view.
                    if (searchInChat(pkg, snippet)) {
                        found = poll(5000) { MetaAiFlow.replyNode(it, pkg, message) != null }
                    }
                }
                if (!found) {
                    reason = "could not find the Meta AI reply in the chat. The app sees: ${MetaAiFlow.describeMessages(svc.rootInActiveWindow)}"
                    continue
                }
                // Long-press it (accessibility action first, then a real long touch).
                for (gesture in listOf(false, true)) {
                    if (pressLatest(svc, pkg, message, gesture)) {
                        delay(700)
                        if (poll(3500) { tapToolbarForward(it, pkg) } && poll(3500) { isPicker(it, pkg) }) {
                            opened = true
                            break
                        }
                    }
                }
                if (opened) break
                // Second way: the small Forward button under the reply.
                if (poll(2500) { tapForwardUnderReply(it, pkg, message) } && poll(3500) { isPicker(it, pkg) }) {
                    opened = true
                    break
                }
            }
            if (!opened) { cleanUp(svc); return fail(reason) }
            delay(900)
            // 2. Search by phone number (fall back to the name) and tap the result.
            val digits = phone.filter { it.isDigit() }.takeLast(10)
            var picked = digits.length >= 7 && searchAndPick(pkg, digits, digits, name)
            if (!picked) picked = searchAndPick(pkg, name, digits, name)
            if (!picked) { cleanUp(svc); return fail("no contact found for +$phone in the forward list") }
            delay(1000)
            // 3. Make sure the contact is ticked; if not, touch the circle for real.
            if (!poll(2000) { isTicked(it, pkg) }) {
                tapCircle(svc)
                delay(900)
                if (!poll(2500) { isTicked(it, pkg) }) { cleanUp(svc); return fail("could not tick the contact +$phone") }
            }
            // 4. Press Send, then check that the forward list closed.
            var sent = poll(4000) { findSendButton(it, pkg)?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true }
            if (sent) sent = poll(4000) { !stillInPicker(it, pkg) }
            if (!sent) {
                val root = svc.rootInActiveWindow
                if (root != null && stillInPicker(root, pkg) && tapSendFallback(svc, root)) {
                    sent = poll(4000) { !stillInPicker(it, pkg) }
                }
            }
            if (!sent) {
                val seen = describeScreen(svc.rootInActiveWindow)
                cleanUp(svc)
                return fail("Send did not go through. Screen: $seen")
            }
            delay(1500)
            return true
        } catch (e: Exception) {
            cleanUp(svc)
            return fail("unexpected error: ${e.message}")
        }
    }
}
