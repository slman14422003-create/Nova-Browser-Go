package com.nova.browser

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

enum class UpdPhase { IDLE, CHECKING, UP_TO_DATE, AVAILABLE, DOWNLOADING, READY, INSTALLING, ERROR }

class UpdateInfo(val version: String, val notes: String, val size: Long, val apkUrl: String?, val page: String, val sha256: String = "")

/** تحديث من داخل التطبيق: فحص GitHub Releases ← تنزيل APK بشريط تقدّم ← تثبيت عبر PackageInstaller (يتطلب نفس مفتاح التوقيع). */
object Updater {
    var phase by mutableStateOf(UpdPhase.IDLE); private set
    var info by mutableStateOf<UpdateInfo?>(null); private set
    var progress by mutableFloatStateOf(0f); private set
    var error by mutableStateOf(""); private set
    /** هل تُعرض نافذة «يوجد تحديث» الآن. */
    var prompt by mutableStateOf(false); private set
    var panel by mutableStateOf(false); private set
    var bytes by mutableLongStateOf(0L); private set

    @Volatile private var gen = 0
    @Volatile private var stamp = 0L
    private fun touch() { stamp = android.os.SystemClock.elapsedRealtime() }

    fun unstick() {
        val now = android.os.SystemClock.elapsedRealtime()
        if (phase == UpdPhase.DOWNLOADING && now - stamp > 25_000L) { gen++; error = "stalled"; phase = UpdPhase.ERROR }
        else if (phase == UpdPhase.INSTALLING && now - stamp > 90_000L) { phase = UpdPhase.READY }
        else if (phase == UpdPhase.CHECKING && now - stamp > 30_000L) { gen++; error = "timeout"; phase = UpdPhase.ERROR }
    }

    fun cancel() {
        if (phase != UpdPhase.DOWNLOADING) return
        gen++; progress = 0f; bytes = 0L; error = ""
        phase = if (info != null) UpdPhase.AVAILABLE else UpdPhase.IDLE
    }

    fun openPanel(c: Context) {
        panel = true
        unstick()
        if (phase == UpdPhase.IDLE || phase == UpdPhase.UP_TO_DATE || phase == UpdPhase.ERROR) check(c, true)
    }

    fun closePanel() { panel = false; prompt = false }

    private val main = Handler(Looper.getMainLooper())
    private fun ui(block: () -> Unit) { if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post(block) }
    private fun apkFile(c: Context) = File(File(c.cacheDir, "update").apply { mkdirs() }, "nova-update.apk")

    // ───────── حماية التحديث ─────────
    // ملف التحديث لا يُنزَّل إلا من GitHub عبر https، ويُتحقق من حجمه وبصمته (إن وفّرتها GitHub) ومن أنه حزمة التطبيق نفسه
    // وموقّعة بمفتاحه قبل تسليمه لمثبّت النظام؛ أي اختلاف يحذف الملف ويوقف التحديث.
    private val trustedHosts = listOf("github.com", "githubusercontent.com")
    private fun trustedUrl(u: String?): Boolean {
        if (u.isNullOrBlank()) return false
        val p = runCatching { Uri.parse(u) }.getOrNull() ?: return false
        val h = p.host?.lowercase() ?: return false
        return p.scheme == "https" && trustedHosts.any { h == it || h.endsWith(".$it") }
    }

    // GitHub محجوب/معترَض في بعض الشبكات (خطأ CertPathValidator): نجرّب الاتصال المباشر أولاً ثم عبر Worker المشروع.
    // الملف المنزَّل يبقى محميّاً بفحص الحجم والبصمة SHA-256 والتوقيع، فالوسيط لا يستطيع تمرير ملف مختلف.
    private val proxy: String get() = BuildConfig.YT_PROXY.trim().trimEnd('/').takeIf { it.startsWith("https://") } ?: ""
    private fun proxyHost(u: String?): Boolean = proxy.isNotEmpty() && runCatching { Uri.parse(u).host == Uri.parse(proxy).host }.getOrDefault(false)

    private fun openGet(url: String, viaProxy: String?, accept: String?): HttpURLConnection {
        val target = viaProxy ?: url
        val cn = URL(target).openConnection() as HttpURLConnection
        cn.connectTimeout = 8000; cn.readTimeout = 12000; cn.instanceFollowRedirects = true
        if (accept != null) cn.setRequestProperty("Accept", accept)
        return cn
    }

    /** يفتح الرابط مباشرة؛ إن فشل الاتصال/الشهادة يعيد المحاولة عبر الـ Worker. */
    private fun connect(url: String, proxied: String?, accept: String? = null): HttpURLConnection {
        try {
            val cn = openGet(url, null, accept)
            if (cn.responseCode == 200) return cn
            cn.disconnect()
        } catch (e: java.io.IOException) { if (proxied == null) throw e }
        if (proxied == null) throw java.io.IOException("HTTP error")
        return openGet(url, proxied, accept)
    }

    /** يعيد null إن كان الملف سليماً، وإلا سبب الرفض. */
    @Suppress("DEPRECATION")
    private fun verifyApk(c: Context, f: File): String? = try {
        val pm = c.packageManager
        // أندرويد 9+: signingInfo؛ قبله: signatures (الواجهة الجديدة غير موجودة على أندرويد 6–8)
        val flag = if (android.os.Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val arch = pm.getPackageArchiveInfo(f.absolutePath, flag)
        if (arch == null) "invalid package"
        else if (arch.packageName != c.packageName) "package mismatch"
        else {
            val installed = pm.getPackageInfo(c.packageName, flag)
            val mine = if (android.os.Build.VERSION.SDK_INT >= 28) installed.signingInfo?.apkContentsSigners else installed.signatures
            val theirs = if (android.os.Build.VERSION.SDK_INT >= 28) arch.signingInfo?.apkContentsSigners else arch.signatures
            // فشل مغلق في كل الحالات: لا نقبل الملف إن عجزنا عن قراءة أي من التوقيعين
            if (theirs == null || theirs.isEmpty()) "signature unreadable"
            else if (mine == null || mine.isEmpty()) "installed signature unreadable"
            else if (mine.none { m -> theirs.any { it == m } }) "signature mismatch" else null
        }
    } catch (_: Throwable) { "verification failed" }   // فشل مغلق: لا يُسلَّم الملف للمثبّت إن تعذّر فحصه

    private fun reject(f: File, why: String) {
        runCatching { f.delete() }
        error = why; phase = UpdPhase.ERROR
    }

    /** يقارن الإصدارات رقماً رقماً (1.10.0 أحدث من 1.9.0). */
    fun isNewer(remote: String, local: String): Boolean {
        fun parts(v: String) = v.trim().removePrefix("v").substringBefore('-').split('.').map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val a = parts(remote); val b = parts(local)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }; val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    fun dismissPrompt() { prompt = false; panel = false }
    fun showPrompt() { if (info != null) prompt = true }

    /** فحص التحديث؛ التلقائي (force=false) يحترم الإعداد وفاصل 12 ساعة ولا يُظهر أخطاء. */
    fun check(c: Context, force: Boolean = false) {
        val repo = BuildConfig.UPDATE_REPO
        unstick()
        if (phase == UpdPhase.CHECKING || phase == UpdPhase.DOWNLOADING || phase == UpdPhase.INSTALLING) return
        if (repo.isBlank()) { if (force) { error = "no repo"; phase = UpdPhase.ERROR }; return }
        val app = c.applicationContext
        val sp = app.getSharedPreferences("updater", Context.MODE_PRIVATE)
        if (!force) {
            if (!Prefs.autoUpdate) return
            if (System.currentTimeMillis() - sp.getLong("last", 0L) < 12L * 3600_000L) return
        }
        phase = UpdPhase.CHECKING; error = ""; touch()
        val my = ++gen
        Thread({
            try {
                val cn = connect("https://api.github.com/repos/$repo/releases/latest", proxy.takeIf { it.isNotEmpty() }?.let { "$it/gh/repos/$repo/releases/latest" }, "application/vnd.github+json")
                if (cn.responseCode != 200) throw java.io.IOException("HTTP " + cn.responseCode)
                val j = JSONObject(cn.inputStream.bufferedReader().use { it.readText() })
                cn.disconnect()
                val tag = j.optString("tag_name")
                var apk: String? = null; var size = 0L; var sha = ""
                val assets = j.optJSONArray("assets")
                if (assets != null) {
                    var fallback: JSONObject? = null; var best: JSONObject? = null
                    for (i in 0 until assets.length()) {
                        val a = assets.getJSONObject(i); val n = a.optString("name").lowercase()
                        if (!n.endsWith(".apk")) continue
                        if (fallback == null) fallback = a
                        if (best == null && n.contains("release")) best = a
                    }
                    (best ?: fallback)?.let {
                        apk = it.optString("browser_download_url").takeIf { u -> trustedUrl(u) }
                        size = it.optLong("size")
                        sha = it.optString("digest").lowercase().removePrefix("sha256:").takeIf { d -> Regex("[0-9a-f]{64}").matches(d) } ?: ""
                    }
                }
                sp.edit().putLong("last", System.currentTimeMillis()).apply()
                val newer = tag.isNotBlank() && isNewer(tag, BuildConfig.VERSION_NAME)
                ui {
                    if (my != gen) return@ui
                    if (newer) {
                        info = UpdateInfo(tag.removePrefix("v"), j.optString("body"), size, apk, j.optString("html_url"), sha)
                        phase = if (apkFile(app).exists() && apkFile(app).length() == size && size > 0) UpdPhase.READY else UpdPhase.AVAILABLE
                        prompt = true
                        Notif.updateAvailable(app, info?.version ?: tag)
                    } else { info = null; phase = UpdPhase.UP_TO_DATE }
                }
            } catch (e: Exception) {
                ui { if (my == gen) { if (force) { error = e.message ?: "error"; phase = UpdPhase.ERROR } else phase = UpdPhase.IDLE } }
            }
        }, "nova-update").apply { priority = Thread.MIN_PRIORITY }.start()
    }

    private fun pull(url: String, via: String?, i: UpdateInfo, tmp: File, my: Int): String {
        val cn = openGet(url, via, null)
        try {
            if (cn.responseCode != 200) throw java.io.IOException("HTTP " + cn.responseCode)
            val fin = cn.url.toString()
            if (!trustedUrl(fin) && !proxyHost(fin)) throw java.io.IOException("untrusted redirect")
            val total = (cn.getHeaderField("Content-Length")?.trim()?.toLongOrNull() ?: 0L).takeIf { it > 0 } ?: i.size
            var done = 0L
            var lastUi = 0L
            val md = MessageDigest.getInstance("SHA-256")
            cn.inputStream.use { ins ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        if (my != gen) throw java.io.IOException("cancelled")
                        val n = ins.read(buf)
                        if (n < 0) break
                        if (i.size > 0 && done + n > i.size + 1024) throw java.io.IOException("size mismatch")
                        out.write(buf, 0, n); md.update(buf, 0, n); done += n
                        val now = android.os.SystemClock.elapsedRealtime()
                        if (now - lastUi > 250) {
                            lastUi = now
                            val d = done
                            val p = if (total > 0) (d.toFloat() / total).coerceIn(0f, 1f) else 0f
                            ui { if (my == gen) { progress = p; bytes = d; touch() } }
                        }
                    }
                }
            }
            if (i.size > 0 && done != i.size) throw java.io.IOException("incomplete")
            return md.digest().joinToString("") { b -> "%02x".format(b) }
        } finally {
            runCatching { cn.disconnect() }
        }
    }

    fun download(c: Context) {
        val i = info ?: return
        val app = c.applicationContext
        val url = i.apkUrl
        if (url.isNullOrBlank() || !trustedUrl(url)) {
            runCatching { app.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(i.page)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            return
        }
        unstick()
        if (phase == UpdPhase.DOWNLOADING || phase == UpdPhase.INSTALLING) return
        val my = ++gen
        phase = UpdPhase.DOWNLOADING; progress = 0f; bytes = 0L; error = ""; touch()
        Thread({
            val f = apkFile(app)
            val tmp = File(f.parentFile, "nova-update.part")
            val px = proxy.takeIf { it.isNotEmpty() }?.let { "$it/dl?u=" + java.net.URLEncoder.encode(url, "UTF-8") }
            val routes = if (px != null) listOf<String?>(null, px) else listOf<String?>(null)
            var got: String? = null
            var failure: Exception? = null
            for (via in routes) {
                try {
                    got = pull(url, via, i, tmp, my)
                    break
                } catch (e: Exception) {
                    runCatching { tmp.delete() }
                    if (my != gen) return@Thread
                    failure = e
                    ui { if (my == gen) { progress = 0f; bytes = 0L; touch() } }
                }
            }
            if (my != gen) { runCatching { tmp.delete() }; return@Thread }
            if (got == null) {
                ui { if (my == gen) { error = failure?.message ?: "error"; phase = UpdPhase.ERROR } }
                return@Thread
            }
            try {
                if (i.sha256.isNotEmpty() && got != i.sha256) {
                    tmp.delete()
                    ui { if (my == gen) { error = "checksum mismatch"; phase = UpdPhase.ERROR } }
                    return@Thread
                }
                if (f.exists()) f.delete()
                if (!tmp.renameTo(f)) throw java.io.IOException("rename failed")
                val bad = verifyApk(app, f)
                if (bad != null) { ui { if (my == gen) reject(f, bad) }; return@Thread }
                ui { if (my == gen) { progress = 1f; phase = UpdPhase.READY; install(app) } }
            } catch (e: Exception) {
                ui { if (my == gen) { error = e.message ?: "error"; phase = UpdPhase.ERROR } }
            }
        }, "nova-update-dl").apply { priority = Thread.MIN_PRIORITY }.start()
    }

    /** يثبّت الملف المنزَّل عبر PackageInstaller؛ يطلب إذن «التثبيت من هذا المصدر» أولاً إن لزم. */
    fun install(c: Context) {
        val app = c.applicationContext
        val f = apkFile(app)
        if (!f.exists()) { error = "file missing"; phase = UpdPhase.AVAILABLE; return }
        verifyApk(app, f)?.let { reject(f, it); return }
        if (android.os.Build.VERSION.SDK_INT >= 26 && !app.packageManager.canRequestPackageInstalls()) {   // قبل أندرويد 8 لا يوجد إذن لكل تطبيق
            error = L("فعّل «السماح بالتثبيت من هذا المصدر» ثم اضغط تثبيت")
            phase = UpdPhase.READY
            runCatching { app.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + app.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            return
        }
        phase = UpdPhase.INSTALLING; error = ""; touch()
        Thread({
            try {
                val pi = app.packageManager.packageInstaller
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
                val id = pi.createSession(params)
                pi.openSession(id).use { s ->
                    s.openWrite("nova.apk", 0, f.length()).use { out -> f.inputStream().use { it.copyTo(out) }; s.fsync(out) }
                    val intent = Intent(app, UpdateReceiver::class.java).setPackage(app.packageName)
                    val pend = PendingIntent.getBroadcast(app, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
                    s.commit(pend.intentSender)
                }
            } catch (e: Exception) {
                ui { error = e.message ?: "error"; phase = UpdPhase.READY }
            }
        }, "nova-update-install").start()
    }

    /** نتيجة جلسة التثبيت من UpdateReceiver. عند النجاح يُعاد تشغيل التطبيق من النظام. */
    fun onInstallResult(status: Int, msg: String?) {
        ui {
            if (status == PackageInstaller.STATUS_SUCCESS) { phase = UpdPhase.IDLE; error = "" }
            else { error = msg ?: ("code " + status); phase = UpdPhase.READY }
        }
    }
}
