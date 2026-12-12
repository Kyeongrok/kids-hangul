package com.kyeongrok.kidshangul

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.util.zip.GZIPInputStream

/** 레고 세트 하나와 들어가는 부품(부품 자리 · 색 번호 · 개수). */
class LegoSet(
    val num: String,
    val name: String,
    val year: Int,
    val parts: IntArray,
    val colors: IntArray,
    val counts: IntArray,
) {
    val pieces = counts.sum()
    val imageUrl get() = "https://cdn.rebrickable.com/media/sets/$num.jpg"
    val pageUrl get() = "https://rebrickable.com/sets/$num/"
}

/** 추천 하나. [have]는 내 부품으로 채울 수 있는 개수. */
data class LegoIdea(val set: LegoSet, val have: Int) {
    val missing get() = set.pieces - have
    val percent get() = have * 100 / set.pieces
}

/**
 * 앱에 넣어 둔 Rebrickable 세트 목록(assets/lego_sets.bin, tools/build_lego_sets.py 로 만든다).
 * [colorNames]는 Rebrickable 색 번호를 아이가 고르는 한글 색 이름으로 바꾼 것.
 */
class LegoSetIndex(val partSlots: Map<String, Int>, val colorNames: Map<Int, String>, val sets: List<LegoSet>) {

    /**
     * 내 부품이 많이 들어가는 세트부터. [matchColor]가 참이면 색까지 같아야 센다.
     * 색을 모르는 부품은 어느 색으로든 쓸 수 있다고 본다.
     */
    fun recommend(items: List<LegoItem>, matchColor: Boolean, limit: Int = 40): List<LegoIdea> {
        val any = HashMap<Int, Int>()           // 부품 자리 → 색 상관없이 쓸 수 있는 개수
        val byColor = HashMap<Long, Int>()      // (부품 자리, 색 이름) → 개수
        for (item in items) {
            val slot = partSlots[item.id] ?: continue
            if (!matchColor || item.color == null) any.merge(slot, item.count, Int::plus)
            else byColor.merge(key(slot, item.color), item.count, Int::plus)
        }
        if (any.isEmpty() && byColor.isEmpty()) return emptyList()

        val ideas = ArrayList<LegoIdea>()
        val usedAny = HashMap<Int, Int>()
        val usedColor = HashMap<Long, Int>()
        for (set in sets) {
            usedAny.clear()
            usedColor.clear()
            var have = 0
            for (i in set.parts.indices) {
                val slot = set.parts[i]
                var need = set.counts[i]
                if (matchColor) {
                    val name = colorNames[set.colors[i]]
                    if (name != null) {
                        val k = key(slot, name)
                        val free = (byColor[k] ?: 0) - (usedColor[k] ?: 0)
                        val take = minOf(free, need)
                        if (take > 0) {
                            usedColor[k] = (usedColor[k] ?: 0) + take
                            have += take
                            need -= take
                        }
                    }
                }
                if (need > 0) {
                    val free = (any[slot] ?: 0) - (usedAny[slot] ?: 0)
                    val take = minOf(free, need)
                    if (take > 0) {
                        usedAny[slot] = (usedAny[slot] ?: 0) + take
                        have += take
                    }
                }
            }
            if (have > 0) ideas += LegoIdea(set, have)
        }
        // 채운 비율 × 쓴 부품 수: 아주 작은 세트만 앞에 오지 않고, 내 부품을 많이 쓰면서 거의 다 만들 수 있는 것이 앞에 온다.
        return ideas.sortedWith(compareByDescending<LegoIdea> { it.have.toDouble() * it.have / it.set.pieces }.thenBy { it.missing })
            .take(limit)
    }

    private fun key(slot: Int, color: String) = slot.toLong() shl 8 or LegoColors.NAMES.indexOf(color).toLong().and(0xFF)

    companion object {
        fun parse(reader: BufferedReader): LegoSetIndex {
            val slots = HashMap<String, Int>()
            val colors = HashMap<Int, String>()
            val sets = ArrayList<LegoSet>()
            reader.forEachLine { line ->
                when {
                    line.startsWith("C|") -> {
                        val f = line.split('|')
                        colors[f[1].toInt()] = LegoColors.name(0xFF000000.toInt() or f[2].toInt(16))
                    }
                    line.startsWith("P|") -> slots[line.substring(2)] = slots.size
                    line.startsWith("S|") -> sets += parseSet(line)
                }
            }
            return LegoSetIndex(slots, colors, sets)
        }

        private fun parseSet(line: String): LegoSet {
            val f = line.split('|', limit = 5)
            val entries = f[4].split(';')
            val parts = IntArray(entries.size)
            val colors = IntArray(entries.size)
            val counts = IntArray(entries.size)
            entries.forEachIndexed { i, entry ->
                val a = entry.indexOf(',')
                val b = entry.indexOf(',', a + 1)
                parts[i] = entry.substring(0, a).toInt()
                colors[i] = entry.substring(a + 1, b).toInt()
                counts[i] = entry.substring(b + 1).toInt()
            }
            return LegoSet(f[1], f[3], f[2].toInt(), parts, colors, counts)
        }
    }
}

object LegoIdeas {
    private const val ASSET = "lego_sets.bin"
    private val lock = Mutex()
    private var index: LegoSetIndex? = null

    /** 처음 한 번만 읽고(1~2초) 그다음부터는 메모리에 둔 것을 쓴다. */
    suspend fun index(context: Context): LegoSetIndex = lock.withLock {
        index ?: withContext(Dispatchers.Default) {
            context.assets.open(ASSET).use { input ->
                LegoSetIndex.parse(GZIPInputStream(input, 1 shl 16).bufferedReader())
            }
        }.also { index = it }
    }
}
