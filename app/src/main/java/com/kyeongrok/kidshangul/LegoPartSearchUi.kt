package com.kyeongrok.kidshangul

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * 사진 없이 부품을 찾아 목록에 넣는다. 앱에 넣어 둔 Rebrickable 부품 번호표(약 3만 2천 개)에서
 * 번호나 이름(「2x4 브릭」, 「3001」, 「slope」)으로 찾는다.
 */
@Composable
fun LegoPartSearchView(list: LegoList, onAdd: (LegoItem) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var picked by remember { mutableStateOf<LegoPartInfo?>(null) }
    val index by produceState<LegoSetIndex?>(null) { value = LegoIdeas.index(context) }
    val results by produceState<List<LegoPartInfo>>(emptyList(), index, query) {
        val ready = index ?: return@produceState
        delay(250) // 글자를 치는 동안에는 기다렸다가 찾는다
        value = withContext(Dispatchers.Default) { ready.search(query) }
    }

    picked?.let { part ->
        val ready = index ?: return@let
        AddPartDialog(
            part,
            pictureUrl = { color -> ready.pictureUrl(part, color) },
            onAdd = { color, count ->
                onAdd(LegoItem(part.num, part.name, ready.pictureUrl(part, color), color, count))
                Toast.makeText(context, "「${list.name}」에 ${count}개 담았어요", Toast.LENGTH_SHORT).show()
                picked = null
            },
            onDismiss = { picked = null },
        )
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "목록으로") }
            Column(Modifier.weight(1f)) {
                Text("부품 찾아서 넣기", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("「${list.name}」에 넣어요", style = MaterialTheme.typography.bodyMedium)
            }
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it.take(40) },
            placeholder = { Text("번호나 이름: 3001, 2x4 브릭, 경사…") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Clear, contentDescription = "지우기") }
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )
        when {
            index == null -> Row(Modifier.padding(24.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator()
                Text("부품 번호표를 펴는 중…", Modifier.padding(start = 16.dp), style = MaterialTheme.typography.titleMedium)
            }
            query.isBlank() -> Text(
                "부품 번호(3001)나 이름을 써 보세요. 「2x4 브릭」, 「1x1 플레이트」, 「경사」, 「바퀴」처럼 한글 낱말도 알아들어요.",
                Modifier.padding(16.dp),
                style = MaterialTheme.typography.titleMedium,
            )
            results.isEmpty() -> Text("맞는 부품이 없어요. 다른 낱말로 찾아보세요.", Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
            else -> LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(results, key = { it.num }) { part ->
                    ElevatedCard(onClick = { picked = part }, modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            PartPicture(index!!.pictureUrl(part, null), part.name)
                            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                                Text(part.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text("부품 번호 ${part.num} · 세트 ${part.sets}개에 들어 있어요", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
                item { Text("부품 정보: Rebrickable (rebrickable.com)", style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
}

@Composable
private fun AddPartDialog(
    part: LegoPartInfo,
    pictureUrl: (String?) -> String,
    onAdd: (String?, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var color by rememberSaveable { mutableStateOf<String?>(null) }
    var count by rememberSaveable { mutableIntStateOf(1) }
    var pickingColor by rememberSaveable { mutableStateOf(false) }
    if (pickingColor) {
        ColorDialog(color, onPick = { color = it; pickingColor = false }, onDismiss = { pickingColor = false })
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("목록에 넣기") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PartPicture(pictureUrl(color), part.name)
                    Column(Modifier.padding(start = 12.dp).weight(1f)) {
                        ColorButton(color, onClick = { pickingColor = true })
                        Text(part.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("부품 번호 ${part.num}", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                CountStepper(count, onChange = { count = it.coerceAtLeast(1) })
            }
        },
        confirmButton = { TextButton(onClick = { onAdd(color, count) }) { Text("담기") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("그만두기") } },
    )
}
