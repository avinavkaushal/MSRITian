package dev.msritian.ui

import dev.msritian.data.PlanItem
import dev.msritian.data.PlanKind
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class PlannerTest {
    @Test fun calendarShowsOnlyCollegeEventsOnSelectedDay() {
        val day = LocalDate.of(2026, 12, 31)
        val task = PlanItem("term", "task", PlanKind.STUDY, "Example", day.toString())
        val event = task.copy(id = "event", source = dev.msritian.data.EntrySource.PORTAL, completed = true)
        assertEquals(listOf(event), collegeEventsOn(listOf(task, event), day))
        assertEquals(emptyList<PlanItem>(), collegeEventsOn(listOf(event), day.plusDays(1)))
    }

    @Test fun nextReminderLabelHandlesTodayTomorrowAndYearBoundary() {
        val zone = ZoneId.of("Asia/Kolkata")
        val today = LocalDate.of(2026, 12, 31)
        val todayMs = ZonedDateTime.of(2026, 12, 31, 21, 5, 0, 0, zone).toInstant().toEpochMilli()
        val tomorrowMs = ZonedDateTime.of(2027, 1, 1, 9, 0, 0, 0, zone).toInstant().toEpochMilli()
        val nextYearMs = ZonedDateTime.of(2027, 1, 3, 14, 30, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals("Today 21:05", formatNextReminderLabel(todayMs, today, zone))
        assertEquals("Tomorrow 09:00", formatNextReminderLabel(tomorrowMs, today, zone))
        assertEquals("3 Jan 2027 14:30", formatNextReminderLabel(nextYearMs, today, zone))
    }

    @Test fun reminderBellGlyphAndRecoveryFollowSharedState() {
        val active = PlannerReminderUiState(
            optedIn = true,
            permissionGranted = true,
            systemNotificationsEnabled = true,
            channelEnabled = true,
        )
        assertEquals(ReminderBellGlyph.ON, reminderBellGlyph(active.optedIn))
        assertEquals(ReminderRecovery.NONE, reminderRecovery(active))

        assertEquals(ReminderBellGlyph.OFF, reminderBellGlyph(false))
        assertEquals(ReminderRecovery.NONE, reminderRecovery(PlannerReminderUiState()))

        val blocked = active.copy(systemNotificationsEnabled = false)
        assertEquals(ReminderRecovery.SETTINGS, reminderRecovery(blocked))

        val denied = PlannerReminderUiState(optedIn = false, deniedHint = true)
        assertEquals(ReminderBellGlyph.OFF, reminderBellGlyph(denied.optedIn))
        assertEquals(ReminderRecovery.DENIED, reminderRecovery(denied))

        // Blocked settings take precedence over a stale denial hint, matching the
        // recovery guidance and compact bell state.
        val both = active.copy(permissionGranted = false, deniedHint = true)
        assertEquals(ReminderRecovery.SETTINGS, reminderRecovery(both))
    }
}
