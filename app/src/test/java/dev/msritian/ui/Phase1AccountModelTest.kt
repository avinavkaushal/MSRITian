package dev.msritian.ui

import dev.msritian.data.AcademicBatch
import dev.msritian.data.BROWSER_DEMO
import dev.msritian.data.Course
import dev.msritian.data.CourseSnapshot
import dev.msritian.data.CourseType
import dev.msritian.data.DEMO_PROFILE
import dev.msritian.data.Profile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class Phase1AccountModelTest {
    private val accountA = "0123456789abcdef0123456789abcdef"
    private val accountB = "fedcba9876543210fedcba9876543210"

    private fun sampleProfiles(): List<Profile> = listOf(
        Profile(DEMO_PROFILE, "Asha Rao", 3, "B", demo = true),
        Profile(BROWSER_DEMO, "Firefox demo", 3, demo = true),
        Profile("manual-1", "Manual Sample", 2),
        Profile("portal-4", "Legacy Portal", 4),
        Profile("portal-$accountA-3", "MSRIT", 3),
        Profile("portal-$accountA-4", "Mira Example", 4),
        Profile("portal-$accountB-5", "Other Student", 5),
    )

    @Test
    fun signedOutHidesAllProfilesAndLastSync() {
        val profiles = sampleProfiles()
        assertTrue(visibleProfilesForAccount(profiles, null).isEmpty())
        assertNull(activeProfileForAccount(emptyList(), DEMO_PROFILE))
        val snapshot = CourseSnapshot(
            Course("c1", "portal-$accountA-4", "CS301", "Systems", CourseType.THEORY, savedAt = 12345L),
        )
        assertNull(effectiveLastSyncAt(null, 99999L, listOf(snapshot)))
        assertNull(homeGreetingTitle(profiles.first(), null))
    }

    @Test
    fun filtersOutDemoManualLegacyAndForeignProfiles() {
        val visibleA = visibleProfilesForAccount(sampleProfiles(), accountA)
        assertEquals(listOf("portal-$accountA-3", "portal-$accountA-4"), visibleA.map { it.id })
        assertFalse(visibleA.any { it.demo || it.id == "manual-1" || it.id == "portal-4" })
        assertFalse(visibleA.any { it.id.contains(accountB) })

        // Even if DataStore still points to demo, manual, legacy, or foreign profile,
        // active selection resolves strictly to the current account's latest semester.
        for (staleId in listOf(DEMO_PROFILE, BROWSER_DEMO, "manual-1", "portal-4", "portal-$accountB-5", null)) {
            val active = activeProfileForAccount(visibleA, staleId)
            assertEquals("portal-$accountA-4", active?.id)
        }
        assertEquals("portal-$accountA-3", activeProfileForAccount(visibleA, "portal-$accountA-3")?.id)
    }

    @Test
    fun displayNameAndHomeGreetingFallbackCleanly() {
        val usn = "1MS24ZZ000"
        assertEquals(usn, resolveProfileDisplayName(usn, null))
        assertEquals(usn, resolveProfileDisplayName(usn, "   "))
        assertEquals("Mira Example", resolveProfileDisplayName(usn, "Mira Example"))

        val withName = Profile("portal-$accountA-4", "Mira Example", 4)
        val withoutName = Profile("portal-$accountA-4", "MSRIT", 4)
        val foreign = Profile("portal-$accountB-5", "Other Student", 5)

        assertEquals("Mira", homeGreetingTitle(withName, accountA))
        assertEquals("Mira", homeGreetingTitle(withoutName, accountA, listOf(foreign, withName.copy(id = "portal-$accountA-3", semester = 3))))
        assertNull(homeGreetingTitle(withoutName, accountA))
        assertNull(homeGreetingTitle(foreign, accountA))
        assertNull(homeGreetingTitle(Profile(DEMO_PROFILE, "Asha Rao", 3, demo = true), accountA))
    }

    @Test
    fun profileDisplayFormatsImportedNamesAndPreservesMixedCase() {
        val locale = java.util.Locale.ENGLISH
        assertEquals("Mira Example", formatProfileName("MIRA EXAMPLE", locale))
        assertEquals("J. Anne-Marie D’Souza", formatProfileName("J. ANNE-MARIE D’SOUZA", locale))
        assertEquals("Eli McDonald", formatProfileName("eli McDonald", locale))
    }

    @Test
    fun effectiveLastSyncUsesRecordedOrFallbackCourseTimestamp() {
        val olderCourse = CourseSnapshot(
            Course("c1", "portal-$accountA-4", "CS301", "Systems", CourseType.THEORY, savedAt = 1_000L),
        )
        assertEquals(1_000L, effectiveLastSyncAt(accountA, null, listOf(olderCourse)))
        assertEquals(2_500L, effectiveLastSyncAt(accountA, 2_500L, listOf(olderCourse)))
        assertEquals(2_500L, effectiveLastSyncAt(accountA, 2_500L, emptyList()))
        assertNull(effectiveLastSyncAt(accountA, null, emptyList()))
        assertNull(effectiveLastSyncAt(accountA, 0L, listOf(CourseSnapshot(olderCourse.course.copy(savedAt = 0L)))))
    }

    @Test
    fun usnAndDobInputValidation() {
        assertEquals("1MS24ZZ000", normalizeUsn("  1ms24zz000 "))
        assertTrue(isValidUsn("1MS24ZZ000"))
        assertFalse(isValidUsn("1234"))
        assertFalse(isValidUsn("BAD-USN!"))

        val today = LocalDate.of(2026, 12, 14)
        assertEquals(LocalDate.of(2005, 3, 9), parseDobInput("09/03/2005", today))
        assertEquals(LocalDate.of(2005, 3, 9), parseDobInput("2005-03-09", today))
        assertNull(parseDobInput("14/12/2026", today))
        assertNull(parseDobInput("31/12/1899", today))
        assertEquals("09/03/2005", formatDobInput(LocalDate.of(2005, 3, 9)))
    }
}
