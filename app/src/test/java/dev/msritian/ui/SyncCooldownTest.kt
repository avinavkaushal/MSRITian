package dev.msritian.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class SyncCooldownTest {
    @Test fun freshLoginBypassesRecentSuccessWithoutResettingResyncWait() {
        assertEquals(0, syncWaitSeconds(1000L, 2000L, freshLogin = true))
        assertEquals(299, syncWaitSeconds(1000L, 2000L, freshLogin = false))
    }

    @Test fun successfulSyncRequiresFiveFullMinutes() {
        val last = 1_000_000L
        assertEquals(0, syncWaitSeconds(null, last))
        assertEquals(300, syncWaitSeconds(last, last))
        assertEquals(299, syncWaitSeconds(last, last + 1000))
        assertEquals(1, syncWaitSeconds(last, last + 299999))
        assertEquals(0, syncWaitSeconds(last, last + 300000))
        assertEquals(0, syncWaitSeconds(last, last - 1))
    }
}
