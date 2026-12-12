package com.kyeongrok.kidshangul

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** 사진 속 부품 하나의 자리(픽셀 좌표)와 평균 색(ARGB). */
data class PieceBox(val left: Int, val top: Int, val right: Int, val bottom: Int, val color: Int) {
    val width get() = right - left
    val height get() = bottom - top
}

/**
 * 단색 바닥(흰 종이 같은)에 펼쳐 놓은 레고를 하나씩 찾는다.
 * 테두리 색을 바닥으로 보고, 바닥과 다른 색 덩어리를 부품 하나로 친다.
 * 부품끼리 닿아 있으면 하나로, 바닥과 색이 비슷한 부품은 놓칠 수 있다.
 */
object LegoSegmenter {
    /** 바닥과 이만큼 다른 색이어야 부품으로 본다(RGB 거리). */
    private const val COLOR_DISTANCE = 60.0

    /** 바닥보다 조금 어두울 뿐 색이 없으면 그림자로 보고 바닥에 넣는다. */
    private const val SHADOW_MIN_BRIGHTNESS = 0.72
    private const val GREY_CHROMA = 28

    /** 너무 많으면 한 장을 알아보는 데 오래 걸린다. 큰 것부터 이만큼만 센다. */
    const val MAX_PIECES = 30

    fun findPieces(pixels: IntArray, width: Int, height: Int): List<PieceBox> {
        val total = width * height
        val background = borderMedian(pixels, width, height)
        val foreground = BooleanArray(total) { isPiece(pixels[it], background) }
        // 부품 위 반짝이는 곳이나 돌기 그림자로 한 부품이 쪼개지지 않게 한 칸씩 넓힌다.
        val grown = dilate(foreground, width, height)

        val minArea = max(24, total / 2500)
        val maxArea = total / 2
        val visited = BooleanArray(total)
        val queue = IntArray(total)
        val pieces = mutableListOf<Pair<Int, PieceBox>>()
        for (start in 0 until total) {
            if (!grown[start] || visited[start]) continue
            var head = 0
            var tail = 0
            queue[tail++] = start
            visited[start] = true
            var left = width; var top = height; var right = 0; var bottom = 0
            var red = 0L; var green = 0L; var blue = 0L; var colored = 0
            while (head < tail) {
                val index = queue[head++]
                val x = index % width
                val y = index / width
                left = min(left, x); right = max(right, x)
                top = min(top, y); bottom = max(bottom, y)
                if (foreground[index]) {
                    val pixel = pixels[index]
                    red += (pixel shr 16) and 0xFF; green += (pixel shr 8) and 0xFF; blue += pixel and 0xFF
                    colored++
                }
                if (x > 0) tail = visit(index - 1, grown, visited, queue, tail)
                if (x < width - 1) tail = visit(index + 1, grown, visited, queue, tail)
                if (y > 0) tail = visit(index - width, grown, visited, queue, tail)
                if (y < height - 1) tail = visit(index + width, grown, visited, queue, tail)
            }
            val area = tail
            if (area < minArea || area > maxArea || colored == 0) continue
            val color = (0xFF shl 24) or ((red / colored).toInt() shl 16) or ((green / colored).toInt() shl 8) or (blue / colored).toInt()
            pieces += area to PieceBox(left, top, right + 1, bottom + 1, color)
        }
        return pieces.sortedByDescending { it.first }.take(MAX_PIECES).map { it.second }
            // 위에서 아래, 왼쪽에서 오른쪽으로 번호를 매기기 좋게 늘어놓는다.
            .sortedWith(compareBy({ it.top / max(1, height / 8) }, { it.left }))
    }

    private fun visit(index: Int, grown: BooleanArray, visited: BooleanArray, queue: IntArray, tail: Int): Int {
        if (!grown[index] || visited[index]) return tail
        visited[index] = true
        queue[tail] = index
        return tail + 1
    }

    private fun isPiece(pixel: Int, background: Int): Boolean {
        val r = (pixel shr 16) and 0xFF; val g = (pixel shr 8) and 0xFF; val b = pixel and 0xFF
        val br = (background shr 16) and 0xFF; val bg = (background shr 8) and 0xFF; val bb = background and 0xFF
        val dr = (r - br).toDouble(); val dg = (g - bg).toDouble(); val db = (b - bb).toDouble()
        if (sqrt(dr * dr + dg * dg + db * db) <= COLOR_DISTANCE) return false
        val chroma = maxOf(r, g, b) - minOf(r, g, b)
        val backgroundChroma = maxOf(br, bg, bb) - minOf(br, bg, bb)
        val brightness = (r + g + b).toDouble() / max(1, br + bg + bb)
        val shadow = chroma < GREY_CHROMA && backgroundChroma < GREY_CHROMA && brightness in SHADOW_MIN_BRIGHTNESS..1.0
        return !shadow
    }

    /** 테두리 픽셀의 채널별 가운데 값. 테두리에 부품이 조금 걸쳐도 바닥색이 흔들리지 않는다. */
    private fun borderMedian(pixels: IntArray, width: Int, height: Int): Int {
        val border = buildList {
            for (x in 0 until width) { add(pixels[x]); add(pixels[(height - 1) * width + x]) }
            for (y in 0 until height) { add(pixels[y * width]); add(pixels[y * width + width - 1]) }
        }
        fun median(shift: Int) = border.map { (it shr shift) and 0xFF }.sorted()[border.size / 2]
        return (0xFF shl 24) or (median(16) shl 16) or (median(8) shl 8) or median(0)
    }

    private fun dilate(mask: BooleanArray, width: Int, height: Int): BooleanArray {
        val result = BooleanArray(mask.size)
        for (y in 0 until height) for (x in 0 until width) {
            if (!mask[y * width + x]) continue
            for (dy in -1..1) for (dx in -1..1) {
                val nx = x + dx; val ny = y + dy
                if (nx in 0 until width && ny in 0 until height) result[ny * width + nx] = true
            }
        }
        return result
    }
}

/** 레고에 흔한 색을 아이가 아는 이름으로 부른다. 조명에 따라 조금 틀릴 수 있다. */
object LegoColors {
    fun name(color: Int): String {
        val r = ((color shr 16) and 0xFF) / 255f
        val g = ((color shr 8) and 0xFF) / 255f
        val b = (color and 0xFF) / 255f
        val maximum = maxOf(r, g, b)
        val minimum = minOf(r, g, b)
        val value = maximum
        val saturation = if (maximum == 0f) 0f else (maximum - minimum) / maximum
        val hue = when {
            maximum == minimum -> 0f
            maximum == r -> (60 * ((g - b) / (maximum - minimum)) + 360) % 360
            maximum == g -> 60 * ((b - r) / (maximum - minimum)) + 120
            else -> 60 * ((r - g) / (maximum - minimum)) + 240
        }
        return when {
            value < 0.22f -> "검정"
            saturation < 0.18f -> if (value > 0.78f) "하양" else "회색"
            hue in 20f..55f && saturation < 0.45f && value > 0.6f -> "베이지"
            (hue < 40f || hue >= 340f) && value < 0.5f -> "갈색"
            hue < 12f || hue >= 340f -> if (saturation < 0.5f && value > 0.7f) "분홍" else "빨강"
            hue < 40f -> "주황"
            hue < 68f -> "노랑"
            hue < 95f -> "연두"
            hue < 165f -> "초록"
            hue < 200f -> "하늘"
            hue < 255f -> "파랑"
            hue < 290f -> "보라"
            else -> "분홍"
        }
    }

    /** 결과 화면에 그릴 대표 색. */
    fun swatch(name: String): Long = when (name) {
        "빨강" -> 0xFFD01012
        "주황" -> 0xFFFE8A18
        "노랑" -> 0xFFF2CD37
        "연두" -> 0xFFBBE90B
        "초록" -> 0xFF00852B
        "하늘" -> 0xFF5A93DB
        "파랑" -> 0xFF0055BF
        "보라" -> 0xFF81007B
        "분홍" -> 0xFFFC97AC
        "갈색" -> 0xFF583927
        "베이지" -> 0xFFE4CD9E
        "검정" -> 0xFF1B2A34
        "하양" -> 0xFFFFFFFF
        else -> 0xFFA0A5A9
    }
}
