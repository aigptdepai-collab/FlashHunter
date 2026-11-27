package com.flashhunter.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class PurchaseAssistService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private var pickerView: LinearLayout? = null
    private var pickerParams: WindowManager.LayoutParams? = null
    private var windowManager: WindowManager? = null

    private val purchaseLabels = listOf(
        "افزودن به سبد خرید",
        "افزودن به سبد",
        "خرید کالا",
        "خرید محصول",
        "خرید همین حالا",
        "همین حالا خرید کن",
        "خرید"
    )

    private val checkRunnable = object : Runnable {
        override fun run() {
            val prefs = getSharedPreferences("flashhunter", MODE_PRIVATE)
            if (!prefs.getBoolean("armed", false) || prefs.getBoolean("clicked", false)) return

            val root = rootInActiveWindow
            if (root != null && root.packageName?.toString() == "com.digikala" &&
                System.currentTimeMillis() >= prefs.getLong("target", Long.MAX_VALUE)) {
                performConfiguredTap(prefs, root)
                return
            }
            handler.postDelayed(this, 60)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val prefs = getSharedPreferences("flashhunter", MODE_PRIVATE)
        if (event.packageName?.toString() == "com.digikala") {
            if (prefs.getBoolean("pick_requested", false)) {
                showPicker()
                return
            }
            if (prefs.getBoolean("armed", false) && !prefs.getBoolean("clicked", false)) {
                handler.removeCallbacks(checkRunnable)
                handler.post(checkRunnable)
            }
        }
    }

    private fun performConfiguredTap(
        prefs: android.content.SharedPreferences,
        root: AccessibilityNodeInfo
    ) {
        if (prefs.getBoolean("manual_point_set", false)) {
            val metrics = realDisplayMetrics()
            val nx = prefs.getFloat("tap_x_ratio", 0.5f)
            val ny = prefs.getFloat("tap_y_ratio", 0.5f)
            val x = (nx * metrics.widthPixels).coerceIn(1f, (metrics.widthPixels - 1).toFloat())
            val y = (ny * metrics.heightPixels).coerceIn(1f, (metrics.heightPixels - 1).toFloat())

            // قفل پیش از ارسال حرکت برای جلوگیری از لمس تکراری
            prefs.edit().putBoolean("clicked", true).putBoolean("armed", false).apply()
            handler.removeCallbacks(checkRunnable)

            val path = Path().apply { moveTo(x, y) }
            val gesture = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0, 70))
                .build()

            val accepted = dispatchGesture(gesture, object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    Toast.makeText(this@PurchaseAssistService, "FlashHunter: لمس نقطه انتخاب‌شده ارسال شد؛ ادامه خرید را دستی انجام بده.", Toast.LENGTH_LONG).show()
                }
                override fun onCancelled(gestureDescription: GestureDescription?) {
                    Toast.makeText(this@PurchaseAssistService, "FlashHunter: لمس توسط سیستم لغو شد.", Toast.LENGTH_LONG).show()
                }
            }, null)
            if (!accepted) {
                Toast.makeText(this, "FlashHunter: سیستم لمس مختصاتی را نپذیرفت.", Toast.LENGTH_LONG).show()
            }
            return
        }

        val target = findPurchaseNode(root) ?: return
        val success = clickNodeOrParent(target)
        prefs.edit().putBoolean("clicked", true).putBoolean("armed", false).apply()
        handler.removeCallbacks(checkRunnable)
        Toast.makeText(
            this,
            if (success) "FlashHunter: یک بار روی دکمه خرید لمس شد."
            else "FlashHunter: دکمه پیدا شد اما لمس انجام نشد.",
            Toast.LENGTH_LONG
        ).show()
    }

    private fun showPicker() {
        if (pickerView != null) return
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        windowManager = wm
        val metrics = realDisplayMetrics()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(5), dp(5), dp(8), dp(5))
            background = GradientDrawable().apply {
                setColor(0xEE171923.toInt())
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), 0xFFFF713D.toInt())
            }
        }

        val marker = TextView(this).apply {
            text = "✥"
            textSize = 34f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0xFFFF713D.toInt())
                setStroke(dp(3), Color.WHITE)
            }
        }
        root.addView(marker, LinearLayout.LayoutParams(dp(64), dp(64)))

        val save = Button(this).apply {
            text = "ثبت نقطه"
            textSize = 13f
            isAllCaps = false
            setOnClickListener {
                val params = pickerParams ?: return@setOnClickListener
                val m = realDisplayMetrics()
                val centerX = (params.x + dp(37)).coerceIn(1, m.widthPixels - 1)
                val centerY = (params.y + dp(37)).coerceIn(1, m.heightPixels - 1)
                val prefs = getSharedPreferences("flashhunter", MODE_PRIVATE)
                prefs.edit()
                    .putFloat("tap_x_ratio", centerX.toFloat() / m.widthPixels)
                    .putFloat("tap_y_ratio", centerY.toFloat() / m.heightPixels)
                    .putBoolean("manual_point_set", true)
                    .putBoolean("pick_requested", false)
                    .apply()
                removePicker()
                Toast.makeText(this@PurchaseAssistService, "نقطه لمس ذخیره شد. حالا به FlashHunter برگرد و زمان را تنظیم کن.", Toast.LENGTH_LONG).show()
            }
        }
        root.addView(save, LinearLayout.LayoutParams(dp(112), dp(56)).apply {
            marginStart = dp(6)
        })

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = ((metrics.widthPixels - dp(190)) / 2).coerceAtLeast(0)
            y = (metrics.heightPixels / 2).coerceAtLeast(0)
        }

        marker.setOnTouchListener(object : View.OnTouchListener {
            private var downRawX = 0f
            private var downRawY = 0f
            private var startX = 0
            private var startY = 0
            override fun onTouch(v: View, event: MotionEvent): Boolean {
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        downRawX = event.rawX
                        downRawY = event.rawY
                        startX = params.x
                        startY = params.y
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        params.x = startX + (event.rawX - downRawX).toInt()
                        params.y = startY + (event.rawY - downRawY).toInt()
                        try { wm.updateViewLayout(root, params) } catch (_: Exception) {}
                        return true
                    }
                    MotionEvent.ACTION_UP -> return true
                }
                return false
            }
        })

        try {
            wm.addView(root, params)
            pickerView = root
            pickerParams = params
        } catch (_: Exception) {
            Toast.makeText(this, "نمایش نشانگر ممکن نشد؛ سرویس دسترس‌پذیری را بررسی کن.", Toast.LENGTH_LONG).show()
            getSharedPreferences("flashhunter", MODE_PRIVATE).edit().putBoolean("pick_requested", false).apply()
        }
    }

    private fun removePicker() {
        val view = pickerView ?: return
        try { windowManager?.removeView(view) } catch (_: Exception) {}
        pickerView = null
        pickerParams = null
    }

    private fun realDisplayMetrics(): DisplayMetrics {
        val metrics = DisplayMetrics()
        if (windowManager == null) {
            windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        }
        @Suppress("DEPRECATION")
        windowManager?.defaultDisplay?.getRealMetrics(metrics)
        if (metrics.widthPixels <= 0 || metrics.heightPixels <= 0) {
            metrics.setTo(resources.displayMetrics)
        }
        return metrics
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun normalize(value: String): String {
        return value.replace('ي', 'ی')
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
            if (current.isClickable && current.isEnabled && current.isVisibleToUser) {
                return current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
            current = current.parent
            depth++
        }
        return false
    }

    override fun onInterrupt() {
        handler.removeCallbacks(checkRunnable)
        removePicker()
    }

    override fun onDestroy() {
        handler.removeCallbacks(checkRunnable)
        removePicker()
        super.onDestroy()
    }
}
