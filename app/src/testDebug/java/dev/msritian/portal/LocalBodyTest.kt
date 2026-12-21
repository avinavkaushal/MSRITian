package dev.msritian.portal

import java.io.ByteArrayInputStream
import java.io.EOFException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class LocalBodyTest {
    @Test fun readsOnlyDeclaredBytesEvenWithShortReads() {
        val input = object : ByteArrayInputStream("x".repeat(101).toByteArray()) {
            override fun read(b: ByteArray, off: Int, len: Int) = super.read(b, off, minOf(len, 7))
        }
        assertEquals("x".repeat(100), readLocalBody(input, 100))
        assertEquals(1, input.available())
        assertEquals(240_000, readLocalBody(ByteArray(240_000).inputStream(), 240_000).length)
    }

    @Test fun rejectsIncompleteBody() {
        assertThrows(EOFException::class.java) { readLocalBody(ByteArray(99).inputStream(), 100) }
    }

    @Test fun rejectsOutOfRangeLengthsBeforeReading() {
        val input = ByteArray(100).inputStream()
        for (size in listOf(-1, 0, 99, 240_001, Int.MAX_VALUE)) {
            assertThrows(IllegalArgumentException::class.java) { readLocalBody(input, size) }
        }
        assertEquals(100, input.available())
    }
}
