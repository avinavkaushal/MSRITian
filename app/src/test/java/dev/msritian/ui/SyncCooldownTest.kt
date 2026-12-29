package dev.msritian.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class SyncCooldownTest {
    @Test fun freshLoginBypassesRecentSuccessWithoutResettingResyncWait() {
        assertEquals(0, syncWaitSeconds(1000L, 2000L, freshLogin = true))
        assertEquals(899, syncWaitSeconds(1000L, 2000L, freshLogin = false))
    }

    @Test fun successfulSyncRequiresFifteenFullMinutes() {
        val last = 1_000_000L
        assertEquals(0, syncWaitSeconds(null, last))
        assertEquals(900, syncWaitSeconds(last, last))
        assertEquals(899, syncWaitSeconds(last, last + 1000))
        assertEquals(1, syncWaitSeconds(last, last + 899999))
        assertEquals(0, syncWaitSeconds(last, last + 900000))
        assertEquals(0, syncWaitSeconds(last, last - 1))
    }
}
