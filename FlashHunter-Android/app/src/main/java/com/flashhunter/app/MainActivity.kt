package com.flashhunter.app

import android.app.Activity
import android.os.Bundle
import android.os.CountDownTimer
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.Gravity
import android.widget.*
import android.graphics.Color
import android.graphics.Typeface

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("flashhunter", Context.MODE_PRIVATE) }
    private var timer: CountDownTimer? = null
    private lateinit var status: TextView
    private lateinit var countdown: TextView
    private lateinit var secondsInput: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        refreshStatus()
    }

    private fun buildUi() {
        val scroll = ScrollView(this)
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 36, 28, 28)
            setBackgroundColor(Color.rgb(15, 17, 23))
        }
        scroll.addView(panel)
        setContentView(scroll)

        fun text(value: String, size: Float, color: Int = Color.WHITE, bold: Boolean = false): TextView {
            return TextView(this).apply {
                text = value
                textSize = size
                setTextColor(color)
                if (bold) setTypeface(null, Typeface.BOLD)
                setPadding(0, 10, 0, 10)
            }
        }
        fun button(label: String, action: () -> Unit) {
            val b = Button(this).apply {
                this.text = label
                setOnClickListener { action() }
            }
            panel.addView(b, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 10 })
        }

        panel.addView(text("⚡ FLASH HUNTER", 28f, Color.rgb(255, 105, 55), true))
        panel.addView(text("دستیار آماده‌سازی خرید تخفیفی", 15f, Color.LTGRAY))
        panel.addView(text("این نسخه فقط دکمه قابل مشاهده را تشخیص می‌دهد و یک بار لمس می‌کند؛ خرید و پرداخت نهایی دستی است.", 14f, Color.LTGRAY))

        panel.addView(text("زمان تا فعال‌سازی (ثانیه)", 16f, Color.WHITE, true))
        secondsInput = EditText(this).apply {
            setText("30")
            inputType = 2
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            hint = "مثلاً 30"
            setPadding(16, 8, 16, 8)
            setBackgroundColor(Color.rgb(38, 41, 50))
        }
        panel.addView(secondsInput)

        countdown = text("00:00", 38f, Color.rgb(255, 105, 55), true).apply {
            gravity = Gravity.CENTER
        }
        panel.addView(countdown)

        status = text("وضعیت: آماده‌سازی", 15f, Color.LTGRAY)
        panel.addView(status)

        button("۱. فعال‌سازی دسترسی‌پذیری") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        button("۲. شروع آماده‌باش") { arm() }
        button("توقف / لغو عملیات") { disarm("عملیات توسط کاربر لغو شد") }
        button("باز کردن دیجی‌کالا") {
            val launch = packageManager.getLaunchIntentForPackage("com.digikala")
            if (launch != null) startActivity(launch)
            else Toast.makeText(this, "اپلیکیشن دیجی‌کالا پیدا نشد؛ آن را نصب یا به‌روزرسانی کن.", Toast.LENGTH_LONG).show()
        }
        panel.addView(text("راهنما: ابتدا سرویس را در تنظیمات Accessibility روشن کن. سپس زمان را وارد کن، آماده‌باش را بزن و به صفحه محصول در اپ رسمی دیجی‌کالا برو. برنامه فقط یک بار برای دکمه‌های خرید شناخته‌شده اقدام می‌کند.", 13f, Color.LTGRAY))
        panel.addView(text("محدودیت: اگر اپلیکیشن متن/دکمه را در دسترس‌پذیری منتشر نکند، این روش نمی‌تواند آن را تشخیص دهد. تأخیر شبکه و صف سرور نیز قابل حذف نیست.", 12f, Color.rgb(255, 190, 120)))
    }

    private fun arm() {
        val seconds = secondsInput.text.toString().toLongOrNull()
        if (seconds == null || seconds < 0 || seconds > 86400) {
            Toast.makeText(this, "زمان باید بین 0 تا 86400 ثانیه باشد.", Toast.LENGTH_LONG).show()
            return
        }
        val target = System.currentTimeMillis() + seconds * 1000
        prefs.edit().putBoolean("armed", true).putLong("target", target).putBoolean("clicked", false).apply()
        status.text = "وضعیت: آماده‌باش فعال؛ به صفحه محصول برو"
        timer?.cancel()
        timer = object : CountDownTimer(seconds * 1000, 100) {
            override fun onTick(millis: Long) {
                val s = (millis / 1000).toInt()
                countdown.text = "%02d:%02d".format(s / 60, s % 60)
            }
            override fun onFinish() { countdown.text = "00:00"; status.text = "وضعیت: منتظر دکمه خرید در دیجی‌کالا" }
        }.start()
        if (seconds == 0L) {
            countdown.text = "00:00"
            status.text = "وضعیت: منتظر دکمه خرید در دیجی‌کالا"
        }
    }

    private fun disarm(message: String) {
        timer?.cancel()
        prefs.edit().putBoolean("armed", false).apply()
        status.text = "وضعیت: $message"
        countdown.text = "00:00"
    }

    private fun refreshStatus() {
        if (prefs.getBoolean("armed", false)) status.text = "وضعیت: آماده‌باش قبلی فعال است"
    }

    override fun onDestroy() {
        timer?.cancel()
        super.onDestroy()
    }
}
