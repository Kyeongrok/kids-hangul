package com.kyeongrok.kidshangul

import org.junit.Assert.assertEquals
import org.junit.Test

class LegoCollectionTest {
    private fun item(id: String, color: String?, count: Int) = LegoItem(id, "Brick $id", "", color, count)

    @Test
    fun sameKindAddsUpCount() {
        val merged = LegoLists.merge(listOf(item("3001", "빨강", 2)), listOf(item("3001", "빨강", 3)))
        assertEquals(listOf(item("3001", "빨강", 5)), merged)
    }

    @Test
    fun differentColourIsASeparateRowAtTheTop() {
        val merged = LegoLists.merge(listOf(item("3001", "빨강", 2)), listOf(item("3001", "파랑", 1), item("3003", null, 1)))
        assertEquals(listOf(item("3003", null, 1), item("3001", "파랑", 1), item("3001", "빨강", 2)), merged)
    }

    @Test
    fun recolorMergesWithSamePartOfThatColor() {
        val red = LegoItem("3001", "Brick 2 x 4", "", "빨강", 2)
        val blue = red.copy(color = "파랑", count = 3)
        val plate = LegoItem("3024", "Plate 1 x 1", "", null, 1)
        val items = listOf(red, blue, plate)

        assertEquals(listOf(red.copy(color = "초록"), blue, plate), LegoLists.recolor(items, red, "초록"))
        assertEquals(listOf(blue.copy(count = 5), plate), LegoLists.recolor(items, red, "파랑"))
        assertEquals(listOf(red, blue, plate.copy(color = "하양")), LegoLists.recolor(items, plate, "하양"))
        assertEquals(items, LegoLists.recolor(items, red, "빨강"))
    }

    @Test
    fun shareTextListsPartNumbers() {
        val list = LegoList(
            "L1", "내 레고",
            listOf(LegoItem("3001", "Brick 2 x 4", "", "빨강", 2), LegoItem("3024", "Plate 1 x 1", "", null, 1)),
        )
        assertEquals(
            "내 레고 (2가지 · 모두 3개)\n3001  Brick 2 x 4 · 빨강 · 2개\n3024  Plate 1 x 1 · 1개",
            LegoLists.shareText(list),
        )
    }

    @Test
    fun filterMatchesNameNumberAndColour() {
        val red = LegoItem("3001", "Brick 2 x 4", "", "빨강", 2)
        assertEquals(true, LegoLists.matches(red, ""))
        assertEquals(true, LegoLists.matches(red, "2x4"))
        assertEquals(true, LegoLists.matches(red, "brick 빨강"))
        assertEquals(true, LegoLists.matches(red, "300"))
        assertEquals(false, LegoLists.matches(red, "plate"))
        assertEquals(false, LegoLists.matches(red, "brick 파랑"))
    }
}
