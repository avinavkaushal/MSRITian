package dev.msritian.diagnostics

import org.junit.Assert.*
import org.junit.Test

class AppLogsTest {
    @Test fun purgeExpiredFutureAndOversizedReports() {
        val now = 2 * RETENTION
        val raw = "$now SAVED\n${now - RETENTION + 1} VALID\n${now - RETENTION} OLD\n${now + 1} FUTURE\nbad"
        assertEquals("$now SAVED\n${now - RETENTION + 1} VALID", retainedLogs(raw, now))
        val full = retainedLogs("$now START\n" + "$now TEST\n".repeat(10000), now)
        assertTrue(full.startsWith("$now START\n"))
        assertTrue(full.length <= 96000)
        assertTrue(full.endsWith("TEST"))
    }
}
