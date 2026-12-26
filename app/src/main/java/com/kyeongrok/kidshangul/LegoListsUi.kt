package com.kyeongrok.kidshangul

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * 음악 앱의 「플레이리스트에 추가」처럼 담을 목록을 고르는 아래 창.
 * 부품이 하나면 개수를 고칠 수 있고, 새 목록을 만들면 바로 그 목록에 담는다.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToListSheet(
    items: List<LegoItem>,
    lists: List<LegoList>,
    onAdd: (LegoList, List<LegoItem>) -> Unit,
    onCreate: (String) -> LegoList,
    onDismiss: () -> Unit,
) {
    val single = items.singleOrNull()
    var count by rememberSaveable { mutableIntStateOf(single?.count ?: 0) }
    var color by rememberSaveable { mutableStateOf(single?.color) }
    var pickingColor by rememberSaveable { mutableStateOf(false) }
    if (pickingColor) ColorDialog(color, onPick = { color = it; pickingColor = false }, onDismiss = { pickingColor = false })
    // 목록이 하나도 없으면 처음부터 새 목록 이름을 받는다.
    var creating by rememberSaveable { mutableStateOf(lists.isEmpty()) }
    var newName by rememberSaveable { mutableStateOf(if (lists.isEmpty()) LegoLists.FIRST_LIST_NAME else "") }
    val toAdd = { if (single != null) listOf(single.copy(count = count, color = color)) else items }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("목록에 추가", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (single != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PartPicture(single.imageUrl, single.name)
                    Column(Modifier.padding(start = 12.dp).weight(1f)) {
                        ColorButton(color, onClick = { pickingColor = true })
                        Text(single.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("부품 번호 ${single.id}", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                CountStepper(count, onChange = { count = it.coerceAtLeast(1) })
            } else {
                Text("${items.size}가지 · 모두 ${items.sumOf { it.count }}개", style = MaterialTheme.typography.titleMedium)
            }
            HorizontalDivider()

            if (creating) {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it.take(20) },
                    label = { Text("새 목록 이름") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = { onAdd(onCreate(newName), toAdd()) },
                    enabled = newName.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("만들고 담기") }
            } else {
                Row(
                    Modifier.fillMaxWidth().clickable { creating = true }.padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.primary)
                    Text("새 목록 만들기", Modifier.padding(start = 12.dp), style = MaterialTheme.typography.titleMedium)
                }
            }
            lists.forEach { list ->
                Row(
                    Modifier.fillMaxWidth().clickable { onAdd(list, toAdd()) }.padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.AutoMirrored.Filled.List, contentDescription = null, Modifier.size(32.dp))
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(list.name, style = MaterialTheme.typography.titleMedium)
                        Text("${list.items.size}가지 · ${list.total}개", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
internal fun CountStepper(count: Int, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("몇 개 담을까요?", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        IconButton(onClick = { onChange(count - 1) }, enabled = count > 1) {
            Text("−", style = MaterialTheme.typography.headlineSmall)
        }
        Text("$count", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        IconButton(onClick = { onChange(count + 1) }) {
            Icon(Icons.Filled.Add, contentDescription = "하나 더")
        }
    }
}

/** 「목록」 탭. 목록들을 보여 주고, 누르면 그 목록의 부품을 연다. */
@Composable
fun LegoListsTab(
    lists: List<LegoList>,
    onCreate: (String) -> Unit,
    onRename: (LegoList, String) -> Unit,
    onDelete: (LegoList) -> Unit,
    onCount: (LegoList, LegoItem, Int) -> Unit,
    onColor: (LegoList, LegoItem, String) -> Unit,
    onAdd: (LegoList, LegoItem) -> Unit,
) {
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var ideas by rememberSaveable { mutableStateOf(false) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var asking by rememberSaveable { mutableStateOf(false) }
    val open = lists.find { it.id == openId }
    if (open != null && ideas) {
        BackHandler { ideas = false }
        LegoIdeasView(open, onBack = { ideas = false })
        return
    }
    if (open != null && asking) {
        BackHandler { asking = false }
        LegoClaudeView(open, onBack = { asking = false })
        return
    }
    if (open != null && searching) {
        BackHandler { searching = false }
        LegoPartSearchView(open, onAdd = { onAdd(open, it) }, onBack = { searching = false })
        return
    }
    if (open != null) {
        BackHandler { openId = null }
        ListDetail(
            open,
            onBack = { openId = null },
            onRename = { onRename(open, it) },
            onDelete = {
                onDelete(open)
                openId = null
            },
            onCount = { item, count -> onCount(open, item, count) },
            onColor = { item, color -> onColor(open, item, color) },
            onIdeas = { ideas = true },
            onAsk = { asking = true },
            onSearch = { searching = true },
        )
        return
    }

    var naming by rememberSaveable { mutableStateOf(false) }
    if (naming) NameDialog("새 목록", "", onDone = { onCreate(it); naming = false }, onDismiss = { naming = false })
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        OutlinedButton(onClick = { naming = true }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.Add, contentDescription = null)
            Text("새 목록 만들기", Modifier.padding(start = 8.dp))
        }
        if (lists.isEmpty()) {
            Text("아직 목록이 없어요. 「새 목록 만들기」로 목록을 만들어 부품을 찾아 넣거나, 위 「📷 알아보기」로 사진을 찍어 알아본 부품을 담아 보세요.", style = MaterialTheme.typography.titleMedium)
        }
        lists.forEach { list ->
            ElevatedCard(onClick = { openId = list.id }, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.AutoMirrored.Filled.List, contentDescription = null, Modifier.size(36.dp))
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(list.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("${list.items.size}가지 · ${list.total}개", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun ListDetail(
    list: LegoList,
    onBack: () -> Unit,
    onRename: (String) -> Unit,
    onDelete: () -> Unit,
    onCount: (LegoItem, Int) -> Unit,
    onColor: (LegoItem, String) -> Unit,
    onIdeas: () -> Unit,
    onAsk: () -> Unit,
    onSearch: () -> Unit,
) {
    var renaming by rememberSaveable { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf("") }
    var colorFilter by rememberSaveable { mutableStateOf<String?>(null) }
    val colorsInList = LegoColors.NAMES.filter { name -> list.items.any { it.color == name } }
    if (colorFilter != null && colorFilter !in colorsInList) colorFilter = null
    val shown = list.items.filter { item ->
        (colorFilter == null || item.color == colorFilter) && LegoLists.matches(item, filter)
    }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var recoloring by remember { mutableStateOf<LegoItem?>(null) }
    var sending by rememberSaveable { mutableStateOf(false) }
    if (sending) SendListDialog(list, onDismiss = { sending = false })
    recoloring?.let { item ->
        ColorDialog(item.color, onPick = { onColor(item, it); recoloring = null }, onDismiss = { recoloring = null })
    }
    if (renaming) NameDialog("이름 바꾸기", list.name, onDone = { onRename(it); renaming = false }, onDismiss = { renaming = false })
    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text("목록 지우기") },
            text = { Text("「${list.name}」 목록과 담긴 부품 ${list.total}개를 지울까요?") },
            confirmButton = {
                TextButton(onClick = { deleting = false; onDelete() }) { Text("지우기", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text("그만두기") } },
        )
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "목록들로") }
            Column(Modifier.weight(1f)) {
                Text(list.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("${list.items.size}가지 · 모두 ${list.total}개", style = MaterialTheme.typography.bodyMedium)
            }
            val context = LocalContext.current
            IconButton(
                onClick = {
                    val send = Intent(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_SUBJECT, list.name)
                        .putExtra(Intent.EXTRA_TEXT, LegoLists.shareText(list))
                    context.startActivity(Intent.createChooser(send, "부품 번호 보내기"))
                },
                enabled = list.items.isNotEmpty(),
            ) { Icon(Icons.Filled.Share, contentDescription = "부품 번호 보내기") }
            IconButton(onClick = { renaming = true }) { Icon(Icons.Filled.Edit, contentDescription = "이름 바꾸기") }
            IconButton(onClick = { deleting = true }) { Icon(Icons.Filled.Delete, contentDescription = "목록 지우기") }
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (list.items.isNotEmpty()) {
                Button(onClick = onIdeas, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Build, contentDescription = null)
                    Text("이걸로 뭘 만들까?", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleMedium)
                }
            }
            if (list.items.isNotEmpty()) {
                Button(onClick = onAsk, modifier = Modifier.fillMaxWidth()) {
                    Text("✨ Claude에게 부탁하기", style = MaterialTheme.typography.titleMedium)
                }
            }
            if (list.items.isNotEmpty()) {
                OutlinedButton(onClick = { sending = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("💻 컴퓨터로 보내기")
                }
            }
            OutlinedButton(onClick = onSearch, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Search, contentDescription = null)
                Text("부품 찾아서 넣기", Modifier.padding(start = 8.dp))
            }
            if (list.items.isEmpty()) {
                Text("아직 담은 부품이 없어요. 「부품 찾아서 넣기」로 넣거나, 위 「📷 알아보기」로 사진을 찍어 담아 보세요.", style = MaterialTheme.typography.titleMedium)
            } else {
                OutlinedTextField(
                    value = filter,
                    onValueChange = { filter = it.take(30) },
                    placeholder = { Text("이 목록에서 찾기 (이름·번호·색)") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (filter.isNotEmpty()) IconButton(onClick = { filter = "" }) { Icon(Icons.Filled.Clear, contentDescription = "지우기") }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (colorsInList.size > 1) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = colorFilter == null, onClick = { colorFilter = null }, label = { Text("모든 색") })
                        colorsInList.forEach { name ->
                            FilterChip(
                                selected = colorFilter == name,
                                onClick = { colorFilter = if (colorFilter == name) null else name },
                                label = { ColorLabel(name) },
                            )
                        }
                    }
                }
                if (shown.size != list.items.size) {
                    Text("${shown.size}가지 · ${shown.sumOf { it.count }}개 보는 중", style = MaterialTheme.typography.labelLarge)
                }
                if (shown.isEmpty()) Text("맞는 부품이 없어요.", style = MaterialTheme.typography.titleMedium)
            }
            shown.forEach { item ->
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        PartPicture(item.imageUrl, item.name)
                        Column(Modifier.padding(start = 12.dp).weight(1f)) {
                            ColorButton(item.color, onClick = { recoloring = item })
                            Text(item.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("부품 번호 ${item.id}", style = MaterialTheme.typography.bodyMedium)
                        }
                        IconButton(onClick = { onCount(item, item.count - 1) }) {
                            Text("−", style = MaterialTheme.typography.headlineSmall)
                        }
                        Text("${item.count}", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        IconButton(onClick = { onCount(item, item.count + 1) }) {
                            Icon(Icons.Filled.Add, contentDescription = "하나 더")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NameDialog(title: String, initial: String, onDone: (String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(20) },
                label = { Text("목록 이름") },
                singleLine = true,
                modifier = Modifier.heightIn(min = 56.dp),
            )
        },
        confirmButton = { TextButton(onClick = { onDone(name) }, enabled = name.isNotBlank()) { Text("확인") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("그만두기") } },
    )
}

/** 색 이름과 연필 표시. 누르면 색을 고른다. 색을 모르면 「색 고르기」. */
@Composable
internal fun ColorButton(color: String?, onClick: () -> Unit) {
    Row(
        Modifier.clip(MaterialTheme.shapes.small).clickable(onClick = onClick).padding(vertical = 4.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (color != null) ColorLabel(color)
        else Text("색 고르기", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Icon(Icons.Filled.Edit, contentDescription = "색 바꾸기", Modifier.padding(start = 4.dp).size(16.dp))
    }
}

/** 레고 색 동그라미를 늘어놓고 하나를 고르게 한다. */
@Composable
internal fun ColorDialog(current: String?, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("무슨 색이에요?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                LegoColors.NAMES.chunked(4).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { name ->
                            val chosen = name == current
                            Column(
                                Modifier.weight(1f).clip(MaterialTheme.shapes.small).clickable { onPick(name) }.padding(4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Box(
                                    Modifier.size(40.dp).clip(CircleShape).background(Color(LegoColors.swatch(name)))
                                        .border(
                                            if (chosen) 3.dp else 1.dp,
                                            if (chosen) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.25f),
                                            CircleShape,
                                        )
                                )
                                Text(
                                    name,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (chosen) FontWeight.Bold else null,
                                )
                            }
                        }
                        repeat(4 - row.size) { Box(Modifier.weight(1f)) }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("그만두기") } },
    )
}
