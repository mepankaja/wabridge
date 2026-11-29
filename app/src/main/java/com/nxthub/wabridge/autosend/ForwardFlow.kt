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

    private enum class Pick { DONE, NOT_FOUND, AMBIGUOUS }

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

    private suspend fun pickByName(pkg: String, name: String): Pick {
        var result = Pick.NOT_FOUND
        poll(3500) { root ->
            val rows = root.collect { it.viewIdResourceName == "$pkg:id/contactpicker_row_name" }
            val exact = rows.filter { it.text?.toString()?.trim().equals(name.trim(), ignoreCase = true) }
            when {
                exact.size == 1 -> {
                    val ok = exact[0].clickableSelfOrParent()?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
                    result = if (ok) Pick.DONE else Pick.NOT_FOUND
                    true
                }
                exact.size > 1 -> { result = Pick.AMBIGUOUS; true }
                else -> false
            }
        }
        return result
    }

    private suspend fun pickByNumber(pkg: String): Pick {
        var result = Pick.NOT_FOUND
        poll(3500) { root ->
            val rows = root.collect { it.viewIdResourceName == "$pkg:id/contactpicker_row_name" }
            if (rows.size == 1) {
                val ok = rows[0].clickableSelfOrParent()?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
                result = if (ok) Pick.DONE else Pick.NOT_FOUND
                true
            } else false
        }
        return result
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
        try {
            // 1. Open the owner's chat.
            svc.startActivity(
                WhatsAppLauncher.buildChatIntent(pkg, ownerPhone, "").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            delay(1500)
            // 2. Long-press the last message (the one just sent to the owner).
            if (!poll(8000) { longPressLastMessage(it, pkg, snippet) }) { cleanUp(svc); return false }
            delay(500)
            // 3. Tap Forward.
            if (!poll(5000) { clickByIdOrDesc(it, "$pkg:id/menuitem_forward", "Forward") }) { cleanUp(svc); return false }
            delay(800)
            // 4. Search for the person by name and pick the one exact match.
            if (!poll(6000) { typeInSearch(it, pkg, name) }) { cleanUp(svc); return false }
            delay(1000)
            var pick = pickByName(pkg, name)
            if (pick == Pick.NOT_FOUND) {
                // Fall back to the phone number, which is unique.
                val digits = phone.filter { it.isDigit() }.takeLast(10)
                if (digits.length >= 7 && poll(4000) { typeInSearch(it, pkg, digits) }) {
                    delay(1000)
                    pick = pickByNumber(pkg)
                }
            }
            if (pick != Pick.DONE) { cleanUp(svc); return false }
            // 5. Press Send in the picker.
            if (!poll(5000) { clickByIdOrDesc(it, "$pkg:id/send", "Send") }) { cleanUp(svc); return false }
            delay(1800)
            return true
        } catch (e: Exception) {
            cleanUp(svc)
            return false
        }
    }
}
