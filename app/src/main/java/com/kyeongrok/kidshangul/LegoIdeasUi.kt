package com.kyeongrok.kidshangul

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 목록의 부품으로 만들 수 있는 레고 세트를, 내 부품이 많이 들어가는 것부터 보여 준다. */
@Composable
fun LegoIdeasView(list: LegoList, onBack: () -> Unit) {
    val context = LocalContext.current
    var matchColor by rememberSaveable { mutableStateOf(false) }
    val ideas by produceState<List<LegoIdea>?>(null, list, matchColor) {
        value = null
        val index = LegoIdeas.index(context)
        value = withContext(Dispatchers.Default) { index.recommend(list.items, matchColor) }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "목록으로") }
            Column(Modifier.weight(1f)) {
                Text("이걸로 뭘 만들까?", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("「${list.name}」 부품 ${list.total}개로", style = MaterialTheme.typography.bodyMedium)
            }
        }
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !matchColor, onClick = { matchColor = false }, label = { Text("모양만 맞추기") })
            FilterChip(selected = matchColor, onClick = { matchColor = true }, label = { Text("색까지 맞추기") })
        }
        val shown = ideas
        when {
            shown == null -> Column(
                Modifier.fillMaxSize().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                CircularProgressIndicator()
                Text("레고 세트를 살펴보고 있어요…", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium)
            }
            shown.isEmpty() -> Text(
                if (matchColor) "색까지 맞는 세트를 못 찾았어요. 「모양만 맞추기」로 보세요."
                else "이 부품들이 들어가는 세트를 못 찾았어요. 부품을 더 담아 보세요.",
                Modifier.padding(16.dp),
                style = MaterialTheme.typography.titleMedium,
            )
            else -> LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(shown, key = { it.set.num }) { idea ->
                    IdeaCard(idea) {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(idea.set.pageUrl)))
                    }
                }
                item {
                    Text(
                        "세트 정보: Rebrickable (rebrickable.com). 「설명서 보기」는 LEGO 공식 조립 설명서(PDF로 받기)를 열어요. 세트를 누르면 Rebrickable 페이지가 열려요.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun IdeaCard(idea: LegoIdea, onClick: () -> Unit) {
    val context = LocalContext.current
    ElevatedCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            SetPicture(idea.set.imageUrl, idea.set.name)
            Column(Modifier.padding(start = 12.dp).weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(idea.set.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("${idea.set.num} · ${idea.set.year}년 · 부품 ${idea.set.pieces}개", style = MaterialTheme.typography.bodyMedium)
                LinearProgressIndicator(progress = { idea.percent / 100f }, modifier = Modifier.fillMaxWidth())
                Text(
                    if (idea.missing == 0) "내 부품으로 다 만들 수 있어요!"
                    else "내 부품으로 ${idea.percent}% · ${idea.missing}개 모자라요",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (idea.missing == 0) MaterialTheme.colorScheme.primary else Color.Unspecified,
                )
                idea.set.instructionsUrl?.let { url ->
                    OutlinedButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }) {
                        Text("📖 설명서 보기")
                    }
                }
            }
        }
    }
}

@Composable
private fun SetPicture(url: String, name: String) {
    val picture by produceState<Bitmap?>(null, url) { value = LegoRecognizer.loadPicture(url, maxSide = 320) }
    Box(Modifier.size(88.dp).background(Color.White, RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
        picture?.let { Image(it.asImageBitmap(), contentDescription = name, Modifier.size(80.dp)) }
            ?: Text("?", style = MaterialTheme.typography.headlineMedium)
    }
}
