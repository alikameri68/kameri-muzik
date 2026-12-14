package com.kameri.muzik.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import coil.ImageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.kameri.muzik.R
import com.kameri.muzik.data.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/** Söz kartı: kapak renginde, büyük yazılı, paylaşılabilir görsel (1080×1350). */
object LyricCard {

    suspend fun share(ctx: Context, track: Track, lines: List<String>) {
        val file = withContext(Dispatchers.Default) { render(ctx, track, lines) } ?: return
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", file)
        val send = Intent(Intent.ACTION_SEND)
            .setType("image/png")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_TEXT, track.title + if (track.artist.isNotBlank()) " · " + track.artist else "")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private suspend fun cover(ctx: Context, track: Track): Bitmap? = runCatching {
        val r = ImageLoader(ctx).execute(ImageRequest.Builder(ctx).data(track.artworkUri).allowHardware(false).size(720).build())
        ((r as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
    }.getOrNull()

    private suspend fun render(ctx: Context, track: Track, lines: List<String>): File? {
        val text = lines.map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")
        if (text.isEmpty()) return null
        val w = 1080; val h = 1350
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val art = cover(ctx, track)
        if (art != null) {
            // Ucuz bulanıklık: çok küçültüp geri büyütmek.
            val tiny = Bitmap.createScaledBitmap(art, 18, 22, true)
            val big = Bitmap.createScaledBitmap(tiny, w, h, true)
            cv.drawBitmap(big, 0f, 0f, null)
        } else {
            cv.drawColor(0xFF1B4D3E.toInt())
        }
        val shade = Paint().apply { shader = LinearGradient(0f, 0f, 0f, h.toFloat(), 0x55000000, 0xC0000000.toInt(), Shader.TileMode.CLAMP) }
        cv.drawRect(0f, 0f, w.toFloat(), h.toFloat(), shade)

        val serif = ResourcesCompat.getFont(ctx, R.font.literata) ?: Typeface.SERIF
        val sans = ResourcesCompat.getFont(ctx, R.font.plus_jakarta_sans) ?: Typeface.SANS_SERIF

        // Kapak ve başlık
        var tx = 90f
        if (art != null) {
            val r = RectF(90f, 110f, 250f, 270f)
            cv.save()
            val path = android.graphics.Path().apply { addRoundRect(r, 26f, 26f, android.graphics.Path.Direction.CW) }
            cv.clipPath(path)
            val sq = Bitmap.createScaledBitmap(art, 160, 160, true)
            cv.drawBitmap(sq, 90f, 110f, null)
            cv.restore()
            tx = 280f
        }
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); typeface = Typeface.create(sans, Typeface.BOLD); textSize = 46f }
        cv.drawText(ellipsize(track.title, tp, w - tx - 90), tx, 180f, tp)
        tp.apply { typeface = sans; textSize = 34f; color = 0xCCFFFFFF.toInt() }
        cv.drawText(ellipsize(track.artist, tp, w - tx - 90), tx, 232f, tp)

        // Tırnak ve sözler
        val gold = 0xFFE8C547.toInt()
        val qp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = gold; typeface = serif; textSize = 190f }
        cv.drawText("“", 70f, 520f, qp)
        val lp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); typeface = Typeface.create(serif, Typeface.BOLD) }
        var size = 72f
        var layout: StaticLayout
        while (true) {
            lp.textSize = size
            layout = StaticLayout.Builder.obtain(text, 0, text.length, lp, w - 180)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(0f, 1.18f).build()
            if (layout.height < 620 || size <= 42f) break
            size -= 4f
        }
        cv.save(); cv.translate(90f, 560f); layout.draw(cv); cv.restore()

        // Alt bilgi
        val lineP = Paint().apply { color = 0x33FFFFFF }
        cv.drawRect(90f, h - 170f, w - 90f, h - 168f, lineP)
        val fp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = gold; typeface = Typeface.create(serif, Typeface.BOLD); textSize = 40f }
        cv.drawText("Kamerî Müzik", 90f, h - 100f, fp)

        val dir = File(ctx.cacheDir, "share").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val f = File(dir, "kameri-soz.png")
        FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return f
    }

    private fun ellipsize(s: String, p: Paint, max: Float): String {
        if (p.measureText(s) <= max) return s
        var t = s
        while (t.isNotEmpty() && p.measureText("$t…") > max) t = t.dropLast(1)
        return "$t…"
    }
}
