package dev.msritian.portal

import dev.msritian.data.PortalSectionStatus
import dev.msritian.data.PortalSyncStatus
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class SyncReliabilityTest {
    private val now = Instant.parse("2026-09-10T07:00:00Z").toEpochMilli()
    private val full = PortalSyncStatus(
        "sample", PortalSectionStatus.AVAILABLE, now, PortalSectionStatus.AVAILABLE, now,
        "2026-09-07", "2026-09-13", "2026-09-01", "2026-12-01",
    )

    @Test fun expiryAndClockCorrection() {
        assertEquals(SectionCache(true, true, true), SectionCache.fresh(full, now, now))
        assertEquals(SectionCache(false, true, true), SectionCache.fresh(full, now, now + 3_600_000))
        assertEquals(SectionCache(), SectionCache.fresh(full, now, now + 21_600_000))
        assertEquals(SectionCache(), SectionCache.fresh(full, now, now - 1))
    }

    @Test fun skipsOnlyCompleteCurrentSections() {
        val stale = full.copy(timetableScopeEnd = "2026-09-09", eventsStatus = PortalSectionStatus.PARTIAL)
        assertEquals(SectionCache(), SectionCache.fresh(stale, null, now))
        assertEquals(SectionCache(), SectionCache.fresh(null, null, now))
    }

    @Test fun diagnosticsOnlyIncludeKnownDetails() {
        fun report(detail: String) = syncErrorDetails(PortalBridgePolicy.FailureReason.REDIRECT_OR_NETWORK,
            SyncStage.READING, 10, 10, null, "Exam History", "14", detail)
        assertTrue(report("REDIRECT").contains("Stage: Exam History\nCause: REDIRECT"))
        assertFalse(report("NETWORK\nprivate").contains("private"))
    }
}
