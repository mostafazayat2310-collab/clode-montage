package com.example.videoeditor

import android.content.ContentValues
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.*
import com.google.common.collect.ImmutableList
import java.io.File

enum class Ratio(val label: String, val value: Float?) {
    ORIGINAL("الأصلي", null), VERTICAL("9:16", 9f / 16f), HORIZONTAL("16:9", 16f / 9f), SQUARE("1:1", 1f)
}
enum class Reverb(val label: String, val fb: Float, val mix: Float) {
    NONE("بدون", 0f, 0f), CHURCH("كنيسة", 0.90f, 0.40f), MOSQUE("مسجد", 0.86f, 0.32f), NASHEED("إنشاد", 0.80f, 0.28f)
}

data class Options(
    val ratio: Ratio = Ratio.ORIGINAL,
    val clean: Boolean = false,
    val reverb: Reverb = Reverb.NONE,
    val cutSilence: Boolean = false,
    val srt: Uri? = null,
    val image: Uri? = null, val imgStart: Long = 0, val imgEnd: Long = 5000, val imgY: Float = 0.5f, val imgScale: Float = 0.5f,
    val hook: Int = -1, val hookText: String = ""
)

@UnstableApi
fun startExport(
    context: Context, uri: Uri, o: Options,
    onStarted: (Transformer) -> Unit, onDone: (Uri?) -> Unit, onError: (String) -> Unit
) {
    val main = Handler(Looper.getMainLooper())
    Thread {
        try {
            val segs = if (o.cutSilence) detectSpeech(context, uri) else null
            val overlays = ArrayList<TextureOverlay>()
            if (o.hook >= 0) overlays += HookOverlay(HOOKS[o.hook], o.hookText, 0)
            o.srt?.let { u ->
                val subs = parseSrt(context.contentResolver.openInputStream(u)!!.bufferedReader().readText())
                    .map { Sub(mapMs(it.s, segs), mapMs(it.e, segs), it.text) }
                overlays += CaptionOverlay(subs)
            }
            o.image?.let { u ->
                val bmp = context.contentResolver.openInputStream(u)!!.use { BitmapFactory.decodeStream(it) }
                overlays += TimedImage(bmp, mapMs(o.imgStart, segs), mapMs(o.imgEnd, segs), o.imgY, o.imgScale)
            }
            main.post {
                try {
                    val audio = ArrayList<AudioProcessor>()
                    if (o.clean) audio += VoiceCleanProcessor()
                    if (o.reverb != Reverb.NONE) audio += ReverbProcessor(o.reverb.fb, o.reverb.mix)
                    val video = ArrayList<Effect>()
                    o.ratio.value?.let { video += Presentation.createForAspectRatio(it, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP) }
                    if (overlays.isNotEmpty()) video += OverlayEffect(ImmutableList.copyOf(overlays))

                    val items = if (segs == null) listOf(EditedMediaItem.Builder(MediaItem.fromUri(uri)).build())
                    else segs.map { (s, e) ->
                        val clip = MediaItem.ClippingConfiguration.Builder().setStartPositionMs(s).setEndPositionMs(e).build()
                        EditedMediaItem.Builder(MediaItem.Builder().setUri(uri).setClippingConfiguration(clip).build()).build()
                    }
                    val comp = Composition.Builder(EditedMediaItemSequence(items))
                        .setEffects(Effects(audio, video)).build()

                    val out = File(context.cacheDir, "export_${System.currentTimeMillis()}.mp4")
                    val t = Transformer.Builder(context)
                        .setVideoMimeType(MimeTypes.VIDEO_H264).setAudioMimeType(MimeTypes.AUDIO_AAC)
                        .addListener(object : Transformer.Listener {
                            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                                Thread { val s = saveToGallery(context, out); out.delete(); main.post { onDone(s) } }.start()
                            }
                            override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                                main.post { onError(exportException.message ?: "فشل التصدير") }
                            }
                        }).build()
                    t.start(comp, out.absolutePath)
                    onStarted(t)
                } catch (e: Exception) { onError(e.message ?: "خطأ") }
            }
        } catch (e: Exception) { main.post { onError(e.message ?: "خطأ") } }
    }.start()
}

private fun saveToGallery(context: Context, file: File): Uri? {
    val v = ContentValues().apply {
        put(MediaStore.Video.Media.DISPLAY_NAME, file.name)
        put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
        put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/VideoEditor")
    }
    val r = context.contentResolver
    val t = r.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v) ?: return null
    r.openOutputStream(t)?.use { o -> file.inputStream().use { it.copyTo(o) } }
    return t
}
