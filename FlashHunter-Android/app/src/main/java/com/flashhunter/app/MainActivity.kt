package com.flashhunter.app

import android.app.Activity
import android.os.Bundle
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.Gravity
import android.widget.*
import android.graphics.Color
import android.graphics.Typeface

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("flashhunter", Context.MODE_PRIVATE) }
    private lateinit var status: TextView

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
            val b = Button(this).apply { this.text = label; setOnClickListener { action() } }
            panel.addView(b, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 10 })
        }

        panel.addView(text("⚡ FLASH HUNTER", 28f, Color.rgb(255, 105, 55), true))
        panel.addView(text("تشخیص خودکار پایان تخفیف", 17f, Color.LTGRAY, true))
        panel.addView(text("زمان را دستی وارد نمی‌کنی. تایمر محصول و محل دکمه خرید را یک‌بار مشخص کن؛ برنامه فقط همان تایمر را با OCR تصویری دنبال می‌کند.", 14f, Color.LTGRAY))
        status = text("وضعیت: آماده‌سازی", 15f, Color.LTGRAY)
        panel.addView(status)

        button("۱. فعال‌سازی دسترسی‌پذیری") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        button("۲. انتخاب تایمر و دکمه محصول") {
            prefs.edit()
                .putBoolean("armed", false)
                .putBoolean("clicked", false)
                .putBoolean("timer_point_set", false)
                .putBoolean("manual_point_set", false)
                .putBoolean("target_configured", false)
                .putString("pick_mode", "timer")
                .putBoolean("pick_requested", true)
                .apply()
            val launch = packageManager.getLaunchIntentForPackage("com.digikala")
            if (launch != null) {
                Toast.makeText(this, "ابتدا نشانگر آبی را روی تایمر محصول بگذار؛ سپس نشانگر نارنجی را روی دکمه خرید همان محصول قرار بده.", Toast.LENGTH_LONG).show()
                startActivity(launch)
            } else {
                prefs.edit().putBoolean("pick_requested", false).apply()
                Toast.makeText(this, "اپلیکیشن دیجی‌کالا پیدا نشد.", Toast.LENGTH_LONG).show()
            }
        }
        button("۳. شروع تشخیص خودکار") { startAutomaticDetection() }
        button("توقف / لغو عملیات") {
            prefs.edit().putBoolean("armed", false).apply()
            status.text = "وضعیت: عملیات لغو شد"
            Toast.makeText(this, "پایش متوقف شد.", Toast.LENGTH_SHORT).show()
        }
        button("باز کردن دیجی‌کالا") {
            val launch = packageManager.getLaunchIntentForPackage("com.digikala")
            if (launch != null) startActivity(launch)
            else Toast.makeText(this, "اپلیکیشن دیجی‌کالا پیدا نشد.", Toast.LENGTH_LONG).show()
        }
        panel.addView(text("نحوه کار: تایمر موردنظر را با نشانگر آبی انتخاب کن؛ سپس نشانگر نارنجی را روی دکمه خرید همان محصول بگذار. بعد به این برنامه برگرد و تشخیص خودکار را شروع کن. خرید نهایی و پرداخت دستی است.", 13f, Color.LTGRAY))
        panel.addView(text("تشخیص تصویری به اندروید ۱۱ یا بالاتر نیاز دارد. دقت به نرخ تازه‌سازی صفحه، OCR، سرعت دستگاه و پاسخ سرور وابسته است؛ لمس در صدم ثانیه تضمین‌شده نیست. صفحه را هنگام پایش جابه‌جا یا اسکرول نکن.", 12f, Color.rgb(255, 190, 120)))
    }

    private fun startAutomaticDetection() {
        if (!prefs.getBoolean("timer_point_set", false) || !prefs.getBoolean("manual_point_set", false)) {
            Toast.makeText(this, "ابتدا تایمر و دکمه همان محصول را انتخاب کن.", Toast.LENGTH_LONG).show()
            return
        }
        prefs.edit().putBoolean("armed", true).putBoolean("clicked", false).apply()
        status.text = "وضعیت: پایش تصویری تایمر فعال است"
        val launch = packageManager.getLaunchIntentForPackage("com.digikala")
        if (launch != null) startActivity(launch)
        else Toast.makeText(this, "دیجی‌کالا پیدا نشد؛ آن را باز کن.", Toast.LENGTH_LONG).show()
    }

    private fun refreshStatus() {
        if (prefs.getBoolean("armed", false)) status.text = "وضعیت: پایش قبلی فعال است"
        if (prefs.getBoolean("timer_point_set", false) && prefs.getBoolean("manual_point_set", false)) {
            status.text = "وضعیت: تایمر و دکمه انتخاب شده‌اند"
        }
    }
}
