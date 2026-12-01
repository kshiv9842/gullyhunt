package com.gullyhunt.app.core

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import com.gullyhunt.play.Privacy
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

/**
 * Prepares a check-in photo for the public feed, entirely on the phone: scale down,
 * pixelate every face found (on-device ML Kit, the photo is not uploaded for this), and
 * re-encode as JPEG (which also drops all EXIF metadata such as GPS). If face detection
 * fails, the photo is not published (safer than posting an unchecked face).
 */
object FaceBlur {
    data class Prepared(val bitmap: Bitmap, val jpeg: ByteArray, val facesBlurred: Int)

    suspend fun prepareForFeed(source: Bitmap): Result<Prepared> = withContext(Dispatchers.Default) {
        runCatching {
            val scale = Privacy.feedScale(source.width, source.height)
            val scaled = if (scale < 1.0) {
                Bitmap.createScaledBitmap(source, (source.width * scale).roundToInt(), (source.height * scale).roundToInt(), true)
            } else {
                source.copy(Bitmap.Config.ARGB_8888, false)
            }
            val out = scaled.copy(Bitmap.Config.ARGB_8888, true)

            val detector = FaceDetection.getClient(
                FaceDetectorOptions.Builder()
                    .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
                    .setMinFaceSize(0.03f)
                    .build()
            )
            val faces = try {
                detector.process(InputImage.fromBitmap(scaled, 0)).await()
            } finally {
                detector.close()
            }

            val canvas = Canvas(out)
            val paint = Paint().apply { isFilterBitmap = false }
            var blurred = 0
            for (face in faces) {
                val b = face.boundingBox
                val box = Privacy.blurBox(b.left, b.top, b.width(), b.height(), out.width, out.height) ?: continue
                val (l, t, w, h) = box.toList()
                val block = Privacy.pixelBlock(w, h)
                val region = Bitmap.createBitmap(scaled, l, t, w, h)
                val tiny = Bitmap.createScaledBitmap(region, (w / block).coerceAtLeast(1), (h / block).coerceAtLeast(1), true)
                canvas.drawBitmap(tiny, null, Rect(l, t, l + w, t + h), paint)
                blurred++
            }

            var quality = 80
            var jpeg: ByteArray
            do {
                jpeg = ByteArrayOutputStream().use { os ->
                    out.compress(Bitmap.CompressFormat.JPEG, quality, os)
                    os.toByteArray()
                }
                quality -= 10
            } while (jpeg.size > Privacy.feedMaxBytes && quality >= 30)
            require(jpeg.size <= Privacy.feedMaxBytes) { "photo too large" }
            Prepared(out, jpeg, blurred)
        }
    }
}
