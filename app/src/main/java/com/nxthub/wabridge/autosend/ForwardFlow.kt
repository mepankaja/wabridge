package com.nxthub.wabridge.autosend

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import com.nxthub.wabridge.whatsapp.WhatsAppLauncher
import kotlinx.coroutines.delay

/**
 * Forwards the message that sits last in the owner's chat to one person, using WhatsApp's own
 * Forward screens, so the recipient sees the "Forwarded" label.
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

    private fun clickNode(node: AccessibilityNodeInfo?): Boolean =
        node?.clickableSelfOrParent()?.performAction(AccessibilityNodeInfo.ACTION_CLICK) ?: (node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) ?: false)

    private fun clickByIdOrDesc(root: AccessibilityNodeInfo, id: String, desc: String): Boolean {
        root.findAccessibilityNodeInfosByViewId(id).firstOrNull()?.clickableSelfOrParent()?.let {
            if (it.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
        }
        val byDesc = root.collect { n ->
            n.contentDescription?.toString().equals(desc, ignoreCase = true) ||
                (n.isClickable && n.text?.toString().equals(desc, ignoreCase = true))
        }.firstOrNull()
        return clickNode(byDesc)
    }

    private fun isPicker(root: AccessibilityNodeInfo, pkg: String): Boolean =
        root.findAccessibilityNodeInfosByViewId("$pkg:id/contactpicker_row_name").isNotEmpty() ||
            root.findAccessibilityNodeInfosByText("Forward to").isNotEmpty() ||
            root.findAccessibilityNodeInfosByText("Frequently contacted").isNotEmpty() ||
            root.findAccessibilityNodeInfosByText("Recent chats").isNotEmpty()

    private fun longPressLastMessage(root: AccessibilityNodeInfo, pkg: String, snippet: String): Boolean {
        val bySnippet = if (snippet.isNotBlank()) root.findAccessibilityNodeInfosByText(snippet) else emptyList()
        val candidates = bySnippet.filter { it.className?.toString() != "android.widget.EditText" }
            .ifEmpty { root.collect { it.viewIdResourceName == "$pkg:id/message_text" } }
        val last = candidates.maxByOrNull { it.bottomOnScreen() } ?: return false
        val target = last.longClickableSelfOrParent() ?: last
        return target.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)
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
     * Finds the search result and taps it so the selection circle is ticked.
     * Matches by the phone number shown in the row (or the exact contact name), never by a header.
     */
    private fun selectResult(root: AccessibilityNodeInfo, pkg: String, digits: String, name: String): Boolean {
        val textNodes = root.collect { n ->
            val t = n.text?.toString()
            t != null && !n.isEditable && n.className?.toString() != "android.widget.EditText"
        }
        val match = textNodes.filter { n ->
            val t = n.text.toString()
            val d = t.filter { it.isDigit() }
            (digits.length >= 7 && d.length >= digits.length && d.endsWith(digits)) ||
                (name.isNotBlank() && t.trim().equals(name.trim(), ignoreCase = true))
        }.minByOrNull { it.topOnScreen() }
        if (match != null) return clickNode(match)

        // Fallback: the first real row (never a section header) in the results.
        val byId = root.collect { it.viewIdResourceName == "$pkg:id/contactpicker_row_name" }
            .minByOrNull { it.topOnScreen() }
        if (byId != null) return clickNode(byId)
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

    /** The green Send arrow that appears at the bottom once someone is selected. */
    private fun findSend(root: AccessibilityNodeInfo, pkg: String): AccessibilityNodeInfo? {
        root.findAccessibilityNodeInfosByViewId("$pkg:id/send").firstOrNull()?.let { return it }
        val nodes = root.collect { n ->
            val id = n.viewIdResourceName.orEmpty()
            val desc = n.contentDescription?.toString().orEmpty()
            val cls = n.className?.toString().orEmpty()
            desc.equals("Send", ignoreCase = true) ||
                (n.isClickable && desc.startsWith("Send", ignoreCase = true)) ||
                id.endsWith("/send") || id.endsWith("send_btn") || id.endsWith("/fab") ||
                cls.endsWith("FloatingActionButton")
        }
        return nodes.maxByOrNull { it.bottomOnScreen() }
    }

    /** Taps the selection circle of the first result, for builds where tapping the row does not tick it. */
    private fun tickCircle(root: AccessibilityNodeInfo, pkg: String): Boolean {
        val circle = root.collect { n ->
            val cls = n.className?.toString().orEmpty()
            val id = n.viewIdResourceName.orEmpty()
            cls.endsWith("CheckBox") || cls.endsWith("RadioButton") ||
                id.contains("check", ignoreCase = true) || id.contains("select", ignoreCase = true)
        }.minByOrNull { it.topOnScreen() } ?: return false
        return clickNode(circle)
    }

    private fun describeScreen(root: AccessibilityNodeInfo?): String {
        if (root == null) return "no screen"
        val items = root.collect { it.isClickable }.map { n ->
            val id = n.viewIdResourceName?.substringAfter(":id/").orEmpty()
            val d = n.contentDescription?.toString().orEmpty().take(14)
            if (id.isNotEmpty()) id + (if (d.isNotEmpty()) "($d)" else "") else d
        }.filter { it.isNotEmpty() }.distinct().take(10)
        return items.joinToString(", ").take(180)
    }

    private suspend fun cleanUp(svc: AccessibilityService) {
        repeat(3) {
            svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            delay(350)
        }
    }

    private suspend fun searchAndSelect(pkg: String, query: String, digits: String, name: String): Boolean {
        if (!poll(6000) { typeInSearch(it, pkg, query) }) return false
        delay(1300) // let the list filter before choosing
        return poll(3500) { selectResult(it, pkg, digits, name) }
    }

    /** Returns true when the message was forwarded to this person. */
    suspend fun forwardTo(pkg: String, ownerPhone: String, name: String, phone: String, message: String): Boolean {
        val svc = AutoSendController.service ?: return false
        val snippet = message.lineSequence().firstOrNull().orEmpty()
            .replace(Regex("[*_~`]"), "").trim().take(20)
        fun fail(reason: String): Boolean {
            AutoSendController.lastFailure = reason
            return false
        }
        try {
            // 1. Open the owner's chat.
            svc.startActivity(
                WhatsAppLauncher.buildChatIntent(pkg, ownerPhone, "").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            delay(1800)
            // 2 + 3. Long-press the last message, then tap Forward (retry the long-press a few times).
            var forwardOpened = false
            for (attempt in 1..3) {
                if (!poll(6000) { longPressLastMessage(it, pkg, snippet) }) continue
                delay(600)
                if (poll(3500) { clickByIdOrDesc(it, "$pkg:id/menuitem_forward", "Forward") }) {
                    forwardOpened = true
                    break
                }
            }
            if (!forwardOpened) { cleanUp(svc); return fail("could not long-press the message and reach Forward") }
            delay(900)
            // 4. Search by phone number, tick the matching result; fall back to the name.
            val digits = phone.filter { it.isDigit() }.takeLast(10)
            var picked = digits.length >= 7 && searchAndSelect(pkg, digits, digits, name)
            if (!picked) picked = searchAndSelect(pkg, name, digits, name)
            if (!picked) { cleanUp(svc); return fail("no contact found for +$phone in the forward list") }
            delay(900)
            // 5. Press Send. If it is not there yet, the row tap did not tick the circle: tap the circle.
            if (!poll(2500) { findSend(it, pkg) != null }) {
                poll(2000) { tickCircle(it, pkg) }
                delay(700)
            }
            val sent = poll(5000) { root ->
                val send = findSend(root, pkg)
                send != null && clickNode(send)
            }
            if (!sent) {
                val screen = describeScreen(svc.rootInActiveWindow)
                cleanUp(svc)
                return fail("selected the contact but could not press Send. Buttons seen: $screen")
            }
            delay(1800)
            return true
        } catch (e: Exception) {
            cleanUp(svc)
            return fail("unexpected error: ${e.message}")
        }
    }
}
