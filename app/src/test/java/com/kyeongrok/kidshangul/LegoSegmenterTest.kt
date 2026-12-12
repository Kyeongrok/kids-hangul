package com.kyeongrok.kidshangul

import org.junit.Assert.assertEquals
import org.junit.Test

class LegoSegmenterTest {
    private val white = 0xFFF4F4F2.toInt()

    private fun image(width: Int, height: Int, vararg blocks: Pair<IntArray, Int>): IntArray {
        val pixels = IntArray(width * height) { white }
        for ((rect, color) in blocks) {
            for (y in rect[1] until rect[3]) for (x in rect[0] until rect[2]) pixels[y * width + x] = color
        }
        return pixels
    }

    @Test
    fun findsSeparatePiecesOnPaper() {
        val red = 0xFFC91A09.toInt()
        val blue = 0xFF0055BF.toInt()
        val pixels = image(200, 120, intArrayOf(20, 20, 60, 40) to red, intArrayOf(120, 60, 170, 100) to blue, intArrayOf(90, 10, 110, 30) to red)
        val pieces = LegoSegmenter.findPieces(pixels, 200, 120)
        assertEquals(3, pieces.size)
        assertEquals(listOf("빨강", "빨강", "파랑"), pieces.map { LegoColors.name(it.color) }.sorted())
    }

    @Test
    fun ignoresGreyShadowAndSpecks() {
        val shadow = 0xFFC8C8C6.toInt()
        val speck = 0xFF202020.toInt()
        val pixels = image(200, 120, intArrayOf(30, 30, 90, 80) to shadow, intArrayOf(150, 50, 152, 52) to speck)
        assertEquals(0, LegoSegmenter.findPieces(pixels, 200, 120).size)
    }

    @Test
    fun touchingPiecesBecomeOne() {
        val yellow = 0xFFF2CD37.toInt()
        val pixels = image(200, 120, intArrayOf(20, 20, 60, 50) to yellow, intArrayOf(60, 20, 100, 50) to yellow)
        assertEquals(1, LegoSegmenter.findPieces(pixels, 200, 120).size)
    }

    @Test
    fun namesCommonBrickColors() {
        assertEquals("빨강", LegoColors.name(0xFFC91A09.toInt()))
        assertEquals("노랑", LegoColors.name(0xFFF2CD37.toInt()))
        assertEquals("초록", LegoColors.name(0xFF237841.toInt()))
        assertEquals("파랑", LegoColors.name(0xFF0055BF.toInt()))
        assertEquals("검정", LegoColors.name(0xFF1B2A34.toInt()))
        assertEquals("하양", LegoColors.name(0xFFF4F4F4.toInt()))
        assertEquals("회색", LegoColors.name(0xFFA0A5A9.toInt()))
        assertEquals("주황", LegoColors.name(0xFFFE8A18.toInt()))
    }
}
