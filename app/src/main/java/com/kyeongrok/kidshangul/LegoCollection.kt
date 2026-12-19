package com.kyeongrok.kidshangul

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** 목록에 담은 부품 한 줄. 같은 부품이라도 색이 다르면 따로 센다. */
data class LegoItem(val id: String, val name: String, val imageUrl: String, val color: String?, val count: Int) {
    fun sameKind(other: LegoItem) = id == other.id && color == other.color
}

/** 음악 앱의 플레이리스트처럼 이름을 붙여 부품을 모아 두는 목록. */
data class LegoList(val id: String, val name: String, val items: List<LegoItem>) {
    val total get() = items.sumOf { it.count }
}

/** 아이가 만든 레고 부품 목록들. 이 기기에만 저장한다. */
object LegoLists {
    private const val PREFS = "legoCollection"
    private const val KEY_LISTS = "lists"

    /** 1.2.0의 하나뿐이던 「내 목록」. 처음 읽을 때 「내 레고」 목록으로 옮긴다. */
    private const val KEY_OLD_ITEMS = "items"
    const val FIRST_LIST_NAME = "내 레고"

    fun load(context: Context): List<LegoList> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.getString(KEY_LISTS, null)?.let { text ->
            return runCatching { parseLists(JSONArray(text)) }.getOrDefault(emptyList())
        }
        val old = prefs.getString(KEY_OLD_ITEMS, null)
            ?.let { runCatching { parseItems(JSONArray(it)) }.getOrNull() }
            .orEmpty()
        val lists = if (old.isEmpty()) emptyList() else listOf(LegoList(newId(), FIRST_LIST_NAME, old))
        save(context, lists)
        prefs.edit().remove(KEY_OLD_ITEMS).apply()
        return lists
    }

    /** 새 목록을 맨 앞에 만든다. 만든 목록과 바뀐 전체를 돌려준다. */
    fun create(context: Context, name: String): Pair<LegoList, List<LegoList>> {
        val list = LegoList(newId(), name.trim().ifEmpty { FIRST_LIST_NAME }, emptyList())
        val lists = listOf(list) + load(context)
        save(context, lists)
        return list to lists
    }

    /** 이름이 [name]인 목록의 부품을 [items]로 바꾼다. 없으면 맨 앞에 만든다. 그 목록 id 와 바뀐 전체를 돌려준다. */
    fun replace(context: Context, name: String, items: List<LegoItem>): Pair<String, List<LegoList>> {
        val lists = load(context)
        val existing = lists.find { it.name == name }
        val result = if (existing != null) lists.map { if (it.id == existing.id) it.copy(items = items) else it }
        else listOf(LegoList(newId(), name, items)) + lists
        save(context, result)
        return (existing?.id ?: result.first().id) to result
    }

    fun rename(context: Context, listId: String, name: String): List<LegoList> =
        update(context, listId) { it.copy(name = name.trim().ifEmpty { it.name }) }

    fun delete(context: Context, listId: String): List<LegoList> =
        load(context).filterNot { it.id == listId }.also { save(context, it) }

    fun add(context: Context, listId: String, additions: List<LegoItem>): List<LegoList> =
        update(context, listId) { it.copy(items = merge(it.items, additions)) }

    /** 개수를 바꾼다. 0개가 되면 목록에서 뺀다. */
    fun setCount(context: Context, listId: String, item: LegoItem, count: Int): List<LegoList> =
        update(context, listId) { list ->
            list.copy(items = list.items.mapNotNull { if (it.sameKind(item)) it.copy(count = count).takeIf { count > 0 } else it })
        }

    /** 다른 앱으로 보낼 글. 한 줄에 부품 하나: 「부품 번호  이름 · 색 · 개수」. */
    fun shareText(list: LegoList): String = buildString {
        append("${list.name} (${list.items.size}가지 · 모두 ${list.total}개)")
        list.items.forEach { item ->
            append("\n${item.id}  ${item.name}")
            item.color?.let { append(" · $it") }
            append(" · ${item.count}개")
        }
    }

    /** 목록 안 찾기: 낱말마다 부품 이름·번호·색 중 하나에 들어 있으면 맞는다. 「2x4」는 「2 x 4」로 본다. */
    fun matches(item: LegoItem, query: String): Boolean {
        val words = query.lowercase().replace(Regex("""(\d)\s*[x×*]\s*(\d)"""), "$1 x $2").trim()
        if (words.isEmpty()) return true
        val text = "${item.name} ${item.id} ${item.color.orEmpty()}".lowercase()
        return Regex("""\d+ x \d+|\S+""").findAll(words).all { text.contains(it.value) }
    }

    /** 색을 바꾼다. 같은 부품이 그 색으로 이미 있으면 하나로 합친다. */
    fun setColor(context: Context, listId: String, item: LegoItem, color: String): List<LegoList> =
        update(context, listId) { it.copy(items = recolor(it.items, item, color)) }

    fun recolor(items: List<LegoItem>, item: LegoItem, color: String): List<LegoItem> {
        val index = items.indexOfFirst { it.sameKind(item) }
        if (index < 0) return items
        val changed = items[index].copy(color = color)
        val same = items.indexOfFirst { it.sameKind(changed) }
        if (same == index) return items
        val result = items.toMutableList()
        if (same >= 0) {
            result[same] = result[same].copy(count = result[same].count + changed.count)
            result.removeAt(index)
        } else {
            result[index] = changed
        }
        return result
    }

    /** 이미 있는 부품·색이면 개수만 늘리고, 처음 보는 것은 맨 앞에 넣는다. */
    fun merge(items: List<LegoItem>, additions: List<LegoItem>): List<LegoItem> {
        val result = items.toMutableList()
        for (addition in additions) {
            val index = result.indexOfFirst { it.sameKind(addition) }
            if (index >= 0) result[index] = result[index].copy(count = result[index].count + addition.count)
            else result.add(0, addition)
        }
        return result
    }

    private fun update(context: Context, listId: String, change: (LegoList) -> LegoList): List<LegoList> =
        load(context).map { if (it.id == listId) change(it) else it }.also { save(context, it) }

    private fun newId() = UUID.randomUUID().toString()

    private fun parseLists(array: JSONArray): List<LegoList> = List(array.length()) { array.getJSONObject(it) }.map {
        LegoList(it.getString("id"), it.optString("name"), parseItems(it.optJSONArray("items") ?: JSONArray()))
    }

    private fun parseItems(array: JSONArray): List<LegoItem> = List(array.length()) { array.getJSONObject(it) }.map {
        LegoItem(
            id = it.getString("id"),
            name = it.optString("name"),
            imageUrl = it.optString("imageUrl"),
            color = if (it.isNull("color")) null else it.optString("color"),
            count = it.optInt("count", 1),
        )
    }

    private fun save(context: Context, lists: List<LegoList>) {
        val array = JSONArray()
        lists.forEach { list ->
            val items = JSONArray()
            list.items.forEach {
                items.put(
                    JSONObject()
                        .put("id", it.id)
                        .put("name", it.name)
                        .put("imageUrl", it.imageUrl)
                        .put("color", it.color ?: JSONObject.NULL)
                        .put("count", it.count)
                )
            }
            array.put(JSONObject().put("id", list.id).put("name", list.name).put("items", items))
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_LISTS, array.toString()).apply()
    }
}
