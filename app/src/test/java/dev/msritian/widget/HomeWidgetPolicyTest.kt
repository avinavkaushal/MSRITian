package dev.msritian.widget

import dev.msritian.data.Assessment
import dev.msritian.data.Course
import dev.msritian.data.CourseSnapshot
import dev.msritian.data.CourseType
import dev.msritian.data.DEMO_PROFILE
import dev.msritian.data.EntrySource
import dev.msritian.data.PlanItem
import dev.msritian.data.PlanKind
import dev.msritian.data.Profile
import dev.msritian.data.Publication
import dev.msritian.data.SmartOverrideKind
import dev.msritian.data.SmartTimetableOverride
import dev.msritian.data.TimetableEntry
import dev.msritian.data.courseKey
import dev.msritian.data.entryOverrideId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class HomeWidgetPolicyTest {
    private val accountA = "a".repeat(32)
    private val accountB = "b".repeat(32)
    private val monday = LocalDate.of(2026, 9, 7) // Monday
    private val morning = LocalDateTime.of(2026, 9, 7, 8, 30)

    private fun portalProfile(account: String, semester: Int) = Profile(
        id = "portal-$account-$semester",
        name = "Synthetic Student PrivateName",
        semester = semester,
        section = "A",
        demo = false,
        branch = "CS",
    )

    @Test
    fun lockSignoutAndDefaultPrivacyHideAllAcademicDetails() {
        val profile = portalProfile(accountA, 4)

        val locked = buildHomeWidgetSnapshot(
            accountId = accountA,
            accountLockedOrError = true,
            detailsOptedIn = true,
            profiles = listOf(profile),
            selectedProfileId = profile.id,
            courses = emptyList(),
            timetable = emptyList(),
            plans = emptyList(),
            today = monday,
            now = morning,
        )
        assertEquals(HomeWidgetSnapshot.DeviceLocked, locked)
        assertTrue(formatHomeWidgetDisplayModel(locked).showPrivacyNotice)

        val signedOut = buildHomeWidgetSnapshot(
            accountId = null,
            accountLockedOrError = false,
            detailsOptedIn = true,
            profiles = listOf(profile),
            selectedProfileId = profile.id,
            courses = emptyList(),
            timetable = emptyList(),
            plans = emptyList(),
            today = monday,
            now = morning,
        )
        assertEquals(HomeWidgetSnapshot.SignedOut, signedOut)
        assertTrue(formatHomeWidgetDisplayModel(signedOut).showPrivacyNotice)

        val hidden = buildHomeWidgetSnapshot(
            accountId = accountA,
            accountLockedOrError = false,
            detailsOptedIn = false,
            profiles = listOf(profile),
            selectedProfileId = profile.id,
            courses = emptyList(),
            timetable = emptyList(),
            plans = emptyList(),
            today = monday,
            now = morning,
        )
        assertEquals(HomeWidgetSnapshot.PrivateHidden, hidden)
        val hiddenDisplay = formatHomeWidgetDisplayModel(hidden)
        assertTrue(hiddenDisplay.showPrivacyNotice)
        assertFalse(hiddenDisplay.secondaryText.contains("PrivateName"))
    }

    @Test
    fun summaryRespectsAccountIsolationExcludesPortalEventsAndHonorsSmartSchedule() {
        val profile = portalProfile(accountA, 4)
        val foreign = portalProfile(accountB, 5)
        val demo = Profile(DEMO_PROFILE, "Demo", 6, demo = true)
        val course = Course(
            id = courseKey(profile.id, "CS401"),
            profileId = profile.id,
            code = "CS401",
            name = "Operating Systems",
            type = CourseType.THEORY,
            present = 18,
            conducted = 20,
            reportedPercent = 90.0,
            threshold = 85.0,
            equalWeight = true,
            finalCie = 42.0,
            maxCie = 50.0,
        )
        val snapshot = CourseSnapshot(
            course = course,
            assessments = listOf(Assessment(course.id, "cie1", "CIE 1", "Test", Publication.PUBLISHED, 42.0, 50.0)),
        )
        val ttEntry = TimetableEntry(
            id = "tt-1",
            profileId = profile.id,
            courseId = course.id,
            dayOfWeek = monday.dayOfWeek.value,
            startMinute = 9 * 60,
            endMinute = 9 * 60 + 55,
            source = EntrySource.MANUAL,
        )
        val foreignTt = TimetableEntry(
            id = "tt-foreign",
            profileId = foreign.id,
            courseId = courseKey(foreign.id, "CS501"),
            dayOfWeek = monday.dayOfWeek.value,
            startMinute = 8 * 60 + 35,
            endMinute = 9 * 60 + 30,
            source = EntrySource.MANUAL,
        )
        val plans = listOf(
            PlanItem(profile.id, "p1", PlanKind.REMINDER, "Private lab prep", monday.toString(), completed = false, source = EntrySource.MANUAL),
            PlanItem(profile.id, "p2", PlanKind.REMINDER, "Symposium", monday.plusDays(1).toString(), completed = false, source = EntrySource.PORTAL),
            PlanItem(profile.id, "p3", PlanKind.REMINDER, "Done task", monday.toString(), completed = true, source = EntrySource.MANUAL),
        )

        val base = buildHomeWidgetSnapshot(
            accountId = accountA,
            accountLockedOrError = false,
            detailsOptedIn = true,
            profiles = listOf(foreign, demo, profile),
            selectedProfileId = foreign.id, // foreign profile must not be selected
            courses = listOf(snapshot),
            timetable = listOf(ttEntry, foreignTt),
            attendanceTarget = 95,
            plans = plans,
            today = monday,
            now = morning,
        ) as HomeWidgetSnapshot.AcademicSummary

        assertEquals(1, base.belowTargetCount)
        assertEquals(4, base.semester)
        assertEquals(1, base.todayClassCount)
        assertEquals("Next 09:00 · CS401", base.nextClassLabel)
        assertEquals(1, base.openPlansCount)

        val display = formatHomeWidgetDisplayModel(base)
        assertFalse(display.showPrivacyNotice)
        assertEquals("Sem 4", display.badgeText)
        assertEquals("1 below 95%", display.attention)
        assertEquals("90%", display.primaryText)
        assertEquals("Next 09:00 · CS401 · 1 open plan", display.footerText)
        assertFalse(display.secondaryText.contains("PrivateName"))
        assertFalse(display.footerText.contains("42"))

        // Holiday override hides regular classes unless explicitly kept.
        val holidayPlans = plans + PlanItem(
            profileId = profile.id,
            id = "hol-1",
            kind = PlanKind.HOLIDAY,
            title = "College Holiday",
            date = monday.toString(),
            completed = false,
            source = EntrySource.PORTAL,
        )
        val onHoliday = buildHomeWidgetSnapshot(
            accountId = accountA,
            accountLockedOrError = false,
            detailsOptedIn = true,
            profiles = listOf(profile),
            selectedProfileId = profile.id,
            courses = listOf(snapshot),
            timetable = listOf(ttEntry),
            plans = holidayPlans,
            today = monday,
            now = morning,
        ) as HomeWidgetSnapshot.AcademicSummary
        assertEquals(0, onHoliday.belowTargetCount)
        assertEquals(0, onHoliday.todayClassCount)
        assertEquals("Holiday today", onHoliday.nextClassLabel)

        // Cancelled entry override also removes the class from widget countdown.
        val cancelOverride = SmartTimetableOverride(
            id = entryOverrideId(profile.id, ttEntry.id, monday.toString()),
            profileId = profile.id,
            kind = SmartOverrideKind.CANCELLED,
            sourceEntryId = ttEntry.id,
            courseId = course.id,
            sourceDate = monday.toString(),
            targetDate = monday.toString(),
            updatedAt = 1_000L,
        )
        val cancelled = buildHomeWidgetSnapshot(
            accountId = accountA,
            accountLockedOrError = false,
            detailsOptedIn = true,
            profiles = listOf(profile),
            selectedProfileId = profile.id,
            courses = listOf(snapshot),
            timetable = listOf(ttEntry),
            plans = plans,
            today = monday,
            now = morning,
            overrides = listOf(cancelOverride),
        ) as HomeWidgetSnapshot.AcademicSummary
        assertEquals(0, cancelled.todayClassCount)
        assertEquals("No classes today", cancelled.nextClassLabel)
    }
}
