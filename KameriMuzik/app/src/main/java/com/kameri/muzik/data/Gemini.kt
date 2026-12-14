package com.kameri.muzik.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Yapay zekâ (Google Gemini), kullanıcının kendi ücretsiz anahtarıyla.
 * Yalnız şarkı adları, sanatçılar ve dinlenme bilgileri gönderilir; ses gönderilmez.
 */
object Gemini {
    private const val MODEL = "gemini-2.5-flash"

    private fun call(key: String, prompt: String, schema: JSONObject): String {
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
            .put("generationConfig", JSONObject().put("temperature", 0.4).put("responseMimeType", "application/json").put("responseSchema", schema))
        val c = URL("https://generativelanguage.googleapis.com/v1beta/models/$MODEL:generateContent?key=" + URLEncoder.encode(key, "UTF-8")).openConnection() as HttpURLConnection
        c.connectTimeout = 20000; c.readTimeout = 90000
        c.requestMethod = "POST"; c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json")
        try {
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) throw IllegalStateException(
                when (code) {
                    400, 403 -> if (text.contains("API key", true)) "anahtar geçersiz" else "istek reddedildi"
                    429 -> "Google sınırı doldu, biraz sonra dene"
                    else -> "HTTP $code"
                }
            )
            val parts = JSONObject(text).getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts")
            return (0 until parts.length()).joinToString("") { parts.getJSONObject(it).optString("text") }
        } finally {
            c.disconnect()
        }
    }

    /** İsteğe göre kitaplıktan liste kurar: (liste adı, parçalar). */
    suspend fun playlist(key: String, want: String, songs: List<Track>, plays: Map<String, Int>, last: Map<String, Long>): Pair<String, List<Track>> =
        withContext(Dispatchers.IO) {
            val pick = songs.sortedByDescending { plays[it.key] ?: 0 }.take(1800)
            val now = System.currentTimeMillis()
            val cat = pick.mapIndexed { i, t ->
                val days = last[t.key]?.let { ((now - it) / 86_400_000L).toString() } ?: "-1"
                listOf(i.toString(), t.title, t.artist, t.album, (t.durationMs / 60000).toString(), (plays[t.key] ?: 0).toString(), days)
                    .joinToString("|") { it.replace('|', ' ').replace('\n', ' ').take(60) }
            }.joinToString("\n")
            val prompt = "Sen bir müzik küratörüsün. Kullanıcının isteği: \"$want\".\n" +
                "Aşağıda kullanıcının telefonundaki şarkılar var, her satır: no|ad|sanatçı|albüm|dakika|dinlenme|son dinlenmeden beri gün (-1 hiç).\n" +
                "Yalnızca bu listeden isteğe en uygun 12-40 şarkıyı seç ve akışı güzel olacak sırayla diz. Aynı sanatçıyı üst üste koyma. " +
                "Bilmediğin şarkıları adına ve sanatçısına bakarak tahmin et. Listeye kısa, Türkçe, şık bir ad ver.\n\n$cat"
            val schema = JSONObject().put("type", "OBJECT")
                .put("properties", JSONObject()
                    .put("name", JSONObject().put("type", "STRING"))
                    .put("items", JSONObject().put("type", "ARRAY").put("items", JSONObject().put("type", "INTEGER"))))
                .put("required", JSONArray().put("name").put("items"))
            val o = JSONObject(call(key, prompt, schema).trim().removePrefix("```json").removePrefix("```").removeSuffix("```"))
            val arr = o.optJSONArray("items") ?: JSONArray()
            val chosen = (0 until arr.length()).mapNotNull { pick.getOrNull(arr.optInt(it, -1)) }.distinctBy { it.key }
            o.optString("name").ifBlank { want }.take(60) to chosen
        }
}
