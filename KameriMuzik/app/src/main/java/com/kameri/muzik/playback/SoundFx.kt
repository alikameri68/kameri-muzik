package com.kameri.muzik.playback

import android.content.Context
import android.content.SharedPreferences
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Telefonun kendi ses efektleri: ekolayzır, bas güçlendirme, ses yükseltme.
 * Oynatıcının ses oturumuna bağlanır; ses telefonun ses motorunda işlenir,
 * yeniden örnekleme ya da ek kod çözme yapılmaz.
 */
object SoundFx {

    /** Hazır ayarlar, 5 bant için dB (60 Hz, 230 Hz, 910 Hz, 3.6 kHz, 14 kHz). */
    val presets: List<Pair<String, IntArray>> = listOf(
        "Düz" to intArrayOf(0, 0, 0, 0, 0),
        "Bas" to intArrayOf(6, 4, 0, 0, 1),
        "Vokal" to intArrayOf(-2, 0, 3, 3, 1),
        "Tiz" to intArrayOf(0, 0, 0, 3, 6),
        "Akustik" to intArrayOf(3, 1, 0, 2, 3),
        "Gece" to intArrayOf(-3, -1, 1, 2, -2),
        "Konuşma" to intArrayOf(-4, -1, 3, 4, 0),
    )

    private var prefs: SharedPreferences? = null
    private var eq: Equalizer? = null
    private var bass: BassBoost? = null
    private var loud: LoudnessEnhancer? = null

    var enabled by mutableStateOf(false)
        private set
    var preset by mutableStateOf("Düz")
        private set
    /** Her bandın seviyesi, milibel (100 mB = 1 dB). */
    var levels by mutableStateOf(IntArray(0))
        private set
    var bandHz by mutableStateOf(IntArray(0))
        private set
    var minMb = -1500
        private set
    var maxMb = 1500
        private set
    /** Bas güçlendirme 0–1000. */
    var bassStrength by mutableIntStateOf(0)
        private set
    /** Ses yükseltme, milibel 0–900. */
    var boostMb by mutableIntStateOf(0)
        private set
    var available by mutableStateOf(false)
        private set

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.getSharedPreferences("kameri_fx", Context.MODE_PRIVATE)
        prefs = p
        enabled = p.getBoolean("on", false)
        preset = p.getString("preset", "Düz") ?: "Düz"
        bassStrength = p.getInt("bass", 0)
        boostMb = p.getInt("boost", 0)
    }

    /** Oynatıcının ses oturumuna bağlan. Oturum değişince yeniden çağrılır. */
    fun attach(sessionId: Int) {
        releaseEffects()
        if (sessionId <= 0) return
        try {
            val e = Equalizer(0, sessionId)
            eq = e
            val n = e.numberOfBands.toInt()
            val range = e.bandLevelRange
            minMb = range[0].toInt(); maxMb = range[1].toInt()
            bandHz = IntArray(n) { e.getCenterFreq(it.toShort()) / 1000 }
            val saved = prefs?.getString("levels", null)?.split(',')?.mapNotNull { it.toIntOrNull() }
            levels = if (saved != null && saved.size == n) saved.toIntArray() else presetLevels(preset, n)
            available = true
        } catch (_: Throwable) {
            eq = null; available = false
        }
        try { bass = BassBoost(0, sessionId) } catch (_: Throwable) { bass = null }
        try { loud = LoudnessEnhancer(sessionId) } catch (_: Throwable) { loud = null }
        apply()
    }

    private fun presetLevels(name: String, n: Int): IntArray {
        val db = presets.firstOrNull { it.first == name }?.second ?: presets[0].second
        // Telefonun bant sayısı 5 değilse hazır ayar en yakın banda yayılır.
        return IntArray(n) { i ->
            val pos = if (n == 1) 0f else i * (db.size - 1f) / (n - 1f)
            val lo = pos.toInt().coerceIn(0, db.size - 1); val hi = (lo + 1).coerceAtMost(db.size - 1)
            val f = pos - lo
            ((db[lo] * (1 - f) + db[hi] * f) * 100).toInt().coerceIn(minMb, maxMb)
        }
    }

    private fun apply() {
        try {
            eq?.let { e ->
                levels.forEachIndexed { i, mb -> e.setBandLevel(i.toShort(), mb.coerceIn(minMb, maxMb).toShort()) }
                e.enabled = enabled
            }
        } catch (_: Throwable) { }
        try {
            bass?.let { b ->
                if (b.strengthSupported) b.setStrength(bassStrength.coerceIn(0, 1000).toShort())
                b.enabled = enabled && bassStrength > 0
            }
        } catch (_: Throwable) { }
        try {
            loud?.let { l ->
                l.setTargetGain(boostMb.coerceIn(0, 900))
                l.enabled = enabled && boostMb > 0
            }
        } catch (_: Throwable) { }
    }

    private fun save() {
        prefs?.edit()
            ?.putBoolean("on", enabled)
            ?.putString("preset", preset)
            ?.putString("levels", levels.joinToString(","))
            ?.putInt("bass", bassStrength)
            ?.putInt("boost", boostMb)
            ?.apply()
    }

    fun changeEnabled(value: Boolean) { enabled = value; apply(); save() }

    fun choosePreset(name: String) {
        preset = name
        levels = presetLevels(name, levels.size)
        if (!enabled) enabled = true
        apply(); save()
    }

    fun changeBand(index: Int, mb: Int) {
        if (index !in levels.indices) return
        levels = levels.copyOf().also { it[index] = mb.coerceIn(minMb, maxMb) }
        preset = "Özel"
        if (!enabled) enabled = true
        apply(); save()
    }

    fun changeBass(value: Int) { bassStrength = value; if (!enabled) enabled = true; apply(); save() }

    fun changeBoost(value: Int) { boostMb = value; if (!enabled) enabled = true; apply(); save() }

    private fun releaseEffects() {
        runCatching { eq?.release() }; runCatching { bass?.release() }; runCatching { loud?.release() }
        eq = null; bass = null; loud = null
    }

    fun release() { releaseEffects(); available = false }
}
