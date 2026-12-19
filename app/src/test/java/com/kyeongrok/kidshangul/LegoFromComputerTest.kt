package com.kyeongrok.kidshangul

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LegoFromComputerTest {
    @Test
    fun readsDiscoveryReply() {
        assertEquals(LegoComputer("DESKTOP-1", "192.168.0.5", 47810), LegoFromComputer.parseReply("TEH-LEGO 47810 DESKTOP-1", "192.168.0.5"))
        assertEquals(LegoComputer("192.168.0.5", "192.168.0.5", 47810), LegoFromComputer.parseReply("TEH-LEGO 47810", "192.168.0.5"))
        assertNull(LegoFromComputer.parseReply("HELLO 1 2", "192.168.0.5"))
    }

    @Test
    fun turnsLdrawColoursIntoKoreanNamesAndMergesSameName() {
        val items = LegoFromComputer.toItems(
            listOf(
                ComputerPart("3001", "Brick 2 x 4", 4, "#C91A09", 3),
                ComputerPart("3001", "Brick 2 x 4", 320, "#720E0F", 1),  // Dark Red → 갈색
                ComputerPart("3020", "Plate 2 x 4", 4, "#C91A09", 2),
                ComputerPart("3020", "Plate 2 x 4", 25, "#D67923", 1),   // 주황
                ComputerPart("3003", "", 99999, "", 5),                    // 색 모름
            ),
            index = null,
        )
        assertEquals(listOf("3001", "3001", "3020", "3020", "3003"), items.map { it.id })
        assertEquals(listOf("빨강", "갈색", "빨강", "주황", null), items.map { it.color })
        assertEquals("3003", items.last().name)
        assertEquals(5, items.last().count)
    }
}
