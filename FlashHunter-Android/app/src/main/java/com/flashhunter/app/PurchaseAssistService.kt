package com.flashhunter.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.hardware.HardwareBuffer
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

class PurchaseAssistService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private var pickerView: LinearLayout? = null
    private var pickerParams: WindowManager.LayoutParams? = null
    private var windowManager: WindowManager? = null
    private var statusView: TextView? = null
    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    private val screenshotBusy = AtomicBoolean(false)
    private var lastScanAt = 0L
    private var scanScheduled = false
    private val MIN_SCREENSHOT_INTERVAL_MS = 600L

    private fun scheduleScan(delayMs: Long) {
        if (scanScheduled) return
        scanScheduled = true
        handler.postDelayed(scanRunnable, delayMs.coerceAtLeast(0L))
    }

    private val scanRunnable: Runnable = object : Runnable {
        override fun run() {
            scanScheduled = false
            val prefs = getSharedPreferences("flashhunter", MODE_PRIVATE)
            if (!prefs.getBoolean("armed", false) || prefs.getBoolean("clicked", false)) return
            val scans = prefs.getInt("scan_count", 0) + 1
            prefs.edit().putInt("scan_count", scans).putLong("last_scan_at", System.currentTimeMillis()).putString("scan_state", "scanning").apply()
            updateStatusOverlay("FlashHunter فعال | اسکن شماره " + scans)
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                notifyStatus("تشخیص تصویری به اندروید ۱۱ یا بالاتر نیاز دارد.")
                prefs.edit().putBoolean("armed", false).apply()
                return
            }
            val now = System.currentTimeMillis()
            val remaining = MIN_SCREENSHOT_INTERVAL_MS - (now - lastScanAt)
            if (remaining > 0L) {
                scheduleScan(remaining)
                return
            }
            if (screenshotBusy.compareAndSet(false, true)) {
                lastScanAt = now
                try {
                    takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
                        override fun onSuccess(result: ScreenshotResult) {
                            var bitmap: Bitmap? = null
                            try {
                                val hardware = result.hardwareBuffer
                                val wrapped = Bitmap.wrapHardwareBuffer(hardware, result.colorSpace)
                                bitmap = wrapped?.copy(Bitmap.Config.ARGB_8888, false)
                                try { hardware.close() } catch (_: Exception) {}
                                if (bitmap == null) {
                                    prefs.edit().putString("scan_state", "screenshot_error").putString("scan_message", "ساخت تصویر ناموفق بود").apply()
                                    updateStatusOverlay("خطا در آماده‌سازی تصویر")
                                    screenshotBusy.set(false)
                                    scheduleScan(MIN_SCREENSHOT_INTERVAL_MS)
                                    return
                                }
                                val capturedBitmap = bitmap
                                val image = InputImage.fromBitmap(capturedBitmap, 0)
                                recognizer.process(image)
                                    .addOnSuccessListener { visionText ->
                                        val foundTimerText = visionText.text.contains(":")
                                        prefs.edit().putString("scan_state", if (foundTimerText) "timer_text_seen" else "timer_not_seen").apply()
                                        updateStatusOverlay(if (foundTimerText) "اسکن فعال | متن زمان دیده شد" else "اسکن فعال | تایمر در تصویر پیدا نشد")
                                        val timerPointX = prefs.getFloat("timer_x_ratio", 0.5f) * capturedBitmap.width
                                        val timerPointY = prefs.getFloat("timer_y_ratio", 0.5f) * capturedBitmap.height
                                        val candidates = visionText.textBlocks.flatMap { block ->
                                            block.lines.mapNotNull { line ->
                                                val box = line.boundingBox ?: return@mapNotNull null
                                                val raw = normalizeTimerDigits(line.text).replace('٫', ':').replace('：', ':')
                                                val match = Regex("(?<![0-9])([0-9]{1,2}:[0-9]{2}(?::[0-9]{2})?)(?![0-9])").find(raw)
                                                    ?: return@mapNotNull null
                                                val parts = match.value.split(":").mapNotNull { it.toIntOrNull() }
                                                if (parts.size !in 2..3) return@mapNotNull null
                                                val seconds = if (parts.size == 3) parts[0] * 3600 + parts[1] * 60 + parts[2]
                                                else parts[0] * 60 + parts[1]
                                                val cx = box.exactCenterX()
                                                val cy = box.exactCenterY()
                                                Triple(abs(cx - timerPointX) + abs(cy - timerPointY), seconds, match.value)
                                            }
                                        }
                                        val chosen = candidates.minByOrNull { it.first }
                                        if (chosen != null && chosen.first < capturedBitmap.width * 0.75f && chosen.second <= 0) {
                                            performConfiguredTap(prefs)
                                        }
                                    }
                                    .addOnCompleteListener {
                                        bitmap.recycle()
                                        screenshotBusy.set(false)
                                        if (prefs.getBoolean("armed", false) && !prefs.getBoolean("clicked", false)) {
                                            scheduleScan(MIN_SCREENSHOT_INTERVAL_MS)
                                        }
                                    }
                            } catch (_: Exception) {
                                bitmap?.recycle()
                                screenshotBusy.set(false)
                                scheduleScan(MIN_SCREENSHOT_INTERVAL_MS)
                            }
                        }
                        override fun onFailure(errorCode: Int) {
                            prefs.edit().putString("scan_state", "screenshot_error").putString("scan_message", "خطای اسکرین‌شات: " + errorCode).apply()
                            updateStatusOverlay("خطای اسکرین‌شات: " + errorCode)
                            screenshotBusy.set(false)
                            if (prefs.getBoolean("armed", false)) scheduleScan(MIN_SCREENSHOT_INTERVAL_MS)
                        }
                    })
                } catch (_: Exception) {
                    screenshotBusy.set(false)
                    scheduleScan(MIN_SCREENSHOT_INTERVAL_MS)
                }
            } else {
                scheduleScan(MIN_SCREENSHOT_INTERVAL_MS)
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        val prefs = getSharedPreferences("flashhunter", MODE_PRIVATE)
        if (prefs.getBoolean("armed", false) && !prefs.getBoolean("clicked", false)) {
            updateStatusOverlay("FlashHunter فعال شد؛ شروع اسکن…")
            handler.removeCallbacks(scanRunnable)
            scanScheduled = false
            scheduleScan(0L)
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
                if (!scanScheduled && !screenshotBusy.get()) {
                    updateStatusOverlay("FlashHunter آماده پایش است")
                    scheduleScan(0L)
                }
            }
        }
    }

    private fun performConfiguredTap(prefs: android.content.SharedPreferences) {
        if (!prefs.getBoolean("armed", false) || prefs.getBoolean("clicked", false)) return
        val metrics = realDisplayMetrics()
        val x = (prefs.getFloat("tap_x_ratio", 0.5f) * metrics.widthPixels)
            .coerceIn(1f, (metrics.widthPixels - 1).toFloat())
        val y = (prefs.getFloat("tap_y_ratio", 0.5f) * metrics.heightPixels)
            .coerceIn(1f, (metrics.heightPixels - 1).toFloat())
        prefs.edit().putBoolean("clicked", true).putBoolean("armed", false).apply()
        handler.removeCallbacks(scanRunnable)
        scanScheduled = false
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 55))
            .build()
        val accepted = dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                notifyStatus("تایمر انتخاب‌شده به صفر رسید؛ یک لمس ارسال شد. ادامه خرید دستی است.")
            }
            override fun onCancelled(gestureDescription: GestureDescription?) {
                notifyStatus("لمس توسط سیستم لغو شد.")
            }
        }, null)
        if (!accepted) notifyStatus("سیستم لمس مختصاتی را نپذیرفت.")
    }

    private fun showPicker() {
        if (pickerView != null) return
        val prefs = getSharedPreferences("flashhunter", MODE_PRIVATE)
        val mode = prefs.getString("pick_mode", "timer") ?: "timer"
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
            text = if (mode == "timer") "◉" else "✥"
            textSize = 32f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (mode == "timer") 0xFF168BFF.toInt() else 0xFFFF713D.toInt())
                setStroke(dp(3), Color.WHITE)
            }
        }
        root.addView(marker, LinearLayout.LayoutParams(dp(62), dp(62)))
        val save = Button(this).apply {
            text = if (mode == "timer") "ثبت تایمر" else "ثبت دکمه"
            textSize = 13f
            isAllCaps = false
            setOnClickListener {
                val params = pickerParams ?: return@setOnClickListener
                val m = realDisplayMetrics()
                val centerX = (params.x + dp(36)).coerceIn(1, m.widthPixels - 1)
                val centerY = (params.y + dp(36)).coerceIn(1, m.heightPixels - 1)
                val edit = prefs.edit()
                if (mode == "timer") {
                    edit.putFloat("timer_x_ratio", centerX.toFloat() / m.widthPixels)
                        .putFloat("timer_y_ratio", centerY.toFloat() / m.heightPixels)
                        .putBoolean("timer_point_set", true)
                        .putString("pick_mode", "button")
                        .putBoolean("pick_requested", true)
                        .apply()
                    removePicker()
                    Toast.makeText(this@PurchaseAssistService, "تایمر ثبت شد؛ حالا نشانگر را روی دکمه خرید همان محصول بگذار و ثبت دکمه را بزن.", Toast.LENGTH_LONG).show()
                    handler.postDelayed({ showPicker() }, 500)
                } else {
                    edit.putFloat("tap_x_ratio", centerX.toFloat() / m.widthPixels)
                        .putFloat("tap_y_ratio", centerY.toFloat() / m.heightPixels)
                        .putBoolean("manual_point_set", true)
                        .putBoolean("pick_requested", false)
                        .putBoolean("target_configured", true)
                        .apply()
                    removePicker()
                    Toast.makeText(this@PurchaseAssistService, "تایمر و دکمه ثبت شدند. به FlashHunter برگرد و تشخیص خودکار را شروع کن.", Toast.LENGTH_LONG).show()
                }
            }
        }
        root.addView(save, LinearLayout.LayoutParams(dp(116), dp(54)).apply { marginStart = dp(6) })
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = ((metrics.widthPixels - dp(190)) / 2).coerceAtLeast(0)
            y = (metrics.heightPixels / 2).coerceAtLeast(0)
        }
        marker.setOnTouchListener(object : View.OnTouchListener {
            private var downX = 0f
            private var downY = 0f
            private var startX = 0
            private var startY = 0
            override fun onTouch(v: View, event: MotionEvent): Boolean {
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = event.rawX; downY = event.rawY
                        startX = params.x; startY = params.y
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        params.x = startX + (event.rawX - downX).toInt()
                        params.y = startY + (event.rawY - downY).toInt()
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
            Toast.makeText(this, "نمایش نشانگر ممکن نشد؛ دسترسی‌پذیری را بررسی کن.", Toast.LENGTH_LONG).show()
            prefs.edit().putBoolean("pick_requested", false).apply()
        }
    }


    private fun updateStatusOverlay(message: String) {
        handler.post {
            val existing = statusView
            if (existing != null) { existing.text = message; return@post }
            val wm = getSystemService(WINDOW_SERVICE) as WindowManager
            windowManager = wm
            val label = TextView(this).apply {
                text = message
                textSize = 13f
                setTextColor(Color.WHITE)
                setPadding(dp(14), dp(9), dp(14), dp(9))
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    setColor(0xEE17212B.toInt())
                    cornerRadius = dp(18).toFloat()
                    setStroke(dp(1), 0xFF24C78A.toInt())
                }
            }
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; y = dp(42) }
            try { wm.addView(label, params); statusView = label }
            catch (_: Exception) { }
        }
    }

    private fun removeStatusOverlay() {
        val view = statusView ?: return
        try { windowManager?.removeView(view) } catch (_: Exception) {}
        statusView = null
    }

    private fun removePicker() {
        val view = pickerView ?: return
        try { windowManager?.removeView(view) } catch (_: Exception) {}
        pickerView = null
        pickerParams = null
    }

    private fun realDisplayMetrics(): DisplayMetrics {
        val metrics = DisplayMetrics()
        if (windowManager == null) windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        @Suppress("DEPRECATION")
        windowManager?.defaultDisplay?.getRealMetrics(metrics)
        if (metrics.widthPixels <= 0 || metrics.heightPixels <= 0) metrics.setTo(resources.displayMetrics)
        return metrics
    }

    private fun normalizeTimerDigits(value: String): String = value.map { ch ->
        when (ch) {
            in '\u06F0'..'\u06F9' -> ('0'.code + (ch.code - '\u06F0'.code)).toChar()
            in '\u0660'..'\u0669' -> ('0'.code + (ch.code - '\u0660'.code)).toChar()
            else -> ch
        }
    }.joinToString("")

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    private fun notifyStatus(message: String) = Toast.makeText(this, "FlashHunter: $message", Toast.LENGTH_LONG).show()

    override fun onInterrupt() {
        handler.removeCallbacks(scanRunnable)
        scanScheduled = false
        removePicker()
        removeStatusOverlay()
    }

    override fun onDestroy() {
        handler.removeCallbacks(scanRunnable)
        removePicker()
        removeStatusOverlay()
        try { recognizer.close() } catch (_: Exception) {}
        super.onDestroy()
    }
}
