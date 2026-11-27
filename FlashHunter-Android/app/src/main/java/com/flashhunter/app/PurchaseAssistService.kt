package com.flashhunter.app

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.os.SystemClock
import android.widget.Toast

class PurchaseAssistService : AccessibilityService() {
    private var lastAttempt = 0L

    private val purchaseLabels = listOf(
        "افزودن به سبد خرید",
        "افزودن به سبد",
        "خرید کالا",
        "خرید محصول"
    )

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.packageName?.toString() != "com.digikala") return

        val prefs = getSharedPreferences("flashhunter", MODE_PRIVATE)
        if (!prefs.getBoolean("armed", false)) return
        if (prefs.getBoolean("clicked", false)) return
        if (System.currentTimeMillis() < prefs.getLong("target", Long.MAX_VALUE)) return

        val now = SystemClock.elapsedRealtime()
        if (now - lastAttempt < 500) return
        lastAttempt = now

        val root = rootInActiveWindow ?: return
        val target = findPurchaseNode(root) ?: return

        prefs.edit().putBoolean("clicked", true).putBoolean("armed", false).apply()
        val success = clickNodeOrParent(target)
        Toast.makeText(
            this,
            if (success) "FlashHunter: یک بار روی دکمه خرید لمس شد." else "FlashHunter: دکمه پیدا شد اما لمس انجام نشد.",
            Toast.LENGTH_LONG
        ).show()
    }

    private fun findPurchaseNode(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val label = node.text?.toString()?.trim()
            ?: node.contentDescription?.toString()?.trim()
            ?: ""
        val matches = purchaseLabels.any { label.contains(it, ignoreCase = true) }
        if (matches && node.isEnabled && node.isVisibleToUser) return AccessibilityNodeInfo.obtain(node)

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findPurchaseNode(child)
            if (found != null) return found
        }
        return null
    }

    private fun clickNodeOrParent(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = node
        var depth = 0
        while (current != null && depth < 5) {
            if (current.isClickable && current.isEnabled) {
                return current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
            current = current.parent
            depth++
        }
        return false
    }

    override fun onInterrupt() {}
}
