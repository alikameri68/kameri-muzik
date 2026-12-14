package com.kameri.muzik.player

import android.content.ComponentName
import android.content.Context
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.kameri.muzik.data.Track
import com.kameri.muzik.data.toMediaItem
import com.kameri.muzik.playback.PlaybackService

/** Arayüzün oynatma servisine bağlandığı ve durumunu izlediği katman. */
@Stable
class PlayerConnection(private val context: Context) {

    var controller by mutableStateOf<MediaController?>(null)
        private set
    var isPlaying by mutableStateOf(false)
        private set
    var isBuffering by mutableStateOf(false)
        private set
    var currentKey by mutableStateOf<String?>(null)
        private set
    var durationMs by mutableLongStateOf(0L)
        private set
    var shuffle by mutableStateOf(false)
        private set
    var repeatMode by mutableIntStateOf(Player.REPEAT_MODE_OFF)
        private set
    var videoAspect by mutableFloatStateOf(16f / 9f)
        private set
    var speed by mutableFloatStateOf(1f)
        private set
    var queueSize by mutableIntStateOf(0)
        private set

    /** Uyku zamanlayıcısı "parça bitince" modundayken true; geçişte duraklatılır. */
    var pauseAtEndOfItem by mutableStateOf(false)
    var onPausedAtEnd: (() -> Unit)? = null

    private var future: ListenableFuture<MediaController>? = null

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = sync(player)

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (pauseAtEndOfItem && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                pauseAtEndOfItem = false
                controller?.pause()
                onPausedAtEnd?.invoke()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            // Son parçanın sonu: geçiş olmaz ama çalma biter.
            if (pauseAtEndOfItem && playbackState == Player.STATE_ENDED) {
                pauseAtEndOfItem = false
                onPausedAtEnd?.invoke()
            }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.width > 0 && videoSize.height > 0) {
                videoAspect =
                    videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
            }
        }
    }

    val position: Long get() = controller?.currentPosition ?: 0L

    /** Bağlantı kurulunca bir kez çağrılır (kaldığın yerden devam için). */
    var onConnected: ((MediaController) -> Unit)? = null

    fun connect() {
        if (future != null) return
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val f = MediaController.Builder(context, token).buildAsync()
        future = f
        f.addListener(
            {
                val c = runCatching { f.get() }.getOrNull()
                if (c != null) {
                    controller = c
                    c.addListener(listener)
                    sync(c)
                    onConnected?.invoke(c)
                }
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    fun release() {
        controller?.removeListener(listener)
        future?.let { MediaController.releaseFuture(it) }
        future = null
        controller = null
    }

    private fun sync(player: Player) {
        isPlaying = player.isPlaying
        isBuffering = player.playbackState == Player.STATE_BUFFERING
        currentKey = player.currentMediaItem?.mediaId
        val d = player.duration
        durationMs = if (d == C.TIME_UNSET || d < 0) 0L else d
        shuffle = player.shuffleModeEnabled
        repeatMode = player.repeatMode
        speed = player.playbackParameters.speed
        queueSize = player.mediaItemCount
    }

    fun play(queue: List<Track>, index: Int) {
        val c = controller ?: return
        c.setMediaItems(queue.map { it.toMediaItem() }, index, 0L)
        c.prepare()
        c.play()
    }

    /** Sırayı verilen konumdan başlatır (podcast bölümünde kaldığı yerden devam için). */
    fun playFrom(queue: List<Track>, index: Int, positionMs: Long) {
        val c = controller ?: return
        if (queue.isEmpty()) return
        c.setMediaItems(queue.map { it.toMediaItem() }, index.coerceIn(0, queue.lastIndex), positionMs.coerceAtLeast(0L))
        c.prepare()
        c.play()
    }

    /** Sırayı çalmadan hazırlar; uygulama yeniden açıldığında kaldığı yerden devam eder. */
    fun restore(queue: List<Track>, index: Int, positionMs: Long) {
        val c = controller ?: return
        if (c.mediaItemCount > 0 || queue.isEmpty()) return
        c.setMediaItems(queue.map { it.toMediaItem() }, index.coerceIn(0, queue.lastIndex), positionMs)
        c.prepare()
    }

    /** Çalan parçadan hemen sonra çalınacak şekilde ekler. */
    fun playNext(tracks: List<Track>) {
        val c = controller ?: return
        if (tracks.isEmpty()) return
        if (c.mediaItemCount == 0) {
            play(tracks, 0)
            return
        }
        c.addMediaItems(c.currentMediaItemIndex + 1, tracks.map { it.toMediaItem() })
    }

    /** Sıranın sonuna ekler. */
    fun enqueue(tracks: List<Track>) {
        val c = controller ?: return
        if (tracks.isEmpty()) return
        if (c.mediaItemCount == 0) {
            play(tracks, 0)
            return
        }
        c.addMediaItems(tracks.map { it.toMediaItem() })
    }

    /** Sıradaki parçaların anahtarları ve çalan parçanın sırası. */
    fun queueKeys(): Pair<List<String>, Int> {
        val c = controller ?: return emptyList<String>() to 0
        val keys = (0 until c.mediaItemCount).map { c.getMediaItemAt(it).mediaId }
        return keys to c.currentMediaItemIndex
    }

    fun skipToQueueIndex(index: Int) {
        val c = controller ?: return
        if (index in 0 until c.mediaItemCount) {
            c.seekToDefaultPosition(index)
            c.play()
        }
    }

    fun removeFromQueue(index: Int) {
        val c = controller ?: return
        if (index in 0 until c.mediaItemCount) c.removeMediaItem(index)
    }

    fun changeSpeed(value: Float) {
        controller?.setPlaybackSpeed(value)
    }

    fun setVolume(value: Float) {
        controller?.volume = value.coerceIn(0f, 1f)
    }

    fun pause() {
        controller?.pause()
    }

    fun toggle() {
        val c = controller ?: return
        if (c.isPlaying) {
            c.pause()
        } else {
            if (c.playbackState == Player.STATE_ENDED) c.seekTo(0L)
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            c.play()
        }
    }

    fun next() {
        controller?.seekToNextMediaItem()
    }

    fun previous() {
        controller?.seekToPrevious()
    }

    fun seekTo(ms: Long) {
        controller?.seekTo(ms)
    }

    fun seekBy(deltaMs: Long) {
        val c = controller ?: return
        val max = if (durationMs > 0) durationMs else Long.MAX_VALUE
        c.seekTo((c.currentPosition + deltaMs).coerceIn(0L, max))
    }

    fun toggleShuffle() {
        val c = controller ?: return
        c.shuffleModeEnabled = !c.shuffleModeEnabled
    }

    fun cycleRepeat() {
        val c = controller ?: return
        c.repeatMode = when (c.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    /** Videoyu kapatıp yalnız sesi çalmaya devam eder; çalma kesilmez. */
    fun setVideoDisabled(disabled: Boolean) {
        val c = controller ?: return
        c.trackSelectionParameters = c.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, disabled)
            .build()
    }
}
