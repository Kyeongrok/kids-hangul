package com.kyeongrok.kidshangul

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.GZIPInputStream

class LegoIdeasTest {
    private val index = LegoSetIndex.parse(
        """
        # test
        C|4|C91A09|0
        C|1|0055BF|0
        P|3001
        P|3024
        S|small-1|2020|Small|0,4,2;1,1,2
        S|big-1|2021|Big|0,4,4;0,1,4;1,4,10
        """.trimIndent().reader().buffered()
    )

    private fun item(id: String, color: String?, count: Int) = LegoItem(id, id, "", color, count)

    @Test
    fun ranksSetsByHowMuchMyPartsFill() {
        val mine = listOf(item("3001", "빨강", 2), item("3024", "파랑", 2))
        val ideas = index.recommend(mine, matchColor = true)
        assertEquals(listOf("small-1" to 4, "big-1" to 2), ideas.map { it.set.num to it.have })
        assertEquals(0, ideas[0].missing)
        assertEquals(11, ideas[1].percent)
    }

    @Test
    fun shapeOnlyIgnoresColourAndUnknownColourMatchesAny() {
        val mine = listOf(item("3001", "초록", 3), item("3024", null, 5), item("9999", "빨강", 1))
        // 모양만: 3001 3개(4+4 중) + 3024 5개(10 중) = 8
        assertEquals(8, index.recommend(mine, matchColor = false).first { it.set.num == "big-1" }.have)
        // 색까지: 초록 3001은 안 맞고, 색 모르는 3024 5개만 맞는다.
        assertEquals(5, index.recommend(mine, matchColor = true).first { it.set.num == "big-1" }.have)
    }

    @Test
    fun readsBundledSetFile() {
        val file = File("src/main/assets/lego_sets.bin")
        val started = System.currentTimeMillis()
        val real = LegoSetIndex.parse(GZIPInputStream(file.inputStream()).bufferedReader())
        val parsed = System.currentTimeMillis() - started
        assertTrue(real.sets.size > 10_000)
        assertEquals("빨강", real.colorNames[4])
        val mine = listOf(item("3001", "빨강", 4), item("3003", "노랑", 6), item("3024", "하양", 8), item("3710", "파랑", 4))
        val t = System.currentTimeMillis()
        val ideas = real.recommend(mine, matchColor = false)
        println("IDEAS parse=${parsed}ms recommend=${System.currentTimeMillis() - t}ms")
        ideas.take(5).forEach { println("IDEA ${it.set.num} ${it.set.name} ${it.have}/${it.set.pieces}") }
        assertTrue(ideas.isNotEmpty())
    }

    @Test
    fun searchesBundledPartsByNumberNameAndKoreanWords() {
        val real = LegoSetIndex.parse(GZIPInputStream(File("src/main/assets/lego_sets.bin").inputStream()).bufferedReader())
        assertEquals("Brick 2 x 4", real.search("3001").first().name)
        assertEquals("3001", real.search("2x4 브릭").first().num)
        assertEquals("3024", real.search("1 X 1 플레이트").first().num)
        assertTrue(real.search("경사").all { it.name.contains("Slope", ignoreCase = true) })
        assertTrue(real.search("없는부품이름").isEmpty())
        val brick = real.search("3001").first()
        assertEquals("https://cdn.rebrickable.com/media/parts/ldraw/4/3001.png", real.pictureUrl(brick, "빨강"))
        listOf("2x4 브릭", "경사", "바퀴", "1x2 타일").forEach { q ->
            println("SEARCH $q -> " + real.search(q).take(3).joinToString { "${it.num} ${it.name}" })
        }
    }
}
