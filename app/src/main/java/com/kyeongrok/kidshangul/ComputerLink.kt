package com.kyeongrok.kidshangul

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder

/** 같은 Wi-Fi 에서 찾은 컴퓨터. [address]는 「192.168.0.5:47810」. */
data class LegoComputer(val name: String, val address: String)

/** 컴퓨터에 있는 설계 하나. */
data class RemoteDesign(val id: String, val title: String, val parts: Int, val createdAt: Long)

/** Claude 가 추천한 만들거리 하나. */
data class ClaudeIdea(val title: String, val description: String, val difficulty: String)

/** 컴퓨터의 Claude 에게 한 부탁이 어디까지 됐는지. [problems]는 컴퓨터가 도면을 검사해 찾은 문제 수(모르면 null). */
data class ClaudeAnswer(
    val done: Boolean,
    val ideas: List<ClaudeIdea> = emptyList(),
    val designId: String? = null,
    val problems: Int? = null,
    val error: String? = null,
)

/** 컴퓨터에 아예 닿지 않았다(꺼졌거나 다른 Wi-Fi). 컴퓨터가 거절한 것과 구별한다. */
class ComputerUnreachableException(message: String) : IllegalStateException(message)

/**
 * 컴퓨터(번역 연습 도우미 「레고 추천」의 「📱 휴대폰 연결」)와 주고받는다.
 *   컴퓨터 → 휴대폰: 설계(부품까지 담은 .mpd 도면)
 *   휴대폰 → 컴퓨터: 부품 목록(컴퓨터의 「내 부품」으로)
 *   휴대폰 → 컴퓨터의 Claude: 목록의 부품으로 추천·설계 부탁([ask]로 맡기고 [answer]로 물어본다)
 * 컴퓨터는 UDP [DISCOVERY_PORT] 방송으로 찾고, HTTP [HTTP_PORT]로 주고받는다.
 */
object ComputerLink {
    const val HTTP_PORT = 47810
    private const val DISCOVERY_PORT = 47811
    private const val ASK = "KIDSHANGUL-LEGO?"
    private const val PREFS = "computerLink"
    private const val KEY_ADDRESS = "address"
    private const val UNREACHABLE =
        "컴퓨터에 닿지 않아요.\n컴퓨터의 「레고 추천」에서 「📱 휴대폰 연결」을 켰는지, 같은 Wi-Fi인지 봐 주세요."

    fun lastAddress(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_ADDRESS, "").orEmpty()

    private fun remember(context: Context, address: String) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_ADDRESS, address).apply()

    /** 방송으로 컴퓨터를 찾는다. [waitMs] 동안 온 답을 모두 모은다. */
    suspend fun discover(waitMs: Int = 1500): List<LegoComputer> = withContext(Dispatchers.IO) {
        val found = LinkedHashMap<String, LegoComputer>()
        runCatching {
            DatagramSocket().use { socket ->
                socket.broadcast = true
                val ask = ASK.toByteArray()
                // 한 번은 잃어버릴 수 있어서 두 번 보낸다.
                repeat(2) {
                    socket.send(DatagramPacket(ask, ask.size, InetAddress.getByName("255.255.255.255"), DISCOVERY_PORT))
                }
                val deadline = System.currentTimeMillis() + waitMs
                val buffer = ByteArray(512)
                while (true) {
                    val left = deadline - System.currentTimeMillis()
                    if (left <= 0) break
                    socket.soTimeout = left.toInt()
                    val packet = DatagramPacket(buffer, buffer.size)
                    try {
                        socket.receive(packet)
                    } catch (e: SocketTimeoutException) {
                        break
                    }
                    parseReply(String(packet.data, 0, packet.length), packet.address.hostAddress.orEmpty())
                        ?.let { found[it.address] = it }
                }
            }
        }
        found.values.toList()
    }

    /** 「TEH-LEGO 47810 컴퓨터이름」. */
    fun parseReply(text: String, host: String): LegoComputer? {
        val words = text.trim().split(' ', limit = 3)
        if (words.size < 2 || words[0] != "TEH-LEGO" || host.isEmpty()) return null
        val port = words[1].toIntOrNull() ?: return null
        return LegoComputer(words.getOrNull(2)?.ifBlank { null } ?: host, "$host:$port")
    }

    /** 적은 주소를 「호스트:포트」로. 「192.168.0.5」면 기본 포트를 붙인다. */
    fun normalize(address: String): String {
        val trimmed = address.trim().removePrefix("http://").trimEnd('/')
        return if (trimmed.isEmpty() || ':' in trimmed) trimmed else "$trimmed:$HTTP_PORT"
    }

    /** 컴퓨터의 설계 목록. 못 받으면 아이에게 보여 줄 말을 담아 IllegalStateException. */
    suspend fun designs(context: Context, address: String): List<RemoteDesign> {
        val text = request(context, address, "GET", "/lego/designs")
        return runCatching {
            val array = JSONArray(text)
            List(array.length()) { array.getJSONObject(it) }.map {
                RemoteDesign(it.getString("id"), it.optString("title"), it.optInt("parts"), it.optLong("createdAt"))
            }
        }.getOrElse { throw IllegalStateException("컴퓨터가 보낸 것을 읽지 못했어요.") }
    }

    /** 설계 하나를 부품까지 담은 도면(.mpd) 글로 받는다. */
    suspend fun designFile(context: Context, address: String, id: String): String =
        request(context, address, "GET", "/lego/designs/" + URLEncoder.encode(id, "UTF-8"), readTimeoutMs = 60_000)

    /** 목록을 컴퓨터의 「내 부품」으로 보낸다(컴퓨터에서 더할지 바꿀지 고른다). */
    suspend fun sendList(context: Context, address: String, list: LegoList) {
        request(context, address, "POST", "/lego/inventory", body = listJson(list).toString())
    }

    /** 목록의 부품으로 추천([design]이 거짓)이나 설계를 부탁한다. 몇 분 걸려서 부탁 번호만 바로 받는다. */
    suspend fun ask(context: Context, address: String, list: LegoList, design: Boolean, title: String, request: String): String {
        val body = listJson(list).put("kind", if (design) "design" else "ideas").put("title", title).put("request", request)
        val text = try {
            request(context, address, "POST", "/lego/ask", body = body.toString())
        } catch (e: IllegalStateException) {
            // 부탁을 모르는 예전 컴퓨터 앱은 「not found」라고만 답한다.
            if (e.message == "not found") throw IllegalStateException("컴퓨터의 번역 연습 도우미를 새 버전으로 바꿔 주세요.")
            throw e
        }
        return runCatching { JSONObject(text).getString("id") }
            .getOrElse { throw IllegalStateException("컴퓨터가 보낸 것을 읽지 못했어요.") }
    }

    suspend fun answer(context: Context, address: String, askId: String): ClaudeAnswer {
        val text = request(context, address, "GET", "/lego/ask/$askId")
        return runCatching {
            val json = JSONObject(text)
            fun string(from: JSONObject, key: String) = if (from.isNull(key)) "" else from.optString(key)
            val ideas = json.optJSONArray("ideas") ?: JSONArray()
            ClaudeAnswer(
                done = json.getString("state") != "running",
                ideas = List(ideas.length()) { ideas.getJSONObject(it) }.map {
                    ClaudeIdea(string(it, "title"), string(it, "description"), string(it, "difficulty"))
                },
                designId = string(json, "designId").ifEmpty { null },
                problems = if (json.isNull("problems")) null else json.optInt("problems"),
                error = string(json, "error").ifEmpty { null },
            )
        }.getOrElse { throw IllegalStateException("컴퓨터가 보낸 것을 읽지 못했어요.") }
    }

    suspend fun cancelAsk(context: Context, address: String, askId: String) {
        request(context, address, "POST", "/lego/ask/$askId/cancel", body = "{}")
    }

    fun listJson(list: LegoList): JSONObject {
        val items = JSONArray()
        list.items.forEach {
            items.put(JSONObject().put("part", it.id).put("name", it.name).put("color", it.color ?: JSONObject.NULL).put("qty", it.count))
        }
        return JSONObject().put("from", list.name).put("items", items)
    }

    private suspend fun request(
        context: Context,
        address: String,
        method: String,
        path: String,
        body: String? = null,
        readTimeoutMs: Int = 10_000,
    ): String = withContext(Dispatchers.IO) {
        val target = normalize(address)
        if (target.isEmpty()) throw IllegalStateException("컴퓨터 주소를 적어 주세요.")
        val (code, text) = try {
            val connection = URL("http://$target$path").openConnection() as HttpURLConnection
            connection.connectTimeout = 4000
            connection.readTimeout = readTimeoutMs
            connection.requestMethod = method
            try {
                if (body != null) {
                    val bytes = body.toByteArray(Charsets.UTF_8)
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    connection.setFixedLengthStreamingMode(bytes.size)
                    connection.outputStream.use { it.write(bytes) }
                }
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                code to (stream?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty())
            } finally {
                connection.disconnect()
            }
        } catch (e: Exception) {
            Log.w("ComputerLink", "$method $path", e)
            throw ComputerUnreachableException(UNREACHABLE)
        }
        if (code !in 200..299) throw IllegalStateException(text.takeIf { it.isNotBlank() && it.length < 200 } ?: "컴퓨터가 받아 주지 않았어요 ($code).")
        remember(context, target)
        text
    }
}
