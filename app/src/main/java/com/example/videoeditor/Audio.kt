package com.example.videoeditor

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs

/** عزل الضوضاء: فلتر ترددات الصوت البشري (100Hz–7.5kHz) + بوابة ضوضاء. */
@UnstableApi
class VoiceCleanProcessor : BaseAudioProcessor() {
    private var px = FloatArray(0); private var py = FloatArray(0)
    private var ly = FloatArray(0); private var env = FloatArray(0); private var gain = FloatArray(0)
    override fun onConfigure(f: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (f.encoding != C.ENCODING_PCM_16BIT) throw AudioProcessor.UnhandledAudioFormatException(f)
        return f
    }
    override fun onFlush() {
        val ch = inputAudioFormat.channelCount
        px = FloatArray(ch); py = FloatArray(ch); ly = FloatArray(ch); env = FloatArray(ch); gain = FloatArray(ch) { 1f }
    }
    override fun queueInput(input: ByteBuffer) {
        val out = replaceOutputBuffer(input.remaining())
        val ch = inputAudioFormat.channelCount
        val dt = 1f / inputAudioFormat.sampleRate
        val rcH = 1f / (2f * PI.toFloat() * 100f); val aH = rcH / (rcH + dt)
        val rcL = 1f / (2f * PI.toFloat() * 7500f); val aL = dt / (rcL + dt)
        var c = 0
        while (input.hasRemaining()) {
            val x = input.short / 32768f
            val h = aH * (py[c] + x - px[c]); px[c] = x; py[c] = h
            ly[c] += aL * (h - ly[c])
            val y = ly[c]
            env[c] = maxOf(abs(y), env[c] * 0.9995f)
            val target = if (env[c] < 0.015f) 0.12f else 1f
            gain[c] += (target - gain[c]) * 0.002f
            out.putShort((y * gain[c] * 32767f).coerceIn(-32768f, 32767f).toInt().toShort())
            c = (c + 1) % ch
        }
        out.flip()
    }
}

/** ريفيرب (Schroeder): كنيسة / مسجد / إنشاد. */
@UnstableApi
class ReverbProcessor(private val fb: Float, private val mix: Float) : BaseAudioProcessor() {
    private val cb = intArrayOf(1557, 1617, 1491, 1422, 1277, 1356)
    private val ab = intArrayOf(225, 556)
    private var comb = arrayOf<Array<FloatArray>>(); private var ci = arrayOf<IntArray>()
    private var ap = arrayOf<Array<FloatArray>>(); private var ai = arrayOf<IntArray>()
    override fun onConfigure(f: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (f.encoding != C.ENCODING_PCM_16BIT) throw AudioProcessor.UnhandledAudioFormatException(f)
        return f
    }
    override fun onFlush() {
        val ch = inputAudioFormat.channelCount; val k = inputAudioFormat.sampleRate / 44100f * 1.5f
        comb = Array(ch) { Array(cb.size) { j -> FloatArray((cb[j] * k).toInt()) } }
        ci = Array(ch) { IntArray(cb.size) }
        ap = Array(ch) { Array(ab.size) { j -> FloatArray((ab[j] * k).toInt()) } }
        ai = Array(ch) { IntArray(ab.size) }
    }
    override fun queueInput(input: ByteBuffer) {
        val out = replaceOutputBuffer(input.remaining())
        val ch = inputAudioFormat.channelCount
        var c = 0
        while (input.hasRemaining()) {
            val x = input.short / 32768f
            var w = 0f
            for (j in cb.indices) {
                val b = comb[c][j]; val p = ci[c][j]; val y = b[p]
                b[p] = x + y * fb; ci[c][j] = (p + 1) % b.size; w += y
            }
            w /= cb.size
            for (j in ab.indices) {
                val b = ap[c][j]; val p = ai[c][j]; val d = b[p]
                b[p] = w + 0.5f * d; ai[c][j] = (p + 1) % b.size; w = -0.5f * w + d
            }
            val o = x * (1f - mix * 0.5f) + w * mix * 2f
            out.putShort((o * 32767f).coerceIn(-32768f, 32767f).toInt().toShort())
            c = (c + 1) % ch
        }
        out.flip()
    }
}
