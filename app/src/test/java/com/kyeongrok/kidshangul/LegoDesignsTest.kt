package com.kyeongrok.kidshangul

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LegoDesignsTest {
    @Test
    fun packedDesignCountsOnlyTheMainModel() {
        val text = """
            0 FILE model.ldr
            0 Small House
            0 !COLOUR Red CODE 4 VALUE #C91A09 EDGE #333333
            0 Name: model.ldr
            1 4 0 0 0 1 0 0 0 1 0 0 0 1 3001.dat
            0 STEP
            1 4 0 -24 0 1 0 0 0 1 0 0 0 1 3001.dat
            0 NOFILE
            0 FILE 3001.dat
            0 Brick  2 x  4
            1 16 0 0 0 1 0 0 0 1 0 0 0 1 parts/s/3001s01.dat
            0 NOFILE
            0 FILE parts/s/3001s01.dat
            4 16 -40 0 -20 -40 24 -20 40 24 -20 40 0 -20
        """.trimIndent()
        val parsed = LegoDesigns.parse(text)
        assertEquals("Small House", parsed.name)
        assertEquals(2, parsed.parts)
        assertTrue(parsed.packed)
    }

    @Test
    fun plainLdrIsNotPacked() {
        val parsed = LegoDesigns.parse("0 Name: model.ldr\r\n1 4 0 0 0 1 0 0 0 1 0 0 0 1 3001.dat\r\n")
        assertNull(parsed.name)
        assertEquals(1, parsed.parts)
        assertFalse(parsed.packed)
    }

    @Test
    fun otherFilesAreNotDesigns() {
        assertEquals(0, LegoDesigns.parse("hello\nworld").parts)
    }
}
