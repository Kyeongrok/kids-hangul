package com.kyeongrok.kidshangul

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Brickognize가 찾은 부품 후보 하나. */
data class LegoPart(val id: String, val name: String, val imageUrl: String, val score: Float)

/** 부품 하나를 알아본 결과. color는 사진에서 가장 큰 덩어리의 색이고, 못 찾으면 null이다. */
data class LegoGuess(val parts: List<LegoPart>, val color: String?)

/** 같은 부품·같은 색끼리 묶은 한 줄. part가 null이면 무슨 부품인지 모르는 것들이다. */
data class LegoTallyRow(val part: LegoPart?, val color: String, val count: Int)

/** 사진 한 장에서 센 결과. boxes는 사진 크기에 대한 비율(0~1)이라 미리보기 크기와 상관없이 그린다. */
data class LegoTally(val rows: List<LegoTallyRow>, val boxes: List<FloatArray>) {
    val total get() = rows.sumOf { it.count }
}

/** 사진을 Brickognize에 보내 어떤 레고 부품인지 알아본다. 여러 개면 하나씩 잘라 보낸다. */
object LegoRecognizer {
    private const val BRICKOGNIZE_URL = "https://api.brickognize.com/predict/parts/"

    /** 이 정도면 충분하고, 더 크면 보내는 데만 오래 걸린다. */
    private const val MAX_SIDE = 1568

    /** 여러 개를 셀 때는 잘라낸 조각도 또렷해야 해서 더 크게 읽는다. */
    private const val COUNT_MAX_SIDE = 2400

    /** 바닥과 부품을 가르는 데는 이 정도로 줄인 사진이면 충분하고 빠르다. */
    private const val SEGMENT_SIDE = 480

    /** 무료 서버라 한꺼번에 너무 많이 보내지 않는다. */
    private const val PARALLEL_REQUESTS = 3

    /** 사진을 줄이고 바로 세운다. ImageDecoder가 사진의 회전 정보를 반영한다. */
    suspend fun loadBitmap(context: Context, uri: Uri, maxSide: Int = MAX_SIDE): Bitmap = withContext(Dispatchers.IO) {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val longSide = max(info.size.width, info.size.height)
            if (longSide > maxSide) {
                val scale = maxSide.toFloat() / longSide
                decoder.setTargetSize((info.size.width * scale).roundToInt(), (info.size.height * scale).roundToInt())
            }
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    }

    private fun toJpeg(bitmap: Bitmap): ByteArray = ByteArrayOutputStream().use { output ->
        bitmap.compress(Bitmap.CompressFormat.JPEG, 90, output)
        output.toByteArray()
    }

    /** 부품 하나를 찍은 사진에서 가장 그럴듯한 후보부터 몇 개 돌려준다. */
    suspend fun findParts(context: Context, uri: Uri): LegoGuess {
        val bitmap = loadBitmap(context, uri)
        try {
            val (parts, box) = search(toJpeg(bitmap), 3)
            // Brickognize가 본 자리와 가장 많이 겹치는 덩어리의 색을 쓴다. 자리를 모르면 가장 큰 덩어리다.
            val color = withContext(Dispatchers.Default) {
                val pieces = segment(bitmap)
                val piece = if (box == null) pieces.maxByOrNull { it.width * it.height }
                else pieces.maxByOrNull { overlap(it, box, bitmap.width, bitmap.height) }?.takeIf { overlap(it, box, bitmap.width, bitmap.height) > 0f }
                piece?.let { LegoColors.name(it.color) }
            }
            return LegoGuess(parts, color)
        } finally {
            bitmap.recycle()
        }
    }

    /** 줄인 사진에서 부품 자리를 찾아 원래 사진 좌표로 돌려준다. */
    private fun segment(photo: Bitmap): List<PieceBox> {
        val scale = min(1f, SEGMENT_SIDE.toFloat() / max(photo.width, photo.height))
        val small = Bitmap.createScaledBitmap(photo, max(1, (photo.width * scale).roundToInt()), max(1, (photo.height * scale).roundToInt()), true)
        val pixels = IntArray(small.width * small.height)
        small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
        val found = LegoSegmenter.findPieces(pixels, small.width, small.height)
        val ratioX = photo.width.toFloat() / small.width
        val ratioY = photo.height.toFloat() / small.height
        if (small !== photo) small.recycle()
        return found.map { PieceBox((it.left * ratioX).toInt(), (it.top * ratioY).toInt(), (it.right * ratioX).toInt(), (it.bottom * ratioY).toInt(), it.color) }
    }

    /**
     * 펼쳐 놓은 부품들을 하나씩 잘라 알아보고 같은 부품·같은 색끼리 센다.
     * onProgress는 (알아본 개수, 모두)를 받는다.
     */
    suspend fun countParts(context: Context, uri: Uri, onProgress: (Int, Int) -> Unit): LegoTally {
        val photo = loadBitmap(context, uri, COUNT_MAX_SIDE)
        try {
            val pieces = withContext(Dispatchers.Default) { segment(photo) }
            if (pieces.isEmpty()) return LegoTally(emptyList(), emptyList())

            var done = 0
            onProgress(0, pieces.size)
            val gate = Semaphore(PARALLEL_REQUESTS)
            val found = coroutineScope {
                pieces.map { piece ->
                    async {
                        gate.withPermit {
                            val part = runCatching { findParts(cropPiece(photo, piece), 1).firstOrNull() }.getOrNull()
                            withContext(Dispatchers.Main) { onProgress(++done, pieces.size) }
                            part?.takeIf { it.score >= MIN_SCORE }
                        }
                    }
                }.awaitAll()
            }
            val rows = pieces.zip(found)
                .groupBy { (piece, part) -> (part?.id ?: "") to LegoColors.name(piece.color) }
                .map { (key, group) -> LegoTallyRow(group.first().second, key.second, group.size) }
                // 아는 부품을 많은 것부터, 모르는 것은 맨 뒤에 둔다.
                .sortedWith(compareBy({ it.part == null }, { -it.count }))
            val boxes = pieces.map {
                floatArrayOf(
                    it.left.toFloat() / photo.width, it.top.toFloat() / photo.height,
                    it.right.toFloat() / photo.width, it.bottom.toFloat() / photo.height,
                )
            }
            return LegoTally(rows, boxes)
        } finally {
            photo.recycle()
        }
    }

    /** 이보다 자신 없는 답은 모르는 부품으로 친다. */
    private const val MIN_SCORE = 0.3f

    /** 부품 둘레를 조금 넉넉히 정사각형으로 잘라 낸다. 너무 작으면 키워서 보낸다. */
    private fun cropPiece(photo: Bitmap, piece: PieceBox): ByteArray {
        val side = (max(piece.width, piece.height) * 1.3f).toInt().coerceAtLeast(32)
        val centerX = (piece.left + piece.right) / 2
        val centerY = (piece.top + piece.bottom) / 2
        val left = (centerX - side / 2).coerceIn(0, max(0, photo.width - 1))
        val top = (centerY - side / 2).coerceIn(0, max(0, photo.height - 1))
        val width = min(side, photo.width - left)
        val height = min(side, photo.height - top)
        var crop = Bitmap.createBitmap(photo, left, top, width, height)
        if (max(width, height) < 224) {
            val scale = 224f / max(width, height)
            crop = Bitmap.createScaledBitmap(crop, (width * scale).roundToInt(), (height * scale).roundToInt(), true)
        }
        return toJpeg(crop).also { if (crop !== photo) crop.recycle() }
    }

    /** 부품 자리와 Brickognize가 본 자리(사진 비율 0~1)가 겹치는 넓이. */
    private fun overlap(piece: PieceBox, box: FloatArray, width: Int, height: Int): Float {
        val w = minOf(piece.right / width.toFloat(), box[2]) - maxOf(piece.left / width.toFloat(), box[0])
        val h = minOf(piece.bottom / height.toFloat(), box[3]) - maxOf(piece.top / height.toFloat(), box[1])
        return if (w > 0 && h > 0) w * h else 0f
    }

    private suspend fun findParts(jpeg: ByteArray, topK: Int): List<LegoPart> = search(jpeg, topK).first

    /** 후보들과, Brickognize가 부품을 본 자리(사진 비율 left, top, right, bottom). */
    private suspend fun search(jpeg: ByteArray, topK: Int): Pair<List<LegoPart>, FloatArray?> = withContext(Dispatchers.IO) {
        val boundary = "----KidsHangul${System.currentTimeMillis()}"
        val connection = URL("$BRICKOGNIZE_URL?top_k_items=$topK").openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 60_000
        connection.requestMethod = "POST"
        connection.doOutput = true
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        connection.outputStream.use { output ->
            output.write(
                ("--$boundary\r\n" +
                    "Content-Disposition: form-data; name=\"query_image\"; filename=\"lego.jpg\"\r\n" +
                    "Content-Type: image/jpeg\r\n\r\n").toByteArray()
            )
            output.write(jpeg)
            output.write("\r\n--$boundary--\r\n".toByteArray())
        }
        if (connection.responseCode !in 200..299) {
            throw IllegalStateException("부품을 찾는 서버가 답하지 않았어요 (${connection.responseCode})")
        }
        val body = connection.inputStream.bufferedReader().use { it.readText() }
        val json = JSONObject(body)
        val box = json.optJSONObject("bounding_box")?.let {
            val width = it.optDouble("image_width", 0.0)
            val height = it.optDouble("image_height", 0.0)
            if (width <= 0 || height <= 0) null
            else floatArrayOf(
                (it.optDouble("left") / width).toFloat(), (it.optDouble("upper") / height).toFloat(),
                (it.optDouble("right") / width).toFloat(), (it.optDouble("lower") / height).toFloat(),
            )
        }
        val items = json.optJSONArray("items") ?: return@withContext emptyList<LegoPart>() to box
        List(items.length()) { items.getJSONObject(it) }.map {
            LegoPart(
                id = it.optString("id"),
                name = it.optString("name"),
                imageUrl = it.optString("img_url"),
                score = it.optDouble("score", 0.0).toFloat(),
            )
        } to box
    }

    /** 부품 그림을 받는다. 받지 못하면 그림 없이 이름만 보여 준다. */
    /** 그림을 받아 온다. [maxSide]를 주면 긴 변이 그보다 크지 않게 줄인다. */
    suspend fun loadPicture(url: String, maxSide: Int = 0): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val connection = URL(url).openConnection() as HttpURLConnection
            connection.connectTimeout = 10_000
            connection.readTimeout = 15_000
            val bitmap = connection.inputStream.use { BitmapFactory.decodeStream(it) }
            val side = maxOf(bitmap.width, bitmap.height)
            if (maxSide <= 0 || side <= maxSide) bitmap
            else Bitmap.createScaledBitmap(bitmap, bitmap.width * maxSide / side, bitmap.height * maxSide / side, true)
        }.getOrNull()
    }
}
