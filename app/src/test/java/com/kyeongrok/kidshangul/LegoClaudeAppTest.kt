package com.kyeongrok.kidshangul

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LegoClaudeAppTest {
    private val list = LegoList(
        "a", "내 레고",
        listOf(
            LegoItem("3001", "Brick 2 x 4", "", "빨강", 4),
            LegoItem("3020", "Plate 2 x 4", "", null, 2),
        ),
    )

    @Test
    fun promptHasEveryPartAndTheWish() {
        val text = LegoClaudeApp.prompt(list, " 불 뿜는 공룡 ")
        assertTrue(text.contains("만들고 싶은 것: 불 뿜는 공룡\n"))
        assertTrue(text.contains("내 부품 6개"))
        assertTrue(text.contains("3001 · Brick 2 x 4 · 빨강 · 4개"))
        assertTrue(text.contains("3020 · Plate 2 x 4 · 색 모름 · 2개"))
    }

    @Test
    fun promptLeavesOutAnEmptyWish() {
        assertFalse(LegoClaudeApp.prompt(list, " ").contains("만들고 싶은 것"))
    }
}
