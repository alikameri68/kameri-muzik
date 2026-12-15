package com.kameri.muzik

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder

class App : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        // Çökme olursa hatanın tamamı kaydedilir; bir sonraki açılışta ekranda gösterilir.
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        // Hata ekranının kendi sürecinde ikinci bir yakalayıcı kurulmaz.
        if (isCrashProcess()) return
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            var text: String? = null
            runCatching {
                val sw = java.io.StringWriter()
                error.printStackTrace(java.io.PrintWriter(sw))
                text = CrashLog.header(this) + " · " + thread.name + "\n\n" + sw.toString().take(12000)
                java.io.File(filesDir, "crash.txt").writeText(text!!)
            }
            // Hata ekranını hemen aç (ayrı süreçte). Açılamazsa Android'in kendi uyarısına bırak.
            val shown = runCatching {
                startActivity(
                    android.content.Intent(this, CrashActivity::class.java)
                        .putExtra(CrashActivity.EXTRA, text)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
                )
            }.isSuccess
            if (shown && text != null) {
                android.os.Process.killProcess(android.os.Process.myPid())
                kotlin.system.exitProcess(10)
            } else previous?.uncaughtException(thread, error)
        }
        runCatching { com.kameri.muzik.playback.SoundFx.init(this) }
    }

    private fun isCrashProcess(): Boolean =
        runCatching {
            if (android.os.Build.VERSION.SDK_INT >= 28) Application.getProcessName().endsWith(":crash")
            else java.io.File("/proc/self/cmdline").readText().trim('\u0000').endsWith(":crash")
        }.getOrDefault(false)

    // Video dosyalarından küçük resim çıkarabilmek için kare çözücü eklenir.
    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .components { add(VideoFrameDecoder.Factory()) }
            .crossfade(true)
            .build()
}
