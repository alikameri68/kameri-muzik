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
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val sw = java.io.StringWriter()
                error.printStackTrace(java.io.PrintWriter(sw))
                val info = "Kamerî Müzik " + runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() +
                    " · Android " + android.os.Build.VERSION.RELEASE + " · " + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL +
                    " · " + thread.name + "\n\n"
                java.io.File(filesDir, "crash.txt").writeText(info + sw.toString().take(12000))
            }
            previous?.uncaughtException(thread, error)
        }
        com.kameri.muzik.playback.SoundFx.init(this)
    }

    // Video dosyalarından küçük resim çıkarabilmek için kare çözücü eklenir.
    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .components { add(VideoFrameDecoder.Factory()) }
            .crossfade(true)
            .build()
}
