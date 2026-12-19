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
import kotlin.math.abs

class DdddOcrProcessorTest {
    @Test
    fun charsetsContainAll62AsciiAlphanumericsAtDistinctIndicesWithBlankZero() {
        for (table in listOf(DdddOcrCharsets.OLD_TABLE, DdddOcrCharsets.BETA_TABLE)) {
            assertEquals(DdddOcrCharsets.CHARSET_SIZE, table.size)
            assertEquals('\u0000', table[DdddOcrCharsets.BLANK_INDEX])
            val alnum = table.filter { it in '0'..'9' || it in 'A'..'Z' || it in 'a'..'z' }
            assertEquals(62, alnum.size)
            assertEquals(62, alnum.toSet().size)
            val spaces = table.count { it == ' ' || it == '\u3000' }
            assertEquals(2, spaces)
            val placeholders = table.count { it == DdddOcrCharsets.NON_ALNUM_CHAR }
            assertEquals(DdddOcrCharsets.CHARSET_SIZE - 1 - 62 - 2, placeholders)
        }
        assertFalse(DdddOcrCharsets.OLD_TABLE.contentEquals(DdddOcrCharsets.BETA_TABLE))
    }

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

        // Resize white 160x56 -> [1, 1, 64, 182] of 1.0f.
        val whiteBuffer = RgbPixelBuffer(IntArray(160 * 56) { 0xFFFFFFFF.toInt() }, 160, 56)
        val (tensorData, shape) = SecurityCodeImageProcessor.toModelInputTensor(whiteBuffer)
        assertEquals(listOf(1L, 1L, 64L, 182L), shape.toList())
        assertEquals(64 * 182, tensorData.remaining())
        while (tensorData.hasRemaining()) {
            assertEquals(1.0f, tensorData.get(), 1e-5f)
        }
    }

    @Test
    fun ctcLogitsDecoderCollapsesDuplicatesStripsBlankAndChecksConfidenceAndPattern() {
        fun buildLogits(seqTokens: List<Int>, peakLogit: Float = 20.0f): FloatBuffer {
            val classes = DdddOcrCharsets.CHARSET_SIZE
            val buf = ByteBuffer.allocateDirect(seqTokens.size * classes * 4)
                .order(java.nio.ByteOrder.nativeOrder())
                .asFloatBuffer()
            for (t in seqTokens.indices) {
                val chosen = seqTokens[t]
                for (c in 0 until classes) {
                    buf.put(if (c == chosen) peakLogit else 0.0f)
                }
            }
            buf.flip()
            return buf
        }

        val oldTable = DdddOcrCharsets.OLD_TABLE
        fun idxOf(ch: Char): Int = oldTable.indexOf(ch)

        // Encodes "a0b23" with CTC consecutive repeats and blank separations -> normalized "A0B23"
        val tokens = listOf(
            0, idxOf('a'), idxOf('a'), 0, idxOf('0'),
            idxOf('b'), 0, idxOf('2'), idxOf('2'), idxOf('3'),
        )
        val pred = SecurityCodeImageProcessor.decodeLogits(
            logits = buildLogits(tokens, peakLogit = 20.0f),
            outputShape = longArrayOf(tokens.size.toLong(), 1L, DdddOcrCharsets.CHARSET_SIZE.toLong()),
            charset = oldTable,
        )
        assertNotNull(pred)
        assertEquals("A0B23", pred?.code)
        assertTrue((pred?.confidence ?: 0.0) > 0.999)
        assertTrue(SecurityCodeImageProcessor.isHighConfidence(pred, "A0B23"))

        // Supports (1, seqLen, 8210) output shape as well
        val predBatchFirst = SecurityCodeImageProcessor.decodeLogits(
            logits = buildLogits(tokens, peakLogit = 20.0f),
            outputShape = longArrayOf(1L, tokens.size.toLong(), DdddOcrCharsets.CHARSET_SIZE.toLong()),
            charset = oldTable,
        )
        assertEquals("A0B23", predBatchFirst?.code)

        // Leading/trailing space or ideographic space trims cleanly (matching DdddOcr strip()), while internal space abstains
        val paddedTokens = listOf(idxOf(' '), idxOf('a'), idxOf('0'), idxOf('b'), idxOf('2'), idxOf('3'), idxOf('\u3000'))
        val trimmedPred = SecurityCodeImageProcessor.decodeLogits(
            logits = buildLogits(paddedTokens, peakLogit = 20.0f),
            outputShape = longArrayOf(paddedTokens.size.toLong(), 1L, DdddOcrCharsets.CHARSET_SIZE.toLong()),
            charset = oldTable,
        )
        assertEquals("A0B23", trimmedPred?.code)

        val innerSpacePred = SecurityCodeImageProcessor.decodeLogits(
            logits = buildLogits(listOf(idxOf('a'), idxOf('0'), idxOf(' '), idxOf('b'), idxOf('2'))),
            outputShape = longArrayOf(5L, 1L, DdddOcrCharsets.CHARSET_SIZE.toLong()),
            charset = oldTable,
        )
        assertNull(innerSpacePred?.code)

        // Non-alphanumeric CJK index causes abstention (code = null)
        val cjkIdx = oldTable.indexOfFirst { it == DdddOcrCharsets.NON_ALNUM_CHAR }
        val nonAlnumPred = SecurityCodeImageProcessor.decodeLogits(
            logits = buildLogits(listOf(idxOf('A'), idxOf('B'), cjkIdx, idxOf('2'), idxOf('3'))),
            outputShape = longArrayOf(5L, 1L, DdddOcrCharsets.CHARSET_SIZE.toLong()),
            charset = oldTable,
        )
        assertNull(nonAlnumPred?.code)

        // Too short ("A0B2") causes abstention
        val shortPred = SecurityCodeImageProcessor.decodeLogits(
            logits = buildLogits(listOf(idxOf('A'), idxOf('0'), idxOf('B'), idxOf('2'))),
            outputShape = longArrayOf(4L, 1L, DdddOcrCharsets.CHARSET_SIZE.toLong()),
            charset = oldTable,
        )
        assertNull(shortPred?.code)

        // Low confidence (< 0.90) fails high-confidence gate
        val lowConfPred = SecurityCodeImageProcessor.decodeLogits(
            logits = buildLogits(listOf(idxOf('A'), idxOf('0'), idxOf('B'), idxOf('2'), idxOf('3')), peakLogit = 9.0f),
            outputShape = longArrayOf(5L, 1L, DdddOcrCharsets.CHARSET_SIZE.toLong()),
            charset = oldTable,
        )
        assertEquals("A0B23", lowConfPred?.code)
        assertTrue(abs((lowConfPred?.confidence ?: 0.0) - 0.5) < 0.15)
        assertFalse(SecurityCodeImageProcessor.isHighConfidence(lowConfPred, "A0B23"))

        assertFalse(SecurityCodeImageProcessor.isHighConfidence(ModelPrediction("A0B23", 0.8999), "A0B23"))
        assertTrue(SecurityCodeImageProcessor.isHighConfidence(ModelPrediction("A0B23", 0.90), "A0B23"))
        assertFalse(SecurityCodeImageProcessor.isHighConfidence(ModelPrediction("A0B23", Double.NaN), "A0B23"))
        assertFalse(SecurityCodeImageProcessor.isHighConfidence(ModelPrediction("OTHER", 1.0), "A0B23"))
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
