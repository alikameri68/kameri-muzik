package com.kameri.muzik.playback

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.RemoteViews
import androidx.media3.common.Player
import com.kameri.muzik.MainActivity
import com.kameri.muzik.R

/** Ana ekran widget'ı: kapak, parça adı, önceki / çal-duraklat / sonraki. */
class MiniWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        push(context, PlaybackService.livePlayer, null)
    }

    companion object {
        const val A_PREV = "com.kameri.muzik.w.prev"
        const val A_TOGGLE = "com.kameri.muzik.w.toggle"
        const val A_NEXT = "com.kameri.muzik.w.next"

        private var lastArtUri: Uri? = null
        private var lastArt: Bitmap? = null

        /** Kapak resmini küçük boyutta yükler (arka planda çağrılır). */
        fun loadArt(ctx: Context, uri: Uri?): Bitmap? {
            if (uri == null || uri == Uri.EMPTY) return null
            if (uri == lastArtUri) return lastArt
            val bmp = runCatching {
                if (uri.scheme == "http" || uri.scheme == "https") null
                else ctx.contentResolver.openInputStream(uri)?.use { s ->
                    val o = BitmapFactory.Options().apply { inSampleSize = 4 }
                    BitmapFactory.decodeStream(s, null, o)
                }
            }.getOrNull()?.let { b ->
                val m = maxOf(b.width, b.height)
                if (m > 220) Bitmap.createScaledBitmap(b, b.width * 220 / m, b.height * 220 / m, true) else b
            }
            lastArtUri = uri; lastArt = bmp
            return bmp
        }

        fun push(ctx: Context, player: Player?, art: Bitmap?) {
            runCatching {
                val mgr = AppWidgetManager.getInstance(ctx)
                val ids = mgr.getAppWidgetIds(ComponentName(ctx, MiniWidget::class.java))
                if (ids == null || ids.isEmpty()) return
                val rv = RemoteViews(ctx.packageName, R.layout.widget_mini)
                val md = player?.mediaMetadata
                val title = md?.title?.toString().orEmpty()
                rv.setTextViewText(R.id.w_title, title.ifEmpty { ctx.getString(R.string.app_name) })
                rv.setTextViewText(R.id.w_sub, if (title.isEmpty()) ctx.getString(R.string.w_tap) else md?.artist?.toString().orEmpty())
                if (art != null) rv.setImageViewBitmap(R.id.w_art, art) else rv.setImageViewResource(R.id.w_art, R.mipmap.ic_launcher)
                rv.setImageViewResource(
                    R.id.w_play,
                    if (player?.isPlaying == true) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                )
                val open = PendingIntent.getActivity(
                    ctx, 30, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                rv.setOnClickPendingIntent(R.id.w_root, open)
                fun act(a: String, code: Int): PendingIntent =
                    if (player == null) open
                    else PendingIntent.getBroadcast(
                        ctx, code, Intent(ctx, WidgetActions::class.java).setAction(a),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    )
                rv.setOnClickPendingIntent(R.id.w_prev, act(A_PREV, 31))
                rv.setOnClickPendingIntent(R.id.w_play, act(A_TOGGLE, 32))
                rv.setOnClickPendingIntent(R.id.w_next, act(A_NEXT, 33))
                mgr.updateAppWidget(ids, rv)
            }
        }
    }
}

/** Widget düğmeleri: çalışan oynatıcıya komut iletir. */
class WidgetActions : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val p = PlaybackService.livePlayer
        if (p == null) {
            context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        when (intent.action) {
            MiniWidget.A_PREV -> p.seekToPrevious()
            MiniWidget.A_NEXT -> p.seekToNext()
            MiniWidget.A_TOGGLE -> if (p.isPlaying) p.pause() else { if (p.playbackState == Player.STATE_IDLE) p.prepare(); p.play() }
        }
    }
}
