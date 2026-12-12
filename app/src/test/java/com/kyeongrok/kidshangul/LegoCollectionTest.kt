package com.kyeongrok.kidshangul

import org.junit.Assert.assertEquals
import org.junit.Test

class LegoCollectionTest {
    private fun item(id: String, color: String?, count: Int) = LegoItem(id, "Brick $id", "", color, count)

    @Test
    fun sameKindAddsUpCount() {
        val merged = LegoCollection.merge(listOf(item("3001", "빨강", 2)), listOf(item("3001", "빨강", 3)))
        assertEquals(listOf(item("3001", "빨강", 5)), merged)
    }

    @Test
    fun differentColourIsASeparateRowAtTheTop() {
        val merged = LegoCollection.merge(listOf(item("3001", "빨강", 2)), listOf(item("3001", "파랑", 1), item("3003", null, 1)))
        assertEquals(listOf(item("3003", null, 1), item("3001", "파랑", 1), item("3001", "빨강", 2)), merged)
    }
}
