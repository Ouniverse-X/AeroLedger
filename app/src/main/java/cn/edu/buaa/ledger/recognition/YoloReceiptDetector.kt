package cn.edu.buaa.ledger.recognition

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.Log
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import java.io.FileNotFoundException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import kotlin.math.min

/** Runs a one-class, raw-output YOLO detect export over a letterboxed receipt image. */
internal object YoloReceiptDetector {
    private const val MODEL = "receipt-yolo.tflite"
    private const val SIZE = 640
    private const val MIN_CONFIDENCE = 0.55f
    private const val NMS_THRESHOLD = 0.45f
    private const val MAX_PREDICTIONS = 20_000

    private data class Detection(val bounds: RectF, val score: Float)

    fun locate(context: Context, bitmap: Bitmap): List<RectF> {
        return try {
            val model = context.assets.openFd(MODEL).use { asset ->
                asset.createInputStream().use { stream ->
                    stream.channel.map(FileChannel.MapMode.READ_ONLY, asset.startOffset, asset.length)
                }
            }
            Interpreter(model, Interpreter.Options().setNumThreads(2)).use { detect(it, bitmap) }
        } catch (_: FileNotFoundException) {
            emptyList()
        } catch (failure: RuntimeException) {
            Log.w("YoloReceiptDetector", "Receipt detector unavailable", failure)
            emptyList()
        } catch (failure: java.io.IOException) {
            Log.w("YoloReceiptDetector", "Cannot read receipt detector model", failure)
            emptyList()
        }
    }

    private fun detect(interpreter: Interpreter, bitmap: Bitmap): List<RectF> {
        val input = interpreter.getInputTensor(0)
        val output = interpreter.getOutputTensor(0)
        require(interpreter.inputTensorCount == 1 && interpreter.outputTensorCount == 1)
        require(input.dataType() == DataType.FLOAT32 && input.shape().contentEquals(intArrayOf(1, SIZE, SIZE, 3)))
        val shape = output.shape()
        require(output.dataType() == DataType.FLOAT32 && shape.size == 3 &&
            shape[0] == 1 && shape[1] == 5 && shape[2] in 1..MAX_PREDICTIONS)

        val scale = min(SIZE.toFloat() / bitmap.width, SIZE.toFloat() / bitmap.height)
        val left = (SIZE - bitmap.width * scale) / 2
        val top = (SIZE - bitmap.height * scale) / 2
        val pixels = IntArray(SIZE * SIZE)
        val letterbox = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        try {
            Canvas(letterbox).apply {
                drawColor(Color.rgb(114, 114, 114))
                drawBitmap(bitmap, null, RectF(left, top, SIZE - left, SIZE - top),
                    Paint(Paint.FILTER_BITMAP_FLAG))
            }
            letterbox.getPixels(pixels, 0, SIZE, 0, 0, SIZE, SIZE)
        } finally {
            letterbox.recycle()
        }

        val rgb = ByteBuffer.allocateDirect(pixels.size * 3 * Float.SIZE_BYTES).order(ByteOrder.nativeOrder())
        for (pixel in pixels) {
            rgb.putFloat(Color.red(pixel) / 255f)
            rgb.putFloat(Color.green(pixel) / 255f)
            rgb.putFloat(Color.blue(pixel) / 255f)
        }
        rgb.rewind()
        val predictions = Array(1) { Array(5) { FloatArray(shape[2]) } }
        interpreter.run(rgb, predictions)
        val (cx, cy, width, height, confidence) = predictions.single()
        val detections = confidence.indices.mapNotNull { i ->
            val score = confidence[i]
            if (score !in MIN_CONFIDENCE..1f) return@mapNotNull null
            if (!cx[i].isFinite() || !cy[i].isFinite() || !width[i].isFinite() ||
                !height[i].isFinite() || width[i] <= 0 || height[i] <= 0) return@mapNotNull null
            val bounds = RectF(
                ((SIZE * (cx[i] - width[i] / 2) - left) / scale).coerceIn(0f, bitmap.width.toFloat()),
                ((SIZE * (cy[i] - height[i] / 2) - top) / scale).coerceIn(0f, bitmap.height.toFloat()),
                ((SIZE * (cx[i] + width[i] / 2) - left) / scale).coerceIn(0f, bitmap.width.toFloat()),
                ((SIZE * (cy[i] + height[i] / 2) - top) / scale).coerceIn(0f, bitmap.height.toFloat())
            )
            if (!(bounds.width() > 0 && bounds.height() > 0)) return@mapNotNull null
            Detection(bounds, score)
        }.sortedByDescending { it.score }
        val first = detections.firstOrNull()?.bounds ?: return emptyList()
        // The caller only needs to distinguish one receipt from multiple receipts.
        val second = detections.drop(1).firstOrNull { overlap(first, it.bounds) <= NMS_THRESHOLD }?.bounds
        return listOfNotNull(first, second)
    }

    private fun overlap(a: RectF, b: RectF): Float {
        val intersection = RectF()
        if (!intersection.setIntersect(a, b)) return 0f
        val area = intersection.width() * intersection.height()
        return area / (a.width() * a.height() + b.width() * b.height() - area)
    }
}
