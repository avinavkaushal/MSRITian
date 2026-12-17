package dev.msritian.data

import dev.msritian.ui.portalAccountId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SemesterHistoryTest {
    private val accountA = "1".repeat(32)
    private val accountB = "2".repeat(32)
    private val today = LocalDate.of(2026, 9, 10)

    private fun semProfile(account: String, semester: Int, section: String? = "A") = Profile(
        id = "portal-$account-$semester",
        name = "Student",
        semester = semester,
        section = section,
        demo = false,
        branch = "CS",
    )

    @Test
    fun summariesOrderNewestFirstIsolateAccountAndCountOnlyPersonalPlans() {
        val p3 = semProfile(accountA, 3)
        val p4 = semProfile(accountA, 4, section = "B")
        val foreign = semProfile(accountB, 5)
        val demo = Profile(DEMO_PROFILE, "Demo", 6, demo = true)
        val manual = Profile("personal-1", "Manual", 2)

        val c4a = CourseSnapshot(
            Course(
                id = courseKey(p4.id, "CS401"),
                profileId = p4.id,
                code = "CS401",
                name = "Algorithms",
                type = CourseType.THEORY,
                present = 18,
                conducted = 20,
                reportedPercent = 90.0,
                equalWeight = true,
                finalCie = 0.0,
                maxCie = 40.0,
                savedAt = 2_000L,
            ),
        )
        val c4b = CourseSnapshot(
            Course(
                id = courseKey(p4.id, "CS402"),
                profileId = p4.id,
                code = "CS402",
                name = "Systems",
                type = CourseType.THEORY,
                present = 16,
                conducted = 20,
                reportedPercent = 80.0,
                equalWeight = true,
                finalCie = null,
                maxCie = 40.0,
                savedAt = 2_500L,
            ),
        )
        val c3 = CourseSnapshot(
            Course(
                id = courseKey(p3.id, "CS301"),
                profileId = p3.id,
                code = "CS301",
                name = "Discrete Math",
                type = CourseType.THEORY,
                present = 25,
                conducted = 25,
                reportedPercent = 100.0,
                equalWeight = true,
                finalCie = 38.0,
                maxCie = 40.0,
                savedAt = 1_000L,
            ),
        )

        val plans4 = listOf(
            PlanItem(p4.id, "personal-open", PlanKind.REMINDER, "Submit record", "2026-09-12", completed = false, source = EntrySource.MANUAL),
            PlanItem(p4.id, "personal-done", PlanKind.EXAM, "Quiz 1", "2026-09-08", completed = true, source = EntrySource.MANUAL),
            PlanItem(p4.id, "portal-event", PlanKind.REMINDER, "Tech Talk", "2026-09-15", completed = false, source = EntrySource.PORTAL),
            PlanItem(p4.id, "portal-holiday", PlanKind.HOLIDAY, "State Holiday", "2026-09-16", completed = false, source = EntrySource.PORTAL),
        )

        val summaries = buildSemesterHistorySummaries(
            profiles = listOf(p3, p4, foreign, demo, manual),
            accountId = accountA,
            activeProfileId = p3.id,
            coursesByProfile = mapOf(
                p3.id to listOf(c3),
                p4.id to listOf(c4a, c4b),
                foreign.id to listOf(c3.copy(course = c3.course.copy(id = courseKey(foreign.id, "CS501"), profileId = foreign.id))),
            ),
            plansByProfile = mapOf(p4.id to plans4),
            timetableByProfile = mapOf(p4.id to listOf(TimetableEntry("tt-1", p4.id, c4a.course.id, 1, 540, 595))),
            today = today,
        )

        assertEquals(listOf(4, 3), summaries.map { it.profile.semester })

        val latest = summaries[0]
        assertEquals(p4.id, latest.profile.id)
        assertTrue(latest.isLatest)
        assertFalse(latest.isSelected)
        assertEquals(2, latest.courseCount)
        assertEquals(1, latest.publishedCieCount)
        assertEquals(2, latest.totalCieCourses)
        assertEquals(2_500L, latest.lastSavedAt)
        assertEquals(1, latest.openPlansCount)
        assertEquals(1, latest.timetableCount)
        assertEquals(85.0, latest.overallAttendance.overallPercent!!, 0.01)

        val prev = summaries[1]
        assertEquals(p3.id, prev.profile.id)
        assertFalse(prev.isLatest)
        assertTrue(prev.isSelected)
        assertEquals(1, prev.publishedCieCount)
    }

    @Test
    fun safeSemesterSwitchRejectsSignedOutDemoManualAndForeignProfiles() {
        val own = semProfile(accountA, 4)
        val foreign = semProfile(accountB, 5)
        val demo = Profile(DEMO_PROFILE, "Demo", 6, demo = true)
        val manual = Profile("personal", "Manual", 3)
        val all = listOf(own, foreign, demo, manual)

        assertEquals(own, resolveSafeSemesterSwitchTarget(all, accountA, own.id))
        assertNull(resolveSafeSemesterSwitchTarget(all, null, own.id))
        assertNull(resolveSafeSemesterSwitchTarget(all, accountA, foreign.id))
        assertNull(resolveSafeSemesterSwitchTarget(all, accountA, demo.id))
        assertNull(resolveSafeSemesterSwitchTarget(all, accountA, manual.id))
        assertNull(resolveSafeSemesterSwitchTarget(all, accountA, "missing-id"))
        assertEquals(accountA, portalAccountId(own.id))
    }

    @Test
    fun signedOutOrForeignSelectionFallsBackOrReturnsEmpty() {
        val p3 = semProfile(accountA, 3)
        val p4 = semProfile(accountA, 4)

        assertTrue(
            buildSemesterHistorySummaries(
                profiles = listOf(p3, p4),
                accountId = null,
                activeProfileId = p4.id,
                coursesByProfile = emptyMap(),
                today = today,
            ).isEmpty(),
        )

        val withStaleSelection = buildSemesterHistorySummaries(
            profiles = listOf(p3, p4),
            accountId = accountA,
            activeProfileId = "portal-$accountB-5",
            coursesByProfile = emptyMap(),
            today = today,
        )
        assertEquals(listOf(4, 3), withStaleSelection.map { it.profile.semester })
        assertTrue(withStaleSelection.first().isSelected)
        assertFalse(withStaleSelection.last().isSelected)
    }
}
