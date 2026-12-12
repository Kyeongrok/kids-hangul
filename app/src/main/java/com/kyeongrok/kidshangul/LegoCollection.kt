package com.kyeongrok.kidshangul

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** 내 목록에 담은 부품 한 줄. 같은 부품이라도 색이 다르면 따로 센다. */
data class LegoItem(val id: String, val name: String, val imageUrl: String, val color: String?, val count: Int) {
    fun sameKind(other: LegoItem) = id == other.id && color == other.color
}

/** 아이가 모은 레고 부품 목록. 이 기기에만 저장한다. */
object LegoCollection {
    private const val PREFS = "legoCollection"
    private const val KEY = "items"

    fun load(context: Context): List<LegoItem> {
        val text = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(text)
            List(array.length()) { array.getJSONObject(it) }.map {
                LegoItem(
                    id = it.getString("id"),
                    name = it.optString("name"),
                    imageUrl = it.optString("imageUrl"),
                    color = if (it.isNull("color")) null else it.optString("color"),
                    count = it.optInt("count", 1),
                )
            }
        }.getOrDefault(emptyList())
    }

    /** 담고 나서의 목록을 돌려준다. */
    fun add(context: Context, additions: List<LegoItem>): List<LegoItem> =
        merge(load(context), additions).also { save(context, it) }

    /** 개수를 바꾼다. 0개가 되면 목록에서 뺀다. */
    fun setCount(context: Context, item: LegoItem, count: Int): List<LegoItem> {
        val items = load(context).mapNotNull { if (it.sameKind(item)) it.copy(count = count).takeIf { count > 0 } else it }
        save(context, items)
        return items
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

    private fun save(context: Context, items: List<LegoItem>) {
        val array = JSONArray()
        items.forEach {
            array.put(
                JSONObject()
                    .put("id", it.id)
                    .put("name", it.name)
                    .put("imageUrl", it.imageUrl)
                    .put("color", it.color ?: JSONObject.NULL)
                    .put("count", it.count)
            )
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, array.toString()).apply()
    }
}
