package com.nxthub.wabridge.autosend

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo

internal fun AccessibilityNodeInfo.collect(
    out: MutableList<AccessibilityNodeInfo> = mutableListOf(),
    predicate: (AccessibilityNodeInfo) -> Boolean
): MutableList<AccessibilityNodeInfo> {
    if (predicate(this)) out.add(this)
    for (i in 0 until childCount) getChild(i)?.collect(out, predicate)
    return out
}

internal fun AccessibilityNodeInfo.clickableSelfOrParent(): AccessibilityNodeInfo? {
    var n: AccessibilityNodeInfo? = this
    while (n != null && !n.isClickable) n = n.parent
    return n
}

internal fun AccessibilityNodeInfo.longClickableSelfOrParent(): AccessibilityNodeInfo? {
    var n: AccessibilityNodeInfo? = this
    while (n != null && !n.isLongClickable) n = n.parent
    return n
}

internal fun AccessibilityNodeInfo.bottomOnScreen(): Int {
    val r = Rect()
    getBoundsInScreen(r)
    return r.bottom
}

internal fun AccessibilityNodeInfo.topOnScreen(): Int {
    val r = Rect()
    getBoundsInScreen(r)
    return r.top
}

internal fun AccessibilityNodeInfo.leftOnScreen(): Int {
    val r = Rect()
    getBoundsInScreen(r)
    return r.left
}

internal fun AccessibilityNodeInfo.leftOnScreen(): Int {
    val r = Rect()
    getBoundsInScreen(r)
    return r.left
}

internal fun AccessibilityNodeInfo.sizeOnScreen(): Pair<Int, Int> {
    val r = Rect()
    getBoundsInScreen(r)
    return Pair(r.width(), r.height())
}
