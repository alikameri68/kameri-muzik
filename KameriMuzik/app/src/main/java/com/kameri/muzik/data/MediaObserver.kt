package com.kameri.muzik.data

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore

/**
 * Otomatik tarama: cihaza yeni müzik ya da video eklendiğinde (indirme, kopyalama,
 * kayıt) MediaStore haber verir. Bir dosya kopyalanırken art arda çok sayıda bildirim
 * geldiğinden, son bildirimden [debounceMs] sonra tek bir tarama tetiklenir.
 */
class MediaObserver(
    private val context: Context,
    private val debounceMs: Long = 1500L,
    private val onChange: () -> Unit,
) {
    private val handler = Handler(Looper.getMainLooper())
    private val fire = Runnable { onChange() }
    private var registered = false

    private val observer = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) {
            handler.removeCallbacks(fire)
            handler.postDelayed(fire, debounceMs)
        }
    }

    fun start() {
        if (registered) return
        val resolver = context.contentResolver
        runCatching {
            resolver.registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, observer)
            resolver.registerContentObserver(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, observer)
            registered = true
        }
    }

    fun stop() {
        handler.removeCallbacks(fire)
        if (!registered) return
        runCatching { context.contentResolver.unregisterContentObserver(observer) }
        registered = false
    }
}
