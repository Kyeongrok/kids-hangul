package com.kyeongrok.kidshangul

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 컴퓨터의 Claude 에게 한 마지막 부탁. [listId]는 어느 목록의 부품으로 부탁했는지. */
data class LegoClaudeState(
    val listId: String,
    val designing: Boolean,
    val title: String,
    val running: Boolean = true,
    val startedAt: Long = System.currentTimeMillis(),
    /** 컴퓨터에 잠깐 닿지 않아 다시 해 보는 중. */
    val retrying: Boolean = false,
    val ideas: List<ClaudeIdea> = emptyList(),
    val design: LegoDesign? = null,
    val problems: Int? = null,
    val error: String? = null,
)

/**
 * 컴퓨터(번역 연습 도우미)에 로그인된 Claude 에게 추천·설계를 부탁하고 답을 기다린다. 앱에는 API 키가 없다.
 * 설계는 몇 분 걸려서, 다른 화면에 갔다 와도 이어지게 화면이 아니라 여기서 기다린다.
 */
object LegoClaude {
    private const val POLL_MS = 2000L

    /** 화면이 꺼지면 Wi-Fi 가 끊기곤 해서, 이만큼 잇달아 못 닿을 때까지는 기다린다. */
    private const val MAX_MISSES = 100

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var waiting: Job? = null
    private var address = ""
    private var askId = ""

    var state by mutableStateOf<LegoClaudeState?>(null)
        private set

    /** 부탁을 맡긴다. 컴퓨터가 받지 않으면 IllegalStateException(닿지 않으면 [ComputerUnreachableException]). */
    suspend fun start(context: Context, target: String, list: LegoList, design: Boolean, title: String, request: String) {
        if (state?.running == true) throw IllegalStateException("앞의 부탁이 아직 안 끝났어요.")
        val app = context.applicationContext
        val id = ComputerLink.ask(app, target, list, design, title, request)
        address = target
        askId = id
        // 추천받은 것 가운데 하나를 만드는 동안에도 나머지 추천은 남겨 둔다.
        val ideas = if (design) state?.takeIf { it.listId == list.id }?.ideas.orEmpty() else emptyList()
        state = LegoClaudeState(list.id, design, title.ifBlank { request }, ideas = ideas)
        waiting = scope.launch {
            try {
                finish(app, target, awaitAnswer(app, target, id))
            } catch (e: IllegalStateException) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                fail(e.message)
            } catch (e: java.io.IOException) {
                fail("도면을 휴대폰에 담지 못했어요. 「도면 → 컴퓨터에서 받기」로 다시 받아 주세요.")
            }
        }
    }

    fun cancel(context: Context) {
        if (state?.running != true) return
        waiting?.cancel()
        state = state?.copy(running = false, retrying = false)
        val app = context.applicationContext
        val target = address
        val id = askId
        // 컴퓨터에 못 닿아도 휴대폰에서는 이미 그만두었다.
        scope.launch { runCatching { ComputerLink.cancelAsk(app, target, id) } }
    }

    private suspend fun awaitAnswer(context: Context, target: String, id: String): ClaudeAnswer {
        while (true) {
            delay(POLL_MS)
            val answer = retrying { ComputerLink.answer(context, target, id) }
            if (answer.done) return answer
        }
    }

    /** 컴퓨터에 닿을 때까지 다시 해 본다. 컴퓨터가 거절한 것은 바로 던진다. */
    private suspend fun <T> retrying(call: suspend () -> T): T {
        var misses = 0
        while (true) {
            try {
                return call().also { state = state?.copy(retrying = false) }
            } catch (e: ComputerUnreachableException) {
                if (++misses >= MAX_MISSES) throw e
                // 한 번 끊긴 것은 흔하니 잇달아 못 닿을 때만 알린다.
                if (misses > 1) state = state?.copy(retrying = true)
                delay(POLL_MS)
            }
        }
    }

    private suspend fun finish(context: Context, target: String, answer: ClaudeAnswer) {
        answer.error?.let { return fail(it) }
        val designId = answer.designId
        if (designId == null) {
            state = state?.copy(running = false, ideas = answer.ideas)
            return
        }
        val text = retrying { ComputerLink.designFile(context, target, designId) }
        val saved = withContext(Dispatchers.IO) { LegoDesigns.importText(context, text, state?.title) }.first()
        state = state?.copy(running = false, design = saved, problems = answer.problems)
    }

    private fun fail(message: String?) {
        state = state?.copy(running = false, retrying = false, error = message ?: "부탁을 끝내지 못했어요.")
    }
}
