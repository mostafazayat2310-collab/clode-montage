package com.example.videoeditor

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.nio.ByteOrder
import kotlin.math.sqrt

/** يرجّع مقاطع الكلام (بالميلي ثانية). الصمت اللي أطول من minSilenceMs بيتقص. */
fun detectSpeech(context: Context, uri: Uri, thresholdRms: Float = 0.012f, minSilenceMs: Long = 450, padMs: Long = 120): List<Pair<Long, Long>>? {
    val ex = MediaExtractor()
    try {
        ex.setDataSource(context, uri, null)
        val ti = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)!!.startsWith("audio/") } ?: return null
        ex.selectTrack(ti)
        val fmt = ex.getTrackFormat(ti)
        val sr = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE); val ch = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        val codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!)
        codec.configure(fmt, null, null, 0); codec.start()
        val info = MediaCodec.BufferInfo()
        val loud = ArrayList<Pair<Long, Long>>()
        var inDone = false; var outDone = false
        while (!outDone) {
            if (!inDone) {
                val i = codec.dequeueInputBuffer(10000)
                if (i >= 0) {
                    val n = ex.readSampleData(codec.getInputBuffer(i)!!, 0)
                    if (n < 0) { codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true }
                    else { codec.queueInputBuffer(i, 0, n, ex.sampleTime, 0); ex.advance() }
                }
            }
            val o = codec.dequeueOutputBuffer(info, 10000)
            if (o >= 0) {
                val sb = codec.getOutputBuffer(o)!!.order(ByteOrder.nativeOrder()).asShortBuffer()
                val n = sb.remaining()
                if (n > 0) {
                    var s = 0.0
                    for (k in 0 until n) { val v = sb.get() / 32768.0; s += v * v }
                    val start = info.presentationTimeUs / 1000
                    val end = start + n * 1000L / (sr * ch)
                    if (sqrt(s / n) > thresholdRms) loud += start to end
                }
                codec.releaseOutputBuffer(o, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outDone = true
            }
        }
        codec.stop(); codec.release()
        if (loud.isEmpty()) return null
        val merged = ArrayList<Pair<Long, Long>>()
        var cur = loud[0]
        for (p in loud.drop(1)) {
            if (p.first - cur.second < minSilenceMs) cur = cur.first to p.second
            else { merged += cur; cur = p }
        }
        merged += cur
        return merged.map { maxOf(0, it.first - padMs) to it.second + padMs }
    } catch (e: Exception) { return null } finally { ex.release() }
}

/** يحوّل وقت من الفيديو الأصلي لوقته بعد قص الصمت. */
fun mapMs(ms: Long, segs: List<Pair<Long, Long>>?): Long {
    if (segs == null) return ms
    var acc = 0L
    for ((s, e) in segs) {
        if (ms < s) return acc
        if (ms <= e) return acc + (ms - s)
        acc += e - s
    }
    return acc
}
