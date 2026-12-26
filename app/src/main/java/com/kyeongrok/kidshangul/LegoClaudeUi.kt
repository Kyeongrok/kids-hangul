package com.kyeongrok.kidshangul

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 컴퓨터로 보낼 부탁 하나. 컴퓨터를 고르는 동안 들고 있는다. */
private data class Wish(val design: Boolean, val title: String, val request: String)

/** 「✨ Claude에게 부탁하기」: 만들거리 추천은 휴대폰의 Claude 앱에, 도면은 컴퓨터의 Claude 에게 부탁한다. */
@Composable
fun LegoClaudeView(list: LegoList, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var request by rememberSaveable { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var sendError by remember { mutableStateOf<String?>(null) }
    // 저장된 컴퓨터에 닿지 않아 컴퓨터를 고르는 중인 부탁.
    var choosing by remember { mutableStateOf<Wish?>(null) }
    var viewing by remember { mutableStateOf<LegoDesign?>(null) }
    var noClaudeApp by remember { mutableStateOf(false) }

    viewing?.let { design ->
        BackHandler { viewing = null }
        Column(Modifier.fillMaxSize()) {
            Header(design.name, "부품 ${design.parts}개", onBack = { viewing = null })
            DesignViewer(design)
        }
        return
    }

    choosing?.let { wish ->
        ComputerDialog(
            title = "💻 어느 컴퓨터에 부탁할까요?",
            intro = "컴퓨터에 있는 Claude가 생각해 줘요. 컴퓨터의 「레고 추천」에서 「📱 휴대폰 연결」을 켜고, 같은 Wi-Fi에서 컴퓨터를 골라 주세요.",
            busyText = "부탁하는 중이에요…",
            onConnect = { target ->
                LegoClaude.start(context, target, list, wish.design, wish.title, wish.request)
                choosing = null
            },
            onDismiss = { choosing = null },
        )
    }

    fun send(wish: Wish) {
        val address = ComputerLink.lastAddress(context)
        sendError = null
        if (address.isBlank()) {
            choosing = wish
            return
        }
        sending = true
        scope.launch {
            try {
                LegoClaude.start(context, address, list, wish.design, wish.title, wish.request)
            } catch (e: ComputerUnreachableException) {
                choosing = wish
            } catch (e: IllegalStateException) {
                sendError = e.message
            } finally {
                sending = false
            }
        }
    }

    val latest = LegoClaude.state
    val state = latest?.takeIf { it.listId == list.id }
    val idle = !sending && latest?.running != true

    Column(Modifier.fillMaxSize()) {
        Header("Claude에게 부탁하기", "「${list.name}」 부품 ${list.total}개로", onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = request,
                onValueChange = { request = it.take(200) },
                label = { Text("무엇을 만들고 싶어요?") },
                placeholder = { Text("예: 불 뿜는 공룡, 작은 집") },
                supportingText = { Text("안 적으면 Claude가 알아서 골라요.") },
                modifier = Modifier.fillMaxWidth(),
            )
            Button(onClick = { noClaudeApp = !LegoClaudeApp.open(context, list, request) }, modifier = Modifier.fillMaxWidth()) {
                Text("💡 뭘 만들지 추천해 줘", style = MaterialTheme.typography.titleMedium)
            }
            Text("이 휴대폰의 Claude 앱이 열려요. 거기서 보내기를 누르면 추천해 줘요.", style = MaterialTheme.typography.bodyMedium)
            if (noClaudeApp) {
                ErrorText("Claude 앱을 열지 못했어요. 앱을 설치하고 로그인한 다음 다시 눌러 주세요.")
                TextButton(onClick = { LegoClaudeApp.openStore(context) }) { Text("Claude 앱 설치하기") }
            }
            OutlinedButton(onClick = { send(Wish(true, "", request.trim())) }, enabled = idle, modifier = Modifier.fillMaxWidth()) {
                Text("🏗 도면 만들어 줘", style = MaterialTheme.typography.titleMedium)
            }
            Text("도면은 컴퓨터에 있는 Claude가 그려요. 추천받은 것을 위에 적고 눌러도 돼요.", style = MaterialTheme.typography.bodyMedium)
            sendError?.let { ErrorText(it) }

            if (latest?.running == true && state == null) {
                Text("다른 목록으로 한 부탁을 Claude가 하고 있어요. 끝나면 부탁할 수 있어요.", style = MaterialTheme.typography.bodyLarge)
                TextButton(onClick = { LegoClaude.cancel(context) }) { Text("그 부탁 그만두기") }
            }
            if (state != null) {
                if (state.running) Waiting(state, onCancel = { LegoClaude.cancel(context) })
                state.error?.let { ErrorText(it) }
                state.design?.let { design -> DesignReady(design, state.problems, onOpen = { viewing = design }) }
                if (state.ideas.isNotEmpty()) {
                    Text("Claude의 추천", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    state.ideas.forEach { idea ->
                        IdeaCard(idea, enabled = idle, onBuild = { send(Wish(true, idea.title, idea.description)) })
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(title: String, subtitle: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "뒤로") }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun ErrorText(text: String) {
    Text(text, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun Waiting(state: LegoClaudeState, onCancel: () -> Unit) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state.startedAt) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    val seconds = ((now - state.startedAt) / 1000).coerceAtLeast(0)
    ElevatedCard(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(32.dp))
            Column(Modifier.padding(start = 16.dp).weight(1f)) {
                Text(
                    if (state.designing) "도면을 그리고 있어요…" else "뭘 만들지 생각하고 있어요…",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                if (state.title.isNotBlank()) Text("「${state.title}」", style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                Text(
                    when {
                        state.retrying -> "컴퓨터에 닿지 않아 다시 해 보는 중이에요."
                        state.designing -> "${seconds / 60}분 ${seconds % 60}초 · 몇 분 걸릴 수 있어요. 다른 걸 하고 와도 돼요."
                        else -> "${seconds / 60}분 ${seconds % 60}초"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            TextButton(onClick = onCancel) { Text("그만") }
        }
    }
}

@Composable
private fun DesignReady(design: LegoDesign, problems: Int?, onOpen: () -> Unit) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("🎉 「${design.name}」 도면이 왔어요!", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text("부품 ${design.parts}개 · 「내 도면」에도 넣어 두었어요.", style = MaterialTheme.typography.bodyMedium)
            if (problems != null && problems > 0) {
                Text(
                    "부품이 모자라거나 겹치는 곳이 ${problems}군데 있어요. 컴퓨터의 「레고 추천」에서 고쳐 달라고 할 수 있어요.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Button(onClick = onOpen, modifier = Modifier.fillMaxWidth()) { Text("3D로 보면서 만들기") }
        }
    }
}

@Composable
private fun IdeaCard(idea: ClaudeIdea, enabled: Boolean, onBuild: () -> Unit) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(idea.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (idea.difficulty.isNotBlank()) Text(idea.difficulty, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Text(idea.description, style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(onClick = onBuild, enabled = enabled) { Text("🏗 이걸로 도면 만들기") }
        }
    }
}
