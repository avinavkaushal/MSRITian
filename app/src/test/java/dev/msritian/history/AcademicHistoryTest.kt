package dev.msritian.history

import dev.msritian.data.*
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class AcademicHistoryTest {
    private val account = "a".repeat(32)
    private val profile = "portal-$account-3"
    private val other = "b".repeat(32)
    private val course = Course("sample", profile, "CS31", "Sample", CourseType.THEORY, maxCie = 40.0)
    private val before = CourseSnapshot(course, slots = listOf(AttendanceSlot(course.id, "2026-09-07", 540, 595, false)))
    private val after = before.copy(course = course.copy(finalCie = 0.0), slots = listOf(before.slots.single().copy(present = true)))

    private fun changes(old: CourseSnapshot?, new: CourseSnapshot) = detectAcademicChanges(
        profile, account, 3, old == null, listOfNotNull(old), listOf(new), emptyMap(),
        "sync", 100L, 90L, LocalDate.of(2026, 9, 10),
    )

    @Test fun initialAndIdenticalImportsStayQuiet() {
        for (diff in listOf(changes(null, after), changes(after, after))) {
            assertTrue(diff.events.isEmpty())
            assertTrue(evaluateAcademicChangeNotification(diff, account, true, true, true) is NotificationDecision.Suppress)
        }
    }

    @Test fun repeatedIntervalsMatchExistingStatusesBeforeReportingCorrections() {
        val absent = before.slots.single()
        val mixed = before.copy(slots = numberAttendance(listOf(absent.copy(present = true), absent)))
        assertEquals(AcademicChangeKind.ATTENDANCE_SLOT_ADDED, changes(before, mixed).events.single().kind)
        assertTrue(changes(mixed, mixed.copy(slots = mixed.slots.reversed())).events.isEmpty())
        val both = mixed.copy(slots = mixed.slots.map { it.copy(present = true) })
        assertEquals(AcademicChangeKind.ATTENDANCE_SLOT_CORRECTED, changes(mixed, both).events.single().kind)
    }

    @Test fun zeroAndCorrectedSlotAreGroupedAndGated() {
        val diff = changes(before, after)
        assertEquals(2, diff.events.size)
        assertEquals("0 / 40", diff.events.single { it.kind == AcademicChangeKind.FINAL_CIE_PUBLISHED }.newValue)
        assertEquals("Absent", diff.events.single { it.kind == AcademicChangeKind.ATTENDANCE_SLOT_CORRECTED }.previousValue)
        fun decision(id: String?, opt: Boolean, allowed: Boolean) =
            evaluateAcademicChangeNotification(diff, id, opt, allowed, true)
        assertTrue(decision(other, true, true) is NotificationDecision.Suppress)
        assertTrue(decision(null, true, true) is NotificationDecision.Suppress)
        assertTrue(decision(account, false, true) is NotificationDecision.Suppress)
        assertTrue(decision(account, true, false) is NotificationDecision.Suppress)
        assertEquals(2, (decision(account, true, true) as NotificationDecision.Dispatch).payload.eventIds.size)
    }

    @Test fun correctionPreservesSourceFinalAndMaximum() {
        val corrected = after.copy(course = after.course.copy(finalCie = 32.5))
        val event = changes(after, corrected).events.single()
        assertEquals(AcademicChangeKind.FINAL_CIE_CORRECTED, event.kind)
        assertEquals("0 / 40", event.previousValue)
        assertEquals("32.5 / 40", event.newValue)
    }

    @Test fun historyIsScopedAndDuplicateWritesAreIgnored() = runBlocking {
        val store = InMemoryAcademicHistoryStore()
        val diff = changes(before, after)
        repeat(2) { store.recordImportResult(diff.syncRecord, diff.events, diff.nextCourseRevisions) }
        assertEquals(1, store.loadHistory(account, profile).syncRecords.size)
        assertEquals(2, store.loadHistory(account, profile).unreadCount)
        assertTrue(store.loadHistory(other, profile).changeEvents.isEmpty())
        assertTrue(store.loadHistory(account, "portal-$account-4").changeEvents.isEmpty())
        store.markHistoryViewed(account, profile, 101L)
        assertEquals(0, store.loadHistory(account, profile).unreadCount)
        assertFalse(store.isNotificationsOptedIn(account))
        store.setNotificationsOptedIn(account, true)
        assertFalse(store.isNotificationsOptedIn(other))
        assertTrue(store.isNotificationsOptedIn(account))
    }
}
