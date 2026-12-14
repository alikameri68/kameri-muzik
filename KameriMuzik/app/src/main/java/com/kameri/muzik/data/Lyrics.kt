package com.kameri.muzik.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.abs

data class LyricLine(val timeMs: Long, val text: String)

/** Bir parçanın sözleri: zamanlı satırlar ya da düz metin. */
data class Lyrics(
    val lines: List<LyricLine>,
    val plain: String?,
    val instrumental: Boolean = false,
) {
    val synced: Boolean get() = lines.isNotEmpty()
    val empty: Boolean get() = lines.isEmpty() && plain.isNullOrBlank() && !instrumental
}

/**
 * Sözler ücretsiz LRCLIB veritabanından gelir. Yalnız şarkı adı, sanatçı, albüm ve süre
 * gönderilir; ses gönderilmez. Bulunan sözler telefonda saklanır, bir daha internet gerekmez.
 */
object LyricsRepo {

    private const val API = "https://lrclib.net/api"
    private const val RETRY_MS = 3L * 24 * 3600 * 1000   // bulunamadıysa 3 gün sonra yeniden dene

    private fun dir(ctx: Context) = File(ctx.filesDir, "lyrics").apply { mkdirs() }
    private fun file(ctx: Context, key: String) = File(dir(ctx), "$key.json")

    /** Önbellekte varsa hemen döner (internete çıkmaz). */
    fun cached(ctx: Context, track: Track): Lyrics? = read(file(ctx, track.key))?.takeIf { !it.empty }

    suspend fun get(ctx: Context, track: Track, force: Boolean = false): Lyrics? = withContext(Dispatchers.IO) {
        val f = file(ctx, track.key)
        if (!force && f.exists()) {
            val o = runCatching { JSONObject(f.readText()) }.getOrNull()
            if (o != null) {
                if (!o.optBoolean("none")) return@withContext decode(o)
                if (System.currentTimeMillis() - o.optLong("at") < RETRY_MS) return@withContext null
            }
        }
        val found = runCatching { fetch(track) }.getOrNull()
        if (found == null || found.empty) {
            runCatching { f.writeText(JSONObject().put("none", true).put("at", System.currentTimeMillis()).toString()) }
            null
        } else {
            runCatching { f.writeText(encode(found).toString()) }
            found
        }
    }

    fun remove(ctx: Context, track: Track) { file(ctx, track.key).delete() }

    /** Kullanıcının kendi .lrc dosyası. */
    fun saveLrc(ctx: Context, track: Track, text: String): Lyrics? {
        val lines = parseLrc(text)
        val l = if (lines.isNotEmpty()) Lyrics(lines, null) else Lyrics(emptyList(), text.trim().ifEmpty { return null })
        runCatching { file(ctx, track.key).writeText(encode(l).toString()) }
        return l
    }

    // ---- LRCLIB ----

    private fun clean(s: String): String = s
        .replace(Regex("\\.(mp3|m4a|flac|wav|ogg|opus|aac|wma)$", RegexOption.IGNORE_CASE), "")
        .replace(Regex("\\s*[\\(\\[](official|lyric|lyrics|audio|video|hd|hq|klip|sözleri|remaster)[^\\)\\]]*[\\)\\]]", RegexOption.IGNORE_CASE), "")
        .replace('_', ' ')
        .trim()

    private fun guess(track: Track): Pair<String, String> {
        var title = clean(track.title)
        var artist = track.artist.takeUnless { it.isBlank() || it == "<unknown>" || it.startsWith("Bilinmeyen") } ?: ""
        if (artist.isEmpty()) {
            val m = Regex("^(?:\\d{1,3}[\\s.\\-]+)?(.+?)\\s+[-–—]\\s+(.+)$").find(title)
            if (m != null) { artist = m.groupValues[1].trim(); title = m.groupValues[2].trim() }
        }
        artist = artist.replace(Regex("\\s*(feat\\.?|ft\\.?|featuring)\\s+.*$", RegexOption.IGNORE_CASE), "").trim()
        return title to artist
    }

    private fun fetch(track: Track): Lyrics? {
        val (title, artist) = guess(track)
        if (title.isBlank()) return null
        val sec = (track.durationMs / 1000).toInt()
        fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
        if (artist.isNotEmpty()) {
            var q = "$API/get?track_name=${enc(title)}&artist_name=${enc(artist)}"
            if (track.album.isNotBlank() && track.album != "<unknown>") q += "&album_name=${enc(track.album)}"
            if (sec > 0) q += "&duration=$sec"
            http(q)?.let { return decodeLrclib(JSONObject(it)) }
        }
        val q = "$API/search?track_name=${enc(title)}" + (if (artist.isNotEmpty()) "&artist_name=${enc(artist)}" else "")
        val arr = http(q)?.let { JSONArray(it) } ?: return null
        var best: JSONObject? = null
        var bestScore = Double.MAX_VALUE
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val d = o.optDouble("duration", 0.0)
            val diff = if (sec > 0 && d > 0) abs(d - sec) else 30.0
            if (sec > 0 && d > 0 && diff > 8) continue
            val score = diff - (if (o.optString("syncedLyrics").isNotBlank()) 5 else 0)
            if (score < bestScore) { bestScore = score; best = o }
        }
        return best?.let { decodeLrclib(it) }
    }

    private fun http(url: String): String? {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 12000; c.readTimeout = 15000
        c.setRequestProperty("User-Agent", "KameriMuzik (https://github.com/alikameri68/kameri-muzik)")
        return try {
            when (c.responseCode) {
                200 -> c.inputStream.bufferedReader().use { it.readText() }
                else -> null
            }
        } finally { c.disconnect() }
    }

    private fun decodeLrclib(o: JSONObject): Lyrics? {
        val synced = o.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" }
        val plain = o.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" }
        val inst = o.optBoolean("instrumental")
        val lines = synced?.let { parseLrc(it) } ?: emptyList()
        return Lyrics(lines, plain, inst)
    }

    fun parseLrc(text: String): List<LyricLine> {
        val out = ArrayList<LyricLine>()
        val tag = Regex("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?]")
        var offset = 0L
        Regex("\\[offset:\\s*([+-]?\\d+)]", RegexOption.IGNORE_CASE).find(text)?.let { offset = it.groupValues[1].toLong() }
        for (raw in text.lines()) {
            val stamps = tag.findAll(raw).toList(); if (stamps.isEmpty()) continue
            val words = raw.substring(stamps.last().range.last + 1).trim()
            for (m in stamps) {
                val min = m.groupValues[1].toLong(); val s = m.groupValues[2].toLong()
                val frac = m.groupValues[3]
                val ms = when (frac.length) { 0 -> 0L; 1 -> frac.toLong() * 100; 2 -> frac.toLong() * 10; else -> frac.take(3).toLong() }
                out.add(LyricLine((min * 60 + s) * 1000 + ms - offset, words))
            }
        }
        out.sortBy { it.timeMs }
        return out
    }

    // ---- saklama ----

    private fun encode(l: Lyrics): JSONObject {
        val arr = JSONArray(); l.lines.forEach { arr.put(JSONArray().put(it.timeMs).put(it.text)) }
        return JSONObject().put("lines", arr).put("plain", l.plain ?: "").put("inst", l.instrumental)
    }

    private fun decode(o: JSONObject): Lyrics {
        val arr = o.optJSONArray("lines") ?: JSONArray()
        val lines = (0 until arr.length()).map { val a = arr.getJSONArray(it); LyricLine(a.getLong(0), a.getString(1)) }
        return Lyrics(lines, o.optString("plain").ifBlank { null }, o.optBoolean("inst"))
    }

    private fun read(f: File): Lyrics? = runCatching {
        if (!f.exists()) return null
        val o = JSONObject(f.readText()); if (o.optBoolean("none")) null else decode(o)
    }.getOrNull()
}
