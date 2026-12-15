package com.kameri.muzik

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kameri.muzik.data.Episode
import com.kameri.muzik.data.LyricsRepo
import com.kameri.muzik.data.MediaObserver
import com.kameri.muzik.data.OnlineStore
import com.kameri.muzik.data.Podcast
import com.kameri.muzik.data.PodcastRepo
import com.kameri.muzik.data.Prayer
import com.kameri.muzik.data.Station
import com.kameri.muzik.data.fold
import com.kameri.muzik.data.MediaRepository
import com.kameri.muzik.data.Playlist
import com.kameri.muzik.data.Prefs
import com.kameri.muzik.data.Track
import com.kameri.muzik.player.PlayerConnection
import com.kameri.muzik.ui.theme.ThemeMode
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Kısa süreli bilgi mesajı (ör. "3 yeni parça eklendi"). */
data class Notice(val id: Long, val text: String)

/** Uyku zamanlayıcısının durumu: bitiş anı ya da "parça bitince". */
data class SleepTimer(val endsAt: Long?, val endOfTrack: Boolean)

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs = Prefs(app)
    val player = PlayerConnection(app)

    var tracks by mutableStateOf<List<Track>>(emptyList())
        private set
    var byKey by mutableStateOf<Map<String, Track>>(emptyMap())
        private set
    var loading by mutableStateOf(false)
        private set
    var loadedOnce by mutableStateOf(false)
        private set
    var favorites by mutableStateOf(prefs.favorites())
        private set
    var themeMode by mutableStateOf(prefs.theme())
        private set
    var audioOnly by mutableStateOf(false)
        private set

    var playlists by mutableStateOf(prefs.playlists())
        private set
    var playCounts by mutableStateOf(prefs.playCounts())
        private set
    var autoScan by mutableStateOf(prefs.autoScan)
        private set
    var hideShortAudio by mutableStateOf(prefs.hideShortAudio)
        private set
    var textScale by mutableStateOf(prefs.textScale)
        private set
    var notice by mutableStateOf<Notice?>(null)
        private set
    var sleep by mutableStateOf<SleepTimer?>(null)
        private set

    // Radyo, podcast, ezan vakti
    private val store = OnlineStore(app)
    var stations by mutableStateOf(store.stations())
        private set
    var podcasts by mutableStateOf(store.podcasts())
        private set
    var podPositions by mutableStateOf(store.positions())
        private set
    var lastPlayed by mutableStateOf(store.lastPlayed())
        private set
    /** İnternetten çalınan öğeler (radyo, podcast bölümü), anahtarlarıyla. */
    var online by mutableStateOf<Map<String, Track>>(emptyMap())
        private set
    private var episodeKeys = setOf<String>()
    var ezanMode by mutableStateOf(store.ezanMode)
        private set
    var ezanCity by mutableStateOf(store.ezanCity)
        private set
    private var ezActive: String? = null
    private var ezPaused = false

    val current: Track? get() = player.currentKey?.let { byKey[it] ?: online[it] }

    private val observer = MediaObserver(app) { refresh(silent = true) }
    private var scanJob: Job? = null
    private var sleepJob: Job? = null
    private var restored = false

    // Bildirimden beğenilince uygulamadaki liste de güncellensin.
    private val favListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, k ->
        if (k == "fav") { val f = prefs.favorites(); if (f != favorites) favorites = f }
    }

    init {
        prefs.listen(favListener)
        player.onConnected = { tryRestore() }
        player.onPausedAtEnd = { sleep = null; post("İyi uykular") }
        player.connect()
        if (autoScan) observer.start()

        runCatching {
            registerOnline(stations.map { it.track })
            podcasts.forEach { p -> registerOnline(store.episodes(p.id).map { it.track(p) }, episodes = true) }
            refreshPodcasts(force = false)
        }

        // Podcast bölümlerinde kaldığın yer: çalarken birkaç saniyede bir kaydedilir.
        viewModelScope.launch {
            while (isActive) {
                delay(5000)
                if (player.isPlaying) runCatching { saveEpisodePosition() }
            }
        }
        // Ezan vakti: yirmi saniyede bir bakılır.
        viewModelScope.launch {
            while (isActive) {
                runCatching { ezanCheck() }
                delay(20_000)
            }
        }

        // Dinlenme sayacı ve oturum kaydı: parça her değiştiğinde.
        viewModelScope.launch {
            snapshotFlow { player.currentKey }
                .filterNotNull()
                .distinctUntilChanged()
                .collect { key ->
                    val next = playCounts + (key to (playCounts[key] ?: 0) + 1)
                    playCounts = next
                    prefs.savePlayCounts(next)
                    lastPlayed = lastPlayed + (key to System.currentTimeMillis())
                    store.saveLastPlayed(lastPlayed)
                    saveSession()
                }
        }
        viewModelScope.launch {
            snapshotFlow { player.isPlaying }.collect { if (!it) { saveSession(); saveEpisodePosition() } }
        }
    }

    // Kitaplık ve otomatik tarama

    /**
     * Kitaplığı yeniden okur. [silent] taramalarda (otomatik tarama, uygulamaya dönüş)
     * yükleme göstergesi çıkmaz; yalnız yeni bir şey bulunursa kısa bir bildirim görünür.
     */
    fun refresh(silent: Boolean = false) {
        if (silent && !loadedOnce) return
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            if (!silent) loading = true
            try {
                val before = byKey.keys
                val loaded = MediaRepository.load(getApplication(), hideShortAudio).distinctBy { it.key }
                tracks = loaded
                byKey = loaded.associateBy { it.key }
                if (loadedOnce) {
                    val fresh = loaded.filter { it.key !in before }
                    val songs = fresh.count { !it.isVideo }
                    val videos = fresh.size - songs
                    val parts = buildList {
                        if (songs > 0) add("$songs yeni parça")
                        if (videos > 0) add("$videos yeni video")
                    }
                    when {
                        parts.isNotEmpty() -> post(parts.joinToString(" ve ") + " bulundu")
                        !silent -> post("Kitaplık güncel · ${loaded.size} öğe")
                    }
                }
                loadedOnce = true
            } finally {
                if (!silent) loading = false
            }
            tryRestore()
        }
    }

    fun changeAutoScan(value: Boolean) {
        autoScan = value
        prefs.autoScan = value
        if (value) {
            observer.start()
            refresh(silent = true)
        } else {
            observer.stop()
        }
    }

    fun changeHideShortAudio(value: Boolean) {
        hideShortAudio = value
        prefs.hideShortAudio = value
        refresh(silent = true)
    }

    // Oynatma

    fun play(queue: List<Track>, index: Int) {
        if (queue.isEmpty()) return
        if (audioOnly) changeAudioOnly(false)
        player.play(queue, index.coerceIn(0, queue.lastIndex))
    }

    fun shufflePlay(queue: List<Track>) {
        if (queue.isEmpty()) return
        val c = player.controller ?: return
        c.shuffleModeEnabled = true
        play(queue, queue.indices.random())
    }

    fun playNext(track: Track) {
        player.playNext(listOf(track))
        post("Sıradaki olarak eklendi")
    }

    fun enqueue(tracks: List<Track>) {
        player.enqueue(tracks)
        post(if (tracks.size == 1) "Sıraya eklendi" else "${tracks.size} parça sıraya eklendi")
    }

    fun queue(): Pair<List<Track>, Int> {
        val (keys, index) = player.queueKeys()
        return keys.mapNotNull { byKey[it] ?: online[it] } to index
    }

    private fun saveSession() {
        val c = player.controller ?: return
        if (c.mediaItemCount == 0) return
        val (keys, index) = player.queueKeys()
        prefs.saveSession(Prefs.Session(keys, index, c.currentPosition))
    }

    /** Uygulama açılınca, servis boşsa son çalınan sırayı duraklatılmış hâlde geri kurar. */
    private fun tryRestore() {
        if (restored || !loadedOnce) return
        val c = player.controller ?: return
        restored = true
        if (c.mediaItemCount > 0) return
        val session = prefs.session() ?: return
        val currentKey = session.keys.getOrNull(session.index)
        val queue = session.keys.mapNotNull { byKey[it] }
        if (queue.isEmpty()) return
        val index = queue.indexOfFirst { it.key == currentKey }
        val pos = if (index >= 0) session.positionMs else 0L
        // Videoyla açılışta beklenmedik görüntü olmasın diye yalnız müzik geri kurulur.
        if (queue.getOrNull(index.coerceAtLeast(0))?.isVideo == true) return
        player.restore(queue, index.coerceAtLeast(0), pos)
    }

    // Beğeniler ve tema

    fun toggleFavorite(track: Track) {
        val next = if (track.key in favorites) favorites - track.key else favorites + track.key
        favorites = next
        prefs.saveFavorites(next)
    }

    fun cycleTheme() {
        val all = ThemeMode.entries
        setTheme(all[(themeMode.ordinal + 1) % all.size])
    }

    fun setTheme(mode: ThemeMode) {
        themeMode = mode
        prefs.saveTheme(mode)
    }

    fun changeTextScale(value: Float) {
        textScale = value
        prefs.textScale = value
    }

    fun changeAudioOnly(value: Boolean) {
        audioOnly = value
        player.setVideoDisabled(value)
    }

    // Çalma listeleri

    fun playlist(id: Long): Playlist? = playlists.firstOrNull { it.id == id }

    fun tracksOf(playlist: Playlist): List<Track> = playlist.keys.mapNotNull { byKey[it] }

    private fun savePlaylists(next: List<Playlist>) {
        playlists = next
        prefs.savePlaylists(next)
    }

    private fun updatePlaylist(id: Long, change: (Playlist) -> Playlist) {
        savePlaylists(
            playlists.map {
                if (it.id == id) change(it).copy(updatedAt = System.currentTimeMillis()) else it
            }
        )
    }

    fun createPlaylist(name: String, initial: List<Track> = emptyList()): Long {
        val now = System.currentTimeMillis()
        val id = (playlists.maxOfOrNull { it.id } ?: 0L).coerceAtLeast(now) + 1
        val clean = name.trim().ifEmpty { "Yeni liste" }
        savePlaylists(
            listOf(Playlist(id, clean, initial.map { it.key }.distinct(), now, now)) + playlists
        )
        post(if (initial.isEmpty()) "“$clean” oluşturuldu" else "“$clean” oluşturuldu · ${initial.size} parça")
        return id
    }

    fun renamePlaylist(id: Long, name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        updatePlaylist(id) { it.copy(name = clean) }
    }

    fun deletePlaylist(id: Long) {
        val name = playlist(id)?.name
        savePlaylists(playlists.filterNot { it.id == id })
        if (name != null) post("“$name” silindi")
    }

    /** Parça listede varsa çıkarır, yoksa ekler. */
    fun togglePlaylistTrack(id: Long, track: Track) {
        val list = playlist(id) ?: return
        if (track.key in list.keys) {
            updatePlaylist(id) { it.copy(keys = it.keys - track.key) }
            post("“${list.name}” listesinden çıkarıldı")
        } else {
            updatePlaylist(id) { it.copy(keys = it.keys + track.key) }
            post("“${list.name}” listesine eklendi")
        }
    }

    fun addToPlaylist(id: Long, tracks: List<Track>) {
        val list = playlist(id) ?: return
        val add = tracks.map { it.key }.filter { it !in list.keys }.distinct()
        if (add.isEmpty()) {
            post("Hepsi zaten listede")
            return
        }
        updatePlaylist(id) { it.copy(keys = it.keys + add) }
        post("“${list.name}” listesine ${add.size} parça eklendi")
    }

    fun removeFromPlaylist(id: Long, track: Track) {
        updatePlaylist(id) { it.copy(keys = it.keys - track.key) }
    }

    fun movePlaylistTrack(id: Long, from: Int, to: Int) {
        updatePlaylist(id) {
            if (from !in it.keys.indices || to !in it.keys.indices) return@updatePlaylist it
            val keys = it.keys.toMutableList()
            keys.add(to, keys.removeAt(from))
            it.copy(keys = keys)
        }
    }

    // Akıllı listeler

    fun recentlyAdded(limit: Int = 50): List<Track> =
        tracks.filter { !it.isVideo }.sortedByDescending { it.dateAdded }.take(limit)

    fun mostPlayed(limit: Int = 50): List<Track> =
        playCounts.entries
            .filter { it.value > 0 }
            .sortedByDescending { it.value }
            .mapNotNull { byKey[it.key] }
            .filter { !it.isVideo }
            .take(limit)

    // Yapay zekâ

    var geminiKey by mutableStateOf(prefs.geminiKey)
        private set
    var aiBusy by mutableStateOf(false)
        private set

    fun changeGeminiKey(value: String) {
        geminiKey = value.trim()
        prefs.geminiKey = geminiKey
        post(if (geminiKey.isEmpty()) "Anahtar silindi" else "Anahtar kaydedildi")
    }

    /** "Bana liste kur": kitaplıktan isteğe göre liste; kurulunca listeyi döndürür. */
    suspend fun aiPlaylist(want: String): Long? {
        val songs = tracks.filter { !it.isVideo }
        if (songs.size < 5) { post("Liste kurmak için en az 5 parça gerekli"); return null }
        aiBusy = true
        return try {
            val (name, chosen) = com.kameri.muzik.data.Gemini.playlist(geminiKey, want, songs, playCounts, lastPlayed)
            if (chosen.size < 3) { post("Uygun parça bulunamadı, isteği değiştirip dene"); null }
            else createPlaylist(name, chosen)
        } catch (e: Exception) {
            post("Yapay zekâ: " + (e.message ?: "bağlantı yok")); null
        } finally {
            aiBusy = false
        }
    }

    // Yeni akıllı listeler

    fun freshDownloads(): List<Track> {
        val since = System.currentTimeMillis() / 1000 - 7 * 86400
        return tracks.filter { !it.isVideo && it.dateAdded >= since }.sortedByDescending { it.dateAdded }
    }

    fun favoritesRarelyPlayed(): List<Track> =
        tracks.filter { !it.isVideo && it.key in favorites && (playCounts[it.key] ?: 0) < 5 }

    fun forgotten(limit: Int = 50): List<Track> {
        val old = System.currentTimeMillis() - 30L * 86400 * 1000
        return tracks.filter { !it.isVideo && (lastPlayed[it.key] ?: Long.MAX_VALUE) < old }
            .sortedByDescending { playCounts[it.key] ?: 0 }.take(limit)
    }

    // İnternet: radyo ve podcast

    private fun registerOnline(list: List<Track>, episodes: Boolean = false) {
        if (list.isEmpty()) return
        online = online + list.associateBy { it.key }
        if (episodes) episodeKeys = episodeKeys + list.map { it.key }
    }

    fun isEpisode(key: String?): Boolean = key != null && key in episodeKeys

    fun addStation(st: Station) {
        stations = listOf(st) + stations.filterNot { it.url == st.url }
        store.saveStations(stations)
        registerOnline(listOf(st.track))
    }

    fun removeStation(st: Station) {
        stations = stations.filterNot { it.url == st.url }
        store.saveStations(stations)
        post("“${st.name}” kaldırıldı")
    }

    fun playStation(st: Station) {
        if (stations.none { it.url == st.url }) addStation(st)
        val list = stations.map { it.track }
        registerOnline(list)
        if (audioOnly) changeAudioOnly(false)
        player.play(list, list.indexOfFirst { it.key == st.track.key }.coerceAtLeast(0))
    }

    fun episodes(p: Podcast): List<Episode> = store.episodes(p.id)

    suspend fun subscribe(feed: String): Podcast? = try {
        val (info, eps) = PodcastRepo.fetch(feed.trim())
        val pod = (podcasts.firstOrNull { it.feed == info.feed } ?: info).copy(
            title = info.title, author = info.author, image = info.image.ifBlank { podcasts.firstOrNull { it.feed == info.feed }?.image ?: "" },
            seen = eps.firstOrNull()?.date ?: System.currentTimeMillis(), newCount = 0,
        )
        podcasts = listOf(pod) + podcasts.filterNot { it.id == pod.id }
        store.savePodcasts(podcasts)
        store.saveEpisodes(pod.id, eps)
        registerOnline(eps.map { it.track(pod) }, episodes = true)
        post("“${pod.title}” eklendi · ${eps.size} bölüm")
        pod
    } catch (e: Exception) {
        post("Podcast okunamadı: ${e.message ?: "bağlantı yok"}")
        null
    }

    fun unsubscribe(p: Podcast) {
        podcasts = podcasts.filterNot { it.id == p.id }
        store.savePodcasts(podcasts)
        store.deleteEpisodes(p.id)
        post("“${p.title}” aboneliği bırakıldı")
    }

    /** Abonelikleri yeniler; yeni bölüm varsa haber verir. Zorlanmazsa 6 saatte bir çalışır. */
    fun refreshPodcasts(force: Boolean) {
        if (podcasts.isEmpty()) return
        if (!force && System.currentTimeMillis() - store.podChecked < 6 * 3600_000L) return
        store.podChecked = System.currentTimeMillis()
        viewModelScope.launch {
            val fresh = ArrayList<String>()
            val updated = podcasts.map { p ->
                val r = runCatching { PodcastRepo.fetch(p.feed) }.getOrNull() ?: return@map p
                val eps = r.second
                store.saveEpisodes(p.id, eps)
                registerOnline(eps.map { it.track(p) }, episodes = true)
                val n = eps.count { it.date > p.seen }
                if (n > 0) fresh.add(p.title)
                p.copy(newCount = n, image = p.image.ifBlank { r.first.image })
            }
            podcasts = updated
            store.savePodcasts(updated)
            if (fresh.isNotEmpty()) post("Yeni bölüm: " + fresh.take(2).joinToString(", ") + if (fresh.size > 2) " ve ${fresh.size - 2} podcast daha" else "")
            else if (force) post("Yeni bölüm yok")
        }
    }

    fun playEpisode(p: Podcast, ep: Episode) {
        val eps = store.episodes(p.id)
        val i = eps.indexOfFirst { it.url == ep.url }.coerceAtLeast(0)
        val list = eps.drop(i).take(30).map { it.track(p) }
        registerOnline(list, episodes = true)
        val saved = podPositions[list.first().key]
        val start = if (saved != null && saved[2] == 0L && saved[0] > 15_000) saved[0] else 0L
        if (p.newCount > 0) {
            podcasts = podcasts.map { if (it.id == p.id) it.copy(newCount = 0, seen = eps.firstOrNull()?.date ?: it.seen) else it }
            store.savePodcasts(podcasts)
        }
        if (audioOnly) changeAudioOnly(false)
        player.playFrom(list, 0, start)
        if (start > 0) post("Kaldığın yerden: " + com.kameri.muzik.data.formatTime(start))
    }

    private fun saveEpisodePosition() {
        val key = player.currentKey ?: return
        if (!isEpisode(key)) return
        val c = player.controller ?: return
        val pos = c.currentPosition
        val dur = c.duration.takeIf { it > 0 } ?: (online[key]?.durationMs ?: 0L)
        val done = if (dur > 0 && dur - pos < 45_000) 1L else 0L
        podPositions = podPositions + (key to longArrayOf(pos, dur, done))
        store.savePositions(podPositions)
    }

    // Ezan vakti

    fun changeEzanMode(value: String) {
        ezanMode = value
        store.ezanMode = value
        viewModelScope.launch { ezanCheck() }
    }

    fun changeEzanCity(value: String) {
        ezanCity = value
        store.ezanCity = value
    }

    private fun ezanCheck() {
        val mode = ezanMode
        val cal = java.util.Calendar.getInstance()
        val h = cal.get(java.util.Calendar.HOUR_OF_DAY) + cal.get(java.util.Calendar.MINUTE) / 60.0 + cal.get(java.util.Calendar.SECOND) / 3600.0
        val times = Prayer.times(ezanCity, cal)
        val act = if (mode == "off") null else Prayer.names.keys.firstOrNull { k ->
            val t = times[k] ?: Double.NaN
            !t.isNaN() && h >= t - 1 / 60.0 && h <= t + 7 / 60.0
        }
        if (act != null && ezActive == null) {
            ezActive = act
            val name = Prayer.names[act]
            if (mode == "dur") {
                if (player.isPlaying) { ezPaused = true; player.pause(); post("$name ezanı · müzik duraklatıldı") }
            } else if (sleep == null) {
                player.setVolume(0.15f)
                if (player.isPlaying) post("$name ezanı · müzik kısıldı")
            }
        } else if (act == null && ezActive != null) {
            ezActive = null
            if (sleep == null) player.setVolume(1f)
            if (ezPaused) { ezPaused = false; player.controller?.play() }
        }
    }

    // Kitaplık bakımı

    /** Aynı ad ve sanatçıya, birbirine yakın süreye sahip parçalar. İlki saklanacak olandır. */
    fun duplicateGroups(): List<List<Track>> =
        tracks.asSequence().filter { !it.isVideo }
            .groupBy { bkKey(it.title, it.artist) + "#" + (it.durationMs + 2500) / 5000 }
            .values.filter { it.size > 1 }
            .map { g -> g.sortedWith(compareByDescending<Track> { playCounts[it.key] ?: 0 }.thenBy { it.dateAdded }) }
            .sortedBy { it.first().title.lowercase() }

    fun untaggedTracks(): List<Track> = tracks.filter { !it.isVideo && it.artist == "Bilinmeyen sanatçı" }

    fun shortTracks(): List<Track> = tracks.filter { !it.isVideo && it.durationMs < MediaRepository.SHORT_AUDIO_MS }

    /** Silme onaylandıktan sonra kitaplıktan, listelerden ve beğenilerden düşürülür. */
    fun afterDelete(removed: List<Track>) {
        val keys = removed.map { it.key }.toSet()
        tracks = tracks.filter { it.key !in keys }
        byKey = tracks.associateBy { it.key }
        if (favorites.any { it in keys }) { favorites = favorites - keys; prefs.saveFavorites(favorites) }
        if (playlists.any { p -> p.keys.any { it in keys } }) savePlaylists(playlists.map { p -> p.copy(keys = p.keys.filter { it !in keys }) })
        post(if (removed.size == 1) "Dosya silindi" else "${removed.size} dosya silindi")
        refresh(silent = true)
    }

    // Yedekten geri yükleme (2.x'in "Yedek al" dosyası)

    private fun bkKey(title: String, artist: String): String {
        val a = artist.replace(Regex("\\s*[\\(\\[]?\\s*(feat\\.?|ft\\.?|featuring)\\s+[^\\)\\]]*[\\)\\]]?\\s*$", RegexOption.IGNORE_CASE), "").trim()
        return fold(title).replace(Regex("[^a-z0-9]+"), "") + "|" + fold(a).replace(Regex("[^a-z0-9]+"), "")
    }

    fun importBackup(text: String) {
        viewModelScope.launch {
            try {
                val d = org.json.JSONObject(text)
                if (d.optString("app") != "kameri-muzik") { post("Bu bir Kamerî Müzik yedeği değil"); return@launch }
                val byKeyMap = HashMap<String, Track>(); val byTitle = HashMap<String, Track>()
                tracks.filter { !it.isVideo }.forEach { t ->
                    byKeyMap[bkKey(t.title, t.artist)] = t
                    byTitle.putIfAbsent(bkKey(t.title, "").substringBefore('|'), t)
                }
                fun find(k: String): Track? = byKeyMap[k] ?: byTitle[k.substringBefore('|')]
                var matched = 0; var radios = 0; var lists = 0
                var fav = favorites; var counts = playCounts
                val songs = d.optJSONArray("songs") ?: org.json.JSONArray()
                for (i in 0 until songs.length()) {
                    val o = songs.getJSONObject(i)
                    if (o.optInt("radio") == 1 || o.optBoolean("radio")) {
                        val url = o.optString("stream")
                        if (url.isNotBlank() && stations.none { it.url == url }) { addStation(Station(url, o.optString("t"), o.optString("a"), "")); radios++ }
                        continue
                    }
                    val t = find(o.optString("k")) ?: continue
                    matched++
                    if (o.optBoolean("fav")) fav = fav + t.key
                    val pl = o.optInt("plays"); if (pl > (counts[t.key] ?: 0)) counts = counts + (t.key to pl)
                    val lrc = o.optString("lrc"); val lyr = o.optString("lyr")
                    if (lrc.isNotBlank()) LyricsRepo.saveLrc(getApplication(), t, lrc)
                    else if (lyr.isNotBlank() && LyricsRepo.cached(getApplication(), t) == null) LyricsRepo.saveLrc(getApplication(), t, lyr)
                }
                favorites = fav; prefs.saveFavorites(fav)
                playCounts = counts; prefs.savePlayCounts(counts)
                val ls = d.optJSONArray("lists") ?: org.json.JSONArray()
                for (i in 0 until ls.length()) {
                    val o = ls.getJSONObject(i)
                    val keys = o.optJSONArray("keys") ?: continue
                    val list = (0 until keys.length()).mapNotNull { find(keys.getString(it)) }.distinctBy { it.key }
                    if (list.isEmpty()) continue
                    val name = o.optString("name").ifBlank { "Liste" }
                    createPlaylist(if (playlists.any { it.name == name }) "$name (yedek)" else name, list)
                    lists++
                }
                post("Geri yüklendi: $matched parçanın bilgisi, $lists liste" + if (radios > 0) ", $radios radyo" else "")
            } catch (e: Exception) {
                post("Yedek okunamadı")
            }
        }
    }

    // Uyku zamanlayıcısı

    fun startSleepTimer(minutes: Int) {
        cancelSleepTimer(silent = true)
        val endsAt = System.currentTimeMillis() + minutes * 60_000L
        sleep = SleepTimer(endsAt, endOfTrack = false)
        post("Müzik $minutes dakika sonra yavaşça duracak")
        sleepJob = viewModelScope.launch {
            delay((endsAt - System.currentTimeMillis() - FADE_MS).coerceAtLeast(0L))
            // Sesi birden kesmek yerine birkaç saniyede kısarak durdurur.
            val steps = 40
            for (i in steps downTo 0) {
                if (!isActive) return@launch
                player.setVolume(i / steps.toFloat())
                delay(FADE_MS / steps)
            }
            player.pause()
            delay(300)
            player.setVolume(1f)
            sleep = null
        }
    }

    fun sleepAtEndOfTrack() {
        cancelSleepTimer(silent = true)
        sleep = SleepTimer(null, endOfTrack = true)
        player.pauseAtEndOfItem = true
        post("Bu parça bitince duracak")
    }

    fun cancelSleepTimer(silent: Boolean = false) {
        sleepJob?.cancel()
        sleepJob = null
        player.pauseAtEndOfItem = false
        player.setVolume(1f)
        if (sleep != null && !silent) post("Uyku zamanlayıcısı kapatıldı")
        sleep = null
    }

    // Bildirim

    fun post(text: String) {
        notice = Notice(System.nanoTime(), text)
    }

    fun dismissNotice(id: Long) {
        if (notice?.id == id) notice = null
    }

    override fun onCleared() {
        prefs.unlisten(favListener)
        saveSession()
        observer.stop()
        sleepJob?.cancel()
        player.setVolume(1f)
        player.release()
    }

    private companion object {
        const val FADE_MS = 8_000L
    }
}
