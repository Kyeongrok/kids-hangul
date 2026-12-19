package com.kyeongrok.kidshangul

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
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
 * 「💻 컴퓨터에서 받기」: 같은 Wi-Fi 의 컴퓨터를 찾아(못 찾으면 주소를 적어) 「내 부품」을 받아 온다.
 * 받으면 [onReceived]에 목록에 담을 부품을 넘긴다.
 */
@Composable
fun FromComputerDialog(onReceived: (List<LegoItem>) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var searching by remember { mutableStateOf(true) }
    var searchRound by remember { mutableIntStateOf(0) }
    var computers by remember { mutableStateOf<List<LegoComputer>>(emptyList()) }
    var address by remember { mutableStateOf(LegoFromComputer.lastHost(context)) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(searchRound) {
        searching = true
        computers = LegoFromComputer.discover()
        searching = false
    }

    fun receive(target: String) {
        loading = true
        error = null
        scope.launch {
            try {
                val parts = LegoFromComputer.fetch(context, target)
                if (parts.isEmpty()) {
                    error = "컴퓨터의 「내 부품」이 비어 있어요."
                } else {
                    val index = runCatching { LegoIdeas.index(context) }.getOrNull()
                    onReceived(LegoFromComputer.toItems(parts, index))
                }
            } catch (e: IllegalStateException) {
                error = e.message
            } finally {
                loading = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!loading) onDismiss() },
        title = { Text("💻 컴퓨터에서 받기") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("컴퓨터의 「레고 추천」에서 「📱 휴대폰으로 보내기」를 켜고, 같은 Wi-Fi에서 눌러 주세요.", style = MaterialTheme.typography.bodyMedium)
                when {
                    loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(24.dp))
                        Text("부품을 받는 중이에요…", Modifier.padding(start = 12.dp))
                    }
                    searching -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(24.dp))
                        Text("컴퓨터를 찾는 중이에요…", Modifier.padding(start = 12.dp))
                    }
                    computers.isEmpty() -> Text("컴퓨터를 못 찾았어요. 아래에 컴퓨터 화면에 나온 주소를 적어 주세요.", style = MaterialTheme.typography.bodyMedium)
                    else -> computers.forEach { computer ->
                        ElevatedCard(onClick = { receive("${computer.host}:${computer.port}") }, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp)) {
                                Text(computer.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text("${computer.host} · 눌러서 받기", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it.trim().take(40) },
                    label = { Text("컴퓨터 주소 (예: 192.168.0.5)") },
                    singleLine = true,
                    enabled = !loading,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            }
        },
        confirmButton = {
            TextButton(onClick = { receive(address) }, enabled = !loading && address.isNotBlank()) { Text("이 주소에서 받기") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { searchRound++ }, enabled = !loading && !searching) { Text("다시 찾기") }
                TextButton(onClick = onDismiss, enabled = !loading) { Text("그만두기") }
            }
        },
    )
}
