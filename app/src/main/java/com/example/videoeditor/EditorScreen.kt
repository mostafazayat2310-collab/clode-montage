package com.example.videoeditor

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay

@Composable
private fun Chips(items: List<String>, sel: Int, on: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEachIndexed { i, s -> FilterChip(selected = sel == i, onClick = { on(i) }, label = { Text(s) }) }
    }
}
@Composable
private fun SwitchRow(label: String, v: Boolean, on: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label); Switch(checked = v, onCheckedChange = on)
    }
}

@UnstableApi
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen() {
    val context = LocalContext.current
    var video by remember { mutableStateOf<Uri?>(null) }
    var o by remember { mutableStateOf(Options()) }
    var imgS by remember { mutableStateOf("0") }; var imgE by remember { mutableStateOf("5") }
    var status by remember { mutableStateOf("") }
    var progress by remember { mutableFloatStateOf(0f) }
    var exporting by remember { mutableStateOf(false) }
    var tr by remember { mutableStateOf<Transformer?>(null) }

    val player = remember { ExoPlayer.Builder(context).build() }
    DisposableEffect(Unit) { onDispose { player.release(); tr?.cancel() } }
    LaunchedEffect(video) { video?.let { player.setMediaItem(MediaItem.fromUri(it)); player.prepare() } }
    LaunchedEffect(exporting) {
        while (exporting) {
            val h = ProgressHolder()
            if (tr?.getProgress(h) == Transformer.PROGRESS_STATE_AVAILABLE) progress = h.progress / 100f
            delay(300)
        }
    }
    val pickVideo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { if (it != null) { video = it; status = "" } }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { if (it != null) o = o.copy(image = it) }
    val pickSrt = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) o = o.copy(srt = it) }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Scaffold(topBar = { TopAppBar(title = { Text("محرر الفيديو") }) }) { pad ->
            Column(Modifier.padding(pad).padding(16.dp).fillMaxSize().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Button({ pickVideo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }) { Text("اختيار فيديو") }
                if (video != null) {
                    AndroidView(factory = { PlayerView(it).apply { this.player = player } }, modifier = Modifier.fillMaxWidth().height(260.dp))

                    Text("نسبة العرض")
                    Chips(Ratio.values().map { it.label }, o.ratio.ordinal) { o = o.copy(ratio = Ratio.values()[it]) }

                    Text("الصوت")
                    SwitchRow("عزل الضوضاء", o.clean) { o = o.copy(clean = it) }
                    SwitchRow("قص الصمت", o.cutSilence) { o = o.copy(cutSilence = it) }
                    Text("ريفيرب")
                    Chips(Reverb.values().map { it.label }, o.reverb.ordinal) { o = o.copy(reverb = Reverb.values()[it]) }

                    Text("كابشن (ملف SRT)")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton({ pickSrt.launch(arrayOf("*/*")) }) { Text("اختيار SRT") }
                        if (o.srt != null) { Text("✔ تم"); TextButton({ o = o.copy(srt = null) }) { Text("إزالة") } }
                    }

                    Text("هوك (أول 3 ثواني)")
                    Chips(listOf("بدون") + HOOKS.map { it.name }, o.hook + 1) { o = o.copy(hook = it - 1) }
                    if (o.hook >= 0 && !HOOKS[o.hook].countdown)
                        OutlinedTextField(o.hookText, { o = o.copy(hookText = it) }, label = { Text("نص الهوك") }, modifier = Modifier.fillMaxWidth())

                    Text("صورة شرح توضيحي")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton({ pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text("اختيار صورة") }
                        if (o.image != null) { Text("✔ تم"); TextButton({ o = o.copy(image = null) }) { Text("إزالة") } }
                    }
                    if (o.image != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(imgS, { imgS = it }, label = { Text("من (ث)") }, modifier = Modifier.weight(1f))
                            OutlinedTextField(imgE, { imgE = it }, label = { Text("إلى (ث)") }, modifier = Modifier.weight(1f))
                        }
                        Text("المكان")
                        Chips(listOf("أعلى", "منتصف", "أسفل"), when { o.imgY > 0.2f -> 0; o.imgY < -0.2f -> 2; else -> 1 }) {
                            o = o.copy(imgY = listOf(0.5f, 0f, -0.5f)[it])
                        }
                        Text("الحجم")
                        Slider(o.imgScale, { o = o.copy(imgScale = it) }, valueRange = 0.2f..1f)
                    }

                    Button(enabled = !exporting, onClick = {
                        exporting = true; progress = 0f; status = "جاري التجهيز والتصدير..."; player.pause()
                        val opts = o.copy(
                            imgStart = ((imgS.toFloatOrNull() ?: 0f) * 1000).toLong(),
                            imgEnd = ((imgE.toFloatOrNull() ?: 5f) * 1000).toLong()
                        )
                        startExport(context, video!!, opts,
                            onStarted = { tr = it },
                            onDone = { exporting = false; status = if (it != null) "تم الحفظ في Movies/VideoEditor" else "تعذر الحفظ" },
                            onError = { exporting = false; status = "خطأ: $it" })
                    }) { Text("تصدير") }
                    if (exporting) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    if (status.isNotEmpty()) Text(status)
                }
            }
        }
    }
}
