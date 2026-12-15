package com.kameri.muzik.data

import android.content.Context
import com.kameri.muzik.ui.theme.ThemeMode
import org.json.JSONArray
import org.json.JSONObject

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("kameri", Context.MODE_PRIVATE)

    fun favorites(): Set<String> = sp.getStringSet("fav", emptySet())?.toSet() ?: emptySet()

    fun listen(l: android.content.SharedPreferences.OnSharedPreferenceChangeListener) = sp.registerOnSharedPreferenceChangeListener(l)
    fun unlisten(l: android.content.SharedPreferences.OnSharedPreferenceChangeListener) = sp.unregisterOnSharedPreferenceChangeListener(l)

    fun saveFavorites(value: Set<String>) {
        sp.edit().putStringSet("fav", value).apply()
    }

    fun theme(): ThemeMode =
        runCatching { ThemeMode.valueOf(sp.getString("theme", null) ?: ThemeMode.NIGHT.name) }
            .getOrDefault(ThemeMode.NIGHT)

    fun saveTheme(value: ThemeMode) {
        sp.edit().putString("theme", value.name).apply()
    }

    // Çalma listeleri

    fun playlists(): List<Playlist> = PlaylistJson.decode(sp.getString("playlists", null))

    fun savePlaylists(value: List<Playlist>) {
        sp.edit().putString("playlists", PlaylistJson.encode(value)).apply()
    }

    // Dinlenme sayıları (En çok dinlenenler listesi için)

    fun playCounts(): Map<String, Int> = runCatching {
        val o = JSONObject(sp.getString("plays", null) ?: "{}")
        o.keys().asSequence().associateWith { o.getInt(it) }
    }.getOrDefault(emptyMap())

    fun savePlayCounts(value: Map<String, Int>) {
        val o = JSONObject()
        value.forEach { (k, v) -> o.put(k, v) }
        sp.edit().putString("plays", o.toString()).apply()
    }

    // Tarama ayarları

    var autoScan: Boolean
        get() = sp.getBoolean("autoScan", true)
        set(value) = sp.edit().putBoolean("autoScan", value).apply()

    var hideShortAudio: Boolean
        get() = sp.getBoolean("hideShort", false)
        set(value) = sp.edit().putBoolean("hideShort", value).apply()

    // Yazı boyutu (1.0 normal, 1.15 büyük, 1.3 çok büyük)
    var textScale: Float
        get() = sp.getFloat("textScale", 1f)
        set(value) = sp.edit().putFloat("textScale", value).apply()

    var geminiKey: String
        get() = sp.getString("gemKey", "") ?: ""
        set(value) = sp.edit().putString("gemKey", value).apply()

    // Kaldığın yerden devam

    data class Session(val keys: List<String>, val index: Int, val positionMs: Long)

    fun session(): Session? = runCatching {
        val o = JSONObject(sp.getString("session", null) ?: return null)
        val arr = o.getJSONArray("keys")
        Session(
            keys = (0 until arr.length()).map { arr.getString(it) },
            index = o.getInt("index"),
            positionMs = o.getLong("pos"),
        )
    }.getOrNull()

    fun saveSession(value: Session) {
        val o = JSONObject()
            .put("keys", JSONArray(value.keys))
            .put("index", value.index)
            .put("pos", value.positionMs)
        sp.edit().putString("session", o.toString()).apply()
    }
}
