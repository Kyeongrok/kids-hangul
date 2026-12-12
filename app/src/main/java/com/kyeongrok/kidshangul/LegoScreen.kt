package com.kyeongrok.kidshangul

import android.content.ActivityNotFoundException
import android.graphics.Bitmap
import android.net.Uri
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

/** 부품 하나를 알아보기, 펼쳐 놓은 여러 개를 세기. */
private enum class LegoMode(val label: String, val guide: String) {
    One("하나 알아보기", "레고 부품 하나를 가까이 찍으면 어떤 부품인지 알려 줘요."),
    Many("여러 개 세기", "하얀 종이 위에 부품을 서로 떨어뜨려 펼쳐 놓고 위에서 찍으면 어떤 부품이 몇 개인지 세어 줘요."),
}

private sealed interface LegoResult {
    /** done/total은 여러 개를 셀 때 몇 개째 알아보는지다. */
    data class Loading(val done: Int = 0, val total: Int = 0) : LegoResult
    data class Parts(val parts: List<LegoPart>) : LegoResult
    data class Tally(val tally: LegoTally) : LegoResult
    data class Failed(val message: String) : LegoResult
}

/** 레고를 찍으면 어떤 부품인지, 펼쳐 놓았으면 어떤 부품이 몇 개인지 알려 준다. */
@Composable
fun LegoScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // 카메라 앱이 떠 있는 동안 우리 앱이 내려가도 찍은 사진을 찾을 수 있게 저장해 둔다.
    var pendingUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var photoUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var result by remember { mutableStateOf<LegoResult?>(null) }
    var mode by rememberSaveable { mutableStateOf(LegoMode.One) }
    val busy = result is LegoResult.Loading

    val speech = remember { arrayOfNulls<TextToSpeech>(1) }
    DisposableEffect(Unit) {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) engine?.language = Locale.KOREAN
        }
        speech[0] = engine
        onDispose {
            engine.shutdown()
            speech[0] = null
        }
    }
    fun say(text: String) {
        speech[0]?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "lego")
    }

    fun recognize(uri: Uri) {
        photoUri = uri
        result = LegoResult.Loading()
        val currentMode = mode
        scope.launch {
            result = try {
                when (currentMode) {
                    LegoMode.One -> {
                        val parts = LegoRecognizer.findParts(context, uri)
                        say(if (parts.isEmpty()) "잘 모르겠어요. 부품 하나만 가까이 찍어 볼까요?" else "찾았어요! ${parts.first().id}번 부품이에요.")
                        LegoResult.Parts(parts)
                    }
                    LegoMode.Many -> {
                        val tally = LegoRecognizer.countParts(context, uri) { done, total -> result = LegoResult.Loading(done, total) }
                        say(spokenTally(tally))
                        LegoResult.Tally(tally)
                    }
                }
            } catch (e: IllegalStateException) {
                LegoResult.Failed(e.message ?: "알아보지 못했어요.")
            } catch (e: Exception) {
                LegoResult.Failed("알아보지 못했어요. 인터넷 연결을 확인해 주세요.")
            }
        }
    }

    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        val uri = pendingUri
        pendingUri = null
        if (saved && uri != null) recognize(uri)
    }
    val pickPicture = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) recognize(uri)
    }
    fun openCamera() {
        val file = File(context.cacheDir, "lego").apply { mkdirs() }.resolve("photo-${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        pendingUri = uri
        try {
            takePicture.launch(uri)
        } catch (e: ActivityNotFoundException) {
            pendingUri = null
            result = LegoResult.Failed("사진을 찍을 카메라 앱이 없어요.")
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(top = 4.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "뒤로")
            }
            Text("레고 찾기", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            LegoMode.entries.forEach { entry ->
                FilterChip(
                    selected = mode == entry,
                    onClick = {
                        if (mode != entry && !busy) {
                            mode = entry
                            result = null
                        }
                    },
                    label = { Text(entry.label) },
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(mode.guide, style = MaterialTheme.typography.bodyLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = ::openCamera, enabled = !busy) { Text("📷 사진 찍기") }
                OutlinedButton(
                    onClick = { pickPicture.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    enabled = !busy,
                ) { Text("앨범에서 고르기") }
            }
            photoUri?.let { PhotoPreview(it, (result as? LegoResult.Tally)?.tally?.boxes.orEmpty()) }
            when (val current = result) {
                null -> Unit
                is LegoResult.Loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(28.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(
                        if (current.total > 0) "${current.total}개 가운데 ${current.done}개 살펴봤어요…" else "살펴보는 중이에요…",
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                is LegoResult.Tally -> TallyResult(current.tally, onSpeak = { say(spokenTally(current.tally)) })
                is LegoResult.Failed -> Text(current.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.titleMedium)
                is LegoResult.Parts -> PartsResult(current.parts)
            }
        }
    }
}

private fun spokenTally(tally: LegoTally): String {
    if (tally.rows.isEmpty()) return "부품을 찾지 못했어요. 하얀 종이 위에 떨어뜨려 놓고 다시 찍어 볼까요?"
    val kinds = tally.rows.count { it.part != null }
    return "모두 ${tally.total}개를 찾았어요." + if (kinds > 0) " 부품은 ${kinds}가지예요." else ""
}

/** 찍은 사진. 여러 개를 셌으면 찾은 부품마다 네모와 번호를 그린다. */
@Composable
private fun PhotoPreview(uri: Uri, boxes: List<FloatArray>) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(null, uri) {
        value = runCatching { LegoRecognizer.loadBitmap(context, uri) }.getOrNull()
    }
    val image = bitmap ?: return
    val textMeasurer = rememberTextMeasurer()
    Box(
        Modifier.fillMaxWidth().heightIn(max = 320.dp)
            .aspectRatio(image.width.toFloat() / image.height, matchHeightConstraintsFirst = image.height > image.width)
            .clip(RoundedCornerShape(12.dp))
    ) {
        Image(image.asImageBitmap(), contentDescription = "찍은 사진", Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
        Canvas(Modifier.fillMaxSize()) {
            boxes.forEachIndexed { index, box ->
                val topLeft = Offset(box[0] * size.width, box[1] * size.height)
                val boxSize = Size((box[2] - box[0]) * size.width, (box[3] - box[1]) * size.height)
                drawRect(Color.Black.copy(alpha = 0.5f), topLeft, boxSize, style = Stroke(5f))
                drawRect(Color(0xFFFFD600), topLeft, boxSize, style = Stroke(3f))
                drawText(
                    textMeasurer, "${index + 1}", topLeft + Offset(4f, 2f),
                    style = TextStyle(color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, background = Color.Black.copy(alpha = 0.6f)),
                )
            }
        }
    }
}

@Composable
private fun PartsResult(parts: List<LegoPart>) {
    if (parts.isEmpty()) {
        Text("잘 모르겠어요. 부품 하나만 밝은 곳에서 가까이 찍어 볼까요?", style = MaterialTheme.typography.titleMedium)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        parts.forEachIndexed { index, part ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    val picture by produceState<Bitmap?>(null, part.imageUrl) {
                        value = if (part.imageUrl.isBlank()) null else LegoRecognizer.loadPicture(part.imageUrl)
                    }
                    Box(Modifier.size(72.dp).background(Color.White, RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
                        picture?.let { Image(it.asImageBitmap(), contentDescription = part.name, Modifier.size(64.dp)) }
                    }
                    Column(Modifier.padding(start = 12.dp).weight(1f)) {
                        Text(
                            if (index == 0) "이것 같아요!" else "이것일 수도 있어요",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(part.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("부품 번호 ${part.id} · ${(part.score * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun TallyResult(tally: LegoTally, onSpeak: () -> Unit) {
    if (tally.rows.isEmpty()) {
        Text("부품을 찾지 못했어요. 하얀 종이 위에 부품을 서로 떨어뜨려 놓고 위에서 찍어 볼까요?", style = MaterialTheme.typography.titleMedium)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("모두 ${tally.total}개", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = onSpeak) { Text("🔊 듣기") }
        }
        tally.rows.forEach { row ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    val url = row.part?.imageUrl.orEmpty()
                    val picture by produceState<Bitmap?>(null, url) {
                        value = if (url.isBlank()) null else LegoRecognizer.loadPicture(url)
                    }
                    Box(Modifier.size(64.dp).background(Color.White, RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
                        picture?.let { Image(it.asImageBitmap(), contentDescription = row.part?.name, Modifier.size(56.dp)) }
                            ?: Text("?", style = MaterialTheme.typography.headlineMedium)
                    }
                    Column(Modifier.padding(start = 12.dp).weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(16.dp).clip(CircleShape).background(Color(LegoColors.swatch(row.color)))
                                    .border(1.dp, Color.Black.copy(alpha = 0.25f), CircleShape)
                            )
                            Text(row.color, Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelLarge)
                        }
                        Text(row.part?.name ?: "잘 모르는 부품", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        row.part?.let { Text("부품 번호 ${it.id}", style = MaterialTheme.typography.bodyMedium) }
                    }
                    Text("${row.count}개", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
