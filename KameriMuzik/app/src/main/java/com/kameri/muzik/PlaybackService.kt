package com.kameri.muzik

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/** Arayüz (WebView) ile bildirim/kilit ekranı arasındaki ortak durum. */
object Bus {
    @Volatile var playing = false
    @Volatile var title = ""
    @Volatile var sub = ""
    @Volatile var art: Bitmap? = null
    @Volatile var posMs = -1L
    @Volatile var durMs = -1L
    @Volatile var posAt = 0L
    @Volatile var fav = false
    /** Bildirimden gelen komutu arayüze iletir: play, pause, next, prev, stop, seek:<ms> */
    @Volatile var sink: ((String) -> Unit)? = null
    @Volatile var service: PlaybackService? = null
}

/**
 * Arka planda çalma için ön plan hizmeti. Sesi WebView çalar; bu hizmet uygulamanın
 * kapatılmamasını sağlar, bildirimi ve kilit ekranı/kulaklık düğmelerini yönetir.
 */
class PlaybackService : Service() {

    companion object {
        const val CH = "playback"
        const val ID = 7
        const val A_PLAY = "km.play"
        const val A_PAUSE = "km.pause"
        const val A_NEXT = "km.next"
        const val A_PREV = "km.prev"
        const val A_STOP = "km.stop"
        const val A_FAV = "km.fav"

        fun update(ctx: Context) {
            val s = Bus.service
            if (s != null) { s.refresh(); return }
            if (!Bus.playing) return
            try {
                ContextCompat.startForegroundService(ctx, Intent(ctx, PlaybackService::class.java))
            } catch (_: Exception) { }
        }
    }

    private lateinit var session: MediaSessionCompat
    private var foreground = false
    private var noisyOn = false

    private val noisy = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            if (i?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) send("pause")
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Bus.service = this
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CH) == null) {
            val ch = NotificationChannel(CH, getString(R.string.channel_name), NotificationManager.IMPORTANCE_LOW)
            ch.setShowBadge(false)
            nm.createNotificationChannel(ch)
        }
        session = MediaSessionCompat(this, "KameriMuzik")
        session.setCallback(object : MediaSessionCompat.Callback() {
            override fun onPlay() = send("play")
            override fun onPause() = send("pause")
            override fun onSkipToNext() = send("next")
            override fun onSkipToPrevious() = send("prev")
            override fun onStop() = send("stop")
            override fun onSeekTo(pos: Long) = send("seek:$pos")
            override fun onCustomAction(action: String?, extras: android.os.Bundle?) { if (action == A_FAV) send("fav") }
        })
        session.setSessionActivity(openApp())
        session.isActive = true
    }

    private fun send(cmd: String) {
        val s = Bus.sink
        if (s != null) s(cmd)
        else if (cmd == "stop" || cmd == "pause") { Bus.playing = false; refresh() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val a = intent?.action
        if (a == A_STOP) { send("stop"); shutdown(); return START_NOT_STICKY }
        // startForegroundService ile başlatıldıysak 5 saniye içinde ön plana geçmek zorunlu.
        if (a == null || a == A_PLAY) goForeground()
        when (a) {
            A_PLAY -> send("play")
            A_PAUSE -> send("pause")
            A_NEXT -> send("next")
            A_PREV -> send("prev")
            A_FAV -> send("fav")
        }
        refresh()
        return START_NOT_STICKY
    }

    private fun goForeground() {
        try {
            ServiceCompat.startForeground(
                this, ID, build(),
                if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0
            )
            foreground = true
        } catch (_: Exception) {
            // Android 12+ bazı durumlarda arka plandan ön plana geçişe izin vermez; bildirimi yine de gösteririz.
            try { getSystemService(NotificationManager::class.java).notify(ID, build()) } catch (_: Exception) { }
        }
    }

    /** Durum değiştiğinde bildirimi ve oturumu yeniler. */
    fun refresh() {
        val md = MediaMetadataCompat.Builder()
            .putString(MediaMetadataCompat.METADATA_KEY_TITLE, Bus.title)
            .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, Bus.sub)
            .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, getString(R.string.app_name))
        if (Bus.durMs > 0) md.putLong(MediaMetadataCompat.METADATA_KEY_DURATION, Bus.durMs)
        Bus.art?.let { md.putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, it) }
        session.setMetadata(md.build())

        val st = PlaybackStateCompat.Builder()
            .setActions(
                PlaybackStateCompat.ACTION_PLAY or PlaybackStateCompat.ACTION_PAUSE or
                    PlaybackStateCompat.ACTION_PLAY_PAUSE or PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
                    PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS or PlaybackStateCompat.ACTION_STOP or
                    (if (Bus.durMs > 0) PlaybackStateCompat.ACTION_SEEK_TO else 0L)
            )
            .setState(
                if (Bus.playing) PlaybackStateCompat.STATE_PLAYING else PlaybackStateCompat.STATE_PAUSED,
                if (Bus.posMs >= 0) Bus.posMs else PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN,
                if (Bus.playing) 1f else 0f,
                if (Bus.posAt > 0) Bus.posAt else android.os.SystemClock.elapsedRealtime()
            )
        st.addCustomAction(
            PlaybackStateCompat.CustomAction.Builder(
                A_FAV, getString(if (Bus.fav) R.string.n_unfav else R.string.n_fav),
                if (Bus.fav) R.drawable.ic_fav_on else R.drawable.ic_fav_off
            ).build()
        )
        session.setPlaybackState(st.build())

        if (Bus.playing && !noisyOn) {
            ContextCompat.registerReceiver(this, noisy, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED)
            noisyOn = true
        } else if (!Bus.playing && noisyOn) {
            try { unregisterReceiver(noisy) } catch (_: Exception) { }
            noisyOn = false
        }

        MiniWidget.push(this)
        val n = build()
        if (Bus.playing) {
            goForeground()
        } else {
            if (foreground) {
                // Duraklatınca bildirim kalsın ama kaydırılarak kapatılabilsin.
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
                foreground = false
            }
            try { getSystemService(NotificationManager::class.java).notify(ID, n) } catch (_: Exception) { }
        }
    }

    private fun openApp(): PendingIntent {
        val i = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun act(action: String, code: Int): PendingIntent =
        PendingIntent.getService(
            this, code, Intent(this, PlaybackService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    private fun build(): Notification {
        val b = NotificationCompat.Builder(this, CH)
            .setSmallIcon(R.drawable.ic_stat_note)
            .setContentTitle(Bus.title.ifEmpty { getString(R.string.app_name) })
            .setContentText(Bus.sub)
            .setLargeIcon(Bus.art)
            .setContentIntent(openApp())
            .setDeleteIntent(act(A_STOP, 5))
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setOngoing(Bus.playing)
            .setColor(0xFF1B4D3E.toInt())
            .addAction(android.R.drawable.ic_media_previous, getString(R.string.n_prev), act(A_PREV, 1))
            .addAction(
                if (Bus.playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                getString(if (Bus.playing) R.string.n_pause else R.string.n_play),
                act(if (Bus.playing) A_PAUSE else A_PLAY, 2)
            )
            .addAction(android.R.drawable.ic_media_next, getString(R.string.n_next), act(A_NEXT, 3))
            .addAction(if (Bus.fav) R.drawable.ic_fav_on else R.drawable.ic_fav_off, getString(if (Bus.fav) R.string.n_unfav else R.string.n_fav), act(A_FAV, 4))
            .setStyle(
                androidx.media.app.NotificationCompat.MediaStyle()
                    .setMediaSession(session.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)
            )
        return b.build()
    }

    /** Çalma tamamen durdu: bildirimi kaldır, hizmeti kapat. */
    fun shutdown() {
        Bus.playing = false
        try { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) } catch (_: Exception) { }
        foreground = false
        try { getSystemService(NotificationManager::class.java).cancel(ID) } catch (_: Exception) { }
        stopSelf()
        Bus.service = null
        MiniWidget.push(this)
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Uygulama son kullanılanlardan kaydırılınca: çalmıyorsa kapan, çalıyorsa devam.
        if (!Bus.playing) shutdown()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        if (noisyOn) try { unregisterReceiver(noisy) } catch (_: Exception) { }
        session.isActive = false
        session.release()
        if (Bus.service === this) Bus.service = null
        super.onDestroy()
    }
}
