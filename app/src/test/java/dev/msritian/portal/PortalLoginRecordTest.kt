package dev.msritian.portal

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class PortalLoginRecordTest {
    private val date = LocalDate.of(2000, 1, 1)
    private val sample = "EXAMPLE"
    private val digits = 7.toString().padStart(4, '0')

    @Test fun upgradeEditAndClear() {
        val old = "$sample\n$date".encodeToByteArray()
        assertNull(PortalLoginRecord.decode(old).verification)
        for (method in listOf("father", "mother", "abc")) {
            val record = PortalLoginRecord(sample, date, SecondaryVerification(method, digits))
            val saved = PortalLoginRecord.decode(record.encode())
            assertEquals(sample, saved.usn)
            assertEquals(date, saved.dob)
            assertTrue(saved.verification?.method == method && saved.verification.digits == digits)
            assertArrayEquals(old, PortalLoginRecord(saved.usn, saved.dob, null).encode())
        }
    }

    @Test fun rejectIncompleteOrUnknownFields() {
        for (suffix in listOf("abc", "other\n$digits", "father\nabc", "abc\n$digits\nextra")) {
            assertThrows(IllegalArgumentException::class.java) {
                PortalLoginRecord.decode("$sample\n$date\n$suffix".encodeToByteArray())
            }
        }
    }
}
