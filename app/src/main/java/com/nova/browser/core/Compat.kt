package com.nova.browser

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.view.View
import android.webkit.WebSettings
import androidx.core.app.ActivityManagerCompat

/**
 * كشف الأجهزة الضعيفة (Android Go / رام قليلة / أندرويد 7.1 وأقدم).
 * - device: حكم تلقائي على الجهاز نفسه (يُحسب مرة واحدة).
 * - on:     الوضع الخفيف الفعلي = اختيار المستخدم (تلقائي/تشغيل/إيقاف) فوق حكم الجهاز.
 * في الوضع الخفيف: حركات أقصر، عدد أقل من الصفحات الحيّة، وإعدادات افتراضية أخف (بصمة/جلب مسبق معطّلان).
 */
object LowEnd {
    @Volatile var device = false; private set
    @Volatile private var inited = false

    fun init(c: Context) {
        if (inited) return
        inited = true
        runCatching {
            val am = c.applicationContext.getSystemService(ActivityManager::class.java)
            val lowRam = am != null && ActivityManagerCompat.isLowRamDevice(am)
            val heap = am?.memoryClass ?: 256
            val mi = ActivityManager.MemoryInfo().also { am?.getMemoryInfo(it) }
            val smallRam = mi.totalMem in 1L..(3L * 1024 * 1024 * 1024)
            device = lowRam || smallRam || heap <= 192 || Build.VERSION.SDK_INT <= 27 || Runtime.getRuntime().availableProcessors() <= 4
        }
    }

    val on: Boolean get() = when (Prefs.lite) { 1 -> true; 2 -> false; else -> device }
}

/** استدعاءات WebView/View التي لا توجد قبل أندرويد 8 (استدعاؤها مباشرة يُسقط التطبيق على أندرويد 6/7 بـ NoSuchMethodError). */
object Wv {
    /** يمنع صفحات file:// من قراءة ملفات أخرى (الافتراضي آمن من أندرويد 4.1 لكن نثبّته صراحةً). */
    @Suppress("DEPRECATION")
    fun lockFiles(s: WebSettings) {
        s.allowFileAccess = false; s.allowContentAccess = false
        s.allowFileAccessFromFileURLs = false; s.allowUniversalAccessFromFileURLs = false
    }

    fun safeBrowsing(s: WebSettings) { if (Build.VERSION.SDK_INT >= 26) s.setSafeBrowsingEnabled(true) }

    fun autofill(v: View, on: Boolean) {
        if (Build.VERSION.SDK_INT >= 26)
            v.importantForAutofill = if (on) View.IMPORTANT_FOR_AUTOFILL_YES else View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
    }
}
