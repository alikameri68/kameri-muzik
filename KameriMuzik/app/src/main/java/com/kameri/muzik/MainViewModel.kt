package com.kameri.muzik

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kameri.muzik.data.MediaObserver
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

    val current: Track? get() = player.currentKey?.let { byKey[it] }

    private val observer = MediaObserver(app) { refresh(silent = true) }
    private var scanJob: Job? = null
    private var sleepJob: Job? = null
    private var restored = false

    init {
        player.onConnected = { tryRestore() }
        player.onPausedAtEnd = { sleep = null; post("İyi uykular") }
        player.connect()
        if (autoScan) observer.start()

        // Dinlenme sayacı ve oturum kaydı: parça her değiştiğinde.
        viewModelScope.launch {
            snapshotFlow { player.currentKey }
                .filterNotNull()
                .distinctUntilChanged()
                .collect { key ->
                    val next = playCounts + (key to (playCounts[key] ?: 0) + 1)
                    playCounts = next
                    prefs.savePlayCounts(next)
                    saveSession()
                }
        }
        viewModelScope.launch {
            snapshotFlow { player.isPlaying }.collect { if (!it) saveSession() }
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
                val loaded = MediaRepository.load(getApplication(), hideShortAudio)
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
        return keys.mapNotNull { byKey[it] } to index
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
