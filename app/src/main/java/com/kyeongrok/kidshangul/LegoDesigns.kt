package com.kyeongrok.kidshangul

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** 컴퓨터(번역 연습 도우미의 「레고 추천」)에서 만든 레고 도면 하나. 파일은 앱 안에 따로 둔다. */
data class LegoDesign(val id: String, val name: String, val parts: Int, val createdAt: Long)

/** 도면 파일을 읽어 알아낸 것. */
data class ParsedDesign(val name: String?, val parts: Int, val packed: Boolean)

/**
 * 「내 도면」. 부품까지 한 파일에 담긴 LDraw 도면(.mpd)을 불러와 이 기기에 둔다.
 * 부품 라이브러리(140MB)를 앱에 넣을 수 없어서, 부품이 담기지 않은 .ldr 은 받지 않는다.
 */
object LegoDesigns {
    private const val PREFS = "legoDesigns"
    private const val KEY = "designs"

    /** 너무 큰 파일은 도면이 아니라고 본다. */
    private const val MAX_BYTES = 20L * 1024 * 1024

    fun load(context: Context): List<LegoDesign> {
        val text = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(text)
            List(array.length()) { array.getJSONObject(it) }.map {
                LegoDesign(it.getString("id"), it.optString("name"), it.optInt("parts"), it.optLong("createdAt"))
            }
        }.getOrDefault(emptyList())
    }

    fun file(context: Context, design: LegoDesign): File = dir(context).resolve("${design.id}.mpd")

    fun read(context: Context, design: LegoDesign): String? = runCatching { file(context, design).readText() }.getOrNull()

    /** 고른 파일을 불러와 맨 앞에 넣는다. 도면이 아니면 아이에게 보여 줄 말을 담아 IllegalStateException. */
    fun import(context: Context, uri: Uri): List<LegoDesign> {
        val resolver = context.contentResolver
        var displayName: String? = null
        var size = -1L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                displayName = cursor.getString(0)
                if (!cursor.isNull(1)) size = cursor.getLong(1)
            }
        }
        if (size > MAX_BYTES) throw IllegalStateException("파일이 너무 커요. 레고 도면이 맞나요?")
        val text = resolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
            ?: throw IllegalStateException("파일을 열지 못했어요.")
        return importText(context, text, displayName?.substringBeforeLast('.'))
    }

    /** 도면 글을 맨 앞에 넣는다. [fallbackName]은 도면 안에 이름이 없을 때. 도면이 아니면 IllegalStateException. */
    fun importText(context: Context, text: String, fallbackName: String?): List<LegoDesign> {
        val parsed = parse(text)
        if (parsed.parts == 0) throw IllegalStateException("레고 도면이 아니에요. 컴퓨터에서 만든 .mpd 파일을 골라 주세요.")
        if (!parsed.packed) throw IllegalStateException("부품이 담긴 도면이 아니에요.\n컴퓨터의 「레고 추천」에서 「휴대폰용 도면 저장」으로 만든 .mpd 파일을 골라 주세요.")

        val name = parsed.name ?: fallbackName?.takeIf { it.isNotBlank() } ?: "레고 도면"
        val design = LegoDesign(UUID.randomUUID().toString(), name.take(40), parsed.parts, System.currentTimeMillis())
        file(context, design).writeText(text)
        return (listOf(design) + load(context)).also { save(context, it) }
    }

    fun rename(context: Context, id: String, name: String): List<LegoDesign> =
        load(context).map { if (it.id == id) it.copy(name = name.trim().ifEmpty { it.name }) else it }.also { save(context, it) }

    fun delete(context: Context, id: String): List<LegoDesign> {
        dir(context).resolve("$id.mpd").delete()
        return load(context).filterNot { it.id == id }.also { save(context, it) }
    }

    /**
     * 도면 이름(맨 처음 설명 줄), 본 모델의 부품 수, 부품 파일이 같이 담겼는지.
     * 본 모델은 첫 「0 FILE」부터 다음 「0 FILE」(또는 「0 NOFILE」)까지다.
     */
    fun parse(text: String): ParsedDesign {
        val lines = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        var index = 0
        val startsWithFile = lines.firstOrNull()?.startsWith("0 FILE ") == true
        if (startsWithFile) index = 1
        var name: String? = null
        var parts = 0
        while (index < lines.size) {
            val line = lines[index]
            if (line.startsWith("0 FILE ") || line == "0 NOFILE") break
            if (line.startsWith("1 ")) parts++
            else if (name == null && line.startsWith("0 ")) {
                val rest = line.removePrefix("0 ").trim()
                val meta = rest.startsWith("!") || rest.startsWith("//") ||
                    listOf("Name:", "Author:", "STEP", "BFC", "FILE", "NOFILE", "ROTSTEP").any { rest.startsWith(it) }
                if (!meta && rest.isNotEmpty()) name = rest
            }
            index++
        }
        val embedded = lines.count { it.startsWith("0 FILE ") } - (if (startsWithFile) 1 else 0)
        return ParsedDesign(name, parts, packed = embedded > 0)
    }

    private fun dir(context: Context) = context.filesDir.resolve("lego-designs").apply { mkdirs() }

    private fun save(context: Context, designs: List<LegoDesign>) {
        val array = JSONArray()
        designs.forEach {
            array.put(JSONObject().put("id", it.id).put("name", it.name).put("parts", it.parts).put("createdAt", it.createdAt))
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, array.toString()).apply()
    }
}
