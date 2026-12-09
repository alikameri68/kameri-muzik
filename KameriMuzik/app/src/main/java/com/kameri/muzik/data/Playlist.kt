package com.kameri.muzik.data

import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject

/**
 * Kullanıcının oluşturduğu çalma listesi. Parçalar [Track.key] ile tutulur; böylece
 * dosya bir süre kaybolsa (SD kart çıkarıldı vb.) liste bozulmaz, geri gelince yine görünür.
 */
@Immutable
data class Playlist(
    val id: Long,
    val name: String,
    val keys: List<String>,
    val createdAt: Long,
    val updatedAt: Long,
)

internal object PlaylistJson {

    fun encode(lists: List<Playlist>): String {
        val arr = JSONArray()
        lists.forEach { p ->
            arr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("name", p.name)
                    .put("keys", JSONArray(p.keys))
                    .put("created", p.createdAt)
                    .put("updated", p.updatedAt)
            )
        }
        return arr.toString()
    }

    fun decode(raw: String?): List<Playlist> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val keysArr = o.optJSONArray("keys") ?: JSONArray()
                Playlist(
                    id = o.getLong("id"),
                    name = o.optString("name", "Liste"),
                    keys = (0 until keysArr.length()).map { keysArr.getString(it) },
                    createdAt = o.optLong("created"),
                    updatedAt = o.optLong("updated"),
                )
            }
        }.getOrDefault(emptyList())
    }
}
