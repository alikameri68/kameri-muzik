package com.kameri.muzik

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.widget.RemoteViews

/** Ana ekran widget'ı: kapak, şarkı adı, önceki / çal-duraklat / sonraki. */
class MiniWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        push(context)
    }

    companion object {
        fun push(ctx: Context) {
            try {
                val mgr = AppWidgetManager.getInstance(ctx)
                val ids = mgr.getAppWidgetIds(ComponentName(ctx, MiniWidget::class.java))
                if (ids == null || ids.isEmpty()) return
                val rv = RemoteViews(ctx.packageName, R.layout.widget_mini)
                val has = Bus.title.isNotEmpty()
                rv.setTextViewText(R.id.w_title, if (has) Bus.title else ctx.getString(R.string.app_name))
                rv.setTextViewText(R.id.w_sub, if (has) Bus.sub else ctx.getString(R.string.w_tap))
                val art = Bus.art
                if (art != null) rv.setImageViewBitmap(R.id.w_art, small(art))
                else rv.setImageViewResource(R.id.w_art, R.mipmap.ic_launcher)
                rv.setImageViewResource(
                    R.id.w_play,
                    if (Bus.playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
                )
                val open = PendingIntent.getActivity(
                    ctx, 20, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                rv.setOnClickPendingIntent(R.id.w_root, open)
                // Uygulama çalışıyorsa düğmeler doğrudan komut gönderir; çalışmıyorsa uygulamayı açar.
                val live = Bus.service != null && Bus.sink != null
                fun svc(action: String, code: Int): PendingIntent =
                    if (!live) open
                    else PendingIntent.getService(
                        ctx, code, Intent(ctx, PlaybackService::class.java).setAction(action),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                    )
                rv.setOnClickPendingIntent(R.id.w_prev, svc(PlaybackService.A_PREV, 21))
                rv.setOnClickPendingIntent(
                    R.id.w_play,
                    svc(if (Bus.playing) PlaybackService.A_PAUSE else PlaybackService.A_PLAY, 22)
                )
                rv.setOnClickPendingIntent(R.id.w_next, svc(PlaybackService.A_NEXT, 23))
                mgr.updateAppWidget(ids, rv)
            } catch (_: Exception) { }
        }

        private fun small(b: Bitmap): Bitmap {
            val m = maxOf(b.width, b.height)
            if (m <= 200) return b
            val s = 200f / m
            return Bitmap.createScaledBitmap(b, maxOf(1, (b.width * s).toInt()), maxOf(1, (b.height * s).toInt()), true)
        }
    }
}
