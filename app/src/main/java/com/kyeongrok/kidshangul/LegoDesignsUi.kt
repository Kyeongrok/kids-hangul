package com.kyeongrok.kidshangul

import android.annotation.SuppressLint
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 「내 도면」: 컴퓨터에서 만든 레고 도면(.mpd)을 불러와 모아 두고, 누르면 3D로 본다.
 * openId 는 3D로 펼쳐 둔 도면(없으면 목록), onOpen 으로 열고 닫는다(뒤로 가기는 목록으로).
 */
@Composable
fun LegoDesignsTab(openId: String?, onOpen: (String?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var designs by remember { mutableStateOf(LegoDesigns.load(context)) }
    var importing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<LegoDesign?>(null) }
    var receiving by remember { mutableStateOf(false) }

    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        importing = true
        error = null
        scope.launch {
            try {
                designs = withContext(Dispatchers.IO) { LegoDesigns.import(context, uri) }
                Toast.makeText(context, "「${designs.first().name}」 도면을 불러왔어요", Toast.LENGTH_SHORT).show()
            } catch (e: IllegalStateException) {
                error = e.message
            } catch (e: Exception) {
                error = "도면을 불러오지 못했어요."
            } finally {
                importing = false
            }
        }
    }

    val opened = designs.firstOrNull { it.id == openId }
    if (opened != null) {
        BackHandler { onOpen(null) }
        DesignViewer(opened)
        return
    }

    if (receiving) ReceiveDesignDialog(
        onImported = {
            designs = it
            receiving = false
        },
        onDismiss = { receiving = false },
    )

    deleting?.let { design ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("도면 지우기") },
            text = { Text("「${design.name}」 도면을 지울까요?") },
            confirmButton = {
                TextButton(onClick = {
                    designs = LegoDesigns.delete(context, design.id)
                    deleting = null
                }) { Text("지우기") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("그만두기") } },
        )
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("컴퓨터의 「레고 추천」에서 만든 도면을 3D로 돌려 보고, 한 단계씩 따라 만들어요.", style = MaterialTheme.typography.bodyLarge)
        // 컴퓨터에 있는 octet-stream·text 등 어떤 형식으로 올지 몰라 모든 파일을 보여 준다.
        Button(onClick = { receiving = true }, enabled = !importing, modifier = Modifier.fillMaxWidth()) {
            Text("💻 컴퓨터에서 받기")
        }
        OutlinedButton(onClick = { pickFile.launch(arrayOf("*/*")) }, enabled = !importing, modifier = Modifier.fillMaxWidth()) {
            Text("📂 파일에서 불러오기")
        }
        if (importing) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(24.dp))
                Text("불러오는 중이에요…", Modifier.padding(start = 12.dp))
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.titleMedium) }
        if (designs.isEmpty() && !importing) {
            Text(
                "아직 도면이 없어요.\n컴퓨터의 「레고 추천」에서 「📱 휴대폰 연결」을 켜고 「💻 컴퓨터에서 받기」를 누르세요. 「휴대폰용 도면 저장」으로 만든 .mpd 파일을 카카오톡·구글 드라이브 등으로 받아 「📂 파일에서 불러오기」로 열어도 돼요.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val dateFormat = remember { SimpleDateFormat("M월 d일", Locale.KOREAN) }
        designs.forEach { design ->
            ElevatedCard(onClick = { onOpen(design.id) }, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("🏗", style = MaterialTheme.typography.headlineMedium)
                    Column(Modifier.padding(start = 12.dp).weight(1f)) {
                        Text(design.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("부품 ${design.parts}개 · ${dateFormat.format(Date(design.createdAt))}", style = MaterialTheme.typography.bodyMedium)
                    }
                    IconButton(onClick = { deleting = design }) {
                        Icon(Icons.Filled.Delete, contentDescription = "지우기")
                    }
                }
            }
        }
    }
}

/** 도면 3D 화면. three.js 뷰어(assets/ldraw-viewer)에 Android.model() 로 도면을 넘긴다. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun DesignViewer(design: LegoDesign) {
    val context = LocalContext.current
    val text by produceState<String?>(null, design.id) {
        value = withContext(Dispatchers.IO) { LegoDesigns.read(context, design) } ?: ""
    }
    val model = text
    if (model == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    if (model.isEmpty()) {
        Text("도면 파일을 찾지 못했어요.", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
        return
    }
    AndroidView(
        factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = true
                // 도면은 앱 안의 파일이고, 뷰어는 assets 에서만 읽는다(인터넷을 쓰지 않는다).
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                addJavascriptInterface(ModelBridge(model), "Android")
                loadUrl("file:///android_asset/ldraw-viewer/index.html")
            }
        },
        onRelease = { it.destroy() },
        modifier = Modifier.fillMaxSize(),
    )
}

/** 뷰어가 도면 내용을 가져가는 통로. */
private class ModelBridge(private val text: String) {
    @JavascriptInterface
    fun model(): String = text
}
