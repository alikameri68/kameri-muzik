package com.kameri.muzik

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import java.io.File

/**
 * Çökme teşhisi. İki kaynak var:
 *  - crash.txt: uygulamanın kendi yakaladığı Java hataları (App.onCreate'te kurulur)
 *  - Android'in çıkış kayıtları (Android 11+): donmalar (ANR) ve yerel kod çökmeleri de dahil
 */
object CrashLog {
    private fun file(ctx: Context) = File(ctx.filesDir, "crash.txt")
    // Hata ekranı ayrı süreçte çalıştığı için "görüldü" bilgisi dosyada tutulur (ön bellek yok).
    private fun seenFile(ctx: Context) = File(ctx.filesDir, "crash_seen")
    private fun seen(ctx: Context): Long = runCatching { seenFile(ctx).readText().trim().toLong() }.getOrDefault(0L)

    /** Gösterilmemiş bir çökme varsa metnini döndürür. */
    fun pending(ctx: Context): String? {
        val own = runCatching { file(ctx).takeIf { it.exists() }?.readText() }.getOrNull()
        val sys = runCatching { systemExit(ctx) }.getOrNull()
        return when {
            own != null && sys != null -> own + "\n\n— Android kaydı —\n" + sys
            else -> own ?: sys
        }
    }

    private fun systemExit(ctx: Context): String? {
        if (Build.VERSION.SDK_INT < 30) return null
        val am = ctx.getSystemService(ActivityManager::class.java) ?: return null
        val since = maxOf(seen(ctx), System.currentTimeMillis() - 3L * 24 * 3600 * 1000)
        val bad = setOf(
            ApplicationExitInfo.REASON_CRASH,
            ApplicationExitInfo.REASON_CRASH_NATIVE,
            ApplicationExitInfo.REASON_ANR,
            ApplicationExitInfo.REASON_INITIALIZATION_FAILURE,
        )
        val info = am.getHistoricalProcessExitReasons(ctx.packageName, 0, 8)
            .firstOrNull { it.timestamp > since && it.reason in bad } ?: return null
        val kind = when (info.reason) {
            ApplicationExitInfo.REASON_ANR -> "Donma (ANR)"
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "Yerel kod çökmesi"
            ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "Başlatma hatası"
            else -> "Çökme"
        }
        val trace = runCatching {
            info.traceInputStream?.bufferedReader()?.use { r ->
                val sb = StringBuilder()
                // ANR kaydında önce uygulamanın ana iş parçacığı gelsin
                r.lineSequence().take(4000).forEach { sb.appendLine(it) }
                val all = sb.toString()
                val main = all.indexOf("\"main\"")
                if (main >= 0) all.substring(main).take(9000) else all.take(9000)
            }
        }.getOrNull().orEmpty()
        return buildString {
            append(header(ctx)).append('\n')
            append(kind).append(" · ").append(java.text.SimpleDateFormat("d MMM HH:mm:ss", java.util.Locale("tr")).format(info.timestamp)).append('\n')
            info.description?.let { append(it).append('\n') }
            append("Bellek: ").append(info.pss / 1024).append(" MB\n\n")
            append(trace)
        }
    }

    fun header(ctx: Context): String =
        "Kamerî Müzik " + runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() +
            " · Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ") · " + Build.MANUFACTURER + " " + Build.MODEL

    /** Gösterildi olarak işaretle; aynı çökme bir daha gösterilmez. */
    fun clear(ctx: Context) {
        runCatching { file(ctx).delete() }
        runCatching { seenFile(ctx).writeText(System.currentTimeMillis().toString()) }
    }

    /** Ayarları ve önbellekleri silip baştan başlatır (müzik dosyalarına dokunmaz). */
    fun resetAndRestart(ctx: Context) {
        clear(ctx)
        listOf("kameri", "kameri_online", "kameri_fx", "km").forEach { runCatching { ctx.deleteSharedPreferences(it) } }
        runCatching { File(ctx.filesDir, "pods").deleteRecursively() }
        restart(ctx)
    }

    fun restart(ctx: Context) {
        // Arka planda kalmış ana süreci de kapat; eski ayarları geri yazmasın.
        runCatching {
            val me = android.os.Process.myPid()
            ctx.getSystemService(ActivityManager::class.java)?.runningAppProcesses
                ?.filter { it.pid != me && it.uid == android.os.Process.myUid() }
                ?.forEach { android.os.Process.killProcess(it.pid) }
        }
        val intent = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName) ?: return
        ctx.startActivity(Intent.makeRestartActivityTask(intent.component))
        Runtime.getRuntime().exit(0)
    }

    /** Hata kaydını hazır doldurulmuş bir GitHub kaydı olarak açar. */
    fun reportIntent(text: String): Intent {
        val first = text.lineSequence().drop(1).firstOrNull { it.isNotBlank() }?.take(90) ?: "Çökme"
        val body = "Uygulamanın kendi hata ekranından gönderildi.\n\n```\n" + text.take(5200) + "\n```"
        val url = "https://github.com/alikameri68/kameri-muzik/issues/new?title=" +
            Uri.encode("Çökme: $first") + "&body=" + Uri.encode(body)
        return Intent(Intent.ACTION_VIEW, Uri.parse(url))
    }
}
