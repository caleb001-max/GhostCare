package com.ghostcare.app

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Auto-Clean service.
 *
 * Android only allows the system Settings app to clear another app's
 * cache. When (and only when) a cleaning session is active, this service
 * taps "Storage" on the App info page and then "Clear cache" on the
 * Storage page — the exact same buttons a person would tap. It does
 * nothing at any other time, and it never touches "Clear data".
 *
 * Robustness notes:
 *  - The visible text node is often NOT the clickable node (the parent
 *    row is), so clicks walk up to the nearest clickable ancestor.
 *  - A debounce prevents double-taps / loops on event bursts.
 *  - A try/catch guarantees the service can never crash on a stale node.
 *  - If a phone shows a "Clear cache?" confirmation dialog, OK is tapped.
 */
class CacheAccessibilityService : AccessibilityService() {

    private var lastClickTime = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_ACTIVE, false)) return

        // Debounce: ignore bursts of events so we never double-tap.
        val now = SystemClock.uptimeMillis()
        if (now - lastClickTime < 700) return

        val root = rootInActiveWindow ?: return
        try {
            // Some phones show a "Clear cache?" dialog — tap OK if so.
            if (tapDialogOk(root)) {
                lastClickTime = now
                return
            }
            // 1) App info page -> tap "Storage"
            findNodeByText(root, "Storage")?.let { node ->
                try {
                    if (clickNode(node)) lastClickTime = now
                } finally {
                    node.recycle()
                }
            }
            // 2) Storage page -> tap "Clear cache"
            findNodeByText(root, "Clear cache")?.let { node ->
                try {
                    if (clickNode(node)) lastClickTime = now
                } finally {
                    node.recycle()
                }
            }
        } catch (e: Exception) {
            // Never let the service crash on a stale/recycled node.
        } finally {
            root.recycle()
        }
    }

    override fun onInterrupt() = Unit

    /** Taps OK only when a dialog mentioning "cache" is on screen. */
    private fun tapDialogOk(root: AccessibilityNodeInfo): Boolean {
        if (findNodeContaining(root, "cache") == null) return false
        val ok = findNodeByText(root, "OK") ?: findNodeByText(root, "Clear cache")
            ?: return false
        return try {
            clickNode(ok)
        } finally {
            ok.recycle()
        }
    }

    /**
     * Clicks [node], or its nearest clickable ancestor (the text node is
     * frequently not clickable itself — the row/button around it is).
     * The caller owns [node] and recycles it; intermediate parents obtained
     * here are recycled before returning.
     */
    private fun clickNode(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = node
        var hops = 0
        while (current != null && hops < 8) {
            if (current.isClickable) {
                return current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
            val parent = current.parent
            if (current !== node) current.recycle()
            current = parent
            hops++
        }
        return false
    }

    private fun findNodeByText(
        root: AccessibilityNodeInfo,
        target: String
    ): AccessibilityNodeInfo? {
        val matches = root.findAccessibilityNodeInfosByText(target)
        if (matches.isNotEmpty()) {
            val first = matches[0]
            for (i in 1 until matches.size) matches[i].recycle()
            return first
        }
        return findByTextIgnoreCase(root, target)
    }

    private fun findNodeContaining(
        node: AccessibilityNodeInfo,
        part: String
    ): AccessibilityNodeInfo? {
        val text = node.text?.toString()
        if (text != null && text.contains(part, ignoreCase = true)) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findNodeContaining(child, part)
            if (found != null) {
                if (found !== child) child.recycle()
                return found
            }
            child.recycle()
        }
        return null
    }

    private fun findByTextIgnoreCase(
        node: AccessibilityNodeInfo,
        target: String
    ): AccessibilityNodeInfo? {
        val text = node.text?.toString()
        if (text != null && text.equals(target, ignoreCase = true)) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findByTextIgnoreCase(child, target)
            if (found != null) {
                if (found !== child) child.recycle()
                return found
            }
            child.recycle()
        }
        return null
    }

    companion object {
        const val PREFS = "ghostcare_prefs"
        const val KEY_ACTIVE = "auto_clean_active"
    }
}
