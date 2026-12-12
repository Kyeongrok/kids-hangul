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

    /** LEGO 공식 조립 설명서 페이지. 번호가 숫자인 정식 세트만 있다(판촉 세트 등은 없음). */
    val instructionsUrl: String?
        get() = num.substringBefore('-').takeIf { it.all(Char::isDigit) }
            ?.let { "https://www.lego.com/service/building-instructions/$it" }
}

/** 부품 번호표의 한 부품. [sets]는 이 부품이 들어간 세트 수, [commonColor]는 가장 흔한 색 번호. */
class LegoPartInfo(val num: String, val name: String, val sets: Int, val commonColor: Int)

/** 추천 하나. [have]는 내 부품으로 채울 수 있는 개수. */
data class LegoIdea(val set: LegoSet, val have: Int) {
    val missing get() = set.pieces - have
    val percent get() = have * 100 / set.pieces
}

/**
 * 앱에 넣어 둔 Rebrickable 세트 목록(assets/lego_sets.bin, tools/build_lego_sets.py 로 만든다).
 * [colorNames]는 Rebrickable 색 번호를 아이가 고르는 한글 색 이름으로 바꾼 것.
 */
class LegoSetIndex(
    val partSlots: Map<String, Int>,
    val colorNames: Map<Int, String>,
    val sets: List<LegoSet>,
    val parts: List<LegoPartInfo> = emptyList(),
    /** 한글 색 이름마다 가장 많이 쓰인 (투명이 아닌) Rebrickable 색 번호. 부품 그림을 그 색으로 고를 때 쓴다. */
    val colorIds: Map<String, Int> = emptyMap(),
) {

    /**
     * 부품 번호나 이름으로 찾는다. 번호는 앞부분만 맞아도 되고, 이름은 낱말이 모두 들어 있어야 한다.
     * 「2x4 브릭」처럼 한글 낱말과 크기도 알아듣는다. 많은 세트에 들어간 흔한 부품부터 보여 준다.
     */
    fun search(query: String, limit: Int = 50): List<LegoPartInfo> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        val sizes = SIZE.findAll(q).map { it.groupValues.drop(1).filter(String::isNotEmpty).joinToString(" x ") }.toList()
        val words = SIZE.replace(q, " ").split(' ').filter { it.isNotBlank() }.map { KOREAN_WORDS[it] ?: it }
        val compact = q.replace(" ", "")
        return parts.asSequence()
            .filter { part ->
                if (part.num.lowercase().startsWith(compact)) return@filter true
                val name = part.name.lowercase()
                (sizes.isNotEmpty() || words.isNotEmpty()) &&
                    !name.startsWith("sticker") &&
                    sizes.all { name.contains(it) } && words.all { name.contains(it) }
            }
            // 번호가 똑같은 것, 이름이 찾는 말과 똑같은 것(「Plate 1 x 1」), 그다음 흔한 부품 순.
            .sortedWith(
                compareByDescending<LegoPartInfo> { it.num.equals(compact, ignoreCase = true) }
                    .thenByDescending { tokens(it.name.lowercase()) == (sizes + words).toSet() }
                    .thenByDescending { it.sets }
            )
            .take(limit)
            .toList()
    }

    private fun tokens(name: String): Set<String> {
        val sizes = SIZE.findAll(name).map { it.groupValues.drop(1).filter(String::isNotEmpty).joinToString(" x ") }
        return (sizes + SIZE.replace(name, " ").split(' ').filter { it.isNotBlank() }).toSet()
    }

    /** 부품 그림 주소. 색을 고르면 그 색, 아니면 가장 흔한 색으로 그린 그림. */
    fun pictureUrl(part: LegoPartInfo, color: String?): String {
        val colorId = color?.let { colorIds[it] } ?: part.commonColor
        return "https://cdn.rebrickable.com/media/parts/ldraw/$colorId/${part.num}.png"
    }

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
        /** 「2x4」, 「2 X 4」, 「1×2×3」 같은 크기. 이름에는 「2 x 4」처럼 적혀 있다. */
        private val SIZE = Regex("""(\d+)\s*[x×*]\s*(\d+)(?:\s*[x×*]\s*(\d+))?""")

        private val KOREAN_WORDS = mapOf(
            "브릭" to "brick", "벽돌" to "brick", "블록" to "brick", "플레이트" to "plate", "판" to "plate",
            "타일" to "tile", "경사" to "slope", "슬로프" to "slope", "바퀴" to "wheel", "타이어" to "tire",
            "창문" to "window", "창" to "window", "문" to "door", "아치" to "arch", "둥근" to "round", "원" to "round",
            "경첩" to "hinge", "테크닉" to "technic", "핀" to "pin", "축" to "axle", "빔" to "beam",
            "꽃" to "flower", "나무" to "tree", "잎" to "leaf", "미니피규어" to "minifig", "피규어" to "minifig",
            "머리" to "head", "모자" to "hat", "다리" to "legs", "몸" to "torso", "투명" to "trans", "울타리" to "fence",
            "사다리" to "ladder", "날개" to "wing", "기둥" to "support", "곡선" to "curved", "모서리" to "corner",
        )

        fun parse(reader: BufferedReader): LegoSetIndex {
            val slots = HashMap<String, Int>()
            val colors = HashMap<Int, String>()
            val colorUse = HashMap<String, Pair<Int, Int>>()   // 한글 색 → (색 번호, 쓰인 수)
            val sets = ArrayList<LegoSet>()
            val parts = ArrayList<LegoPartInfo>()
            reader.forEachLine { line ->
                when {
                    line.startsWith("C|") -> {
                        val f = line.split('|')
                        val id = f[1].toInt()
                        val name = LegoColors.name(0xFF000000.toInt() or f[2].toInt(16))
                        colors[id] = name
                        val used = f.getOrNull(4)?.toIntOrNull() ?: 0
                        if (f.getOrNull(3) != "1" && used > (colorUse[name]?.second ?: -1)) colorUse[name] = id to used
                    }
                    line.startsWith("P|") -> {
                        val f = line.split('|', limit = 5)
                        slots[f[1]] = slots.size
                        parts += LegoPartInfo(
                            num = f[1],
                            name = f.getOrNull(4) ?: f[1],
                            sets = f.getOrNull(2)?.toIntOrNull() ?: 0,
                            commonColor = f.getOrNull(3)?.toIntOrNull() ?: 0,
                        )
                    }
                    line.startsWith("S|") -> sets += parseSet(line)
                }
            }
            return LegoSetIndex(slots, colors, sets, parts, colorUse.mapValues { it.value.first })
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
