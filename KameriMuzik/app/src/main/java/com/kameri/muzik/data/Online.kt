package com.kameri.muzik.data

import android.content.Context
import android.net.Uri
import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Locale

/** İnternetten çalınan radyo ve podcast öğeleri; kitaplıktaki parçalarla karışmasın diye eksi kimlik alır. */
fun onlineId(s: String): Long {
    var h = 1125899906842597L
    for (ch in s) h = 31 * h + ch.code
    return -((h and Long.MAX_VALUE) % 1_000_000_000_000L) - 1
}

fun onlineTrack(url: String, title: String, artist: String, art: String?, durationMs: Long = 0L, date: Long = 0L): Track =
    Track(
        id = onlineId(url),
        uri = Uri.parse(url),
        title = title,
        artist = artist,
        album = "",
        durationMs = durationMs,
        isVideo = false,
        artworkUri = if (art.isNullOrBlank()) Uri.EMPTY else Uri.parse(art),
        dateAdded = date / 1000,
    )

val Track.isOnline: Boolean get() = id < 0

/** Türkçe harf ve büyük/küçük harf farkını yok sayan karşılaştırma anahtarı. */
fun fold(s: String): String =
    Normalizer.normalize(s.lowercase(Locale("tr")), Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .replace('ı', 'i')

internal fun httpGet(url: String, timeout: Int = 15000): String? {
    var target = URL(url)
    var hops = 0
    while (true) {
        val c = target.openConnection() as HttpURLConnection
        c.connectTimeout = timeout; c.readTimeout = timeout
        c.instanceFollowRedirects = false
        c.setRequestProperty("User-Agent", "KameriMuzik/3 (https://github.com/alikameri68/kameri-muzik)")
        try {
            val code = c.responseCode
            if (code in 300..399 && hops < 5) {
                val loc = c.getHeaderField("Location") ?: return null
                target = URL(target, loc); hops++; continue
            }
            if (code !in 200..299) return null
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }
    @Suppress("UNREACHABLE_CODE")
    return null
}

private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

// ---------------------------------------------------------------- Radyo

data class Station(val url: String, val name: String, val sub: String, val art: String) {
    val track: Track get() = onlineTrack(url, name, sub.ifBlank { "Radyo" }, art)
}

object RadioRepo {
    private val hosts = listOf("de1", "de2", "fi1", "nl1", "at1")

    private suspend fun api(path: String): List<Station> = withContext(Dispatchers.IO) {
        for (h in hosts) {
            val text = runCatching { httpGet("https://$h.api.radio-browser.info$path") }.getOrNull() ?: continue
            val arr = runCatching { JSONArray(text) }.getOrNull() ?: continue
            val seen = HashSet<String>()
            val seenUrl = HashSet<String>()
            val out = ArrayList<Station>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val name = o.optString("name").trim()
                val url = o.optString("url_resolved").ifBlank { o.optString("url") }
                if (name.isEmpty() || url.isBlank() || !seen.add(name.lowercase()) || !seenUrl.add(url)) continue
                val tags = o.optString("tags").split(',').filter { it.isNotBlank() }.take(2).joinToString(", ")
                val sub = listOf(o.optString("state").ifBlank { o.optString("country") }, tags,
                    o.optInt("bitrate").takeIf { it > 0 }?.let { "$it kbps" } ?: "").filter { it.isNotBlank() }.joinToString(" · ")
                out.add(Station(url, name, sub, o.optString("favicon")))
            }
            return@withContext out
        }
        throw IllegalStateException("Radyo listesine ulaşılamadı")
    }

    suspend fun popular(): List<Station> = api("/json/stations/bycountrycodeexact/TR?hidebroken=true&order=clickcount&reverse=true&limit=60")
    suspend fun search(q: String): List<Station> = api("/json/stations/search?name=${enc(q)}&hidebroken=true&order=clickcount&reverse=true&limit=40")
}

// ---------------------------------------------------------------- Podcast

data class Podcast(
    val id: String,
    val feed: String,
    val title: String,
    val author: String,
    val image: String,
    val seen: Long = 0L,
    val newCount: Int = 0,
)

data class Episode(val url: String, val title: String, val date: Long, val durationMs: Long) {
    fun track(p: Podcast): Track = onlineTrack(url, title, p.title, p.image, durationMs, date)
}

data class PodcastHit(val feed: String, val title: String, val author: String, val image: String)

object PodcastRepo {

    suspend fun search(q: String): List<PodcastHit> = withContext(Dispatchers.IO) {
        val text = httpGet("https://itunes.apple.com/search?media=podcast&limit=30&country=TR&term=${enc(q)}")
            ?: throw IllegalStateException("Arama yapılamadı")
        val arr = JSONObject(text).optJSONArray("results") ?: JSONArray()
        (0 until arr.length()).mapNotNull {
            val o = arr.getJSONObject(it)
            val feed = o.optString("feedUrl"); if (feed.isBlank()) return@mapNotNull null
            PodcastHit(feed, o.optString("collectionName").ifBlank { o.optString("trackName") }, o.optString("artistName"), o.optString("artworkUrl600").ifBlank { o.optString("artworkUrl100") })
        }.distinctBy { it.feed }
    }

    /** Akışı indirip ayrıştırır: podcast bilgisi ve en yeni bölümler. */
    suspend fun fetch(feed: String): Pair<Podcast, List<Episode>> = withContext(Dispatchers.IO) {
        val xml = httpGet(feed, 20000) ?: throw IllegalStateException("Podcast okunamadı")
        parse(feed, xml)
    }

    private val dateFormats = listOf("EEE, dd MMM yyyy HH:mm:ss Z", "EEE, dd MMM yyyy HH:mm:ss zzz", "EEE, d MMM yyyy HH:mm:ss Z", "dd MMM yyyy HH:mm:ss Z")

    private fun parseDate(s: String): Long {
        val t = s.trim()
        for (f in dateFormats) runCatching { return SimpleDateFormat(f, Locale.US).parse(t)!!.time }
        return 0L
    }

    private fun parseDur(s: String): Long {
        val t = s.trim(); if (t.isEmpty()) return 0L
        if (t.all { it.isDigit() }) return t.toLong() * 1000
        return t.split(':').mapNotNull { it.toLongOrNull() }.fold(0L) { a, b -> a * 60 + b } * 1000
    }

    fun parse(feed: String, xml: String): Pair<Podcast, List<Episode>> {
        val p = Xml.newPullParser()
        p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        p.setInput(xml.reader())
        var title = ""; var author = ""; var image = ""
        val eps = ArrayList<Episode>()
        var inItem = false; var inImage = false
        var iTitle = ""; var iUrl = ""; var iType = ""; var iDate = 0L; var iDur = 0L
        var text = StringBuilder()
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> {
                    text = StringBuilder()
                    when (p.name) {
                        "item" -> { inItem = true; iTitle = ""; iUrl = ""; iType = ""; iDate = 0L; iDur = 0L }
                        "image" -> inImage = true
                        "enclosure" -> if (inItem) { iUrl = p.getAttributeValue(null, "url") ?: ""; iType = p.getAttributeValue(null, "type") ?: "" }
                        "itunes:image" -> if (!inItem && image.isEmpty()) image = p.getAttributeValue(null, "href") ?: ""
                    }
                }
                XmlPullParser.TEXT, XmlPullParser.CDSECT -> text.append(p.text ?: "")
                XmlPullParser.END_TAG -> {
                    val v = text.toString().trim()
                    when (p.name) {
                        "title" -> if (inItem) iTitle = v else if (!inImage && title.isEmpty()) title = v
                        "itunes:author" -> if (!inItem && author.isEmpty()) author = v
                        "url" -> if (inImage && image.isEmpty()) image = v
                        "image" -> inImage = false
                        "pubDate" -> if (inItem) iDate = parseDate(v)
                        "itunes:duration" -> if (inItem) iDur = parseDur(v)
                        "item" -> {
                            inItem = false
                            val audio = iType.isEmpty() || iType.startsWith("audio") || iType.contains("mpeg") || iType.contains("m4a") || iType.contains("aac")
                            if (iUrl.isNotBlank() && audio && eps.size < 120) eps.add(Episode(iUrl, iTitle.ifBlank { "Bölüm" }, iDate, iDur))
                        }
                    }
                    text = StringBuilder()
                }
            }
            ev = p.next()
        }
        eps.sortByDescending { it.date }
        val unique = eps.distinctBy { it.url }
        eps.clear(); eps.addAll(unique)
        val pod = Podcast(onlineId(feed).toString(), feed, title.ifBlank { "Podcast" }, author, image)
        return pod to eps
    }
}

// ---------------------------------------------------------------- Saklama

/** Radyolar, abonelikler, bölüm konumları ve son dinlenme zamanları. */
class OnlineStore(private val context: Context) {
    private val sp = context.getSharedPreferences("kameri_online", Context.MODE_PRIVATE)
    private fun epsFile(id: String) = File(File(context.filesDir, "pods").apply { mkdirs() }, "$id.json")

    fun stations(): List<Station> = runCatching {
        val a = JSONArray(sp.getString("radios", "[]"))
        (0 until a.length()).map { val o = a.getJSONObject(it); Station(o.getString("url"), o.getString("name"), o.optString("sub"), o.optString("art")) }.distinctBy { it.url }
    }.getOrDefault(emptyList())

    fun saveStations(v: List<Station>) {
        val a = JSONArray(); v.forEach { a.put(JSONObject().put("url", it.url).put("name", it.name).put("sub", it.sub).put("art", it.art)) }
        sp.edit().putString("radios", a.toString()).apply()
    }

    fun podcasts(): List<Podcast> = runCatching {
        val a = JSONArray(sp.getString("pods", "[]"))
        (0 until a.length()).map {
            val o = a.getJSONObject(it)
            Podcast(o.getString("id"), o.getString("feed"), o.getString("title"), o.optString("author"), o.optString("image"), o.optLong("seen"), o.optInt("new"))
        }.distinctBy { it.id }
    }.getOrDefault(emptyList())

    fun savePodcasts(v: List<Podcast>) {
        val a = JSONArray(); v.forEach { a.put(JSONObject().put("id", it.id).put("feed", it.feed).put("title", it.title).put("author", it.author).put("image", it.image).put("seen", it.seen).put("new", it.newCount)) }
        sp.edit().putString("pods", a.toString()).apply()
    }

    fun episodes(id: String): List<Episode> = runCatching {
        val a = JSONArray(epsFile(id).readText())
        (0 until a.length()).map { val o = a.getJSONArray(it); Episode(o.getString(0), o.getString(1), o.getLong(2), o.getLong(3)) }.distinctBy { it.url }
    }.getOrDefault(emptyList())

    fun saveEpisodes(id: String, v: List<Episode>) {
        val a = JSONArray(); v.take(120).forEach { a.put(JSONArray().put(it.url).put(it.title).put(it.date).put(it.durationMs)) }
        runCatching { epsFile(id).writeText(a.toString()) }
    }

    fun deleteEpisodes(id: String) { epsFile(id).delete() }

    /** Bölüm konumları: anahtar → [konum ms, süre ms, bitti(0/1)] */
    fun positions(): Map<String, LongArray> = runCatching {
        val o = JSONObject(sp.getString("pos", "{}")!!)
        o.keys().asSequence().associateWith { k -> val a = o.getJSONArray(k); LongArray(3) { a.optLong(it) } }
    }.getOrDefault(emptyMap())

    fun savePositions(v: Map<String, LongArray>) {
        val o = JSONObject(); v.entries.take(400).forEach { (k, a) -> o.put(k, JSONArray().put(a[0]).put(a[1]).put(a[2])) }
        sp.edit().putString("pos", o.toString()).apply()
    }

    fun lastPlayed(): Map<String, Long> = runCatching {
        val o = JSONObject(sp.getString("last", "{}")!!); o.keys().asSequence().associateWith { o.getLong(it) }
    }.getOrDefault(emptyMap())

    fun saveLastPlayed(v: Map<String, Long>) {
        val o = JSONObject(); v.forEach { (k, t) -> o.put(k, t) }
        sp.edit().putString("last", o.toString()).apply()
    }

    var podChecked: Long
        get() = sp.getLong("podChecked", 0L)
        set(value) = sp.edit().putLong("podChecked", value).apply()

    var ezanMode: String
        get() = sp.getString("ezMode", "off") ?: "off"
        set(value) = sp.edit().putString("ezMode", value).apply()

    var ezanCity: String
        get() = sp.getString("ezCity", "İstanbul") ?: "İstanbul"
        set(value) = sp.edit().putString("ezCity", value).apply()
}
