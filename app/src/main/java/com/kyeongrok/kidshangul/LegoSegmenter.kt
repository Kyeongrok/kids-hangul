package com.kyeongrok.kidshangul

import kotlin.math.abs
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
 * 바닥과 색이 다른 곳과 윤곽(밝기가 갑자기 바뀌는 곳)을 함께 본다. 흰 바닥 위 흰 부품은 색이 비슷해도
 * 옆면·돌기·바닥에 닿는 선이 또렷해서 윤곽으로 잡히고, 그림자는 가장자리가 흐려서 잡히지 않는다.
 * 부품끼리 닿아 있으면 하나로 센다.
 */
object LegoSegmenter {
    /** 바닥과 이만큼 다른 색이어야 부품으로 본다(RGB 거리). */
    private const val COLOR_DISTANCE = 60.0

    /**
     * 바닥보다 어두울 뿐 색이 없으면 그림자로 보고 바닥에 넣는다. 회색·흰 부품도 여기 들지만
     * 그런 부품은 또렷한 윤곽으로 따로 찾으니 괜찮다. 검정·진회색 부품은 이보다 어두워 색으로 잡힌다.
     */
    private const val SHADOW_MIN_BRIGHTNESS = 0.5
    private const val GREY_CHROMA = 28

    /** 두 칸 건너 밝기 차이가 이보다 크면 윤곽으로 본다. 종이 결이나 흐린 그림자 가장자리는 이보다 작다. */
    private const val EDGE_STEP = 16

    /** 너무 많으면 한 장을 알아보는 데 오래 걸린다. 큰 것부터 이만큼만 센다. */
    const val MAX_PIECES = 30

    fun findPieces(pixels: IntArray, width: Int, height: Int): List<PieceBox> {
        val total = width * height
        val background = borderMedian(pixels, width, height)
        val colored = BooleanArray(total) { isPiece(pixels[it], background) }
        val edges = edges(pixels, width, height)
        val raw = BooleanArray(total) { colored[it] || edges[it] }
        // 윤곽 사이 틈을 메우고, 윤곽으로 둘러싸인 안쪽(흰 부품의 윗면)을 채운다.
        val closed = dilate(dilate(raw, width, height), width, height)
        val solid = fillHoles(closed, width, height)

        val minArea = max(24, total / 2500)
        val maxArea = total / 2
        val visited = BooleanArray(total)
        val queue = IntArray(total)
        val blobs = mutableListOf<Blob>()
        for (start in 0 until total) {
            if (!solid[start] || visited[start]) continue
            var head = 0
            var tail = 0
            queue[tail++] = start
            visited[start] = true
            val blob = Blob(width, height)
            while (head < tail) {
                val index = queue[head++]
                val x = index % width
                val y = index / width
                blob.add(
                    x, y, pixels[index], colored[index], raw[index],
                    // 색을 낼 때는 넓히면서 붙은 둘레는 빼고 윤곽과 그 안쪽만 본다.
                    isCore = raw[index] || !closed[index],
                )
                if (x > 0) tail = visit(index - 1, solid, visited, queue, tail)
                if (x < width - 1) tail = visit(index + 1, solid, visited, queue, tail)
                if (y > 0) tail = visit(index - width, solid, visited, queue, tail)
                if (y < height - 1) tail = visit(index + width, solid, visited, queue, tail)
            }
            blobs += blob
        }
        // 윤곽이 끊겨 한 부품이 여러 조각이 되면 가까운 조각끼리 합친다.
        val merged = mergeNearby(blobs, max(2, max(width, height) / 100))
        // 크기는 넓히기 전 픽셀로 잰다. 넓힌 뒤로 재면 작은 티끌도 부품만큼 커진다.
        return merged.filter { it.marked >= minArea && it.area <= maxArea }
            .sortedByDescending { it.area }.take(MAX_PIECES)
            .map { PieceBox(it.left, it.top, it.right + 1, it.bottom + 1, it.color()) }
            // 위에서 아래, 왼쪽에서 오른쪽으로 번호를 매기기 좋게 늘어놓는다.
            .sortedWith(compareBy({ it.top / max(1, height / 8) }, { it.left }))
    }

    /**
     * 덩어리 하나. 색은 바닥과 색이 다른 픽셀로 낸다. 그런 픽셀이 적으면(흰 바닥 위 흰·회색 부품)
     * 밝은 쪽 픽셀로 낸다. 가장 밝은 20%는 둘레에 걸린 종이나 반짝임이라 버리고 그다음 30%(빛 받는 윗면)를 쓴다.
     */
    private class Blob(width: Int, height: Int) {
        var left = width; var top = height; var right = -1; var bottom = -1
        var area = 0
        var marked = 0
        /** 밝기(0~255)마다 픽셀 수와 채널 합. */
        val lumaCount = IntArray(256)
        val lumaSum = LongArray(256 * 3)
        val colored = LongArray(3)
        var coloredCount = 0

        var core = 0

        fun add(x: Int, y: Int, pixel: Int, isColored: Boolean, isMarked: Boolean, isCore: Boolean) {
            left = min(left, x); right = max(right, x); top = min(top, y); bottom = max(bottom, y)
            area++
            if (isMarked) marked++
            val channels = intArrayOf((pixel shr 16) and 0xFF, (pixel shr 8) and 0xFF, pixel and 0xFF)
            if (isCore) {
                val luma = (channels[0] * 299 + channels[1] * 587 + channels[2] * 114) / 1000
                lumaCount[luma]++
                for (c in 0..2) lumaSum[luma * 3 + c] += channels[c].toLong()
                core++
            }
            if (isColored) {
                for (c in 0..2) colored[c] += channels[c].toLong()
                coloredCount++
            }
        }

        fun absorb(other: Blob) {
            left = min(left, other.left); right = max(right, other.right); top = min(top, other.top); bottom = max(bottom, other.bottom)
            area += other.area
            marked += other.marked
            core += other.core
            for (c in 0..2) colored[c] += other.colored[c]
            for (i in 0 until 256) lumaCount[i] += other.lumaCount[i]
            for (i in lumaSum.indices) lumaSum[i] += other.lumaSum[i]
            coloredCount += other.coloredCount
        }

        fun near(other: Blob, gap: Int) =
            left - gap <= other.right && other.left - gap <= right && top - gap <= other.bottom && other.top - gap <= bottom

        fun color(): Int {
            if (coloredCount * 5 >= area) return argb(colored, coloredCount)
            val skip = core / 5
            val take = core * 3 / 10
            val band = LongArray(3)
            var seen = 0
            var count = 0
            for (luma in 255 downTo 0) {
                if (count >= take) break
                seen += lumaCount[luma]
                if (seen <= skip) continue
                count += lumaCount[luma]
                for (c in 0..2) band[c] += lumaSum[luma * 3 + c]
            }
            return argb(band, count)
        }

        private fun argb(sum: LongArray, count: Int): Int {
            fun channel(c: Int) = (sum[c] / max(1, count)).toInt()
            return (0xFF shl 24) or (channel(0) shl 16) or (channel(1) shl 8) or channel(2)
        }
    }

    private fun mergeNearby(blobs: List<Blob>, gap: Int): List<Blob> {
        val result = blobs.toMutableList()
        var changed = true
        while (changed) {
            changed = false
            loop@ for (a in result.indices) for (b in a + 1 until result.size) {
                if (result[a].near(result[b], gap)) {
                    result[a].absorb(result[b])
                    result.removeAt(b)
                    changed = true
                    break@loop
                }
            }
        }
        return result
    }

    /** 밝기가 두 칸 사이에서 EDGE_STEP보다 크게 바뀌는 픽셀. 사진 테두리 한 줄은 보지 않는다. */
    private fun edges(pixels: IntArray, width: Int, height: Int): BooleanArray {
        val luma = IntArray(pixels.size) {
            val p = pixels[it]
            (((p shr 16) and 0xFF) * 299 + ((p shr 8) and 0xFF) * 587 + (p and 0xFF) * 114) / 1000
        }
        val result = BooleanArray(pixels.size)
        for (y in 1 until height - 1) for (x in 1 until width - 1) {
            val i = y * width + x
            val step = max(abs(luma[i + 1] - luma[i - 1]), abs(luma[i + width] - luma[i - width]))
            result[i] = step > EDGE_STEP
        }
        return result
    }

    /** 사진 테두리에서 닿을 수 없는 빈 곳은 무언가에 둘러싸인 안쪽이라 채운다. */
    private fun fillHoles(mask: BooleanArray, width: Int, height: Int): BooleanArray {
        val outside = BooleanArray(mask.size)
        val queue = IntArray(mask.size)
        var tail = 0
        fun seed(i: Int) {
            if (!mask[i] && !outside[i]) { outside[i] = true; queue[tail++] = i }
        }
        for (x in 0 until width) { seed(x); seed((height - 1) * width + x) }
        for (y in 0 until height) { seed(y * width); seed(y * width + width - 1) }
        var head = 0
        while (head < tail) {
            val i = queue[head++]
            val x = i % width
            if (x > 0) seed(i - 1)
            if (x < width - 1) seed(i + 1)
            if (i >= width) seed(i - width)
            if (i < mask.size - width) seed(i + width)
        }
        return BooleanArray(mask.size) { !outside[it] }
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
            value < 0.28f -> "검정"
            saturation < 0.18f -> if (value > 0.72f) "하양" else "회색"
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

    /** 아이가 직접 고를 수 있는 색 이름들. */
    val NAMES = listOf("빨강", "주황", "노랑", "연두", "초록", "하늘", "파랑", "보라", "분홍", "갈색", "베이지", "검정", "회색", "하양")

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
