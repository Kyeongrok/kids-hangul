package com.kyeongrok.kidshangul

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URL

/** 같은 Wi-Fi 에서 찾은 컴퓨터. */
data class LegoComputer(val name: String, val host: String, val port: Int)

/** 컴퓨터가 보낸 부품 한 줄. [color]는 LDraw 색 번호, [rgb]는 「#RRGGBB」(모르면 빈칸). */
data class ComputerPart(val part: String, val name: String, val color: Int, val rgb: String, val qty: Int)

/**
 * 컴퓨터(번역 연습 도우미의 「레고 추천」 → 「📱 휴대폰으로 보내기」)에서 「내 부품」을 받아 온다.
 * 컴퓨터는 UDP [DISCOVERY_PORT]로 찾고, HTTP [HTTP_PORT]의 /lego/inventory 에서 받는다.
 */
object LegoFromComputer {
    const val HTTP_PORT = 47810
    private const val DISCOVERY_PORT = 47811
    private const val ASK = "KIDSHANGUL-LEGO?"
    private const val PREFS = "legoFromComputer"
    private const val KEY_HOST = "host"

    /** 받아 온 부품을 담는 목록 이름. 다시 받으면 이 목록을 새것으로 바꾼다. */
    const val LIST_NAME = "컴퓨터의 내 부품"

    fun lastHost(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_HOST, "").orEmpty()

    private fun rememberHost(context: Context, host: String) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_HOST, host).apply()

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
                        ?.let { found[it.host] = it }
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
        return LegoComputer(words.getOrNull(2)?.ifBlank { null } ?: host, host, port)
    }

    /** 적은 주소(「192.168.0.5」, 「192.168.0.5:47810」)에서 받는다. 못 받으면 아이에게 보여 줄 말을 담아 IllegalStateException. */
    suspend fun fetch(context: Context, address: String): List<ComputerPart> = withContext(Dispatchers.IO) {
        val trimmed = address.trim().removePrefix("http://").trimEnd('/')
        if (trimmed.isEmpty()) throw IllegalStateException("컴퓨터 주소를 적어 주세요.")
        val hostPort = if (':' in trimmed) trimmed else "$trimmed:$HTTP_PORT"
        val text = try {
            val connection = URL("http://$hostPort/lego/inventory").openConnection() as HttpURLConnection
            connection.connectTimeout = 4000
            connection.readTimeout = 8000
            try {
                if (connection.responseCode != 200) throw IllegalStateException("컴퓨터가 부품을 주지 않았어요 (${connection.responseCode}).")
                connection.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
            } finally {
                connection.disconnect()
            }
        } catch (e: IllegalStateException) {
            throw e
        } catch (e: Exception) {
            throw IllegalStateException("컴퓨터에 닿지 않아요.\n컴퓨터의 「레고 추천」에서 「📱 휴대폰으로 보내기」를 켰는지, 같은 Wi-Fi인지 봐 주세요.")
        }
        val parts = runCatching { parseInventory(text) }.getOrElse { throw IllegalStateException("컴퓨터가 보낸 것을 읽지 못했어요.") }
        rememberHost(context, trimmed)
        parts
    }

    fun parseInventory(text: String): List<ComputerPart> {
        val items = JSONObject(text).getJSONArray("items")
        return List(items.length()) { items.getJSONObject(it) }.map {
            ComputerPart(
                part = it.getString("part"),
                name = it.optString("name"),
                color = it.optInt("color", -1),
                rgb = it.optString("rgb"),
                qty = it.optInt("qty", 1),
            )
        }.filter { it.part.isNotBlank() && it.qty > 0 }
    }

    /**
     * 목록에 담을 부품으로 바꾼다. 이름·그림은 앱의 Rebrickable 부품표에 있으면 그걸 쓰고,
     * 색은 LDraw 색 값을 아이가 아는 한글 색 이름으로 바꾼다(같은 이름이 된 것은 합친다).
     */
    fun toItems(parts: List<ComputerPart>, index: LegoSetIndex?): List<LegoItem> {
        val known = index?.parts?.associateBy { it.num.lowercase() }.orEmpty()
        val items = parts.map { part ->
            val color = parseRgb(part.rgb)?.let { LegoColors.name(it) }
            val info = known[part.part.lowercase()]
            LegoItem(
                id = info?.num ?: part.part,
                name = info?.name ?: part.name.ifBlank { part.part },
                imageUrl = if (info != null) index!!.pictureUrl(info, color)
                else "https://cdn.rebrickable.com/media/parts/ldraw/${part.color.coerceAtLeast(0)}/${part.part}.png",
                color = color,
                count = part.qty,
            )
        }
        // 한 줄씩 넣으면 처음 보는 것이 맨 앞에 가서 순서가 뒤집히니 거꾸로 넣는다.
        return LegoLists.merge(emptyList(), items.reversed())
    }

    private fun parseRgb(rgb: String): Int? =
        rgb.removePrefix("#").takeIf { it.length == 6 }?.toIntOrNull(16)?.let { 0xFF000000.toInt() or it }
}
