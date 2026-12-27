package dev.msritian.portal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.FloatBuffer
import java.util.Base64

class PortalCrnnProcessorTest {
    @Test
    fun base64AndMagicValidationRejectsBadMimeTruncatedOversizedAndAnimatedPng() {
        val validPngHeader = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            0x00, 0x00, 0x00, 0x0D, 'I'.code.toByte(), 'H'.code.toByte(), 'D'.code.toByte(), 'R'.code.toByte(),
        )
        val validPngB64 = Base64.getEncoder().encodeToString(validPngHeader)
        assertNotNull(SecurityCodeImageProcessor.decodeBase64Image(validPngB64, "image/png"))
        assertNull(SecurityCodeImageProcessor.decodeBase64Image(validPngB64, "image/jpeg"))
        assertNull(SecurityCodeImageProcessor.decodeBase64Image(validPngB64, "image/gif"))
        assertNull(SecurityCodeImageProcessor.decodeBase64Image("not-base64!", "image/png"))
        assertNull(SecurityCodeImageProcessor.decodeBase64Image("", "image/png"))

        val validJpegHeader = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x00, 0x10)
        val validJpegB64 = Base64.getEncoder().encodeToString(validJpegHeader)
        assertNotNull(SecurityCodeImageProcessor.decodeBase64Image(validJpegB64, "image/jpeg"))
        assertNull(SecurityCodeImageProcessor.decodeBase64Image(validJpegB64, "image/png"))

        val oversized = "A".repeat(SecurityCodeImageProcessor.MAX_ENCODED_IMAGE_CHARS + 4)
        assertNull(SecurityCodeImageProcessor.decodeBase64Image(oversized, "image/png"))

        // PNG containing acTL chunk before IDAT must be rejected as animated.
        val apng = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            0x00, 0x00, 0x00, 0x08, 'a'.code.toByte(), 'c'.code.toByte(), 'T'.code.toByte(), 'L'.code.toByte(),
            0, 0, 0, 2, 0, 0, 0, 0,
            0, 0, 0, 0,
        )
        assertFalse(SecurityCodeImageProcessor.matchesImageMagic(apng, "image/png"))
    }

    @Test
    fun geometryCropAlphaCompositeAndLanczosGrayscaleMatchExpectedContract() {
        assertTrue(SecurityCodeImageProcessor.isValidDimensions(160, 56))
        assertFalse(SecurityCodeImageProcessor.isValidDimensions(0, 56))
        assertFalse(SecurityCodeImageProcessor.isValidDimensions(1024, 1024))
        assertFalse(SecurityCodeImageProcessor.isValidDimensions(4097, 160))
        assertFalse(SecurityCodeImageProcessor.isValidDimensions(200, 1))
        assertFalse(SecurityCodeImageProcessor.isValidDimensions(10, 40))

        // Alpha flattening composites transparent pixels to pure white and 50% black to gray.
        val alphaPixels = intArrayOf(
            0x00000000,
            0x80000000.toInt(),
            0xFF102030.toInt(),
        )
        val flattened = SecurityCodeImageProcessor.compositeOverWhite(alphaPixels)
        assertEquals(0xFFFFFFFF.toInt(), flattened[0])
        assertEquals(0xFF7F7F7F.toInt(), flattened[1])
        assertEquals(0xFF102030.toInt(), flattened[2])

        // 160x56 center crop removes round(7.2)=7 on X and round(6.72)=7 on Y -> 146x42.
        val full = RgbPixelBuffer(
            pixels = IntArray(160 * 56) { idx ->
                val x = idx % 160
                val y = idx / 160
                if (x == 7 && y == 7) 0xFF000000.toInt() else 0xFFD3D3D3.toInt()
            },
            width = 160,
            height = 56,
        )
        val crop = requireNotNull(SecurityCodeImageProcessor.cropCenter(full))
        assertEquals(146, crop.width)
        assertEquals(42, crop.height)
        assertEquals(0xFF000000.toInt(), crop.pixels[0])
        assertEquals(0xFFD3D3D3.toInt(), crop.pixels[1])

        // Resize white 160x56 -> fixed [1, 1, 64, 224] of 1.0f.
        val whiteBuffer = RgbPixelBuffer(IntArray(160 * 56) { 0xFFFFFFFF.toInt() }, 160, 56)
        val (tensorData, shape) = SecurityCodeImageProcessor.toCrnnInputTensor(whiteBuffer)
        assertEquals(listOf(1L, 1L, 64L, 224L), shape.toList())
        assertEquals(64 * 224, tensorData.remaining())
        while (tensorData.hasRemaining()) {
            assertEquals(1.0f, tensorData.get(), 1e-5f)
        }
    }

    @Test
    fun portalCrnnCharsetFixedInputPaddingDecoderAndDecisionPolicyMatchContract() {
        val table = PortalCrnnCharset.TABLE
        assertEquals(37, table.size)
        assertEquals('\u0000', table[PortalCrnnCharset.BLANK_INDEX])
        assertEquals("ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789", String(table, 1, 36))

        // Uniform mid-gray 40x80 resizes to width 32 at height 64, then pads columns 32..223 white.
        val grayBuffer = RgbPixelBuffer(IntArray(40 * 80) { 0xFF333333.toInt() }, 40, 80)
        val (paddedData, paddedShape) = SecurityCodeImageProcessor.toCrnnInputTensor(grayBuffer)
        assertEquals(listOf(1L, 1L, 64L, 224L), paddedShape.toList())
        assertEquals(64 * 224, paddedData.remaining())
        paddedData.rewind()
        val gray = 51.0f / 255.0f
        for (row in 0 until 64) {
            for (col in 0 until 224) {
                val expected = if (col < 32) gray else 1.0f
                assertEquals(expected, paddedData.get(), 1e-4f)
            }
        }

        // Wide input truncates to fixed 224 columns rather than widening the tensor.
        val wideBuffer = RgbPixelBuffer(IntArray(600 * 40) { 0xFF333333.toInt() }, 600, 40)
        val (wideData, wideShape) = SecurityCodeImageProcessor.toCrnnInputTensor(wideBuffer)
        assertEquals(listOf(1L, 1L, 64L, 224L), wideShape.toList())
        wideData.rewind()
        while (wideData.hasRemaining()) {
            assertEquals(gray, wideData.get(), 1e-4f)
        }

        fun buildCrnnLogits(tokens: List<Int>, peakLogit: Float = 20.0f): FloatBuffer {
            val buf = ByteBuffer.allocateDirect(tokens.size * PortalCrnnCharset.CHARSET_SIZE * 4)
                .order(java.nio.ByteOrder.nativeOrder())
                .asFloatBuffer()
            for (chosen in tokens) {
                for (c in 0 until PortalCrnnCharset.CHARSET_SIZE) {
                    buf.put(if (c == chosen) peakLogit else 0.0f)
                }
            }
            buf.flip()
            return buf
        }

        // Encodes "0I1OQ" (exercises the five previously unseen characters) with repeats and blanks.
        fun idxOf(ch: Char): Int = table.indexOf(ch)
        val codeTokens = listOf(
            0, idxOf('0'), idxOf('0'), 0, idxOf('I'), idxOf('1'), 0, idxOf('O'), 0, idxOf('Q'),
        )
        val pred = SecurityCodeImageProcessor.decodeCrnnLogits(
            logits = buildCrnnLogits(codeTokens, peakLogit = 20.0f),
            outputShape = longArrayOf(1L, codeTokens.size.toLong(), PortalCrnnCharset.CHARSET_SIZE.toLong()),
        )
        assertEquals("0I1OQ", pred?.code)
        assertTrue((pred?.confidence ?: 0.0) > 0.999)

        val seqFirst = SecurityCodeImageProcessor.decodeCrnnLogits(
            logits = buildCrnnLogits(listOf(idxOf('A'), idxOf('7'), idxOf('B'), idxOf('2'), idxOf('C'))),
            outputShape = longArrayOf(5L, 1L, PortalCrnnCharset.CHARSET_SIZE.toLong()),
        )
        assertEquals("A7B2C", seqFirst?.code)

        val lowConf = SecurityCodeImageProcessor.decodeCrnnLogits(
            logits = buildCrnnLogits(listOf(idxOf('A'), idxOf('7'), idxOf('B'), idxOf('2'), idxOf('C')), peakLogit = 5.0f),
            outputShape = longArrayOf(5L, 1L, PortalCrnnCharset.CHARSET_SIZE.toLong()),
        )
        assertTrue((lowConf?.confidence ?: 1.0) < 0.90)

        assertNull(
            SecurityCodeImageProcessor.decodeCrnnLogits(
                logits = buildCrnnLogits(listOf(idxOf('A'), idxOf('7'), idxOf('B'), idxOf('2'))),
                outputShape = longArrayOf(4L, 1L, PortalCrnnCharset.CHARSET_SIZE.toLong()),
            )?.code,
        )
        assertNull(
            SecurityCodeImageProcessor.decodeCrnnLogits(
                logits = buildCrnnLogits(listOf(idxOf('A'), idxOf('7'), idxOf('B'), idxOf('2'), idxOf('C'))),
                outputShape = longArrayOf(5L, 1L, 36L),
            ),
        )

        // CRNN-only decision policy: accept valid 5-character code at >= 0.98, otherwise abstain.
        assertEquals("A7B2C", decidePortalSecurityCode(ModelPrediction("A7B2C", 0.98)))
        assertEquals("A7B2C", decidePortalSecurityCode(ModelPrediction("A7B2C", 0.9999)))
        assertNull(decidePortalSecurityCode(ModelPrediction("A7B2C", 0.9799)))
        assertNull(decidePortalSecurityCode(ModelPrediction("A7B2C", Double.NaN)))
        assertNull(decidePortalSecurityCode(ModelPrediction("ABC", 1.0)))
        assertNull(decidePortalSecurityCode(ModelPrediction(null, 1.0)))
        assertNull(decidePortalSecurityCode(null))
    }

    @Test
    fun policyValidatesSecurityCodeAndEnvelopeStrictly() {
        assertTrue(PortalBridgePolicy.isValidSecurityCode("aB12c"))
        assertFalse(PortalBridgePolicy.isValidSecurityCode("AB12"))
        assertFalse(PortalBridgePolicy.isValidSecurityCode("AB12CD"))
        assertFalse(PortalBridgePolicy.isValidSecurityCode("AB12!"))
        assertFalse(PortalBridgePolicy.isValidSecurityCode(null))

        val validKeys = listOf("type", "inIncognitoContext", "isTopWindow", "image", "mime")
        assertTrue(PortalBridgePolicy.isValidSecurityCodeImagePayload(validKeys, "AAAA", "image/png"))
        assertTrue(PortalBridgePolicy.isValidSecurityCodeImagePayload(validKeys, "AAAA", "image/jpeg"))
        assertFalse(PortalBridgePolicy.isValidSecurityCodeImagePayload(validKeys + "captcha", "AAAA", "image/png"))
        assertFalse(PortalBridgePolicy.isValidSecurityCodeImagePayload(validKeys + "extra", "AAAA", "image/png"))
        assertFalse(PortalBridgePolicy.isValidSecurityCodeImagePayload(validKeys, "AAAA", "image/gif"))
        assertFalse(PortalBridgePolicy.isValidSecurityCodeImagePayload(validKeys, "", "image/png"))
        assertTrue(PortalBridgePolicy.hasDisallowedEnvelopeKey(listOf("type", "captcha")))
    }

    @Test
    fun normalizeContrastStretchesWashedOutBuffersAndSkipsFlatOrFullRange() {
        // Low-contrast gray text (150) on light gray background (220): 8% text, 92% background.
        val faintPixels = IntArray(1000) { idx ->
            if (idx < 80) 0xFF969696.toInt() else 0xFFDCDCDC.toInt()
        }
        val normalized = requireNotNull(SecurityCodeImageProcessor.normalizeContrast(RgbPixelBuffer(faintPixels, 50, 20)))
        assertEquals(0xFF000000.toInt(), normalized.pixels[0])
        assertEquals(0xFFFFFFFF.toInt(), normalized.pixels[999])

        // Flat / near-blank (< 16 spread) abstains from contrast stretching.
        val flatPixels = IntArray(1000) { idx ->
            if (idx < 80) 0xFFECECEC.toInt() else 0xFFF2F2F2.toInt()
        }
        assertNull(SecurityCodeImageProcessor.normalizeContrast(RgbPixelBuffer(flatPixels, 50, 20)))

        // Already spanning [0..255] returns null to avoid redundant ONNX pass.
        val crispPixels = IntArray(1000) { idx ->
            if (idx < 80) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        }
        assertNull(SecurityCodeImageProcessor.normalizeContrast(RgbPixelBuffer(crispPixels, 50, 20)))
    }
}
