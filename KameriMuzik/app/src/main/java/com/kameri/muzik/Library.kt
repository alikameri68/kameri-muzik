package com.kameri.muzik

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import android.webkit.WebResourceResponse
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream

/**
 * Telefondaki müzik ve videolar. Dosyalar kopyalanmaz; MediaStore'dan okunur ve
 * WebView'a aynı kökenden (/media/...) akıtılır. Böylece ekolayzer ve dalga analizi de çalışır.
 *
 *   /media/list.json            → bütün parçalar
 *   /media/file/a/<id>          → ses dosyası (Range destekli)
 *   /media/file/v/<id>          → video dosyası (Range destekli)
 *   /media/art/a/<id>           → kapak (jpeg) ya da 404
 *   /media/art/v/<id>           → video karesi (jpeg) ya da 404
 */
class Library(private val ctx: Context) {

    private val artDir = File(ctx.cacheDir, "art").apply { mkdirs() }

    private fun uriOf(kind: String, id: Long): Uri =
        if (kind == "v") ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
        else ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)

    /** MediaStore'u tarar. İzin yoksa o tür boş döner. */
    fun listJson(): String {
        val out = JSONArray()
        try { scanAudio(out) } catch (_: Exception) { }
        try { scanVideo(out) } catch (_: Exception) { }
        try {
            val keep = HashSet<String>()
            for (i in 0 until out.length()) keep.add(out.getJSONObject(i).getString("id"))
            if (keep.isNotEmpty()) pruneArt(keep)
        } catch (_: Exception) { }
        return JSONObject().put("items", out).put("at", System.currentTimeMillis()).toString()
    }

    private fun scanAudio(out: JSONArray) {
        val c = MediaStore.Audio.Media._ID
        val proj = arrayOf(
            c, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DATE_ADDED, MediaStore.Audio.Media.MIME_TYPE, MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.TRACK, MediaStore.Audio.Media.YEAR,
            if (Build.VERSION.SDK_INT >= 29) MediaStore.Audio.Media.BUCKET_DISPLAY_NAME else MediaStore.Audio.Media.DATA
        )
        // Zil sesleri, bildirim ve alarm sesleri ile 30 saniyeden kısa kayıtlar listeye girmez.
        val sel = "${MediaStore.Audio.Media.DURATION} >= 30000 AND " +
            "${MediaStore.Audio.Media.IS_RINGTONE} = 0 AND ${MediaStore.Audio.Media.IS_NOTIFICATION} = 0 AND " +
            "${MediaStore.Audio.Media.IS_ALARM} = 0"
        ctx.contentResolver.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, proj, sel, null, null)?.use { cur ->
            while (cur.moveToNext()) {
                val artist = cur.getString(2)
                // Etiketsiz dosyalarda Android albüm adı yerine klasör adını yazar ("Download" gibi); onu albüm sayma.
                val folder = (cur.getString(12) ?: "").let { if (Build.VERSION.SDK_INT >= 29) it else File(it).parentFile?.name ?: "" }
                val rawAlbum = cur.getString(3) ?: ""
                val album = if (rawAlbum == "<unknown>" || rawAlbum.equals(folder, ignoreCase = true)) "" else rawAlbum
                val o = JSONObject()
                    .put("id", "a" + cur.getLong(0))
                    .put("kind", "a")
                    .put("title", cur.getString(1) ?: cur.getString(9) ?: "")
                    .put("artist", if (artist == null || artist == "<unknown>") "" else artist)
                    .put("album", album)
                    .put("albumId", cur.getLong(4))
                    .put("dur", cur.getLong(5) / 1000.0)
                    .put("size", cur.getLong(6))
                    .put("added", cur.getLong(7) * 1000)
                    .put("mime", cur.getString(8) ?: "")
                    .put("name", cur.getString(9) ?: "")
                    .put("track", cur.getInt(10) % 1000)
                    .put("year", cur.getInt(11))
                out.put(o)
            }
        }
    }

    private fun scanVideo(out: JSONArray) {
        val proj = arrayOf(
            MediaStore.Video.Media._ID, MediaStore.Video.Media.TITLE, MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE, MediaStore.Video.Media.DATE_ADDED, MediaStore.Video.Media.MIME_TYPE,
            MediaStore.Video.Media.DISPLAY_NAME, MediaStore.Video.Media.WIDTH, MediaStore.Video.Media.HEIGHT,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME
        )
        val sel = "${MediaStore.Video.Media.DURATION} >= 5000"
        ctx.contentResolver.query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, proj, sel, null, null)?.use { cur ->
            while (cur.moveToNext()) {
                val o = JSONObject()
                    .put("id", "v" + cur.getLong(0))
                    .put("kind", "v")
                    .put("title", cur.getString(1) ?: cur.getString(6) ?: "")
                    .put("artist", "")
                    .put("album", cur.getString(9) ?: "")
                    .put("dur", cur.getLong(2) / 1000.0)
                    .put("size", cur.getLong(3))
                    .put("added", cur.getLong(4) * 1000)
                    .put("mime", cur.getString(5) ?: "")
                    .put("name", cur.getString(6) ?: "")
                    .put("w", cur.getInt(7))
                    .put("h", cur.getInt(8))
                out.put(o)
            }
        }
    }

    /** WebView isteğine yanıt. path, "/media/" sonrasındaki kısımdır. */
    fun handle(path: String, headers: Map<String, String>): WebResourceResponse {
        return try {
            when {
                path == "list.json" -> text(listJson(), "application/json")
                path.startsWith("file/") -> {
                    val p = path.split('/')
                    stream(p[1], p[2].toLong(), headers)
                }
                path.startsWith("art/") -> {
                    val p = path.split('/')
                    art(p[1], p[2].toLong())
                }
                else -> notFound()
            }
        } catch (e: SecurityException) {
            WebResourceResponse("text/plain", "utf-8", 403, "Forbidden", cors(), ByteArrayInputStream(ByteArray(0)))
        } catch (e: Exception) {
            notFound()
        }
    }

    private fun cors(): MutableMap<String, String> = mutableMapOf(
        "Access-Control-Allow-Origin" to "*",
        "Cache-Control" to "no-store"
    )

    private fun text(s: String, mime: String): WebResourceResponse =
        WebResourceResponse(mime, "utf-8", 200, "OK", cors(), ByteArrayInputStream(s.toByteArray(Charsets.UTF_8)))

    private fun notFound(): WebResourceResponse =
        WebResourceResponse("text/plain", "utf-8", 404, "Not Found", cors(), ByteArrayInputStream(ByteArray(0)))

    private fun mimeOf(kind: String, id: Long): String {
        val t = try { ctx.contentResolver.getType(uriOf(kind, id)) } catch (_: Exception) { null }
        return t ?: if (kind == "v") "video/mp4" else "audio/mpeg"
    }

    /** Dosyayı akıtır. "Range: bytes=a-b" gelirse 206 ile yalnız o parçayı verir (ileri sarma için şart). */
    private fun stream(kind: String, id: Long, headers: Map<String, String>): WebResourceResponse {
        val uri = uriOf(kind, id)
        val afd = ctx.contentResolver.openAssetFileDescriptor(uri, "r") ?: return notFound()
        val total = afd.length.let { if (it > 0) it else afd.parcelFileDescriptor.statSize }
        afd.close()
        if (total <= 0) return notFound()
        val mime = mimeOf(kind, id)
        val h = cors()
        h["Accept-Ranges"] = "bytes"
        val range = headers.entries.firstOrNull { it.key.equals("Range", true) }?.value
        var start = 0L
        var end = total - 1
        var partial = false
        if (range != null && range.startsWith("bytes=")) {
            val spec = range.substring(6).split(',')[0].trim()
            val dash = spec.indexOf('-')
            if (dash >= 0) {
                val a = spec.substring(0, dash).trim()
                val b = spec.substring(dash + 1).trim()
                if (a.isEmpty() && b.isNotEmpty()) {           // son N bayt
                    start = (total - b.toLong()).coerceAtLeast(0)
                } else {
                    start = a.toLongOrNull() ?: 0L
                    if (b.isNotEmpty()) end = (b.toLongOrNull() ?: end).coerceAtMost(total - 1)
                }
                partial = true
            }
        }
        if (start >= total || start > end) {
            h["Content-Range"] = "bytes */$total"
            return WebResourceResponse(mime, null, 416, "Range Not Satisfiable", h, ByteArrayInputStream(ByteArray(0)))
        }
        val len = end - start + 1
        val input = ctx.contentResolver.openInputStream(uri) ?: return notFound()
        skipFully(input, start)
        h["Content-Length"] = len.toString()
        return if (partial) {
            h["Content-Range"] = "bytes $start-$end/$total"
            WebResourceResponse(mime, null, 206, "Partial Content", h, Limited(input, len))
        } else {
            WebResourceResponse(mime, null, 200, "OK", h, input)
        }
    }

    private fun skipFully(input: InputStream, n: Long) {
        var left = n
        while (left > 0) {
            val s = input.skip(left)
            if (s <= 0) { if (input.read() < 0) break else left-- } else left -= s
        }
    }

    /** Yalnızca belirli sayıda bayt okutan sarmalayıcı. */
    private class Limited(private val inner: InputStream, private var left: Long) : InputStream() {
        override fun read(): Int {
            if (left <= 0) return -1
            val r = inner.read(); if (r >= 0) left--; return r
        }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (left <= 0) return -1
            val n = inner.read(b, off, minOf(len.toLong(), left).toInt())
            if (n > 0) left -= n
            return n
        }
        override fun available(): Int = minOf(inner.available().toLong(), left).toInt()
        override fun close() = inner.close()
    }

    /** Kapak ya da video karesi; önbellekte saklanır. Bulunamazsa boş dosya işaretiyle 404 döner. */
    private fun art(kind: String, id: Long): WebResourceResponse {
        val f = artFile(kind, id) ?: return notFound()
        val h = cors(); h["Cache-Control"] = "max-age=86400"
        return WebResourceResponse("image/jpeg", null, 200, "OK", h, FileInputStream(f))
    }

    fun artFile(kind: String, id: Long): File? {
        val f = File(artDir, "$kind$id.jpg")
        val none = File(artDir, "$kind$id.none")
        if (f.exists() && f.length() > 0) return f
        if (none.exists()) return null
        val bmp = makeArt(kind, id)
        if (bmp == null) { try { none.createNewFile() } catch (_: Exception) { }; return null }
        FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.JPEG, 86, it) }
        bmp.recycle()
        return f
    }

    private fun makeArt(kind: String, id: Long): Bitmap? {
        val uri = uriOf(kind, id)
        if (Build.VERSION.SDK_INT >= 29) {
            try { return ctx.contentResolver.loadThumbnail(uri, Size(512, 512), null) } catch (_: Exception) { }
        }
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(ctx, uri)
            if (kind == "a") {
                val pic = r.embeddedPicture ?: return null
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(pic, 0, pic.size, o)
                var s = 1
                while (o.outWidth / (s * 2) >= 512 && o.outHeight / (s * 2) >= 512) s *= 2
                BitmapFactory.decodeByteArray(pic, 0, pic.size, BitmapFactory.Options().apply { inSampleSize = s })
            } else {
                val fr = r.getFrameAtTime(2_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: return null
                val sc = 512f / maxOf(fr.width, fr.height)
                if (sc < 1f) Bitmap.createScaledBitmap(fr, (fr.width * sc).toInt(), (fr.height * sc).toInt(), true).also { if (it != fr) fr.recycle() } else fr
            }
        } catch (_: Exception) {
            null
        } finally {
            try { r.release() } catch (_: Exception) { }
        }
    }

    /** Silinen parçaların önbellekteki kapaklarını temizler. */
    fun pruneArt(keep: Set<String>) {
        artDir.listFiles()?.forEach { f ->
            val key = f.name.substringBefore('.')
            if (key !in keep) f.delete()
        }
    }
}
