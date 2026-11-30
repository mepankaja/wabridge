package com.nxthub.wabridge.autosend

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import kotlinx.coroutines.CompletableDeferred
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Presses the Send button in WhatsApp for the chat that WABridge just opened.
 * It only reacts while an auto-send is in progress and only inside WhatsApp / WhatsApp Business.
 */
class AutoSendService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        AutoSendController.service = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        AutoSendController.service = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        AutoSendController.service = null
        super.onDestroy()
    }

    override fun onInterrupt() {}

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val waiting = AutoSendController.waiting ?: return
        if (waiting.isCompleted) return
        val root = rootInActiveWindow ?: return
        val pkg = root.packageName?.toString() ?: return
        if (pkg != "com.whatsapp" && pkg != "com.whatsapp.w4b") return
        val send = findSendButton(root, pkg) ?: return
        if (send.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            AutoSendController.report(true)
        }
    }

    private fun findSendButton(root: AccessibilityNodeInfo, pkg: String): AccessibilityNodeInfo? {
        root.findAccessibilityNodeInfosByViewId("$pkg:id/send").firstOrNull { it.isEnabled }?.let { return it }
        // Fallback for builds where the view id changes: a clickable node described as "Send".
        return root.findAccessibilityNodeInfosByText("Send").firstOrNull {
            it.isClickable && it.isEnabled && it.contentDescription?.toString().equals("Send", ignoreCase = true)
        }
    }

    /** A real long press at the given screen position. */
    suspend fun longPress(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 700))
            .build()
        val done = CompletableDeferred<Boolean>()
        val dispatched = dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) { done.complete(true) }
            override fun onCancelled(gestureDescription: GestureDescription?) { done.complete(false) }
        }, null)
        return if (dispatched) done.await() else false
    }

    /** A real touch at the given screen position, for buttons that do not respond to accessibility clicks. */
    suspend fun tap(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 60))
            .build()
        val done = CompletableDeferred<Boolean>()
        val dispatched = dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) { done.complete(true) }
            override fun onCancelled(gestureDescription: GestureDescription?) { done.complete(false) }
        }, null)
        return if (dispatched) done.await() else false
    }
}
