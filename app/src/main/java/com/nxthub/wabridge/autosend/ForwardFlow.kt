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

    /** One row of the forward list: where it is on screen and the words it shows (any name or number). */
    private class ResultRow(val node: AccessibilityNodeInfo?, val rect: Rect, val text: String)

    private val HEADERS = Regex(
        "^(frequently contacted|recent chats|contacts on whatsapp|contacts|groups|other contacts|suggested|chats|people)$",
        RegexOption.IGNORE_CASE
    )
    private val NO_RESULTS = Regex("^(no results|no contacts|no chats|no matches).*", RegexOption.IGNORE_CASE)

    /**
     * The first result of the forward list: the topmost text below the search bar that is not a section
     * heading. Whatever name or number it shows, that row is the result. Its two lines (name and subtitle)
     * are merged into one row.
     */
    private fun firstResult(root: AccessibilityNodeInfo): ResultRow? {
        val screen = Rect().also { root.getBoundsInScreen(it) }
        val w = screen.width()
        val h = screen.height()
        if (w <= 0 || h <= 0) return null
        val search = root.collect {
            it.className?.toString() == "android.widget.EditText" && addMessageBox(root)?.equals(it) != true
        }.minByOrNull { it.topOnScreen() }
        val top = maxOf(search?.bottomOnScreen() ?: 0, (h * 0.11).toInt())
        val nodes = root.collect { n ->
            val t = MetaAiFlow.labelOf(n).trim()
            n.className?.toString() != "android.widget.EditText" && !n.isEditable && t.isNotEmpty() &&
                n.topOnScreen() >= top - 2 && n.bottomOnScreen() <= h * 0.8 &&
                !HEADERS.matches(t) && !NO_RESULTS.matches(t) && !t.contains("Add a message", ignoreCase = true) &&
                !MetaAiFlow.isIcon(n)
        }.sortedBy { it.topOnScreen() }
        val first = nodes.firstOrNull() ?: return null
        val sameRow = nodes.filter { it.topOnScreen() - first.topOnScreen() < h * 0.06 }
        val rect = Rect(screen.left, sameRow.minOf { it.topOnScreen() }, screen.right, sameRow.maxOf { it.bottomOnScreen() })
        val clickable = first.clickableSelfOrParent()?.takeIf {
            Rect().also { r -> it.getBoundsInScreen(r) }.height() < h * 0.2
        }
        return ResultRow(clickable, rect, sameRow.joinToString(" ") { MetaAiFlow.labelOf(it).trim() })
    }

    /** Types the query, waits for the list to update, and returns the first result. */
    private suspend fun searchAndPick(svc: AutoSendService, pkg: String, query: String): ResultRow? {
        val before = svc.rootInActiveWindow?.let { firstResult(it)?.text }.orEmpty()
        if (!poll(6000) { typeInSearch(it, pkg, query) }) return null
        delay(700)
        val start = SystemClock.elapsedRealtime()
        var previous = ""
        while (SystemClock.elapsedRealtime() - start < 6000) {
            val root = svc.rootInActiveWindow
            val p = root?.packageName?.toString()
            if (root != null && (p == "com.whatsapp" || p == "com.whatsapp.w4b")) {
                val row = firstResult(root)
                val signature = row?.text.orEmpty()
                // Take it once it stopped changing and the list is no longer the one from before typing.
                if (row != null && signature == previous && (signature != before || SystemClock.elapsedRealtime() - start > 3000)) {
                    return row
                }
                previous = signature
            }
            delay(450)
        }
        return null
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

    /** The name of the ticked contact, shown in the bar at the bottom of the forward list. */
    private fun stripLabel(root: AccessibilityNodeInfo, rowText: String): AccessibilityNodeInfo? {
        val h = Rect().also { root.getBoundsInScreen(it) }.height()
        if (h <= 0 || rowText.isBlank()) return null
        return root.collect { n ->
            val t = MetaAiFlow.labelOf(n).trim()
            n.className?.toString() != "android.widget.EditText" && t.length >= 2 &&
                !t.equals("Send", ignoreCase = true) && n.topOnScreen() > h * 0.72 &&
                rowText.contains(t, ignoreCase = true)
        }.minByOrNull { it.topOnScreen() }
    }

    /** Someone is ticked once the Send arrow, the "Add a message" bar or a checked circle shows. */
    private fun isTicked(root: AccessibilityNodeInfo, pkg: String, rowText: String): Boolean =
        findSendButton(root, pkg) != null || addMessageBox(root) != null ||
            root.findAccessibilityNodeInfosByText("Add a message").isNotEmpty() ||
            root.collect { it.isChecked }.isNotEmpty() ||
            stripLabel(root, rowText) != null

    /**
     * Ticks the first result like a finger would: an accessibility click on the row first, then a real touch
     * on its circle, then a real touch on its name. Stops as soon as the contact shows as ticked.
     */
    private suspend fun tickRow(svc: AutoSendService, pkg: String, row: ResultRow): Boolean {
        val y = row.rect.exactCenterY()
        row.node?.let { click(it) }
        delay(900)
        if (poll(1200) { isTicked(it, pkg, row.text) }) return true
        svc.tap(row.rect.right - row.rect.width() * 0.075f, y)
        delay(900)
        if (poll(1200) { isTicked(it, pkg, row.text) }) return true
        svc.tap(row.rect.left + row.rect.width() * 0.45f, y)
        delay(900)
        return poll(1500) { isTicked(it, pkg, row.text) }
    }

    /** Real touch on the Send arrow, which sits on the same row as the ticked contact's name at the bottom. */
    private suspend fun tapSendFallback(svc: AutoSendService, root: AccessibilityNodeInfo, rowText: String): Boolean {
        val label = stripLabel(root, rowText) ?: run {
            val box = addMessageBox(root) ?: return false
            val boxBottom = box.bottomOnScreen()
            root.collect {
                it.className?.toString() != "android.widget.EditText" && !it.text.isNullOrBlank() &&
                    it.topOnScreen() >= boxBottom - 5
            }.minByOrNull { it.topOnScreen() }
        } ?: return false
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
            // 2. Search by phone number (fall back to the name) and take the first result.
            val digits = phone.filter { it.isDigit() }.takeLast(10)
            var row = if (digits.length >= 7) searchAndPick(svc, pkg, digits) else null
            if (row == null) row = searchAndPick(svc, pkg, name)
            if (row == null) {
                val seen = describeScreen(svc.rootInActiveWindow)
                cleanUp(svc)
                return fail("no result row found for +$phone. Screen: $seen")
            }
            // 3. Tick it (click, then a real touch on the circle if needed).
            if (!tickRow(svc, pkg, row)) {
                cleanUp(svc)
                return fail("could not tick the first result (${row.text.take(40)})")
            }
            delay(600)
            // 4. Press Send, then check that the forward list closed.
            var sent = poll(4000) { findSendButton(it, pkg)?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true }
            if (sent) sent = poll(4000) { !stillInPicker(it, pkg) }
            if (!sent) {
                val root = svc.rootInActiveWindow
                if (root != null && stillInPicker(root, pkg) && tapSendFallback(svc, root, row.text)) {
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
