package com.kameri.muzik.playback

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.kameri.muzik.MainActivity
import com.kameri.muzik.R
import android.content.SharedPreferences
import android.os.Bundle
import androidx.media3.session.CommandButton
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList

/**
 * Oynatmanın yaşadığı yer. Uygulama kapansa da çalmaya devam eder; bildirim,
 * kilit ekranı ve kulaklık tuşları Media3 tarafından buradan yönetilir.
 */
class PlaybackService : MediaSessionService() {

    private var session: MediaSession? = null

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()

        // Karaoke için ses zincirine vokal kısma işlemcisi eklenir (kapalıyken sesi olduğu gibi geçirir).
        val renderers = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink = DefaultAudioSink.Builder(context)
                .setAudioProcessors(arrayOf(Karaoke.processor))
                .setEnableFloatOutput(enableFloatOutput)
                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                .build()
        }
        val player = ExoPlayer.Builder(this, renderers)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true) // kulaklık çıkınca duraklat
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()

        // Ekolayzır ve ses efektleri oynatıcının ses oturumuna bağlanır.
        runCatching {
            SoundFx.init(applicationContext)
            SoundFx.attach(player.audioSessionId)
        }
        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                runCatching { SoundFx.attach(audioSessionId) }
            }

            override fun onEvents(p: Player, events: Player.Events) {
                if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_MEDIA_METADATA_CHANGED)) updateWidget(p)
                if (events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)) updateFavButton()
            }
        })
        livePlayer = player
        updateWidget(player)
        prefs = getSharedPreferences("kameri", MODE_PRIVATE)
        prefs?.registerOnSharedPreferenceChangeListener(favListener)

        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        session = MediaSession.Builder(this, player)
            .setSessionActivity(openApp)
            .setCallback(SessionCallback())
            .build()
        updateFavButton()
    }

    // Bildirimdeki beğen düğmesi: uygulamadaki beğenilerle aynı kaydı kullanır.
    private val favCommand = SessionCommand(ACTION_FAV, Bundle.EMPTY)
    private var prefs: SharedPreferences? = null
    private val favListener = SharedPreferences.OnSharedPreferenceChangeListener { _, k -> if (k == "fav") updateFavButton() }

    private fun favorites(): Set<String> = prefs?.getStringSet("fav", emptySet())?.toSet() ?: emptySet()

    private fun toggleFavorite() {
        val key = session?.player?.currentMediaItem?.mediaId ?: return
        val now = favorites()
        prefs?.edit()?.putStringSet("fav", if (key in now) now - key else now + key)?.apply()
    }

    @OptIn(UnstableApi::class)
    private fun updateFavButton() {
        runCatching {
            val s = session ?: return
            val key = s.player.currentMediaItem?.mediaId
            val fav = key != null && key in favorites()
            s.setCustomLayout(
                ImmutableList.of(
                    CommandButton.Builder()
                        .setDisplayName(getString(if (fav) R.string.n_unfav else R.string.n_fav))
                        .setIconResId(if (fav) R.drawable.ic_n_fav else R.drawable.ic_n_unfav)
                        .setSessionCommand(favCommand)
                        .build()
                )
            )
        }
    }

    private fun updateWidget(p: Player) {
        val uri = p.mediaMetadata.artworkUri
        val ctx = applicationContext
        Thread {
            val art = runCatching { MiniWidget.loadArt(ctx, uri) }.getOrNull()
            android.os.Handler(android.os.Looper.getMainLooper()).post { runCatching { MiniWidget.push(ctx, livePlayer, art) } }
        }.start()
    }

    companion object {
        const val ACTION_FAV = "kameri.fav"
        /** Widget düğmelerinin ulaştığı oynatıcı (servis çalışıyorsa). */
        @Volatile var livePlayer: ExoPlayer? = null
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        livePlayer = null
        prefs?.unregisterOnSharedPreferenceChangeListener(favListener)
        runCatching { MiniWidget.push(this, null, null) }
        runCatching { SoundFx.release() }
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }

    private inner class SessionCallback : MediaSession.Callback {
        @OptIn(UnstableApi::class)
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult =
            MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(
                    MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon().add(favCommand).build()
                )
                .build()

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            if (customCommand.customAction == ACTION_FAV) toggleFavorite()
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        // Denetleyiciden gelen öğelerde dosya adresi düşebilir; burada geri kurulur.
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> {
            val resolved = mediaItems.map { item ->
                val uri = item.requestMetadata.mediaUri
                if (item.localConfiguration == null && uri != null) {
                    item.buildUpon().setUri(uri).build()
                } else {
                    item
                }
            }.toMutableList()
            return Futures.immediateFuture(resolved)
        }
    }
}
