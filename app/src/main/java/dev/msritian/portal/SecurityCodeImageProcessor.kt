package dev.msritian.portal

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import androidx.core.graphics.createBitmap
import java.nio.FloatBuffer
import java.util.Base64
import java.util.Locale
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

internal data class RgbPixelBuffer(
    val pixels: IntArray,
    val width: Int,
    val height: Int,
)

internal data class ModelPrediction(
    val code: String?,
    val confidence: Double,
)

/**
 * Pure preprocessing, geometry validation, Lanczos-3 resizing, grayscale conversion, and
 * greedy CTC decoding for the bundled portal CRNN model.
 */
internal object SecurityCodeImageProcessor {
    const val MAX_IMAGE_BYTES = 256 * 1024
    const val MAX_ENCODED_IMAGE_CHARS = 4 * ((MAX_IMAGE_BYTES + 2) / 3)
    const val MAX_IMAGE_PIXELS = 1_000_000
    const val MAX_IMAGE_SIDE = 4096
    const val MIN_ASPECT_RATIO = 0.5
    const val MAX_ASPECT_RATIO = 32.0
    const val TARGET_HEIGHT = 64
    const val CRNN_INPUT_WIDTH = 224
    const val CRNN_INPUT_PADDING = 1.0f
    const val CROP_X_FRACTION = 0.045
    const val CROP_Y_FRACTION = 0.12
    const val CONTRAST_LOW_QUANTILE = 0.01
    const val CONTRAST_HIGH_QUANTILE = 0.99
    const val MIN_CONTRAST_SPREAD = 16

    val SUPPORTED_MIMES = setOf("image/png", "image/jpeg")
    private val CODE_REGEX = Regex("[A-Za-z0-9]{5}")
    private val BASE64_PATTERN = Regex("[A-Za-z0-9+/]+={0,2}")
    private val PNG_MAGIC = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
    )

    fun decodeBase64Image(encoded: String, mime: String): ByteArray? {
        if (mime !in SUPPORTED_MIMES) return null
        if (encoded.isEmpty() || encoded.length > MAX_ENCODED_IMAGE_CHARS || encoded.length % 4 != 0) {
            return null
        }
        if (!BASE64_PATTERN.matches(encoded)) return null
        val bytes = try {
            Base64.getDecoder().decode(encoded)
        } catch (_: IllegalArgumentException) {
            return null
        }
        if (bytes.isEmpty() || bytes.size > MAX_IMAGE_BYTES) return null
        if (!matchesImageMagic(bytes, mime)) return null
        return bytes
    }

    fun matchesImageMagic(bytes: ByteArray, mime: String): Boolean = when (mime) {
        "image/png" -> {
            bytes.size >= PNG_MAGIC.size &&
                PNG_MAGIC.indices.all { idx -> bytes[idx] == PNG_MAGIC[idx] } &&
                !isAnimatedPng(bytes)
        }
        "image/jpeg" -> {
            bytes.size >= 3 &&
                bytes[0] == 0xFF.toByte() &&
                bytes[1] == 0xD8.toByte() &&
                bytes[2] == 0xFF.toByte()
        }
        else -> false
    }

    private fun isAnimatedPng(bytes: ByteArray): Boolean {
        var offset = PNG_MAGIC.size
        while (offset + 12 <= bytes.size) {
            val length = ((bytes[offset].toInt() and 0xFF) shl 24) or
                ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
                ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
                (bytes[offset + 3].toInt() and 0xFF)
            if (length < 0 || offset + 12L + length > bytes.size) return false
            val type = String(bytes, offset + 4, 4, Charsets.US_ASCII)
            if (type == "acTL") return true
            if (type == "IDAT" || type == "IEND") return false
            offset += 12 + length
        }
        return false
    }

    fun isValidDimensions(width: Int, height: Int): Boolean {
        if (width <= 0 || height <= 0) return false
        if (width.toLong() * height.toLong() > MAX_IMAGE_PIXELS) return false
        if (max(width, height) > MAX_IMAGE_SIDE) return false
        val aspect = width.toDouble() / height.toDouble()
        return aspect in MIN_ASPECT_RATIO..MAX_ASPECT_RATIO
    }

    /**
     * Decodes a PNG or JPEG byte array via Android BitmapFactory with bounded pre-decode checks,
     * flattening any alpha channel onto solid white.
     */
    fun decodeToWhiteRgb(bytes: ByteArray, mime: String): RgbPixelBuffer? {
        if (!matchesImageMagic(bytes, mime)) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val expectedMime = bounds.outMimeType?.lowercase(Locale.ROOT)
        if (expectedMime != mime || !isValidDimensions(bounds.outWidth, bounds.outHeight)) {
            return null
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inMutable = true
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts) ?: return null
        return try {
            val w = decoded.width
            val h = decoded.height
            if (!isValidDimensions(w, h)) return null
            val pixels = IntArray(w * h)
            if (decoded.hasAlpha()) {
                val flattened = createBitmap(w, h)
                try {
                    val canvas = Canvas(flattened)
                    canvas.drawColor(Color.WHITE)
                    canvas.drawBitmap(decoded, 0f, 0f, null)
                    flattened.getPixels(pixels, 0, w, 0, 0, w, h)
                } finally {
                    flattened.recycle()
                }
            } else {
                decoded.getPixels(pixels, 0, w, 0, 0, w, h)
                for (i in pixels.indices) {
                    pixels[i] = pixels[i] or (0xFF shl 24)
                }
            }
            RgbPixelBuffer(pixels, w, h)
        } finally {
            decoded.recycle()
        }
    }

    /** Composites straight (unpremultiplied) ARGB pixels over opaque white. */
    fun compositeOverWhite(argbPixels: IntArray): IntArray {
        val out = IntArray(argbPixels.size)
        for (i in argbPixels.indices) {
            val argb = argbPixels[i]
            val a = (argb ushr 24) and 0xFF
            if (a == 255) {
                out[i] = argb or (0xFF shl 24)
            } else if (a == 0) {
                out[i] = Color.WHITE
            } else {
                val r = (argb ushr 16) and 0xFF
                val g = (argb ushr 8) and 0xFF
                val b = argb and 0xFF
                val invA = 255 - a
                val outR = (r * a + 255 * invA + 127) / 255
                val outG = (g * a + 255 * invA + 127) / 255
                val outB = (b * a + 255 * invA + 127) / 255
                out[i] = (0xFF shl 24) or (outR shl 16) or (outG shl 8) or outB
            }
        }
        return out
    }

    /**
     * Applies bounded 1%–99% luminance-percentile contrast stretching for washed-out CAPTCHAs,
     * returning null on nearly flat images (< 16 spread) or images already spanning [4..250].
     */
    fun normalizeContrast(buffer: RgbPixelBuffer): RgbPixelBuffer? {
        val total = buffer.pixels.size
        if (total == 0) return null
        val hist = IntArray(256)
        for (px in buffer.pixels) {
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            val luma = ((299 * r + 587 * g + 114 * b + 500) / 1000).coerceIn(0, 255)
            hist[luma]++
        }
        val lowTarget = ((total - 1) * CONTRAST_LOW_QUANTILE).toInt().coerceAtLeast(0)
        val highTarget = ((total - 1) * CONTRAST_HIGH_QUANTILE).roundToInt().coerceIn(0, total - 1)
        var lo = 0
        var hi = 255
        var cumulative = 0
        var foundLo = false
        for (level in 0..255) {
            cumulative += hist[level]
            if (!foundLo && cumulative > lowTarget) {
                lo = level
                foundLo = true
            }
            if (cumulative > highTarget) {
                hi = level
                break
            }
        }
        val spread = hi - lo
        if (spread < MIN_CONTRAST_SPREAD) return null
        if (lo <= 4 && hi >= 250) return null

        val lut = IntArray(256) { v ->
            (((v - lo).toDouble() * 255.0) / spread.toDouble()).roundToInt().coerceIn(0, 255)
        }
        val stretched = IntArray(total) { idx ->
            val px = buffer.pixels[idx]
            val r = lut[(px ushr 16) and 0xFF]
            val g = lut[(px ushr 8) and 0xFF]
            val b = lut[px and 0xFF]
            (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        return RgbPixelBuffer(stretched, buffer.width, buffer.height)
    }

    fun cropCenter(buffer: RgbPixelBuffer): RgbPixelBuffer? {
        val xMargin = (buffer.width * CROP_X_FRACTION).roundToInt()
        val yMargin = (buffer.height * CROP_Y_FRACTION).roundToInt()
        val cropW = buffer.width - 2 * xMargin
        val cropH = buffer.height - 2 * yMargin
        if (cropW <= 0 || cropH <= 0) return null
        val cropped = IntArray(cropW * cropH)
        for (row in 0 until cropH) {
            System.arraycopy(
                buffer.pixels,
                (row + yMargin) * buffer.width + xMargin,
                cropped,
                row * cropW,
                cropW,
            )
        }
        return RgbPixelBuffer(cropped, cropW, cropH)
    }

    fun targetWidthFor(width: Int, height: Int): Int =
        (width.toDouble() * (TARGET_HEIGHT.toDouble() / height.toDouble())).toInt().coerceAtLeast(1)

    /**
     * Resizes an opaque RGB pixel buffer to height 64 with aspect-preserving width using
     * separable Lanczos-3 resampling and ITU-R BT.601 grayscale, then right-pads with white
     * (`1.0f`) or truncates to a fixed 224-column tensor for the specialized CRNN model.
     */
    fun toCrnnInputTensor(buffer: RgbPixelBuffer): Pair<FloatBuffer, LongArray> {
        val targetWidth = targetWidthFor(buffer.width, buffer.height)
        val gray = resizeLanczos3ToGrayscaleFloat(
            pixels = buffer.pixels,
            srcWidth = buffer.width,
            srcHeight = buffer.height,
            dstWidth = targetWidth,
            dstHeight = TARGET_HEIGHT,
        )
        val fixed = FloatArray(TARGET_HEIGHT * CRNN_INPUT_WIDTH) { CRNN_INPUT_PADDING }
        val keep = min(targetWidth, CRNN_INPUT_WIDTH)
        for (row in 0 until TARGET_HEIGHT) {
            System.arraycopy(
                gray,
                row * targetWidth,
                fixed,
                row * CRNN_INPUT_WIDTH,
                keep,
            )
        }
        return FloatBuffer.wrap(fixed) to longArrayOf(
            1L,
            1L,
            TARGET_HEIGHT.toLong(),
            CRNN_INPUT_WIDTH.toLong(),
        )
    }

    internal fun resizeLanczos3ToGrayscaleFloat(
        pixels: IntArray,
        srcWidth: Int,
        srcHeight: Int,
        dstWidth: Int,
        dstHeight: Int,
    ): FloatArray {
        val horizWeights = buildLanczosTable(srcWidth, dstWidth)
        val vertWeights = buildLanczosTable(srcHeight, dstHeight)

        // Pass 1: horizontal resample stored as packed float RGB of size srcHeight * dstWidth * 3
        val temp = FloatArray(srcHeight * dstWidth * 3)
        for (y in 0 until srcHeight) {
            val srcRowOffset = y * srcWidth
            val dstRowOffset = y * dstWidth * 3
            for (dx in 0 until dstWidth) {
                val entry = horizWeights[dx]
                var accR = 0.0
                var accG = 0.0
                var accB = 0.0
                for (k in entry.weights.indices) {
                    val px = pixels[srcRowOffset + entry.start + k]
                    val w = entry.weights[k]
                    accR += ((px ushr 16) and 0xFF) * w
                    accG += ((px ushr 8) and 0xFF) * w
                    accB += (px and 0xFF) * w
                }
                val base = dstRowOffset + dx * 3
                temp[base] = accR.coerceIn(0.0, 255.0).toFloat()
                temp[base + 1] = accG.coerceIn(0.0, 255.0).toFloat()
                temp[base + 2] = accB.coerceIn(0.0, 255.0).toFloat()
            }
        }

        // Pass 2: vertical resample + ITU-R 601-2 luma conversion -> [0f, 1f]
        val out = FloatArray(dstHeight * dstWidth)
        for (dy in 0 until dstHeight) {
            val entry = vertWeights[dy]
            val outRowOffset = dy * dstWidth
            for (dx in 0 until dstWidth) {
                var accR = 0.0
                var accG = 0.0
                var accB = 0.0
                for (k in entry.weights.indices) {
                    val srcBase = ((entry.start + k) * dstWidth + dx) * 3
                    val w = entry.weights[k]
                    accR += temp[srcBase] * w
                    accG += temp[srcBase + 1] * w
                    accB += temp[srcBase + 2] * w
                }
                val r = accR.roundToInt().coerceIn(0, 255)
                val g = accG.roundToInt().coerceIn(0, 255)
                val b = accB.roundToInt().coerceIn(0, 255)
                val luma = (0.299 * r + 0.587 * g + 0.114 * b).roundToInt().coerceIn(0, 255)
                out[outRowOffset + dx] = luma / 255.0f
            }
        }
        return out
    }

    private class ResampleWeights(val start: Int, val weights: DoubleArray)

    private fun buildLanczosTable(srcSize: Int, dstSize: Int): Array<ResampleWeights> {
        val scale = srcSize.toDouble() / dstSize.toDouble()
        val filterScale = max(1.0, scale)
        val support = 3.0 * filterScale
        return Array(dstSize) { dstIdx ->
            val center = (dstIdx + 0.5) * scale
            val xmin = max(0, floor(center - support + 0.5).toInt())
            val xmax = min(srcSize, ceil(center + support + 0.5).toInt())
            val count = max(1, xmax - xmin)
            val weights = DoubleArray(count)
            var sum = 0.0
            for (k in 0 until count) {
                val dist = (xmin + k + 0.5 - center) / filterScale
                val w = lanczos3(dist)
                weights[k] = w
                sum += w
            }
            if (sum != 0.0) {
                for (k in weights.indices) weights[k] /= sum
            } else {
                weights[0] = 1.0
            }
            ResampleWeights(xmin, weights)
        }
    }

    private fun lanczos3(x: Double): Double {
        if (x <= -3.0 || x >= 3.0) return 0.0
        if (x == 0.0) return 1.0
        val piX = PI * x
        val piX3 = piX / 3.0
        return (sin(piX) / piX) * (sin(piX3) / piX3)
    }

    /** Greedy CTC decoding for the bundled 37-class portal CRNN model. */
    fun decodeCrnnLogits(
        logits: FloatBuffer,
        outputShape: LongArray,
    ): ModelPrediction? {
        val charset = PortalCrnnCharset.TABLE
        if (charset.size < 2 || charset[PortalCrnnCharset.BLANK_INDEX] != '\u0000') return null
        val (seqLen, numClasses) = resolveOutputDims(outputShape) ?: return null
        if (seqLen <= 0 || numClasses != charset.size) return null
        if (logits.remaining() < seqLen * numClasses) return null

        val startPos = logits.position()
        var confidenceSum = 0.0
        var prevIdx = -1
        val sb = StringBuilder(8)
        var hasUnexpectedChar = false

        for (t in 0 until seqLen) {
            val rowOffset = startPos + t * numClasses
            var maxLogit = Float.NEGATIVE_INFINITY
            var argmaxIdx = 0
            for (c in 0 until numClasses) {
                val v = logits.get(rowOffset + c)
                if (!v.isFinite()) return null
                if (v > maxLogit) {
                    maxLogit = v
                    argmaxIdx = c
                }
            }

            var sumExp = 0.0
            for (c in 0 until numClasses) {
                sumExp += exp((logits.get(rowOffset + c) - maxLogit).toDouble())
            }
            if (!sumExp.isFinite() || sumExp <= 0.0) return null
            confidenceSum += 1.0 / sumExp

            if (argmaxIdx != prevIdx) {
                if (argmaxIdx != PortalCrnnCharset.BLANK_INDEX) {
                    val ch = charset[argmaxIdx]
                    if (ch == PortalCrnnCharset.NON_ALNUM_CHAR) {
                        hasUnexpectedChar = true
                    } else {
                        sb.append(ch)
                    }
                }
                prevIdx = argmaxIdx
            }
        }

        val confidence = confidenceSum / seqLen.toDouble()
        if (!confidence.isFinite() || confidence !in 0.0..1.0) return null
        if (hasUnexpectedChar) return ModelPrediction(code = null, confidence = confidence)

        val text = sb.toString().trim(Char::isWhitespace)
        val normalized = if (CODE_REGEX.matches(text)) text.uppercase(Locale.ROOT) else null
        return ModelPrediction(code = normalized, confidence = confidence)
    }

    internal fun resolveOutputDims(shape: LongArray): Pair<Int, Int>? = when (shape.size) {
        3 -> when {
            shape[1] == 1L -> shape[0].toInt() to shape[2].toInt()
            shape[0] == 1L -> shape[1].toInt() to shape[2].toInt()
            else -> null
        }
        2 -> shape[0].toInt() to shape[1].toInt()
        else -> null
    }
}
