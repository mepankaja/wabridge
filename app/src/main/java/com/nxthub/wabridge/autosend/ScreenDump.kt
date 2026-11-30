package com.nxthub.wabridge.autosend

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo

/** Compact text description of what the accessibility service can see on screen (for debugging). */
object ScreenDump {
    fun dump(root: AccessibilityNodeInfo): String {
        val sb = StringBuilder()
        fun walk(n: AccessibilityNodeInfo, depth: Int) {
            if (sb.length > 14000) return
            val id = n.viewIdResourceName?.substringAfter(":id/").orEmpty()
            val text = n.text?.toString().orEmpty().replace("\n", " ").take(60)
            val desc = n.contentDescription?.toString().orEmpty().replace("\n", " ").take(60)
            if (id.isNotEmpty() || text.isNotEmpty() || desc.isNotEmpty() || n.isClickable) {
                val r = Rect()
                n.getBoundsInScreen(r)
                sb.append(" ".repeat(depth.coerceAtMost(10)))
                    .append(n.className?.toString()?.substringAfterLast('.').orEmpty())
                if (id.isNotEmpty()) sb.append(" id=").append(id)
                if (text.isNotEmpty()) sb.append(" text=\"").append(text).append('"')
                if (desc.isNotEmpty()) sb.append(" desc=\"").append(desc).append('"')
                if (n.isClickable) sb.append(" [click]")
                if (n.isLongClickable) sb.append(" [long]")
                sb.append(" @").append(r.left).append(',').append(r.top).append(',')
                    .append(r.right).append(',').append(r.bottom).append('\n')
            }
            for (i in 0 until n.childCount) n.getChild(i)?.let { walk(it, depth + 1) }
        }
        walk(root, 0)
        return sb.toString()
    }
}
