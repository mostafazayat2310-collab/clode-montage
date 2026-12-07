package com.example.videoeditor

import android.graphics.Bitmap
import android.graphics.Color
import android.text.SpannableString
import android.text.Spanned
import android.text.style.AbsoluteSizeSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.graphics.Typeface
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlaySettings
import androidx.media3.effect.TextOverlay

data class Sub(val s: Long, val e: Long, val text: String)

fun parseSrt(t: String): List<Sub> = t.replace("\r", "").trim().split("\n\n").mapNotNull { b ->
    val l = b.lines().filter { it.isNotBlank() }
    val i = l.indexOfFirst { "-->" in it }
    if (i < 0) null else {
        val (a, c) = l[i].split("-->").map { it.trim() }
        Sub(srtMs(a), srtMs(c), l.drop(i + 1).joinToString("\n"))
    }
}
private fun srtMs(s: String): Long {
    val p = s.replace(',', '.').split(':')
    return ((p[0].toLong() * 3600 + p[1].toLong() * 60 + p[2].toDouble()) * 1000).toLong()
}

private fun styled(text: String, size: Int, color: Int): SpannableString = SpannableString(text).apply {
    setSpan(AbsoluteSizeSpan(size), 0, length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
    setSpan(ForegroundColorSpan(color), 0, length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
    setSpan(StyleSpan(Typeface.BOLD), 0, length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
}

/** الكابشن (من ملف SRT) – الأوقات متحولة لو الصمت اتقص. */
@UnstableApi
class CaptionOverlay(private val subs: List<Sub>) : TextOverlay() {
    override fun getText(t: Long): SpannableString {
        val ms = t / 1000
        return styled(subs.firstOrNull { ms >= it.s && ms < it.e }?.text ?: " ", 56, Color.WHITE)
    }
    override fun getOverlaySettings(t: Long): OverlaySettings =
        OverlaySettings.Builder().setBackgroundFrameAnchor(0f, -0.7f).build()
}

/** الـ6 هوكات: أول 3 ثواني من الفيديو. */
data class Hook(val name: String, val y: Float, val size: Int, val color: Int, val countdown: Boolean = false, val prefix: String = "")
val HOOKS = listOf(
    Hook("نص كبير", 0f, 110, Color.WHITE),
    Hook("سؤال", 0.5f, 90, Color.YELLOW, prefix = "❓ "),
    Hook("تحذير", 0f, 100, Color.RED, prefix = "⚠ "),
    Hook("عد تنازلي", 0f, 220, Color.WHITE, countdown = true),
    Hook("عنوان سفلي", -0.6f, 70, Color.WHITE),
    Hook("رقم", 0f, 170, Color.GREEN)
)

@UnstableApi
class HookOverlay(private val h: Hook, private val text: String, private val startMs: Long) : TextOverlay() {
    override fun getText(t: Long): SpannableString {
        val ms = t / 1000 - startMs
        val s = when {
            ms < 0 || ms >= 3000 -> " "
            h.countdown -> (3 - ms / 1000).toString()
            else -> h.prefix + text
        }
        return styled(s, h.size, h.color)
    }
    override fun getOverlaySettings(t: Long): OverlaySettings =
        OverlaySettings.Builder().setBackgroundFrameAnchor(0f, h.y).build()
}

/** صورة شرح توضيحي بمكان/حجم/توقيت تختاره. */
@UnstableApi
class TimedImage(private val bmp: Bitmap, private val s: Long, private val e: Long,
                 private val y: Float, private val scale: Float) : BitmapOverlay() {
    override fun getBitmap(t: Long): Bitmap = bmp
    override fun getOverlaySettings(t: Long): OverlaySettings = OverlaySettings.Builder()
        .setBackgroundFrameAnchor(0f, y).setScale(scale, scale)
        .setAlphaScale(if (t / 1000 in s..e) 1f else 0f).build()
}
