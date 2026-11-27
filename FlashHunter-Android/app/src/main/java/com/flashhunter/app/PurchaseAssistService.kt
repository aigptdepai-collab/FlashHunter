package com.flashhunter.app

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.os.SystemClock
import android.widget.Toast

class PurchaseAssistService : AccessibilityService() {
    private var lastAttempt = 0L

    // «خرید» فقط به‌صورت عبارت دقیق پذیرفته می‌شود تا متن‌هایی مثل «راهنمای خرید»
    // باعث لمس اشتباهی نشوند.
    private val purchaseLabels = listOf(
        "افزودن به سبد خرید",
        "افزودن به سبد",
        "خرید کالا",
        "خرید محصول",
        "خرید همین حالا",
        "همین حالا خرید کن",
        "خرید"
    )

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.packageName?.toString() != "com.digikala") return

        val prefs = getSharedPreferences("flashhunter", MODE_PRIVATE)
        if (!prefs.getBoolean("armed", false)) return
        if (prefs.getBoolean("clicked", false)) return
        if (System.currentTimeMillis() < prefs.getLong("target", Long.MAX_VALUE)) return

        // رویدادهای تغییر محتوای صفحه باعث می‌شوند پس از تبدیل تایمر به دکمه،
        // دوباره درخت دسترس‌پذیری بررسی شود.
        val now = SystemClock.elapsedRealtime()
        if (now - lastAttempt < 150) return
        lastAttempt = now

        val root = rootInActiveWindow ?: return
        val target = findPurchaseNode(root) ?: return

        val success = clickNodeOrParent(target)
        prefs.edit().putBoolean("clicked", true).putBoolean("armed", false).apply()
        Toast.makeText(
            this,
            if (success) "FlashHunter: یک بار روی دکمه خرید لمس شد."
            else "FlashHunter: دکمه پیدا شد اما لمس انجام نشد.",
            Toast.LENGTH_LONG
        ).show()
    }

    private fun normalize(value: String): String {
        return value
            .replace('ي', 'ی')
            .replace('ك', 'ک')
            .replace("\u200c", " ")
            .replace("\u200f", "")
            .replace("\u200e", "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun findPurchaseNode(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val rawLabel = node.text?.toString()?.takeIf { it.isNotBlank() }
            ?: node.contentDescription?.toString().orEmpty()
        val label = normalize(rawLabel)

        val matches = purchaseLabels.any { phrase ->
            if (phrase == "خرید") label == phrase
            else label.contains(normalize(phrase), ignoreCase = true)
        }

        if (matches && node.isEnabled && node.isVisibleToUser) {
            return AccessibilityNodeInfo.obtain(node)
        }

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
            if (current.isClickable && current.isEnabled && current.isVisibleToUser) {
                return current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
            current = current.parent
            depth++
        }
        return false
    }

    override fun onInterrupt() {}
}
