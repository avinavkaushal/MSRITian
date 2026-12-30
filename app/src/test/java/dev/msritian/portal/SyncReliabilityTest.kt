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

    @Test fun diagnosticsExplainEligibilityWithoutChangingFlags() {
        val log = SyncDiagnostics { 100L }
        val ranges = setOf("$now|2026-09-07|2026-09-13")
        val expected = SectionCache.fresh(full, now, now, ranges)
        assertEquals(expected, SectionCache.fresh(full, now, now, ranges, log))
        assertTrue(log.summary().contains("timetable=NEXT_WEEK_UNCOVERED events=FRESH history=FRESH"))
        log.absence(expected, expected.copy(timetable = true))
        assertTrue(log.summary().contains("timetable=recent-absence"))
        SectionCache.fresh(full, null, now, log = log, matched = false)
        assertTrue(log.summary().contains("RANGE_TIMESTAMP_MISMATCH"))
        assertTrue(log.summary().contains("history=MISSING"))
        SectionCache.fresh(full.copy(eventsEndDate = "2026-09-09"), now + 1, now, log = log)
        assertTrue(log.summary().contains("events=OUTSIDE_DATE_RANGE history=FUTURE"))
        SectionCache.fresh(full, now, now + 86_400_000L, log = log)
        assertTrue(log.summary().contains("timetable=EXPIRED events=EXPIRED history=EXPIRED"))
        assertFalse(log.summary().contains("2026"))
    }

    @Test fun sessionDiagnosticsBoundRepeatedNavigationAndRetainFailure() {
        var time = 10L
        val log = SyncDiagnostics { time }
        repeat(100) { time++; log.mark(SyncMark.PAGE_START) }
        log.course(3, 10)
        log.course(99, 12)
        log.miss(CacheMiss.UNKNOWN_SEMESTER)
        log.mark(SyncMark.FAILED)
        val report = log.summary()
        assertTrue(report.contains("+0ms SETUP"))
        assertTrue(report.contains("+100ms FAILED omitted=54 progress=3/10"))
        assertTrue(report.contains("Cache UNKNOWN_SEMESTER"))
    }

    @Test fun expiryAndClockCorrection() {
        val ranges = setOf("$now|2026-09-07|2026-09-13", "$now|2026-09-14|2026-09-19")
        assertEquals(SectionCache(true, true, true, next = true), SectionCache.fresh(full, now, now, ranges))
        assertEquals(SectionCache(false, true, true), SectionCache.fresh(full, now, now + 43_200_000, ranges))
        assertEquals(SectionCache(), SectionCache.fresh(full, now, now + 86_400_000, ranges))
        assertFalse(SectionCache.fresh(full, now, now, ranges.take(1).toSet()).timetable)
        assertFalse(SectionCache.fresh(full, now, now, ranges.drop(1).toSet()).timetable)
        assertEquals(SectionCache(), SectionCache.fresh(full, now, now - 1))
    }

    @Test fun confirmedAbsenceExpiresAtSixHoursOrMidnight() {
        assertTrue(SectionCache.recentlyAbsent(now, now + 21_599_999))
        assertFalse(SectionCache.recentlyAbsent(now, now + 21_600_000))
        assertFalse(SectionCache.recentlyAbsent(now, now - 1))
        val midnight = Instant.parse("2026-09-10T18:30:00Z").toEpochMilli()
        assertFalse(SectionCache.recentlyAbsent(midnight - 1, midnight))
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
