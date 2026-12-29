package dev.msritian.portal

import org.junit.Assert.*
import org.junit.Test

class SyncPolicyTest {
    private val now = 1_800_000_000_000L

    @Test fun waitsAndEscalation() {
        val first = SyncLimit().next(now, SyncOutcome.INTERRUPTED).next(now, SyncOutcome.NETWORK)
        assertEquals(1800, first.remaining(now))
        assertEquals(1, first.remaining(now + 1_799_999))
        assertEquals(0, first.remaining(now + 1_800_000))
        val second = first.next(now + 1_800_000, SyncOutcome.INTERRUPTED)
            .next(now + 1_801_000, SyncOutcome.NETWORK)
        assertEquals(3600, second.seconds)
        assertEquals(7200, second.next(now + 6_000_000, SyncOutcome.NETWORK).seconds)
        assertEquals(1800, second.next(now + 100_000_000, SyncOutcome.NETWORK).seconds)
    }

    @Test fun restrictionsSurviveCancellationAndRespectLongerServerWait() {
        val denied = SyncLimit().next(now, SyncOutcome.DENIED, 9000)
        assertTrue(denied.review)
        assertEquals(8999, denied.next(now + 1000, SyncOutcome.INTERRUPTED).seconds)
        assertTrue(denied.next(now + 10_000_000, SyncOutcome.FAILED).review)
        val saved = denied.next(now + 10_000_000, SyncOutcome.SAVED)
        assertFalse(saved.review)
        assertEquals(900, saved.seconds)
        assertEquals(0, saved.streak)
        assertEquals(3600, SyncLimit().next(now, SyncOutcome.LIMITED).seconds)
        assertEquals(300, SyncLimit().next(now, SyncOutcome.INTERRUPTED).seconds)
    }
}
