package com.nxthub.wabridge.autosend

import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import com.nxthub.wabridge.whatsapp.WhatsAppLauncher
import android.accessibilityservice.AccessibilityService
import android.content.Intent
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

    private fun clickByIdOrDesc(root: AccessibilityNodeInfo, id: String, desc: String): Boolean {
        root.findAccessibilityNodeInfosByViewId(id).firstOrNull()?.clickableSelfOrParent()?.let {
            if (it.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
        }
        val byDesc = root.collect { n ->
            n.contentDescription?.toString().equals(desc, ignoreCase = true) ||
                (n.isClickable && n.text?.toString().equals(desc, ignoreCase = true))
        }.firstOrNull()
        return byDesc?.clickableSelfOrParent()?.performAction(AccessibilityNodeInfo.ACTION_CLICK) ?: false
    }

    private fun isPicker(root: AccessibilityNodeInfo, pkg: String): Boolean =
        root.findAccessibilityNodeInfosByViewId("$pkg:id/contactpicker_row_name").isNotEmpty() ||
            root.findAccessibilityNodeInfosByText("Forward to").isNotEmpty()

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

    /** Clicks the first search result in the forward picker. */
    private fun clickFirstResult(root: AccessibilityNodeInfo, pkg: String): Boolean {
        val rows = root.collect { it.viewIdResourceName == "$pkg:id/contactpicker_row_name" }
        val first = rows.minByOrNull { it.topOnScreen() }
        if (first != null) {
            return first.clickableSelfOrParent()?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
        }
        // Fallback when view ids differ: first child of the results list.
        val list = root.collect {
            val c = it.className?.toString().orEmpty()
            c.endsWith("RecyclerView") || c.endsWith("ListView")
        }.firstOrNull() ?: return false
        val child = list.getChild(0) ?: return false
        return (child.clickableSelfOrParent() ?: child).performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    private suspend fun searchAndPick(pkg: String, query: String): Boolean {
        if (!poll(6000) { typeInSearch(it, pkg, query) }) return false
        delay(1300) // let the list filter before choosing
        return poll(3500) { clickFirstResult(it, pkg) }
    }

    private suspend fun cleanUp(svc: AccessibilityService) {
        repeat(3) {
            svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            delay(350)
        }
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
            // 4. Search by phone number and choose the first result; fall back to the name.
            val digits = phone.filter { it.isDigit() }.takeLast(10)
            var picked = digits.length >= 7 && searchAndPick(pkg, digits)
            if (!picked) picked = searchAndPick(pkg, name)
            if (!picked) { cleanUp(svc); return fail("no contact found for +$phone in the forward list") }
            // 5. Press Send in the picker.
            if (!poll(5000) { clickByIdOrDesc(it, "$pkg:id/send", "Send") }) {
                cleanUp(svc); return fail("Send button not found after choosing the contact")
            }
            delay(1800)
            return true
        } catch (e: Exception) {
            cleanUp(svc)
            return fail("unexpected error: ${e.message}")
        }
    }
}
