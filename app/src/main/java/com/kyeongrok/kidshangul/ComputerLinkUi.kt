package com.kyeongrok.kidshangul

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * 같은 Wi-Fi 의 컴퓨터를 찾아(못 찾으면 주소를 적어) [onConnect]를 부른다.
 * [onConnect]가 IllegalStateException 을 던지면 그 말을 보여 주고, 아니면 끝난 것이다.
 */
@Composable
internal fun ComputerDialog(
    title: String,
    intro: String,
    busyText: String,
    onConnect: suspend (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var searching by remember { mutableStateOf(true) }
    var searchRound by remember { mutableIntStateOf(0) }
    var computers by remember { mutableStateOf<List<LegoComputer>>(emptyList()) }
    var address by remember { mutableStateOf(ComputerLink.lastAddress(context)) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(searchRound) {
        searching = true
        computers = ComputerLink.discover()
        searching = false
    }

    fun connect(target: String) {
        busy = true
        error = null
        scope.launch {
            try {
                onConnect(target)
            } catch (e: IllegalStateException) {
                error = e.message
            } finally {
                busy = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(intro, style = MaterialTheme.typography.bodyMedium)
                when {
                    busy -> Spinner(busyText)
                    searching -> Spinner("컴퓨터를 찾는 중이에요…")
                    computers.isEmpty() -> Text("컴퓨터를 못 찾았어요. 아래에 컴퓨터 화면에 나온 주소를 적어 주세요.", style = MaterialTheme.typography.bodyMedium)
                    else -> computers.forEach { computer ->
                        ElevatedCard(onClick = { connect(computer.address) }, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp)) {
                                Text("💻 ${computer.name}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(computer.address.substringBefore(':'), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it.trim().take(40) },
                    label = { Text("컴퓨터 주소 (예: 192.168.0.5)") },
                    singleLine = true,
                    enabled = !busy,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            }
        },
        confirmButton = {
            TextButton(onClick = { connect(address) }, enabled = !busy && address.isNotBlank()) { Text("이 주소로") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { searchRound++ }, enabled = !busy && !searching) { Text("다시 찾기") }
                TextButton(onClick = onDismiss, enabled = !busy) { Text("그만두기") }
            }
        },
    )
}

@Composable
private fun Spinner(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(24.dp))
        Text(text, Modifier.padding(start = 12.dp))
    }
}

/** 「💻 컴퓨터에서 받기」(도면): 컴퓨터를 고르고, 그 컴퓨터의 설계 가운데 하나를 받아 「내 도면」에 넣는다. */
@Composable
fun ReceiveDesignDialog(onImported: (List<LegoDesign>) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var computer by remember { mutableStateOf<String?>(null) }
    var remote by remember { mutableStateOf<List<RemoteDesign>>(emptyList()) }
    var downloading by remember { mutableStateOf<RemoteDesign?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    val address = computer
    if (address == null) {
        ComputerDialog(
            title = "💻 컴퓨터에서 받기",
            intro = "컴퓨터의 「레고 추천」에서 「📱 휴대폰 연결」을 켜고, 같은 Wi-Fi에서 컴퓨터를 골라 주세요. 그 컴퓨터의 설계를 받아요.",
            busyText = "설계 목록을 받는 중이에요…",
            onConnect = { target ->
                val list = ComputerLink.designs(context, target)
                if (list.isEmpty()) throw IllegalStateException("컴퓨터에 아직 설계가 없어요.")
                remote = list
                computer = target
            },
            onDismiss = onDismiss,
        )
        return
    }

    AlertDialog(
        onDismissRequest = { if (downloading == null) onDismiss() },
        title = { Text("어떤 설계를 받을까요?") },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                downloading?.let { Spinner("「${it.title}」 도면을 받는 중이에요…") }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
                remote.forEach { design ->
                    ElevatedCard(
                        onClick = {
                            if (downloading != null) return@ElevatedCard
                            downloading = design
                            error = null
                            scope.launch {
                                try {
                                    val text = ComputerLink.designFile(context, address, design.id)
                                    val designs = LegoDesigns.importText(context, text, design.title)
                                    Toast.makeText(context, "「${designs.first().name}」 도면을 받았어요", Toast.LENGTH_SHORT).show()
                                    onImported(designs)
                                } catch (e: IllegalStateException) {
                                    error = e.message
                                } finally {
                                    downloading = null
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Text("🏗 ${design.title}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("부품 ${design.parts}개", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss, enabled = downloading == null) { Text("그만두기") } },
    )
}

/** 「💻 컴퓨터로 보내기」(목록): 이 목록의 부품을 컴퓨터의 「내 부품」으로 보낸다. */
@Composable
fun SendListDialog(list: LegoList, onDismiss: () -> Unit) {
    val context = LocalContext.current
    ComputerDialog(
        title = "💻 컴퓨터로 보내기",
        intro = "「${list.name}」 ${list.items.size}가지 · ${list.total}개를 컴퓨터의 「내 부품」으로 보내요. 컴퓨터의 「레고 추천」에서 「📱 휴대폰 연결」을 켜 주세요.",
        busyText = "보내는 중이에요…",
        onConnect = { target ->
            ComputerLink.sendList(context, target, list)
            Toast.makeText(context, "보냈어요! 컴퓨터에서 「더하기」나 「바꾸기」를 눌러 주세요", Toast.LENGTH_LONG).show()
            onDismiss()
        },
        onDismiss = onDismiss,
    )
}
