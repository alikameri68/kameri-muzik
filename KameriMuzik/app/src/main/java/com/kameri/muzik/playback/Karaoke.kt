package com.kameri.muzik.playback

import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp

/** Karaoke açık mı? Oynatıcı ile arayüz aynı nesneyi görür. */
object Karaoke {
    @OptIn(UnstableApi::class)
    val processor = KaraokeProcessor()

    var on by mutableStateOf(false)
        private set

    @OptIn(UnstableApi::class)
    fun change(value: Boolean) {
        on = value
        processor.enabled = value
    }
}

/**
 * Vokal kısma: çoğu stüdyo kaydında şarkıcının sesi sol ve sağ kanalda eşittir (ortada).
 * Sol − sağ farkı bu ortak sesi siler; bas ve davul ise ortadan alçak geçirgen
 * süzgeçle geri eklenir. Tek kanallı (mono) kayıtlarda etkisizdir.
 * Açma kapama 60 ms'de yumuşakça geçer, tık sesi olmaz.
 */
@UnstableApi
class KaraokeProcessor : BaseAudioProcessor() {

    @Volatile var enabled = false

    private var mix = 0f          // 0 = özgün, 1 = karaoke
    private var step = 0f
    private var lowL = 0f         // bas süzgeci durumu (orta sinyal)
    private var lowS = 0f         // yan sinyalden bası ayıklamak için
    private var alpha = 0.02f

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) throw UnhandledAudioFormatException(inputAudioFormat)
        if (inputAudioFormat.channelCount != 2) return AudioFormat.NOT_SET   // mono: dokunma
        val fc = 160.0
        alpha = (1 - exp(-2 * PI * fc / inputAudioFormat.sampleRate)).toFloat()
        step = 1f / (inputAudioFormat.sampleRate * 0.06f)
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val out = replaceOutputBuffer(size)
        val inp = inputBuffer.order(ByteOrder.nativeOrder())
        val target = if (enabled) 1f else 0f
        if (target == 0f && mix == 0f) {
            out.put(inp)
            out.flip()
            return
        }
        while (inp.remaining() >= 4) {
            val l = inp.short.toFloat()
            val r = inp.short.toFloat()
            if (mix < target) mix = (mix + step).coerceAtMost(target) else if (mix > target) mix = (mix - step).coerceAtLeast(target)
            val mid = (l + r) * 0.5f
            lowL += alpha * (mid - lowL)
            val side = (l - r) * 0.5f
            lowS += alpha * (side - lowS)
            val sideHigh = (side - lowS) * 1.25f
            val kl = sideHigh + lowL
            val kr = -sideHigh + lowL
            val ol = l + (kl - l) * mix
            val orr = r + (kr - r) * mix
            out.putShort(ol.coerceIn(-32768f, 32767f).toInt().toShort())
            out.putShort(orr.coerceIn(-32768f, 32767f).toInt().toShort())
        }
        out.flip()
    }

    override fun onFlush() { lowL = 0f; lowS = 0f; mix = if (enabled) 1f else 0f }
    override fun onReset() { lowL = 0f; lowS = 0f; mix = 0f }
}
